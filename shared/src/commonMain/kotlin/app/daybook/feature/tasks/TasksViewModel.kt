package app.daybook.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.daybook.core.Async
import app.daybook.domain.Task
import app.daybook.domain.TaskGroup
import app.daybook.domain.formatDate
import app.daybook.domain.formatRelativeDate
import app.daybook.domain.groupOpenTasks
import app.daybook.domain.normalizeTitle
import app.daybook.domain.parseDate
import app.daybook.domain.parseTaskDraft
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/** One line of the task list, ready to render. */
sealed interface TaskListRow {
    val key: String

    data class Header(
        val title: String,
        val count: Int,
        val emphasis: Boolean = false,
        /** Non-null for collapsible sections. */
        val expanded: Boolean? = null,
    ) : TaskListRow {
        override val key get() = "header:$title"
    }

    data class Item(val task: Task, val dueLabel: String?, val overdue: Boolean) : TaskListRow {
        override val key get() = task.id
    }
}

sealed interface TaskNotice {
    val message: String
    val undoable: Boolean

    data class Deleted(val task: Task) : TaskNotice {
        override val message get() = "Deleted “${task.title}”"
        override val undoable get() = true
    }

    data class Completed(val id: String, val title: String) : TaskNotice {
        override val message get() = "Completed “$title”"
        override val undoable get() = true
    }

    data class Error(override val message: String) : TaskNotice {
        override val undoable get() = false
    }
}

enum class DuePreset(val label: String) { Today("Due today"), Tomorrow("Due tomorrow"), NextWeek("Due next week"), None("Remove due date") }

data class TasksUiState(
    val today: LocalDate,
    val rows: Async<List<TaskListRow>>,
    val selectedId: String?,
    val editingId: String?,
    val notice: TaskNotice?,
) {
    val items: List<TaskListRow.Item>
        get() = (rows as? Async.Ready)?.value?.filterIsInstance<TaskListRow.Item>().orEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModel(
    private val repository: TaskRepository,
    days: Flow<LocalDate>,
    initialToday: LocalDate,
) : ViewModel() {

    private data class Local(val selectedId: String? = null, val editingId: String? = null, val notice: TaskNotice? = null)

    private val local = MutableStateFlow(Local())
    private val showCompleted = MutableStateFlow(false)
    private val retryCount = MutableStateFlow(0)
    private val today = days.stateIn(viewModelScope, SharingStarted.Eagerly, initialToday)
    private var noticeTimeout: Job? = null

    private val rows: Flow<Async<List<TaskListRow>>> = retryCount.flatMapLatest {
        combine(
            repository.observeOpen(),
            showCompleted.flatMapLatest { if (it) repository.observeCompleted(COMPLETED_LIMIT) else flowOf(emptyList()) },
            repository.observeCompletedCount(),
            today,
            showCompleted,
        ) { open, completed, completedCount, day, show ->
            Async.Ready(buildTaskRows(open, completed, completedCount.toInt(), day, show)) as Async<List<TaskListRow>>
        }
            .onStart { emit(Async.Loading) }
            .catch { emit(Async.Failed(it.message ?: "Couldn't read your tasks.")) }
    }

    val state: StateFlow<TasksUiState> = combine(rows, local, today) { rows, local, day ->
        val ids = (rows as? Async.Ready)?.value?.mapNotNull { (it as? TaskListRow.Item)?.task?.id }?.toSet()
        TasksUiState(
            today = day,
            rows = rows,
            selectedId = local.selectedId?.takeIf { ids == null || it in ids },
            editingId = local.editingId?.takeIf { ids == null || it in ids },
            notice = local.notice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState(initialToday, Async.Loading, null, null, null))

    /** Adds a task from quick-add text. Returns false if there was nothing to add. */
    fun add(input: String): Boolean {
        val draft = parseTaskDraft(input, today.value) ?: return false
        launchReporting("Couldn't add the task.") { repository.add(draft.title, draft.dueDate) }
        return true
    }

    fun select(id: String?) = local.update { it.copy(selectedId = id) }

    /** Moves the selection by [delta] rows, starting at the first or last task if nothing is selected. */
    fun moveSelection(delta: Int) {
        val ids = state.value.items.map { it.task.id }
        if (ids.isEmpty()) return
        val current = ids.indexOf(state.value.selectedId)
        val next = when {
            current < 0 -> if (delta > 0) 0 else ids.lastIndex
            else -> (current + delta).coerceIn(0, ids.lastIndex)
        }
        select(ids[next])
    }

    fun toggleCompleted(id: String) {
        val task = findTask(id) ?: return
        val completing = !task.isCompleted
        launchReporting("Couldn't update the task.") {
            repository.setCompleted(id, completing)
            if (completing) showNotice(TaskNotice.Completed(id, task.title))
        }
    }

    fun delete(id: String) {
        val ids = state.value.items.map { it.task.id }
        val index = ids.indexOf(id)
        val neighbour = ids.getOrNull(index + 1) ?: ids.getOrNull(index - 1)
        launchReporting("Couldn't delete the task.") {
            val deleted = repository.delete(id) ?: return@launchReporting
            local.update { if (it.selectedId == id) it.copy(selectedId = neighbour) else it }
            showNotice(TaskNotice.Deleted(deleted))
        }
    }

    fun undo() {
        val notice = local.value.notice ?: return
        dismissNotice()
        launchReporting("Couldn't undo.") {
            when (notice) {
                is TaskNotice.Deleted -> {
                    repository.restore(notice.task)
                    select(notice.task.id)
                }
                is TaskNotice.Completed -> repository.setCompleted(notice.id, false)
                is TaskNotice.Error -> Unit
            }
        }
    }

    fun startEdit(id: String) = local.update { it.copy(selectedId = id, editingId = id) }

    fun cancelEdit() = local.update { it.copy(editingId = null) }

    /**
     * Saves an inline edit. Blank date text clears the date. Invalid input keeps the
     * row in edit mode and explains why.
     */
    fun commitEdit(id: String, title: String, dueText: String) {
        if (normalizeTitle(title) == null) return showNotice(TaskNotice.Error("A task needs a title."))
        val due = if (dueText.isBlank()) null else parseDate(dueText, today.value)
            ?: return showNotice(TaskNotice.Error("“${dueText.trim()}” isn't a date Daybook understands."))
        local.update { it.copy(editingId = null) }
        launchReporting("Couldn't save the task.") { repository.update(id, title, due) }
    }

    fun setDue(id: String, preset: DuePreset) {
        val day = today.value
        val date = when (preset) {
            DuePreset.Today -> day
            DuePreset.Tomorrow -> day.plus(1, DateTimeUnit.DAY)
            DuePreset.NextWeek -> day.plus(8 - day.dayOfWeek.isoDayNumber, DateTimeUnit.DAY) // next Monday
            DuePreset.None -> null
        }
        launchReporting("Couldn't change the due date.") { repository.setDueDate(id, date) }
    }

    fun toggleShowCompleted() = showCompleted.update { !it }

    fun dismissNotice() {
        noticeTimeout?.cancel()
        local.update { it.copy(notice = null) }
    }

    fun retry() = retryCount.update { it + 1 }

    private fun findTask(id: String) = state.value.items.firstOrNull { it.task.id == id }?.task

    private fun showNotice(notice: TaskNotice) {
        noticeTimeout?.cancel()
        local.update { it.copy(notice = notice) }
        noticeTimeout = viewModelScope.launch {
            delay(NOTICE_DURATION_MS)
            local.update { if (it.notice == notice) it.copy(notice = null) else it }
        }
    }

    private fun launchReporting(failure: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                showNotice(TaskNotice.Error(failure))
            }
        }
    }

    companion object {
        const val NOTICE_DURATION_MS = 6_000L
        const val COMPLETED_LIMIT = 100L
    }
}

/** Builds the flat list the screen renders: grouped open tasks, then the Completed section. */
internal fun buildTaskRows(
    open: List<Task>,
    completed: List<Task>,
    completedCount: Int,
    today: LocalDate,
    showCompleted: Boolean,
): List<TaskListRow> = buildList {
    for ((group, tasks) in groupOpenTasks(open, today)) {
        add(TaskListRow.Header(group.title, tasks.size, emphasis = group == TaskGroup.Overdue))
        tasks.forEach { task ->
            val label = when (group) {
                TaskGroup.Today, TaskGroup.NoDate -> null // the header already says it
                else -> task.dueDate?.let { formatRelativeDate(it, today) }
            }
            add(TaskListRow.Item(task, label, overdue = group == TaskGroup.Overdue))
        }
    }
    if (completedCount > 0) {
        add(TaskListRow.Header("Completed", completedCount, expanded = showCompleted))
        if (showCompleted) completed.forEach { add(TaskListRow.Item(it, it.dueDate?.let { d -> formatRelativeDate(d, today) }, overdue = false)) }
    }
}

/** Preview line for a date being typed, e.g. "Fri 18 Dec"; null when the text is blank. */
fun describeDateInput(text: String, today: LocalDate): DateInputPreview? {
    if (text.isBlank()) return null
    return parseDate(text, today)?.let { DateInputPreview(formatDate(it, today), valid = true) }
        ?: DateInputPreview("Not a date", valid = false)
}

data class DateInputPreview(val label: String, val valid: Boolean)

/** The date recognised at the end of quick-add text, formatted for a preview; null if none. */
fun describeDraftDate(input: String, today: LocalDate): String? =
    parseTaskDraft(input, today)?.dueDate?.let { formatDate(it, today) }
