package app.daybook.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Which part of a study session the timer is in. */
enum class TimerPhase(val label: String) { Focus("Focus"), Break("Break") }

/**
 * A study timer: a focus period, then a break. It is kept as moments rather than a
 * counter, so it stays right when the app is closed in the middle and opened later:
 * while running, it ends at [endsAt]; while paused, [remaining] is frozen.
 *
 * @param label what the focus is on ("Problem set 3"), or null for a free session
 * @param itemId the plan item it's for, so the time can be logged against it
 * @param courseId the item's course, logged with the time
 * @param focusedBefore focus time already done before the current run (pauses split runs)
 */
data class StudyTimer(
    val phase: TimerPhase,
    val label: String?,
    val itemId: String?,
    val focus: Duration,
    val rest: Duration,
    val endsAt: Instant?,
    val pausedRemaining: Duration?,
    val focusedBefore: Duration = Duration.ZERO,
    /** When the current run of focus started; null on a break or while paused. */
    val runStartedAt: Instant? = null,
    val courseId: String? = null,
) {
    val isPaused: Boolean get() = endsAt == null

    /** Time left in this phase. */
    fun remaining(now: Instant): Duration =
        pausedRemaining ?: (endsAt!! - now).coerceAtLeast(Duration.ZERO)

    /** How far through this phase, 0 to 1. */
    fun progress(now: Instant): Float {
        val length = if (phase == TimerPhase.Focus) focus else rest
        if (length <= Duration.ZERO) return 1f
        return (1f - (remaining(now) / length).toFloat()).coerceIn(0f, 1f)
    }

    /** Focus time actually spent so far: pauses don't count. */
    fun focused(now: Instant): Duration =
        focusedBefore + (runStartedAt?.let { (minOf(now, endsAt ?: now) - it).coerceAtLeast(Duration.ZERO) } ?: Duration.ZERO)

    fun pause(now: Instant): StudyTimer = if (isPaused) this else
        copy(endsAt = null, pausedRemaining = remaining(now), focusedBefore = focused(now), runStartedAt = null)

    fun resume(now: Instant): StudyTimer = if (!isPaused) this else
        copy(
            endsAt = now + pausedRemaining!!,
            pausedRemaining = null,
            runStartedAt = if (phase == TimerPhase.Focus) now else null,
        )

    /** The phase is over at [now]. */
    fun isDue(now: Instant): Boolean = !isPaused && now >= endsAt!!

    /**
     * Focus over: the break begins where focus ended (not when the app noticed), so a
     * phone that slept through the end still breaks for the right length. Null after a
     * break, or when there is no break: the session is done.
     */
    fun next(): StudyTimer? {
        val ended = endsAt ?: return null
        return when {
            phase == TimerPhase.Focus && rest > Duration.ZERO -> copy(
                phase = TimerPhase.Break,
                endsAt = ended + rest,
                focusedBefore = focused(ended),
                runStartedAt = null,
            )
            else -> null
        }
    }

    /** Minutes worth logging: whole minutes of focus, none if under one. */
    fun loggableMinutes(now: Instant): Int = focused(now).inWholeMinutes.toInt()

    companion object {
        fun start(now: Instant, focusMinutes: Int, breakMinutes: Int, label: String?, itemId: String?, courseId: String? = null): StudyTimer {
            require(focusMinutes in 1..600) { "Focus lasts 1 minute to 10 hours." }
            require(breakMinutes in 0..120) { "A break lasts up to 2 hours." }
            val focus = focusMinutes.minutes
            return StudyTimer(TimerPhase.Focus, label, itemId, focus, breakMinutes.minutes, now + focus, null, runStartedAt = now, courseId = courseId)
        }

        /** "24:59", "1:04:00": the time left as a clock shows it, rounded up to the second. */
        fun format(remaining: Duration): String {
            val total = (remaining.inWholeMilliseconds.coerceAtLeast(0) + 999) / 1000
            val h = total / 3600
            val m = (total % 3600) / 60
            val s = total % 60
            return if (h > 0) "$h:${m.pad()}:${s.pad()}" else "${m.pad()}:${s.pad()}"
        }

        private fun Long.pad() = toString().padStart(2, '0')

        /** The timer as one line, for keeping between launches. */
        fun encode(t: StudyTimer): String = listOf(
            t.phase.name, t.label.orEmpty().replace('\u001F', ' '), t.itemId.orEmpty(),
            t.focus.inWholeSeconds, t.rest.inWholeSeconds,
            t.endsAt?.toEpochMilliseconds() ?: "", t.pausedRemaining?.inWholeMilliseconds ?: "",
            t.focusedBefore.inWholeMilliseconds, t.runStartedAt?.toEpochMilliseconds() ?: "", t.courseId.orEmpty(),
        ).joinToString("\u001F")

        /** The timer [encode] kept, or null if the text isn't one. */
        fun decode(text: String): StudyTimer? = runCatching {
            val f = text.split('\u001F')
            if (f.size != 10) return null
            StudyTimer(
                phase = TimerPhase.valueOf(f[0]),
                label = f[1].ifEmpty { null },
                itemId = f[2].ifEmpty { null },
                focus = f[3].toLong().seconds,
                rest = f[4].toLong().seconds,
                endsAt = f[5].ifEmpty { null }?.let { Instant.fromEpochMilliseconds(it.toLong()) },
                pausedRemaining = f[6].ifEmpty { null }?.toLong()?.milliseconds,
                focusedBefore = f[7].toLong().milliseconds,
                runStartedAt = f[8].ifEmpty { null }?.let { Instant.fromEpochMilliseconds(it.toLong()) },
                courseId = f[9].ifEmpty { null },
            ).takeIf { (it.endsAt == null) != (it.pausedRemaining == null) }
        }.getOrNull()
    }
}
