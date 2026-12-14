package app.daybook.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class StudyTimerTest {
    private val t0 = Instant.fromEpochSeconds(1_800_000_000)

    @Test
    fun pausesDontCountAsFocus() {
        var timer = StudyTimer.start(t0, focusMinutes = 50, breakMinutes = 10, label = "Problem set", itemId = "task:1")
        timer = timer.pause(t0 + 20.minutes)
        assertEquals(30.minutes, timer.remaining(t0 + 120.minutes), "frozen while paused")
        timer = timer.resume(t0 + 30.minutes)
        assertEquals(t0 + 60.minutes, timer.endsAt)
        assertEquals(25.minutes, timer.focused(t0 + 35.minutes))
        assertEquals(25, timer.loggableMinutes(t0 + 35.minutes))
    }

    @Test
    fun theBreakStartsWhenFocusEndedEvenIfNoticedLate() {
        val timer = StudyTimer.start(t0, 25, 5, null, null)
        assertTrue(timer.isDue(t0 + 40.minutes))
        val rest = timer.next()!!
        assertEquals(TimerPhase.Break, rest.phase)
        assertEquals(t0 + 30.minutes, rest.endsAt)
        assertEquals(25.minutes, rest.focused(t0 + 40.minutes), "focus stops counting at its end")
        assertNull(rest.next(), "after the break, the session is done")
        assertNull(StudyTimer.start(t0, 25, 0, null, null).next(), "no break: done after focus")
    }

    @Test
    fun keepsBetweenLaunches() {
        val running = StudyTimer.start(t0, 50, 10, "Essay, draft 2", "task:9", courseId = "c1")
        assertEquals(running, StudyTimer.decode(StudyTimer.encode(running)))
        val paused = running.pause(t0 + 7.minutes + 30.seconds)
        assertEquals(paused, StudyTimer.decode(StudyTimer.encode(paused)))
        assertNull(StudyTimer.decode("not a timer"))
    }

    @Test
    fun showsTimeLeftLikeAClock() {
        assertEquals("25:00", StudyTimer.format(25.minutes))
        assertEquals("00:01", StudyTimer.format(0.2.seconds))
        assertEquals("1:04:00", StudyTimer.format(64.minutes))
        assertEquals("00:00", StudyTimer.format(0.seconds))
    }
}
