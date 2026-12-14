package app.daybook.feature.timer

import app.daybook.domain.StudyTimer
import app.daybook.domain.TimerPhase
import app.daybook.domain.formatDuration
import app.daybook.domain.planning.WorkSource
import app.daybook.domain.planning.workSource
import app.daybook.domain.repository.SettingsRepository
import app.daybook.domain.repository.StudyFor
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.platform.Alerts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** The device's alerts as the timer uses them; tests record them instead. */
interface TimerAlerts {
    suspend fun permit()
    fun schedule(id: String, at: Instant, title: String, body: String)
    fun cancel(id: String)
}

/** The platform's own alerts: notifications on the iPhone. */
object PlatformTimerAlerts : TimerAlerts {
    override suspend fun permit() { Alerts.requestPermission() }
    override fun schedule(id: String, at: Instant, title: String, body: String) = Alerts.schedule(id, at, title, body)
    override fun cancel(id: String) = Alerts.cancel(id)
}

/**
 * The study timer, one for the whole app: started from the Plan, shown above the dock
 * (or in the desktop's sidebar) wherever you are.
 *
 * It is kept on the device as moments, so closing the app mid-session loses nothing:
 * reopened, it picks up where the clock is. When focus ends, its time is logged against
 * the plan item (the Plan then replans around it) and the break begins; when the break
 * ends the session is over. Alerts are scheduled ahead with the system, so they arrive
 * on time even while the app is closed.
 */
class TimerController(
    private val settings: SettingsRepository,
    private val study: StudySessionRepository,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val scope: CoroutineScope,
    private val alerts: TimerAlerts = PlatformTimerAlerts,
) {
    private val _timer = MutableStateFlow<StudyTimer?>(null)
    val timer: StateFlow<StudyTimer?> = _timer.asStateFlow()

    /** The last thing worth saying: time logged, or a break over. Cleared by [dismissMessage]. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val lock = Mutex()
    private var waiter: Job? = null

    init {
        scope.launch {
            val saved = settings.timerState.first()?.let(StudyTimer::decode)
            lock.withLock { if (_timer.value == null && saved != null) settle(saved) }
        }
    }

    fun now(): Instant = clock.now()

    /** Starts focus now; replaces a timer already running (its focus so far is logged). */
    fun start(focusMinutes: Int, breakMinutes: Int, label: String?, itemId: String?, courseId: String?) = scope.launch {
        alerts.permit()
        lock.withLock {
            _timer.value?.let { finish(it, logFocus = true) }
            settle(StudyTimer.start(clock.now(), focusMinutes, breakMinutes, label, itemId, courseId))
        }
    }

    fun pause() = scope.launch { lock.withLock { _timer.value?.let { settle(it.pause(clock.now())) } } }

    fun resume() = scope.launch { lock.withLock { _timer.value?.let { settle(it.resume(clock.now())) } } }

    /** Ends the session now; focus so far is logged (a break has nothing to log). */
    fun stop() = scope.launch { lock.withLock { _timer.value?.let { finish(it, logFocus = true) } } }

    /** Ends a break early. */
    fun skipBreak() = scope.launch {
        lock.withLock { _timer.value?.takeIf { it.phase == TimerPhase.Break }?.let { finish(it, logFocus = false) } }
    }

    fun dismissMessage() {
        _message.value = null
    }

    /**
     * Makes [timer] current: moves it past any phase that has already ended (the app may
     * have been closed through one), keeps it, and sets the alerts and the wait for its end.
     */
    private suspend fun settle(timer: StudyTimer) {
        var t = timer
        val now = clock.now()
        while (t.isDue(now)) {
            val ended = t
            val next = t.next()
            if (ended.phase == TimerPhase.Focus) log(ended, ended.endsAt!!)
            if (next == null) {
                if (ended.phase == TimerPhase.Break) _message.value = "Break's over. Ready when you are."
                clear()
                return
            }
            t = next
        }
        _timer.value = t
        settings.setTimerState(StudyTimer.encode(t))
        scheduleAlerts(t)
        waiter?.cancel()
        waiter = t.endsAt?.let { end ->
            scope.launch {
                delay((end - clock.now()).inWholeMilliseconds.coerceAtLeast(0) + 50)
                lock.withLock { _timer.value?.let { if (it.isDue(clock.now())) settle(it) } }
            }
        }
    }

    private suspend fun finish(timer: StudyTimer, logFocus: Boolean) {
        if (logFocus && timer.phase == TimerPhase.Focus) log(timer, clock.now())
        clear()
    }

    private suspend fun clear() {
        waiter?.cancel()
        waiter = null
        _timer.value = null
        settings.setTimerState(null)
        alerts.cancel(FOCUS_ALERT)
        alerts.cancel(BREAK_ALERT)
    }

    /** Logs the focus done by [at] against the timer's item, if it has one and there's a minute of it. */
    private suspend fun log(timer: StudyTimer, at: Instant) {
        val minutes = timer.loggableMinutes(at)
        val target = timer.itemId?.let(::workSource)?.let { source -> studyFor(source, timer.courseId) }
        if (minutes < 1 || target == null) return
        val started = (at - timer.focused(at)).toLocalDateTime(timeZone)
        runCatching { study.logStudy(started.date, started.time, minutes, target) }
            .onSuccess { _message.value = "Logged ${formatDuration(minutes)}" + (timer.label?.let { " on “$it”" } ?: "") + "." }
            .onFailure { _message.value = "Couldn't log the session." }
    }

    private fun studyFor(source: WorkSource, courseId: String?): StudyFor = when (source) {
        is WorkSource.OfTask -> StudyFor(courseId = courseId, taskId = source.taskId)
        is WorkSource.OfAssignment -> StudyFor(courseId = courseId, assignmentId = source.assignmentId)
        is WorkSource.OfExam -> StudyFor(courseId = courseId, examEventId = source.eventId, examDate = source.occurrenceDate)
    }

    /** One alert for the phase under way, and the break's after it; none while paused. */
    private fun scheduleAlerts(t: StudyTimer) {
        alerts.cancel(FOCUS_ALERT)
        alerts.cancel(BREAK_ALERT)
        val end = t.endsAt ?: return
        val on = t.label?.let { " on $it" }.orEmpty()
        when (t.phase) {
            TimerPhase.Focus -> {
                if (t.rest.isPositive()) {
                    alerts.schedule(FOCUS_ALERT, end, "Focus done", "Take ${formatDuration(t.rest.inWholeMinutes.toInt())}. Your time$on is logged.")
                    alerts.schedule(BREAK_ALERT, end + t.rest, "Break's over", "Back to it when you're ready.")
                } else {
                    alerts.schedule(FOCUS_ALERT, end, "Session done", "Your time$on is logged.")
                }
            }
            TimerPhase.Break -> alerts.schedule(BREAK_ALERT, end, "Break's over", "Back to it when you're ready.")
        }
    }

    private companion object {
        const val FOCUS_ALERT = "mizan.timer.focus"
        const val BREAK_ALERT = "mizan.timer.break"
    }
}
