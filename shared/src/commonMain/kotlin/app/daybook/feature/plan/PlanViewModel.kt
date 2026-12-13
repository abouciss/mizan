package app.daybook.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Async
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.MaxEstimateMinutes
import app.daybook.domain.MaxPrepMinutes
import app.daybook.domain.formatDuration
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.Course
import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import app.daybook.domain.parseDuration
import app.daybook.domain.planning.ItemPlan
import app.daybook.domain.planning.PlanStatus
import app.daybook.domain.planning.PlannedSession
import app.daybook.domain.planning.StudyPlan
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.planning.WorkSource
import app.daybook.domain.planning.explainPlan
import app.daybook.domain.planning.parseStudyWindows
import app.daybook.domain.planning.validateStudyPreferences
import app.daybook.domain.planning.workSource
import app.daybook.domain.ValidationException
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.SettingsRepository
import app.daybook.domain.repository.StudyFor
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.repository.TaskRepository
import app.daybook.feature.tasks.ActionNotice
import app.daybook.feature.tasks.TaskInteractions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/** How far ahead the plan looks. */
const val PlanHorizonDays = 120

/** The records behind the plan's items, so the details pane can edit them. */
data class PlanRecords(
    val tasks: Map<String, Task>,
    val assignments: Map<String, Assignment>,
    val exams: Map<String, CalendarEvent>,
    val courses: Map<String, Course>,
)

/** One day of the schedule. */
data class PlanDay(val date: LocalDate, val sessions: List<PlannedSession>) {
    val minutes: Int get() = sessions.sumOf { it.minutes }
}

data class PlanContent(
    val plan: StudyPlan,
    /** When the plan was made: it changes only when its inputs do, not as time passes. */
    val plannedAt: LocalDateTime,
    val explanation: List<String>,
    val days: List<PlanDay>,
    /** Items that aren't fully planned, most important first. */
    val attention: List<ItemPlan>,
    /** Planned in full, in rank order. */
    val onTrack: List<ItemPlan>,
    val records: PlanRecords,
) {
    fun item(id: String?): ItemPlan? = id?.let(plan::item)

    /** "ALG", or the course name; null for work without a course. */
    fun courseLabel(item: ItemPlan): String? = item.item.courseId?.let { records.courses[it] }?.shortName
}

data class PlanUiState(
    val now: LocalDateTime,
    val content: Async<PlanContent>,
    val selectedItemId: String?,
    val selectedSessionKey: String?,
    val showHours: Boolean,
    val preferences: StudyPreferences,
    val notice: ActionNotice?,
) {
    val today: LocalDate get() = now.date
    private val ready get() = content.valueOrNull
    val selectedItem: ItemPlan? get() = ready?.item(selectedItemId)
    val selectedSession: PlannedSession? get() = selectedItem?.sessions?.firstOrNull { it.key == selectedSessionKey }
}

/** The study plan screen: shows [StudyPlanSource]'s plan, and edits the work and hours behind it. */
class PlanViewModel(
    private val source: StudyPlanSource,
    private val tasks: TaskRepository,
    private val assignments: AssignmentRepository,
    private val calendar: CalendarRepository,
    private val study: StudySessionRepository,
    private val settings: SettingsRepository,
    minutes: Flow<LocalDateTime>,
    initialNow: LocalDateTime,
) : ViewModel() {

    private val now = minutes.stateIn(viewModelScope, SharingStarted.Eagerly, initialNow)
    private val selection = MutableStateFlow<Pair<String?, String?>>(null to null)
    private val showHours = MutableStateFlow(false)
    private val preferences = settings.studyPreferences
        .catch { emit(StudyPreferences()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, StudyPreferences())

    val interactions = TaskInteractions(
        repository = tasks,
        scope = viewModelScope,
        today = { now.value.date },
        rowIds = { emptyList() },
        findTask = { id -> ready()?.records?.tasks?.get(id) },
    )

    val state: StateFlow<PlanUiState> =
        combine(source.content, now, selection, showHours, combine(preferences, interactions.state, ::Pair)) { content, now, (item, session), hours, (prefs, interaction) ->
            PlanUiState(now, content, item, session, hours, prefs, interaction.notice)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PlanUiState(initialNow, Async.Loading, null, null, false, StudyPreferences(), null),
        )

    private fun ready(): PlanContent? = state.value.content.valueOrNull

    // region Selection and view

    fun select(itemId: String?, sessionKey: String? = null) = selection.update { itemId to sessionKey }

    fun toggleHours() = showHours.update { !it }

    /** Plans again from now, e.g. after a session was skipped. */
    fun replan() = source.replan()

    fun retry() = replan()

    // endregion

    // region Editing the work

    /** Sets an item's estimate from text like "3h" or "90m"; empty clears it. False if unreadable. */
    fun setEstimate(itemId: String, text: String): Boolean {
        val source = workSource(itemId) ?: return false
        val max = if (source is WorkSource.OfExam) MaxPrepMinutes else MaxEstimateMinutes
        val minutes = if (text.isBlank()) null else parseDuration(text, max) ?: run {
            interactions.showNotice(ActionNotice("Estimates look like 45m, 2h or 1h30, up to ${max / 60}h.", isError = true))
            return false
        }
        val records = ready()?.records ?: return false
        when (source) {
            is WorkSource.OfTask -> {
                val task = records.tasks[source.taskId] ?: return false
                if (minutes == null) {
                    // A task is only planned when it has an estimate; clearing it drops the task from the plan.
                    select(null)
                }
                interactions.update(task.copy(estimateMinutes = minutes))
            }
            is WorkSource.OfAssignment -> {
                val a = records.assignments[source.assignmentId] ?: return false
                interactions.launchReporting("Couldn't save the estimate.") { assignments.update(a.copy(estimateMinutes = minutes)) }
            }
            is WorkSource.OfExam -> {
                val exam = records.exams[source.eventId] ?: return false
                interactions.launchReporting("Couldn't save the estimate.") { calendar.setPrep(exam.id, minutes, exam.prepPriority) }
            }
        }
        return true
    }

    fun setPriority(itemId: String, priority: Priority) {
        val records = ready()?.records ?: return
        when (val source = workSource(itemId)) {
            is WorkSource.OfTask -> interactions.setPriority(source.taskId, priority)
            is WorkSource.OfAssignment -> records.assignments[source.assignmentId]?.let { a ->
                interactions.launchReporting("Couldn't save the priority.") { assignments.update(a.copy(priority = priority)) }
            }
            is WorkSource.OfExam -> records.exams[source.eventId]?.let { exam ->
                interactions.launchReporting("Couldn't save the priority.") { calendar.setPrep(exam.id, exam.prepMinutes, priority) }
            }
            null -> Unit
        }
    }

    // endregion

    // region Logging study

    /** Records a planned session as done, as planned. The plan then recalculates around it. */
    fun logSession(session: PlannedSession) {
        val item = ready()?.item(session.itemId) ?: return
        log(item, session.start.date, session.start.time, session.minutes)
    }

    /** Records [text] ("45m") of study on the item today, at no particular time. False if unreadable. */
    fun logTime(itemId: String, text: String): Boolean {
        val item = ready()?.item(itemId) ?: return false
        val minutes = parseDuration(text) ?: run {
            interactions.showNotice(ActionNotice("Log time like 45m or 1h30.", isError = true))
            return false
        }
        log(item, now.value.date, null, minutes)
        return true
    }

    private fun log(item: ItemPlan, date: LocalDate, start: kotlinx.datetime.LocalTime?, minutes: Int) {
        val target = studyFor(item) ?: return
        interactions.launchReporting("Couldn't log the session.") {
            val logged = study.logStudy(date, start, minutes, target)
            interactions.showNotice(ActionNotice("Logged ${formatDuration(minutes)} on “${item.item.title}”") { study.delete(logged.id) })
        }
    }

    private fun studyFor(item: ItemPlan): StudyFor? = when (val source = workSource(item.item.id)) {
        is WorkSource.OfTask -> StudyFor(courseId = item.item.courseId, taskId = source.taskId)
        is WorkSource.OfAssignment -> StudyFor(courseId = item.item.courseId, assignmentId = source.assignmentId)
        is WorkSource.OfExam -> StudyFor(courseId = item.item.courseId, examEventId = source.eventId, examDate = source.occurrenceDate)
        null -> null
    }

    // endregion

    // region Study hours

    /** Sets one weekday's hours from text like "09:00–12:00, 14:00–18:00"; empty means none. */
    fun setHours(day: DayOfWeek, text: String): Boolean {
        val windows = parseStudyWindows(text) ?: run {
            interactions.showNotice(ActionNotice("Hours look like 09:00–12:00, 14:00–18:00.", isError = true))
            return false
        }
        val current = preferences.value
        return savePreferences(current.copy(hours = current.hours - day + if (windows.isEmpty()) emptyMap() else mapOf(day to windows)))
    }

    /** Sets a duration preference from text like "50m"; [apply] puts the minutes in place. */
    fun setDuration(text: String, allowZero: Boolean = false, apply: StudyPreferences.(Int) -> StudyPreferences): Boolean {
        val trimmed = text.trim()
        val minutes = if (allowZero && (trimmed == "0" || trimmed.equals("none", true))) 0 else parseDuration(trimmed) ?: run {
            interactions.showNotice(ActionNotice("Durations look like 50m or 1h30.", isError = true))
            return false
        }
        return savePreferences(preferences.value.apply(minutes))
    }

    fun resetPreferences() {
        savePreferences(StudyPreferences())
    }

    private fun savePreferences(p: StudyPreferences): Boolean {
        if (p == preferences.value) return true
        try {
            validateStudyPreferences(p)
        } catch (e: ValidationException) {
            interactions.showNotice(ActionNotice(e.message ?: "Those study hours don't work.", isError = true))
            return false
        }
        interactions.launchReporting("Couldn't save your study hours.") { settings.setStudyPreferences(p) }
        return true
    }

    // endregion
}

/** Groups the plan for display. */
internal fun arrange(plan: StudyPlan, plannedAt: LocalDateTime, records: PlanRecords): PlanContent {
    val attention = plan.items.filter {
        it.status in setOf(PlanStatus.Partial, PlanStatus.NotPlanned, PlanStatus.NoEstimate, PlanStatus.Overdue)
    }
    return PlanContent(
        plan = plan,
        plannedAt = plannedAt,
        explanation = explainPlan(plan, plannedAt.date),
        days = plan.sessions.groupBy { it.start.date }.map { (date, s) -> PlanDay(date, s) },
        attention = attention,
        onTrack = plan.items.filter { it.status == PlanStatus.Planned || it.status == PlanStatus.Done },
        records = records,
    )
}
