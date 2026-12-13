package app.daybook.feature.plan

import app.daybook.designsystem.Async
import app.daybook.domain.model.EventKind
import app.daybook.domain.planning.buildPlanningInput
import app.daybook.domain.planning.planStudy
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.SettingsRepository
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.repository.TaskRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus

/**
 * The one study plan, shared by every screen that shows it (Plan, and Today's timeline),
 * so they never disagree about when a session is. It is made again whenever a deadline,
 * estimate, event, logged session or preference changes, and when the day does, but not
 * as the minutes pass, so a session doesn't slide while you're in it. [replan] starts
 * again from now.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StudyPlanSource(
    tasks: TaskRepository,
    assignments: AssignmentRepository,
    calendar: CalendarRepository,
    study: StudySessionRepository,
    courses: CourseRepository,
    settings: SettingsRepository,
    minutes: Flow<LocalDateTime>,
    initialNow: LocalDateTime,
    scope: CoroutineScope,
    planningDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val now = minutes.stateIn(scope, SharingStarted.Eagerly, initialNow)
    private val replans = MutableStateFlow(0)

    val content: SharedFlow<Async<PlanContent>> =
        combine(now.map { it.date }.distinctUntilChanged(), replans) { day, _ -> day }
            .flatMapLatest { day ->
                val until = day.plus(PlanHorizonDays, DateTimeUnit.DAY)
                combine(
                    combine(tasks.observeOpen(), assignments.observeOpen(), calendar.observeOccurrences(day, until), ::Triple),
                    combine(study.observeBetween(day, until), study.observeTotals(), ::Pair),
                    settings.studyPreferences,
                    courses.observeAll(),
                ) { (openTasks, openAssignments, occurrences), (sessions, totals), prefs, allCourses ->
                    val plannedAt = now.value
                    val input = buildPlanningInput(plannedAt, openTasks, openAssignments, occurrences, sessions, totals, prefs, PlanHorizonDays)
                    val records = PlanRecords(
                        tasks = openTasks.associateBy { it.id },
                        assignments = openAssignments.associateBy { it.id },
                        exams = occurrences.filter { it.kind == EventKind.Exam }.map { it.event }.associateBy { it.id },
                        courses = allCourses.associateBy { it.id },
                    )
                    Async.Ready(arrange(planStudy(input), plannedAt, records)) as Async<PlanContent>
                }
                    .flowOn(planningDispatcher)
                    .catch { emit(Async.Failed(it.message ?: "Couldn't make the plan.")) }
            }
            .shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    fun replan() = replans.update { it + 1 }
}
