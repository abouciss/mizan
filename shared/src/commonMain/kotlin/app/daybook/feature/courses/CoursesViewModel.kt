package app.daybook.feature.courses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Async
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.Course
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.repository.TaskRepository
import app.daybook.feature.tasks.ActionNotice
import app.daybook.feature.tasks.TaskInteractions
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
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus

data class CoursesUiState(
    val now: LocalDateTime,
    /** Every course, active first; archived ones are kept for their history. */
    val courses: Async<List<Course>>,
    val selectedId: String?,
    val detail: Async<CourseDetail>?,
    val notice: ActionNotice?,
) {
    val active: List<Course> get() = courses.valueOrNull.orEmpty().filterNot { it.archived }
    val archived: List<Course> get() = courses.valueOrNull.orEmpty().filter { it.archived }
}

/** How far ahead a course page looks for its next class and its exams. */
private const val LookAheadDays = 120

/** Courses and, for the selected one, its schedule, coursework, open tasks and study history. */
@OptIn(ExperimentalCoroutinesApi::class)
class CoursesViewModel(
    private val courses: CourseRepository,
    private val assignments: AssignmentRepository,
    calendar: CalendarRepository,
    tasks: TaskRepository,
    study: StudySessionRepository,
    minutes: Flow<LocalDateTime>,
    initialNow: LocalDateTime,
) : ViewModel() {

    private val now = minutes.stateIn(viewModelScope, SharingStarted.Eagerly, initialNow)
    private val chosen = MutableStateFlow<String?>(null)
    private val retries = MutableStateFlow(0)

    /** Used for its notices and error reporting; courses have no task list of their own here. */
    val interactions = TaskInteractions(
        repository = tasks,
        scope = viewModelScope,
        today = { now.value.date },
        rowIds = { emptyList() },
        findTask = { null },
    )

    private val all: Flow<Async<List<Course>>> = retries.flatMapLatest {
        courses.observeAll()
            .map { list -> Async.Ready(list.sortedWith(compareBy({ it.archived }, { it.name.lowercase() }))) as Async<List<Course>> }
            .onStart { emit(Async.Loading) }
            .catch { emit(Async.Failed(it.message ?: "Couldn't read your courses.")) }
    }

    /** The chosen course, or the first active one until something is chosen. */
    private val selectedId: Flow<String?> = combine(all, chosen) { list, id ->
        val courses = list.valueOrNull.orEmpty()
        id?.takeIf { wanted -> courses.any { it.id == wanted } } ?: courses.firstOrNull { !it.archived }?.id ?: courses.firstOrNull()?.id
    }.distinctUntilChanged()

    private val detail: Flow<Async<CourseDetail>?> =
        combine(selectedId, now.map { it.date }.distinctUntilChanged(), retries) { id, day, _ -> id to day }.flatMapLatest { (id, day) ->
            if (id == null) return@flatMapLatest flowOf(null)
            combine(
                combine(courses.observe(id), calendar.observeForCourse(id), assignments.observeForCourse(id), ::Triple),
                calendar.observeOccurrences(day, day.plus(LookAheadDays, DateTimeUnit.DAY)).map { o -> o.filter { it.event.courseId == id } },
                tasks.observeOpen(),
                combine(study.observeForCourse(id), study.observeTotals(), ::Pair),
            ) { (course, events, work), occurrences, open, (sessions, totals) ->
                course?.let { Async.Ready(buildCourseDetail(it, events, occurrences, work, open, sessions, totals, now.value)) }
                    ?: Async.Failed("This course no longer exists.")
            }
                .onStart { emit(Async.Loading) }
                .catch { emit(Async.Failed(it.message ?: "Couldn't read this course.")) }
        }

    val state: StateFlow<CoursesUiState> =
        combine(all, selectedId, detail, now, interactions.state) { list, id, detail, now, interaction ->
            CoursesUiState(now, list, id, detail, interaction.notice)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            CoursesUiState(initialNow, Async.Loading, null, null, null),
        )

    fun select(id: String) = chosen.update { id }

    fun retry() = retries.update { it + 1 }

    /** Adds a course by name and selects it. False for a blank name. */
    /** Adds a course and opens it; false (and nothing added) when [name] is blank. */
    fun add(name: String, code: String = "", instructor: String = ""): Boolean {
        if (name.isBlank()) return false
        interactions.launchReporting("Couldn't add the course.") {
            select(courses.add(name.trim(), code.trim().ifEmpty { null }, instructor.trim().ifEmpty { null }).id)
        }
        return true
    }

    /** Saves the course's name, code and instructor; a blank name is refused with a notice. */
    fun update(course: Course, name: String, code: String, instructor: String) {
        if (name.isBlank()) {
            interactions.showNotice(ActionNotice("A course needs a name.", isError = true))
            return
        }
        val updated = course.copy(name = name.trim(), code = code.trim().ifEmpty { null }, instructor = instructor.trim().ifEmpty { null })
        if (updated != course) interactions.launchReporting("Couldn't save the course.") { courses.update(updated) }
    }

    /** Archiving hides a course from daily views and pickers; its history stays. Undoable. */
    fun setArchived(course: Course, archived: Boolean) {
        interactions.launchReporting("Couldn't update the course.") {
            courses.setArchived(course.id, archived)
            if (archived) {
                interactions.showNotice(ActionNotice("Archived “${course.name}”") { courses.setArchived(course.id, false) })
            }
        }
    }

    /** Submits an assignment, or takes the submission back, with undo. */
    fun toggleSubmitted(assignment: Assignment) {
        val submitting = !assignment.isSubmitted
        interactions.launchReporting("Couldn't update the assignment.") {
            assignments.setSubmitted(assignment.id, submitting)
            if (submitting) {
                interactions.showNotice(ActionNotice("Submitted “${assignment.title}”") { assignments.setSubmitted(assignment.id, false) })
            }
        }
    }
}
