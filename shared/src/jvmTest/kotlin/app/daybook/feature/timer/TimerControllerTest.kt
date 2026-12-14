package app.daybook.feature.timer

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalSettingsRepository
import app.daybook.data.LocalStudySessionRepository
import app.daybook.domain.StudyTimer
import app.daybook.domain.TimerPhase
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TimerControllerTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val clock = FakeClock(Instant.parse("2026-12-14T14:00:00Z"))
    private val db = inMemoryDatabase()
    private val io = AppDispatchers(dispatcher)
    private val settings = LocalSettingsRepository(db, io)
    private val study = LocalStudySessionRepository(db, clock, io)

    private class RecordedAlerts : TimerAlerts {
        val pending = mutableMapOf<String, Pair<Instant, String>>()
        override suspend fun permit() = Unit
        override fun schedule(id: String, at: Instant, title: String, body: String) { pending[id] = at to title }
        override fun cancel(id: String) { pending.remove(id) }
    }

    @Test
    fun startsKeepsAndAlertsAhead() = runTest(dispatcher) {
        val alerts = RecordedAlerts()
        val timer = TimerController(settings, study, clock, TimeZone.UTC, backgroundScope, alerts)
        timer.start(50, 10, "Problem set 3", "task:t1", "c1")

        val running = timer.timer.value!!
        assertEquals(TimerPhase.Focus, running.phase)
        assertEquals(running, StudyTimer.decode(settings.timerState.first()!!), "kept on the device")
        assertEquals(
            setOf(clock.now + 50.minutes to "Focus done", clock.now + 60.minutes to "Break's over"),
            alerts.pending.values.toSet(),
        )

        timer.pause()
        assertEquals(emptyMap(), alerts.pending, "no alerts while paused")
    }

    @Test
    fun stoppingLogsTheFocusDone() = runTest(dispatcher) {
        val timer = TimerController(settings, study, clock, TimeZone.UTC, backgroundScope, RecordedAlerts())
        timer.start(50, 10, "Essay", "task:t3", null)
        clock.advance(32.minutes)
        timer.stop()

        assertNull(timer.timer.value)
        assertNull(settings.timerState.first())
        val total = study.observeTotals().first().single()
        assertEquals("t3" to 32, total.taskId to total.minutes)
        assertEquals("Logged 32m on “Essay”.", timer.message.value)
    }

    @Test
    fun reopenedAfterFocusEndedItLogsAndBreaks() = runTest(dispatcher) {
        // The app was closed 55 minutes into a 50/10 session.
        val started = clock.now - 55.minutes
        settings.setTimerState(StudyTimer.encode(StudyTimer.start(started, 50, 10, "Lab report", "task:t2", null)))
        val timer = TimerController(settings, study, clock, TimeZone.UTC, backgroundScope, RecordedAlerts())

        val now = timer.timer.value!!
        assertEquals(TimerPhase.Break, now.phase)
        assertEquals(5.minutes, now.remaining(clock.now()))
        assertEquals("t2" to 50, study.observeTotals().first().single().let { it.taskId to it.minutes })
    }

    @Test
    fun aFreeSessionLogsNothing() = runTest(dispatcher) {
        val timer = TimerController(settings, study, clock, TimeZone.UTC, backgroundScope, RecordedAlerts())
        timer.start(25, 5, null, null, null)
        clock.advance(20.minutes)
        timer.stop()
        assertEquals(emptyList(), study.observeTotals().first())
    }
}
