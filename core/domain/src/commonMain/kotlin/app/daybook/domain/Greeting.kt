package app.daybook.domain

import kotlinx.datetime.LocalTime

/*
 * The line Today opens with: a greeting for the time of day, and what is left of it.
 */

/** "Good morning" 05–11, "Good afternoon" 12–16, "Good evening" 17–21, "Working late" otherwise. */
fun greetingFor(time: LocalTime, name: String = ""): String {
    val greeting = when (time.hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Working late"
    }
    val first = name.trim()
    return if (first.isEmpty()) greeting else "$greeting, $first"
}

/** What remains of today, for [describeDayLeft]. */
data class DayLeft(
    /** Open tasks due today, not yet overdue. */
    val tasksDue: Int,
    /** Open tasks whose deadline has passed. */
    val overdue: Int,
    /** Events today that haven't ended. */
    val eventsAhead: Int,
    /** Tasks completed today. */
    val doneToday: Int,
    /** The next event, as "Algorithms at 13:00". */
    val next: String? = null,
)

/**
 * "You have 3 things left today, 1 of them overdue. Next: Algorithms at 13:00."
 * With nothing left: "Everything for today is done." after work was done, otherwise
 * "Nothing left on today."
 */
fun describeDayLeft(day: DayLeft): String {
    val things = day.tasksDue + day.overdue + day.eventsAhead
    if (things == 0) return if (day.doneToday > 0) "Everything for today is done." else "Nothing left on today."
    val count = if (things == 1) "1 thing" else "$things things"
    val overdue = when (day.overdue) {
        0 -> ""
        things -> if (things == 1) ", and it's overdue" else ", all overdue"
        else -> ", ${day.overdue} of them overdue"
    }
    val next = day.next?.let { " Next: $it." }.orEmpty()
    return "You have $count left today$overdue.$next"
}

/** What is left of [plan] at [now]: open deadlines, events not yet over, the next one to start. */
fun DayPlan.leftAt(now: kotlinx.datetime.LocalDateTime): DayLeft {
    val ahead = schedule.filter { it.end != null && it.end > now }
    val next = schedule.filter { it.start != null && it.start >= now }.minByOrNull { it.start!! }
    return DayLeft(
        tasksDue = dueToday.count { !it.isDone },
        overdue = overdue.size,
        eventsAhead = ahead.size,
        doneToday = progress.done,
        next = next?.let { "${it.title} at ${formatTime(it.start!!.time)}" },
    )
}
