package app.daybook.feature.calendar

import androidx.lifecycle.ViewModel
import app.daybook.domain.formatTimeRange
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Async
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.CalendarView
import app.daybook.domain.EditScope
import app.daybook.domain.EventEdit
import app.daybook.domain.defaultEnd
import app.daybook.domain.describe
import app.daybook.domain.findConflicts
import app.daybook.domain.formatDate
import app.daybook.domain.formatDateSpan
import app.daybook.domain.formatEditableDate
import app.daybook.domain.formatLongDate
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.formatMonthYear
import app.daybook.domain.matchCourse
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Task
import app.daybook.domain.parseDate
import app.daybook.domain.parseEventDraft
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarChange
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.repository.TaskRepository
import app.daybook.domain.showsToday
import app.daybook.domain.stepAnchor
import app.daybook.domain.toEdit
import app.daybook.domain.visibleRange
import app.daybook.feature.tasks.ActionNotice
import app.daybook.feature.tasks.TaskInteractions
import app.daybook.feature.tasks.describeDraft
import app.daybook.feature.tasks.parseDraft
import app.daybook.feature.tasks.toNewTask
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** What the add field creates. Events, assignments and tasks stay different things; they're only added from the same place. */
enum class NewItemKind(val label: String, val eventKind: EventKind?) {
    Class("Class", EventKind.Class),
    Appointment("Appointment", EventKind.Appointment),
    Exam("Exam", EventKind.Exam),
    Assignment("Assignment", null),
    Task("Task", null),
}

/** Where the calendar is and what's picked; everything the user moves around. */
data class CalendarPosition(
    val view: CalendarView,
    /** The focused day: the period shown is the one around it, and new items go on it. */
    val anchor: LocalDate,
    val selectedKey: String? = null,
    val scope: EditScope = EditScope.This,
    val newKind: NewItemKind = NewItemKind.Appointment,
)

data class CalendarUiState(
    val now: LocalDateTime,
    val position: CalendarPosition,
    val content: Async<CalendarContent>,
    val courses: List<Course>,
    val courseNames: Map<String, String>,
    val notice: ActionNotice?,
    val timeZone: TimeZone,
) {
    val today: LocalDate get() = now.date
    val view: CalendarView get() = position.view
    val anchor: LocalDate get() = position.anchor

    val title: String
        get() = when (view) {
            CalendarView.Day -> formatLongDate(anchor) + (if (anchor.year != today.year) " ${anchor.year}" else "") + " · Week ${isoWeekNumber(anchor)}"
            CalendarView.Week -> visibleRange(view, anchor).let { (from, to) -> formatDateSpan(from, to) + " · Week ${isoWeekNumber(from)}" }
            CalendarView.Month, CalendarView.Days -> formatMonthYear(anchor)
            CalendarView.List -> visibleRange(view, anchor).let { (from, to) -> formatDateSpan(from, to) }
        }

    val showsToday: Boolean get() = showsToday(view, anchor, today)

    private val ready get() = content.valueOrNull

    val selectedOccurrence: EventOccurrence?
        get() = position.selectedKey?.let { key -> ready?.occurrences?.firstOrNull { eventKey(it) == key } }
    val selectedTask: Task?
        get() = position.selectedKey?.let { key -> ready?.tasks?.firstOrNull { taskKey(it.id) == key } }
    val selectedAssignment: Assignment?
        get() = position.selectedKey?.let { key -> ready?.assignments?.firstOrNull { assignmentKey(it.id) == key } }
    val hasSelection: Boolean get() = selectedOccurrence != null || selectedTask != null || selectedAssignment != null

    /** Scope used for changes to [occurrence]: the chosen one for repeating events, the whole event otherwise. */
    fun scopeFor(occurrence: EventOccurrence): EditScope = if (occurrence.isRepeating) position.scope else EditScope.All
}

/**
 * The calendar: day, week and month views of events, with the tasks and assignments
 * due on each day beside them.
 *
 * @param timeZone the device's zone; events are shown in it and new ones happen in it
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val calendar: CalendarRepository,
    private val tasks: TaskRepository,
    private val assignments: AssignmentRepository,
    private val courseRepository: CourseRepository,
    minutes: Flow<LocalDateTime>,
    initialNow: LocalDateTime,
    private val timeZone: TimeZone,
) : ViewModel() {

    private val now = minutes.stateIn(viewModelScope, SharingStarted.Eagerly, initialNow)
    private val position = MutableStateFlow(CalendarPosition(CalendarView.Week, initialNow.date))
    private val retryCount = MutableStateFlow(0)

    private val allCourses = courseRepository.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val interactions = TaskInteractions(
        repository = tasks,
        scope = viewModelScope,
        today = { now.value.date },
        rowIds = { emptyList() },
        findTask = { id -> ready()?.tasks?.firstOrNull { it.id == id } },
    )

    private data class Inputs(
        val from: LocalDate,
        val to: LocalDate,
        val occurrences: List<EventOccurrence>,
        val tasks: List<Task>,
        val assignments: List<Assignment>,
    )

    /**
     * The visible range's data. Moving to another period keeps showing the last one
     * until the next is read (a local read takes milliseconds), so the grid never blanks.
     */
    private val inputs: Flow<Async<Inputs>> =
        combine(position.map { visibleRange(it.view, it.anchor) }.distinctUntilChanged(), retryCount) { range, _ -> range }
            .flatMapLatest { (from, to) ->
                combine(
                    calendar.observeOccurrences(from, to),
                    tasks.observeDueBetween(from, to),
                    assignments.observeDueBetween(from, to),
                ) { o, t, a -> Async.Ready(Inputs(from, to, o, t, a)) as Async<Inputs> }
                    .catch { emit(Async.Failed(it.message ?: "Couldn't read the calendar.")) }
            }

    val state: StateFlow<CalendarUiState> =
        combine(inputs, now, position, interactions.state, allCourses) { inputs, now, position, interaction, courses ->
            val names = courses.associate { it.id to it.shortName }
            val content: Async<CalendarContent> = when (inputs) {
                is Async.Ready -> inputs.value.let { i ->
                    Async.Ready(buildCalendarContent(position.view, position.anchor, i.from, i.to, i.occurrences, i.tasks, i.assignments, names, now))
                }
                is Async.Failed -> inputs
                Async.Loading -> Async.Loading
            }
            CalendarUiState(now, position, content, courses.filterNot { it.archived }, names, interaction.notice, timeZone)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            CalendarUiState(initialNow, position.value, Async.Loading, emptyList(), emptyMap(), null, timeZone),
        )

    private fun ready(): CalendarContent? = state.value.content.valueOrNull
    private fun today(): LocalDate = now.value.date

    // region Navigation

    fun setView(view: CalendarView) = position.update { it.copy(view = view) }

    /** Previous (-1) or next (+1) day, week or month. */
    fun step(steps: Int) = position.update { it.copy(anchor = stepAnchor(it.view, it.anchor, steps)) }

    fun goToToday() = position.update { it.copy(anchor = today()) }

    /** Focuses [date], keeping the view; the period changes only if the date is outside it. */
    fun focusDay(date: LocalDate) = position.update { it.copy(anchor = date) }

    /** Shows [date] on its own. */
    fun openDay(date: LocalDate) = position.update { it.copy(view = CalendarView.Day, anchor = date) }

    /** "Go to" text: any date MIZAN reads ("fri", "18 jan", "2027-03-01"). False if it isn't one. */
    fun goTo(text: String): Boolean {
        val date = parseDate(text, today()) ?: return false
        focusDay(date)
        return true
    }

    // endregion

    // region Selection

    fun select(key: String?) = position.update { it.copy(selectedKey = key) }

    fun setScope(scope: EditScope) = position.update { it.copy(scope = scope) }

    fun setNewKind(kind: NewItemKind) = position.update { it.copy(newKind = kind) }

    // endregion

    // region Adding

    /** The day new items go on: the focused day. */
    private fun targetDay(): LocalDate = position.value.anchor

    /**
     * Text that puts a new event at [time] on [date] when a title is typed in front:
     * " 15 Dec 2026 14:00–15:00". Used when an empty slot is double-clicked.
     */
    fun slotText(date: LocalDate, time: LocalTime?): String {
        val range = time?.let { start -> formatTimeRange(start, defaultEnd(start)) }
        return " " + listOfNotNull(formatEditableDate(date), range).joinToString(" ")
    }

    /** Preview of what [input] will create, e.g. "Mon 14 Dec 09:00–10:30 · Algebra · Every week on Mon". */
    fun describe(input: String): String? {
        val kind = position.value.newKind
        if (kind == NewItemKind.Task) return describeDraft(input, today(), state.value.courses)
        val draft = parseEventDraft(input, today(), targetDay()) { matchCourse(it, state.value.courses)?.id } ?: return null
        val date = draft.date ?: targetDay()
        return listOfNotNull(
            formatDate(date, today()) + (draft.start?.let { " " + formatTimeRange(it, draft.end) } ?: ""),
            draft.courseId?.let { id -> state.value.courses.firstOrNull { it.id == id }?.let { it.code ?: it.name } },
            draft.recurrence?.describe(date),
        ).joinToString(" · ")
    }

    /** Creates what the add field describes. False if there's nothing to add (no title). */
    fun add(input: String): Boolean {
        val today = today()
        val day = targetDay()
        val courses = state.value.courses
        fun course(tag: String) = matchCourse(tag, courses)?.id
        when (val kind = position.value.newKind) {
            NewItemKind.Task -> {
                val draft = parseDraft(input, today, courses) ?: return false
                interactions.launchReporting("Couldn't add the task.") {
                    val task = tasks.add(draft.toNewTask(defaultDue = day))
                    task.dueDate?.let(::reveal)
                    select(taskKey(task.id))
                }
            }
            NewItemKind.Assignment -> {
                val draft = parseEventDraft(input, today, day, ::course) ?: return false
                val courseId = draft.courseId ?: run {
                    interactions.showNotice(ActionNotice(noCourseMessage(courses), isError = true))
                    return false
                }
                interactions.launchReporting("Couldn't add the assignment.") {
                    val assignment = assignments.add(courseId, draft.title, draft.date ?: day, draft.start)
                    reveal(assignment.dueDate)
                    select(assignmentKey(assignment.id))
                }
            }
            else -> {
                val draft = parseEventDraft(input, today, day, ::course) ?: return false
                interactions.launchReporting("Couldn't add the event.") {
                    val event = calendar.add(
                        NewEvent(draft.title, kind.eventKind!!, draft.date ?: day, draft.start, draft.end, courseId = draft.courseId, recurrence = draft.recurrence),
                    )
                    reveal(event.date)
                    select(eventKey(event.id, event.date))
                    val change = CalendarChange(before = emptyList(), created = listOf(event.id))
                    interactions.showNotice(ActionNotice("Added “${event.title}”" + overlapSuffix(event.id, event.date)) { calendar.revert(change) })
                }
            }
        }
        return true
    }

    private fun noCourseMessage(courses: List<Course>) =
        if (courses.isEmpty()) "An assignment belongs to a course. Add a course first (Course ▸ New course in an event's details)."
        else "An assignment needs a course: add #course, e.g. “Essay #${courses.first().code ?: courses.first().name.substringBefore(' ')} fri 17:00”."

    /** " · overlaps Lecture" when the new event clashes with anything in its first eight weeks. */
    private suspend fun overlapSuffix(eventId: String, from: LocalDate): String {
        val window = calendar.observeOccurrences(from, from.plus(8, DateTimeUnit.WEEK)).first()
        val mine = window.filter { it.event.id == eventId }.map { it.key }.toSet()
        val clashes = findConflicts(window).filterKeys { it in mine }.values.flatten().filter { it.event.id != eventId }
        val titles = clashes.map { it.title }.distinct()
        return when {
            clashes.isEmpty() -> ""
            titles.size == 1 && clashes.size == 1 -> " · overlaps ${titles.single()}"
            titles.size == 1 -> " · overlaps ${titles.single()} ${clashes.size} times"
            else -> " · overlaps ${clashes.size} events"
        }
    }

    /** Moves to [date] if the current view doesn't show it. */
    private fun reveal(date: LocalDate) {
        val (from, to) = visibleRange(position.value.view, position.value.anchor)
        if (date < from || date > to) focusDay(date)
    }

    // endregion

    // region Events

    /**
     * Saves a change to [occurrence], for the occurrences the chosen scope covers.
     * Giving an all-day event a time puts it in the device's zone.
     */
    fun updateEvent(occurrence: EventOccurrence, change: (EventEdit) -> EventEdit) {
        val before = occurrence.toEdit()
        var edit = change(before)
        if (edit == before) return
        val scope = state.value.scopeFor(occurrence)
        val seriesLevel = !occurrence.isRepeating || scope != EditScope.This
        if (edit.slot.start != null && before.slot.start == null && edit.timeZone == null && seriesLevel) {
            edit = edit.copy(timeZone = timeZone)
        }
        interactions.launchReporting("Couldn't save the event.") {
            val result = calendar.update(occurrence, edit, scope)
            // Keep the same occurrence selected, wherever the change put it.
            val id = result.created.firstOrNull() ?: occurrence.event.id
            val date = when {
                occurrence.isRepeating && scope == EditScope.This -> occurrence.occurrenceDate
                edit.recurrence == null -> edit.slot.date
                else -> occurrence.occurrenceDate.plus(before.slot.date.daysUntil(edit.slot.date), DateTimeUnit.DAY)
            }
            select(eventKey(id, date))
            reveal(edit.slot.date)
            if (occurrence.isRepeating && scope != EditScope.This) {
                val which = if (scope == EditScope.All) "all events" else "this and following events"
                interactions.showNotice(ActionNotice("Changed $which of “${occurrence.event.title}”") { calendar.revert(result); select(eventKey(occurrence)) })
            }
        }
    }

    fun deleteEvent(occurrence: EventOccurrence, scope: EditScope = state.value.scopeFor(occurrence)) {
        interactions.launchReporting("Couldn't delete the event.") {
            val change = calendar.delete(occurrence, scope)
            select(null)
            val title = occurrence.title
            val day = formatDate(occurrence.date, today())
            val message = when {
                !occurrence.isRepeating || scope == EditScope.All -> "Deleted “$title”"
                scope == EditScope.This -> "Deleted “$title” on $day"
                else -> "Deleted “$title” from $day on"
            }
            interactions.showNotice(ActionNotice(message) { calendar.revert(change); select(eventKey(occurrence)) })
        }
    }

    // endregion

    // region Tasks and assignments

    fun toggleTask(id: String) = interactions.toggleCompleted(id)

    fun toggleAssignment(id: String) {
        val assignment = ready()?.assignments?.firstOrNull { it.id == id } ?: return
        val submitting = !assignment.isSubmitted
        interactions.launchReporting("Couldn't update the assignment.") {
            assignments.setSubmitted(id, submitting)
            if (submitting) interactions.showNotice(ActionNotice("Submitted “${assignment.title}”") { assignments.setSubmitted(id, false) })
        }
    }

    fun updateAssignment(assignment: Assignment) {
        val current = ready()?.assignments?.firstOrNull { it.id == assignment.id } ?: return
        if (current == assignment) return
        interactions.launchReporting("Couldn't save the assignment.") {
            assignments.update(assignment)
            reveal(assignment.dueDate)
        }
    }

    fun deleteAssignment(id: String) {
        interactions.launchReporting("Couldn't delete the assignment.") {
            val deleted = assignments.delete(id) ?: return@launchReporting
            select(null)
            interactions.showNotice(ActionNotice("Deleted “${deleted.title}”") { assignments.restore(deleted); select(assignmentKey(id)) })
        }
    }

    fun deleteTask(id: String) {
        val task = ready()?.tasks?.firstOrNull { it.id == id } ?: return
        interactions.launchReporting("Couldn't delete the task.") {
            val deleted = tasks.delete(id) ?: return@launchReporting
            select(null)
            interactions.showNotice(ActionNotice("Deleted “${task.title}”") { tasks.restore(deleted); select(taskKey(id)) })
        }
    }

    /** Creates a course and hands it to [then], e.g. to file the event being edited under it. */
    fun addCourse(name: String, then: (Course) -> Unit) {
        interactions.launchReporting("Couldn't add the course.") { then(courseRepository.add(name)) }
    }

    // endregion

    fun retry() = retryCount.update { it + 1 }
}
