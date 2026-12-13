package app.daybook.feature.today

import androidx.lifecycle.ViewModel
import kotlinx.datetime.daysUntil
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Async
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.DayPlan
import app.daybook.domain.DayPlanHorizonDays
import app.daybook.domain.DayProgress
import app.daybook.domain.Deadline
import app.daybook.domain.EventTiming
import app.daybook.domain.formatWeekdayAndDay
import app.daybook.feature.calendar.formatOccurrenceTime
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Task
import app.daybook.domain.formatDue
import app.daybook.domain.model.Course
import app.daybook.domain.planDay
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.TaskRepository
import app.daybook.domain.timingAt
import app.daybook.feature.plan.PlanContent
import app.daybook.feature.tasks.ActionNotice
import app.daybook.feature.tasks.ListInteractionState
import app.daybook.feature.tasks.TaskInteractions
import app.daybook.feature.tasks.TaskRowModel
import app.daybook.feature.tasks.parseDraft
import app.daybook.feature.tasks.taskRowModel
import app.daybook.feature.tasks.toNewTask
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
import kotlinx.datetime.LocalDate
import app.daybook.domain.describeDayLeft
import app.daybook.domain.greetingFor
import app.daybook.domain.leftAt
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlin.time.Instant

/** One line of the Today screen, ready to render. */
sealed interface TodayRow {
    val key: String

    /** @param events heads a list of events, which a wide window shows on the timeline instead */
    data class Header(val title: String, val count: Int? = null, val emphasis: Boolean = false, val events: Boolean = false) : TodayRow {
        override val key get() = "header:$title"
    }

    /**
     * @param upcoming in the week-ahead list rather than today's schedule
     * @param dateLabel set on the first event of each day in the week-ahead list ("Mon 14")
     * @param detail course and location, when known
     */
    data class Event(
        val occurrence: EventOccurrence,
        val time: String,
        val upcoming: Boolean,
        val dateLabel: String?,
        val detail: String?,
        val isExam: Boolean,
        val timing: EventTiming,
    ) : TodayRow {
        override val key get() = "event:${occurrence.key}"
    }

    data class TaskItem(val row: TaskRowModel) : TodayRow {
        val task: Task get() = row.task
        override val key get() = task.id
    }

    data class AssignmentItem(val assignment: Assignment, val courseName: String?, val dueLabel: String?, val overdue: Boolean) : TodayRow {
        override val key get() = assignment.id
    }

    /** Collapsed remainder of a long section. */
    data class ShowMore(val section: String, val hidden: Int) : TodayRow {
        override val key get() = "more:$section"
    }

    /** Open deadlines beyond the upcoming window; leads to the Tasks screen. */
    data class Later(val count: Int) : TodayRow {
        override val key get() = "later"
    }
}

data class TodayUiState(
    val now: LocalDateTime,
    val rows: Async<List<TodayRow>>,
    val progress: DayProgress,
    val interaction: ListInteractionState,
    /** The day's timeline and summary; null until the day's records are read. */
    val agenda: DayAgenda? = null,
    /** "Good evening, Sam". */
    val greeting: String = "",
    /** "You have 3 things left today, 1 of them overdue. Next: …"; null until the day is read. */
    val dayLeft: String? = null,
) {
    val today: LocalDate get() = now.date
    val selectableIds: List<String>
        get() = rows.valueOrNull.orEmpty().mapNotNull {
            when (it) {
                is TodayRow.TaskItem -> it.task.id
                is TodayRow.AssignmentItem -> it.assignment.id
                else -> null
            }
        }
}

/**
 * @param minutes the local time, re-emitted every minute (DayTicker.minutes in the app;
 *   a plain flow in tests, so time only moves when a test moves it)
 * @param startOfDay when a date began, to find work finished "today"
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val tasks: TaskRepository,
    private val assignments: AssignmentRepository,
    courses: CourseRepository,
    calendar: CalendarRepository,
    minutes: Flow<LocalDateTime>,
    initialNow: LocalDateTime,
    /** The shared study plan, for today's study sessions; none in tests that don't need it. */
    studyPlan: Flow<Async<PlanContent>> = flowOf(Async.Loading),
    /** What greetings call the user; empty for none. */
    displayName: Flow<String> = flowOf(""),
    private val startOfDay: (LocalDate) -> Instant,
) : ViewModel() {

    private val name = displayName.catch { emit("") }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private val now = minutes.stateIn(viewModelScope, SharingStarted.Eagerly, initialNow)
    private val today = now.map { it.date }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, now.value.date)
    private val retryCount = MutableStateFlow(0)
    private val overdueExpanded = MutableStateFlow(false)

    val interactions = TaskInteractions(
        repository = tasks,
        scope = viewModelScope,
        today = { today.value },
        rowIds = { state.value.selectableIds },
        findTask = { id -> taskRows().firstOrNull { it.task.id == id }?.task },
    )

    private val allCourses = courses.observeAll()
    private val coursesById = allCourses.map { list -> list.associateBy { it.id } }
    private val activeCourses = allCourses.map { list -> list.filterNot { it.archived } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Everything the plan is built from; the plan itself depends on the minute. */
    private val inputs: Flow<Async<DayInputs>> =
        combine(retryCount, today) { _, day -> day }.flatMapLatest { day ->
            val since = startOfDay(day)
            val deadlines = combine(
                tasks.observeOpen(),
                tasks.observeCompletedSince(since),
                assignments.observeOpen(),
                assignments.observeSubmittedSince(since),
                coursesById,
            ) { open, done, openA, submitted, courses -> Inputs(open, done, openA, submitted, courses) }
            combine(deadlines, calendar.observeOccurrences(day, day.plus(DayPlanHorizonDays, DateTimeUnit.DAY))) { i, occurrences ->
                Async.Ready(DayInputs(i, occurrences)) as Async<DayInputs>
            }
                .onStart { emit(Async.Loading) }
                .catch { emit(Async.Failed(it.message ?: "Couldn't read today's plan.")) }
        }

    /** Today's planned study sessions; empty until there is a plan, or if it fails. */
    private val todaysStudy: Flow<List<StudyBlock>> = combine(studyPlan, today) { content, day ->
        val plan = content.valueOrNull ?: return@combine emptyList()
        plan.days.firstOrNull { it.date == day }?.sessions.orEmpty().mapNotNull { s ->
            val item = plan.item(s.itemId) ?: return@mapNotNull null
            StudyBlock(s.key, item.item.title, item.item.courseId, s.start.time, s.end.time, s.part, s.parts)
        }
    }.distinctUntilChanged()

    val state: StateFlow<TodayUiState> =
        combine(combine(inputs, name, ::Pair), now, overdueExpanded, interactions.state, todaysStudy) { (inputs, name), now, expanded, interaction, study ->
            val plan = inputs.valueOrNull?.let { (i, occurrences) ->
                // Inputs are for today's date; the minute may already be past midnight.
                if (now.date != today.value) null
                else planDay(now, i.open, i.done, i.openAssignments, i.submitted, i.courses.mapValues { it.value.shortName }, occurrences) to i.courses
            }
            val rows: Async<List<TodayRow>> = when {
                inputs is Async.Failed -> inputs
                plan == null -> Async.Loading
                else -> Async.Ready(buildTodayRows(plan.first, plan.second, now, expanded))
            }
            val ids = rows.valueOrNull?.map { it.key }?.toSet()
            TodayUiState(
                now = now,
                rows = rows,
                progress = plan?.first?.progress ?: DayProgress(0, 0),
                agenda = plan?.first?.let { buildDayAgenda(it, study, now) },
                greeting = greetingFor(now.time, name),
                dayLeft = plan?.first?.let { describeDayLeft(it.leftAt(now)) },
                interaction = interaction.copy(
                    selectedId = interaction.selectedId?.takeIf { ids == null || it in ids },
                    editingId = interaction.editingId?.takeIf { ids == null || it in ids },
                ),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            TodayUiState(now.value, Async.Loading, DayProgress(0, 0), ListInteractionState()),
        )

    val courses: StateFlow<List<Course>> get() = activeCourses

    /** Adds a task from quick-add text; with no date given it is due today, since it was added here. */
    fun add(input: String): Boolean {
        val draft = parseDraft(input, today.value, activeCourses.value) ?: return false
        interactions.launchReporting("Couldn't add the task.") {
            tasks.add(draft.toNewTask(defaultDue = today.value))
        }
        return true
    }

    /** Space / checkbox: completes a task or submits an assignment, with undo. */
    fun toggle(id: String) {
        val assignment = assignmentRows().firstOrNull { it.assignment.id == id }?.assignment
            ?: return interactions.toggleCompleted(id)
        val submitting = !assignment.isSubmitted
        interactions.launchReporting("Couldn't update the assignment.") {
            assignments.setSubmitted(id, submitting)
            if (submitting) {
                interactions.showNotice(ActionNotice("Submitted “${assignment.title}”") { assignments.setSubmitted(id, false) })
            }
        }
    }

    fun toggleOverdueExpanded() = overdueExpanded.update { !it }

    fun retry() = retryCount.update { it + 1 }

    private fun readyRows() = state.value.rows.valueOrNull.orEmpty()
    private fun taskRows() = readyRows().filterIsInstance<TodayRow.TaskItem>()
    private fun assignmentRows() = readyRows().filterIsInstance<TodayRow.AssignmentItem>()

    private data class DayInputs(val inputs: Inputs, val occurrences: List<EventOccurrence>)

    private data class Inputs(
        val open: List<Task>,
        val done: List<Task>,
        val openAssignments: List<Assignment>,
        val submitted: List<Assignment>,
        val courses: Map<String, Course>,
    )

    companion object {
        /** Overdue items shown before the section collapses behind "Show N more". */
        const val OVERDUE_PREVIEW = 5
    }
}

/**
 * Lays the plan out top to bottom in time order: what's late, what's happening
 * today, what's due today, then the week ahead.
 */
internal fun buildTodayRows(plan: DayPlan, courses: Map<String, Course>, now: LocalDateTime, overdueExpanded: Boolean): List<TodayRow> = buildList {
    val today = plan.date
    val courseNames = courses.mapValues { it.value.shortName }

    /** [dateImplied]: the section already names the day, so only a time is shown. */
    fun deadlineRow(d: Deadline, dateImplied: Boolean, overdue: Boolean): TodayRow = when (d) {
        is Deadline.OfTask -> TodayRow.TaskItem(taskRowModel(d.task, now, courseNames, dateImplied))
        is Deadline.OfAssignment ->
            TodayRow.AssignmentItem(d.assignment, d.courseName, formatDue(d.dueDate, d.dueTime, today, dateImplied), overdue)
    }

    fun eventRow(o: EventOccurrence, upcoming: Boolean, dateLabel: String?): TodayRow.Event = TodayRow.Event(
        occurrence = o,
        time = formatOccurrenceTime(o),
        upcoming = upcoming,
        dateLabel = dateLabel,
        // A class is usually named after its course; don't say it twice.
        detail = listOfNotNull(o.event.courseId?.let(courses::get)?.takeIf { it.name != o.title }?.shortName, o.location)
            .joinToString(" · ").ifEmpty { null },
        isExam = o.kind == EventKind.Exam,
        timing = o.timingAt(now),
    )

    if (plan.overdue.isNotEmpty()) {
        add(TodayRow.Header("Overdue", plan.overdue.size, emphasis = true))
        val shown = if (overdueExpanded || plan.overdue.size <= TodayViewModel.OVERDUE_PREVIEW + 1) plan.overdue
        else plan.overdue.take(TodayViewModel.OVERDUE_PREVIEW)
        shown.forEach { add(deadlineRow(it, dateImplied = false, overdue = true)) }
        if (shown.size < plan.overdue.size) add(TodayRow.ShowMore("overdue", plan.overdue.size - shown.size))
    }

    if (plan.schedule.isNotEmpty()) {
        add(TodayRow.Header("Schedule", plan.schedule.size, events = true))
        plan.schedule.forEach { add(eventRow(it, upcoming = false, dateLabel = null)) }
    }

    if (plan.dueToday.isNotEmpty()) {
        add(TodayRow.Header("Due today", plan.dueToday.count { !it.isDone }))
        plan.dueToday.forEach { add(deadlineRow(it, dateImplied = true, overdue = false)) }
    }

    if (plan.upcoming.isNotEmpty() || plan.laterCount > 0) {
        add(TodayRow.Header("Next $DayPlanHorizonDays days", plan.upcoming.size))
        plan.upcoming.forEach { add(deadlineRow(it, dateImplied = false, overdue = false)) }
        if (plan.laterCount > 0) add(TodayRow.Later(plan.laterCount))
    }

    if (plan.upcomingEvents.isNotEmpty()) {
        add(TodayRow.Header("Coming up", events = true))
        var lastDate: LocalDate? = null
        plan.upcomingEvents.forEach { o ->
            add(eventRow(o, upcoming = true, dateLabel = if (o.date != lastDate) formatUpcomingDay(o.date, today) else null))
            lastDate = o.date
        }
    }
}

/** "Tomorrow", otherwise "Mon 14". */
private fun formatUpcomingDay(date: LocalDate, today: LocalDate): String =
    if (today.daysUntil(date) == 1) "Tomorrow" else formatWeekdayAndDay(date)
