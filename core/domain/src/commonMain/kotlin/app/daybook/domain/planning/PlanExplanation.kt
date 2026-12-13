package app.daybook.domain.planning

import app.daybook.domain.formatRelativeDateInSentence
import app.daybook.domain.formatDuration
import app.daybook.domain.formatRelativeDate
import app.daybook.domain.formatTime
import app.daybook.domain.model.Priority
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus

/*
 * Plain-language reasons for a plan, built only from the facts the planner recorded,
 * so the explanation can never disagree with the schedule.
 */

/** Why the plan as a whole looks the way it does. */
fun explainPlan(plan: StudyPlan, today: LocalDate): List<String> {
    val prefs = plan.preferences
    val ranked = plan.items.filter { it.rank != null }
    val unestimated = plan.items.count { it.status == PlanStatus.NoEstimate }
    val lines = mutableListOf<String>()
    if (ranked.isEmpty()) {
        lines += "Nothing to plan: no estimated work with a deadline ahead."
    } else {
        val until = plan.until!!
        lines += "From ${moment(plan.from, today)} until ${deadline(until, today)}, the last deadline."
        lines += "Free study time: ${formatDuration(plan.freeMinutes)}. That's your study hours, less events " +
            "with ${formatDuration(prefs.eventBufferMinutes).takeIf { prefs.eventBufferMinutes > 0 } ?: "no gap"} either side."
        lines += "Work left: ${formatDuration(plan.neededMinutes)}. Planned: ${formatDuration(plan.plannedMinutes)}, " +
            "in sessions of up to ${formatDuration(prefs.sessionMinutes)} with ${formatDuration(prefs.breakMinutes).takeIf { prefs.breakMinutes > 0 } ?: "no"} breaks, " +
            "at most ${formatDuration(prefs.dailyLimitMinutes)} a day."
        lines += if (plan.fitsEverything) "Everything fits before its deadline."
        else "Short by ${formatDuration(plan.shortMinutes)}: not everything fits before its deadline."
        lines += "Each free slot goes to the work due soonest. When not everything fits, higher priority keeps its time first."
    }
    if (unestimated > 0) lines += "$unestimated ${if (unestimated == 1) "item has" else "items have"} no estimate, so ${if (unestimated == 1) "it isn't" else "they aren't"} planned."
    return lines
}

/** Why one item is planned the way it is. */
fun explainItem(plan: StudyPlan, entry: ItemPlan, today: LocalDate): List<String> {
    val item = entry.item
    val due = (if (item.kind == WorkKind.Exam) "exam starts " else "due ") + deadline(item.deadline, today)
    val lines = mutableListOf<String>()
    entry.rank?.let { rank ->
        val ranked = plan.items.count { it.rank != null }
        lines += "Ranked $rank of $ranked: ${priorityWords(item.priority)}, $due."
    }
    val need = roundUp(item.remainingMinutes)
    when (entry.status) {
        PlanStatus.Planned -> lines += placedLine(entry, today) + finishLine(entry)
        PlanStatus.Partial -> {
            lines += "Only ${formatDuration(entry.plannedMinutes)} of ${formatDuration(need)} fits. " + placedLine(entry, today)
            lines += shortReason(plan, entry)
        }
        PlanStatus.NotPlanned -> {
            lines += "None of its ${formatDuration(need)} fits."
            lines += shortReason(plan, entry)
        }
        PlanStatus.Overdue -> lines += "Its deadline, ${deadline(item.deadline, today)}, has passed, so it isn't planned."
        PlanStatus.NoEstimate -> lines += "It has no estimate, so it isn't planned. Add one to plan it."
        PlanStatus.Done -> lines += "All ${formatDuration(item.estimateMinutes ?: 0)} estimated is logged."
    }
    if (item.doneMinutes > 0 && entry.status != PlanStatus.Done) {
        lines += "${formatDuration(item.doneMinutes)} of the ${formatDuration(item.estimateMinutes ?: 0)} estimate is already logged."
    }
    if (entry.spreadLifted && entry.sessions.isNotEmpty()) {
        val limit = formatDuration(plan.preferences.itemDailyLimitMinutes)
        lines += "It needs more than $limit on some days to finish in time, so the usual $limit-a-day spread doesn't apply."
    }
    return lines
}

private fun placedLine(entry: ItemPlan, today: LocalDate): String {
    val s = entry.sessions
    if (s.isEmpty()) return ""
    val count = if (s.size == 1) "1 session" else "${s.size} sessions"
    val first = s.first().start.date
    val last = s.last().start.date
    val span = if (first == last) formatRelativeDateInSentence(first, today) else "${formatRelativeDateInSentence(first, today)} to ${formatRelativeDateInSentence(last, today)}"
    return "${formatDuration(entry.plannedMinutes)} in $count, $span."
}

private fun finishLine(entry: ItemPlan): String {
    val last = entry.sessions.lastOrNull() ?: return ""
    val dueDay = effectiveDay(entry.item.deadline)
    val days = last.end.date.daysUntil(dueDay)
    return when {
        days <= 0 -> " Finishes on the day it's due."
        days == 1 -> " Finishes 1 day ahead."
        else -> " Finishes $days days ahead."
    }
}

private fun shortReason(plan: StudyPlan, entry: ItemPlan): String {
    val prefs = plan.preferences
    val free = entry.freeBeforeDeadline
    val usable = entry.usableBeforeDeadline
    val taken = entry.takenBy.values.sum()
    val need = roundUp(entry.item.remainingMinutes)
    val limit = formatDuration(prefs.dailyLimitMinutes)
    if (free == 0) return "There's no free study time before then: your study hours are taken by events, or don't reach it."
    if (usable == 0) return "Your daily limit of $limit leaves no study time before then."
    if (usable - taken < need) {
        val capped = if (usable < free) ", within your daily limit of $limit" else ""
        if (taken == 0) return "Before then you can study only ${formatDuration(usable)}$capped."
        val names = entry.takenBy.entries.sortedByDescending { it.value }.map { (id, _) -> plan.item(id)?.item?.title ?: id }
        val shown = names.take(3).joinToString(", ") + if (names.size > 3) " and ${names.size - 3} more" else ""
        return "Of the ${formatDuration(usable)} you can study before then$capped, ${formatDuration(taken)} goes to work ranked higher: $shown."
    }
    return "Breaks and the shortest session of ${formatDuration(prefs.minSessionMinutes)} leave too little of the free time before then usable."
}

private fun priorityWords(priority: Priority): String = when (priority) {
    Priority.None -> "no priority"
    else -> "${priority.label.lowercase()} priority"
}

/** The calendar day a deadline falls on: midnight belongs to the day before. */
private fun effectiveDay(deadline: LocalDateTime): LocalDate =
    if (deadline.time == LocalTime(0, 0)) deadline.date.minus(1, DateTimeUnit.DAY) else deadline.date

/** For list columns: "Fri 17:00", or just "Tomorrow" when due by the end of the day. */
fun formatDeadlineShort(at: LocalDateTime, today: LocalDate): String =
    if (at.time == LocalTime(0, 0)) formatRelativeDate(effectiveDay(at), today)
    else "${formatRelativeDate(at.date, today)} ${formatTime(at.time)}"

/** "Fri 17:00", "end of tomorrow". */
fun deadline(at: LocalDateTime, today: LocalDate): String =
    if (at.time == LocalTime(0, 0)) "end of ${formatRelativeDateInSentence(effectiveDay(at), today)}"
    else "${formatRelativeDateInSentence(at.date, today)} ${formatTime(at.time)}"

private fun moment(at: LocalDateTime, today: LocalDate): String = "${formatRelativeDateInSentence(at.date, today)} ${formatTime(at.time)}"

