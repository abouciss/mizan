package app.daybook.feature.tasks

import androidx.lifecycle.ViewModel
import app.daybook.domain.formatDuration
import app.daybook.domain.formatRelativeDateInSentence
import app.daybook.domain.formatDateTime
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Async
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.TaskTabGroup
import app.daybook.domain.TaskView
import app.daybook.domain.taskTabs
import app.daybook.domain.StatusFilter
import app.daybook.domain.TaskFilter
import app.daybook.domain.TaskSection
import app.daybook.domain.TaskSort
import app.daybook.domain.arrangeTasks
import app.daybook.domain.model.Course
import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import app.daybook.domain.parseDue
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.TaskRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/** One line of the task list, ready to render. */
sealed interface TaskListRow {
    val key: String

    /** @param courseId the course a group is for, when grouped by course */
    data class Header(val sectionKey: String, val title: String, val count: Int, val emphasis: Boolean = false, val courseId: String? = null) : TaskListRow {
        override val key get() = "header:$sectionKey"
    }

    data class Item(val row: TaskRowModel) : TaskListRow {
        val task: Task get() = row.task
        override val key get() = task.id
    }

    /** A quiet line of explanation at the end of the list. */
    data class Note(val text: String) : TaskListRow {
        override val key get() = "note"
    }
}

/**
 * One course's share of the open tasks; [courseId] null for tasks without a course.
 * [nextDue] is the soonest deadline still ahead, as it reads in a sentence ("tomorrow", "Mon").
 */
data class CourseLoad(
    val courseId: String?,
    val name: String,
    val open: Int,
    val overdue: Int,
    val estimateMinutes: Int,
    val nextDue: String?,
)

data class TasksUiState(
    val now: LocalDateTime,
    val rows: Async<List<TaskListRow>>,
    val filter: TaskFilter,
    val sort: TaskSort,
    /** Active courses, for the course filter and pickers. */
    val courses: List<Course>,
    /** Names of all courses, archived included. */
    val courseNames: Map<String, String>,
    val interaction: ListInteractionState,
    val detailsOpen: Boolean,
    /** The vertical tabs, with open-task counts. */
    val tabs: List<TaskTabGroup> = emptyList(),
) {
    val today: LocalDate get() = now.date
    val items: List<TaskListRow.Item>
        get() = rows.valueOrNull?.filterIsInstance<TaskListRow.Item>().orEmpty()
    val selectedId: String? get() = interaction.selectedId
    val editingId: String? get() = interaction.editingId
    val notice: ActionNotice? get() = interaction.notice

    /** What the list holds: "8 open · 1 overdue · 4h 15m estimated". Null while loading or empty. */
    val summary: String?
        get() {
            val open = items.filterNot { it.task.isCompleted }
            if (open.isEmpty()) return null
            val overdue = open.count { it.row.overdue }
            val estimated = open.sumOf { it.task.estimateMinutes ?: 0 }
            return listOfNotNull(
                "${open.size} open",
                overdue.takeIf { it > 0 }?.let { "$it overdue" },
                estimated.takeIf { it > 0 }?.let { "${formatDuration(it)} estimated" },
            ).joinToString(" · ")
        }

    /**
     * The open tasks in the list per course, most work first: how many, how many are late,
     * how much is estimated, and when the next is due. Tasks without a course come last.
     */
    val workload: List<CourseLoad>
        get() = items.filterNot { it.task.isCompleted }
            .groupBy { it.task.courseId }
            .map { (courseId, rows) ->
                CourseLoad(
                    courseId = courseId,
                    name = courseId?.let { courseNames[it] } ?: "No course",
                    open = rows.size,
                    overdue = rows.count { it.row.overdue },
                    estimateMinutes = rows.sumOf { it.task.estimateMinutes ?: 0 },
                    nextDue = rows.filter { it.task.dueDate != null && !it.row.overdue }.minByOrNull { it.task.dueDate!! }
                        ?.let { formatRelativeDateInSentence(it.task.dueDate!!, today) },
                )
            }
            .sortedWith(compareBy<CourseLoad> { it.courseId == null }.thenByDescending { it.estimateMinutes }.thenByDescending { it.open })

    /** The selected task, shown in the details pane. */
    val selectedTask: Task? get() = items.firstOrNull { it.task.id == selectedId }?.task
    val isFiltered: Boolean get() = filter.view != TaskView.All

    /** The open tab's name: "Today", "#errands", "Linear Algebra". */
    val viewLabel: String
        get() = tabs.flatMap { it.tabs }.firstOrNull { it.view == filter.view }?.label ?: "All"
}

/**
 * The Tasks screen: every task, filtered by status, course and priority and grouped
 * by deadline, priority or course, with a details pane for the selected task.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModel(
    private val repository: TaskRepository,
    courseRepository: CourseRepository,
    minutes: Flow<LocalDateTime>,
    initialNow: LocalDateTime,
) : ViewModel() {

    private val filter = MutableStateFlow(TaskFilter())
    private val sort = MutableStateFlow(TaskSort.Deadline)
    private val detailsOpen = MutableStateFlow(true)
    private val retryCount = MutableStateFlow(0)
    private val now = minutes.stateIn(viewModelScope, SharingStarted.Eagerly, initialNow)

    /** Every course, archived included: an old task still shows its course's name. */
    private val allCourses = courseRepository.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val activeCourses get() = allCourses.value.filterNot { it.archived }

    val interactions = TaskInteractions(
        repository = repository,
        scope = viewModelScope,
        today = { now.value.date },
        rowIds = { state.value.items.map { it.task.id } },
        findTask = { id -> state.value.items.firstOrNull { it.task.id == id }?.task },
    )

    private val tasks: Flow<List<Task>> = filter.map { it.status }.distinctUntilChanged().flatMapLatest { status ->
        val completed = if (status == StatusFilter.Open) flowOf(emptyList()) else repository.observeCompleted(COMPLETED_LIMIT)
        val open = if (status == StatusFilter.Completed) flowOf(emptyList()) else repository.observeOpen()
        combine(open, completed) { o, c -> o + c }
    }

    private val rows: Flow<Async<List<TaskListRow>>> = retryCount.flatMapLatest {
        combine(tasks, filter, sort, now, allCourses) { tasks, filter, sort, now, courses ->
            val sections = arrangeTasks(tasks, filter, sort, now, courses.associate { it.id to it.name })
            val completedShown = tasks.count { it.isCompleted }
            val labels = courses.associate { it.id to it.shortName }
            Async.Ready(buildTaskRows(sections, filter, sort, now, labels, completedLimitReached = completedShown >= COMPLETED_LIMIT))
                as Async<List<TaskListRow>>
        }
            .onStart { emit(Async.Loading) }
            .catch { emit(Async.Failed(it.message ?: "Couldn't read your tasks.")) }
    }

    private val settings = combine(filter, sort, allCourses, detailsOpen) { f, s, c, d ->
        Settings(f, s, c.filterNot { it.archived }, c.associate { it.id to it.name }, d)
    }

    private val tabs: Flow<List<TaskTabGroup>> = combine(
        repository.observeOpen().catch { emit(emptyList()) },
        allCourses,
        now,
        filter,
    ) { open, courses, now, filter ->
        taskTabs(open, courses.filterNot { it.archived }.map { it.id to it.name }, now, filter.view)
    }.distinctUntilChanged()

    val state: StateFlow<TasksUiState> = combine(rows, interactions.state, now, settings, tabs) { rows, interaction, now, settings, tabs ->
        val ids = rows.valueOrNull?.mapNotNull { (it as? TaskListRow.Item)?.task?.id }?.toSet()
        TasksUiState(
            now = now,
            rows = rows,
            filter = settings.filter,
            sort = settings.sort,
            courses = settings.courses,
            courseNames = settings.courseNames,
            // Drop selection/editing of rows that have disappeared (deleted, filtered out…).
            interaction = interaction.copy(
                selectedId = interaction.selectedId?.takeIf { ids == null || it in ids },
                editingId = interaction.editingId?.takeIf { ids == null || it in ids },
            ),
            detailsOpen = settings.detailsOpen,
            tabs = tabs,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TasksUiState(initialNow, Async.Loading, TaskFilter(), TaskSort.Deadline, emptyList(), emptyMap(), ListInteractionState(), detailsOpen = true),
    )

    /**
     * Adds a task from quick-add text. A task added in a tab takes what the tab is about
     * unless the text says otherwise (its course, tag, priority, or today as its date), so it
     * doesn't vanish as it is added. Returns false if there was nothing to add.
     */
    fun add(input: String): Boolean {
        val draft = parseDraft(input, now.value.date, activeCourses) ?: return false
        val view = filter.value.view
        val newTask = draft.toNewTask(
            defaultDue = now.value.date.takeIf { view == TaskView.Today },
            defaultCourseId = (view as? TaskView.OfCourse)?.courseId,
            defaultPriority = (view as? TaskView.OfPriority)?.priority ?: Priority.None,
            extraTags = listOfNotNull((view as? TaskView.OfTag)?.tag),
        )
        interactions.launchReporting("Couldn't add the task.") {
            val task = repository.add(newTask)
            interactions.select(task.id)
        }
        return true
    }

    fun setStatus(status: StatusFilter) = filter.update { it.copy(status = status) }
    fun setView(view: TaskView) = filter.update { it.copy(view = view) }
    fun clearFilters() = filter.update { it.copy(view = TaskView.All) }
    fun setSort(value: TaskSort) = sort.update { value }
    fun toggleDetails() = detailsOpen.update { !it }
    fun openDetails() = detailsOpen.update { true }

    fun retry() = retryCount.update { it + 1 }

    private data class Settings(
        val filter: TaskFilter,
        val sort: TaskSort,
        val courses: List<Course>,
        val courseNames: Map<String, String>,
        val detailsOpen: Boolean,
    )

    companion object {
        const val COMPLETED_LIMIT = 500L
    }
}

/** Flattens sections into the rows the screen renders. */
internal fun buildTaskRows(
    sections: List<TaskSection>,
    filter: TaskFilter,
    sort: TaskSort,
    now: LocalDateTime,
    courseNames: Map<String, String>,
    completedLimitReached: Boolean = false,
): List<TaskListRow> = buildList {
    // The course is implied when the list is grouped or filtered by it.
    val showCourse = sort != TaskSort.Course && !(filter.view is TaskView.OfCourse)
    for (section in sections) {
        val courseId = section.key.removePrefix("course:").takeIf { section.key.startsWith("course:") && it != "none" }
        add(TaskListRow.Header(section.key, section.title, section.tasks.size, section.emphasis, courseId))
        // In the "Today" group the date goes without saying; only times are shown.
        val dateImplied = section.key == "deadline:Today"
        section.tasks.forEach { add(TaskListRow.Item(taskRowModel(it, now, courseNames, dateImplied, showCourse))) }
    }
    if (completedLimitReached) {
        add(TaskListRow.Note("Showing the ${TasksViewModel.COMPLETED_LIMIT} most recently completed tasks."))
    }
}

/** Preview for a due date being typed, e.g. "Fri 18 Dec 14:00"; null when the text is blank. */
fun describeDueInput(text: String, today: LocalDate): DueInputPreview? {
    if (text.isBlank()) return null
    return parseDue(text, today)?.let { due ->
        DueInputPreview(formatDateTime(due.date, due.time, today), valid = true)
    } ?: DueInputPreview("Not a date", valid = false)
}

data class DueInputPreview(val label: String, val valid: Boolean)
