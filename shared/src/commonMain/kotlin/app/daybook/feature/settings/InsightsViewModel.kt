package app.daybook.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Async
import app.daybook.domain.Completion
import app.daybook.domain.ConsistencyDays
import app.daybook.domain.Insights
import app.daybook.domain.StudyLog
import app.daybook.domain.computeInsights
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.repository.TaskRepository
import app.daybook.domain.weekStartOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlin.time.Instant

/** Insights with the names to show them by. */
data class InsightsContent(
    val insights: Insights,
    val today: LocalDate,
    /** Every course's name, archived included, by id. */
    val courseNames: Map<String, String>,
)

/** How many weeks Insights looks back over, this week included. */
const val InsightWeeks = 12

/**
 * Insights: study per week and per course, how regularly you study, and how work gets
 * done, from logged study sessions and completed tasks.
 *
 * @param localDate the local date of an instant, to place completions on days
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(
    study: StudySessionRepository,
    tasks: TaskRepository,
    courses: CourseRepository,
    minutes: Flow<LocalDateTime>,
    startOfDay: (LocalDate) -> Instant,
    localDate: (Instant) -> LocalDate,
) : ViewModel() {
    private val retries = MutableStateFlow(0)
    private val today = minutes.map { it.date }.distinctUntilChanged()

    val state: StateFlow<Async<InsightsContent>> = combine(today, retries) { day, _ -> day }.flatMapLatest { day ->
        val from = minOf(weekStartOf(day).minus(DatePeriod(days = 7 * (InsightWeeks - 1))), day.minus(DatePeriod(days = ConsistencyDays - 1)))
        combine(
            study.observeBetween(from, day),
            tasks.observeCompletedSince(startOfDay(from)),
            courses.observeAll(),
        ) { sessions, done, all ->
            val logs = sessions.mapNotNull { s -> s.loggedMinutes?.let { StudyLog(s.date, it, s.courseId) } }
            val completions = done.mapNotNull { t -> t.completedAt?.let { Completion(localDate(it), t.dueDate) } }
            Async.Ready(InsightsContent(computeInsights(logs, completions, day, InsightWeeks), day, all.associate { it.id to it.name }))
                as Async<InsightsContent>
        }
            .onStart { emit(Async.Loading) }
            .catch { emit(Async.Failed(it.message ?: "Couldn't read your history.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Async.Loading)

    fun retry() = retries.update { it + 1 }
}
