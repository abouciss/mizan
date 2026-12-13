package app.daybook.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/*
 * Insights: how study and work have actually gone, from what was logged and completed.
 * Plain arithmetic over records; nothing is estimated or extrapolated.
 */

/** Study that happened: [minutes] logged on [date], for [courseId] (null: no course). */
data class StudyLog(val date: LocalDate, val minutes: Int, val courseId: String?)

/** A completed task: the day it was done, and its deadline if it had one. */
data class Completion(val completedOn: LocalDate, val dueDate: LocalDate?)

data class WeekTotal(val weekStart: LocalDate, val minutes: Int)

data class CourseTime(val courseId: String?, val minutes: Int)

data class WeekCount(val weekStart: LocalDate, val count: Int)

data class Insights(
    /** Oldest first, the current week last. */
    val weeks: List<WeekTotal>,
    /** Most time first, over the same weeks. */
    val byCourse: List<CourseTime>,
    /** Minutes per day for the last [ConsistencyDays] days, oldest first, today last. */
    val days: List<Int>,
    /** Days with study among [days]. */
    val daysStudied: Int,
    /** Consecutive days with study, ending today (or yesterday, if today has none yet). */
    val currentStreak: Int,
    /** The longest run of consecutive study days within [days]. */
    val longestStreak: Int,
    /** Average minutes on the days you studied, within [days]; null if none. */
    val minutesPerStudyDay: Int?,
    /** Average per week over [weeks]. */
    val weeklyAverageMinutes: Int,
    /** Tasks completed per week, aligned with [weeks]. */
    val completedPerWeek: List<WeekCount>,
    /** Of the completed tasks with a deadline, in [weeks], the share done by it; null if none. */
    val onTimeRate: Double?,
) {
    val totalMinutes: Int get() = weeks.sumOf { it.minutes }
    val hasStudy: Boolean get() = totalMinutes > 0 || days.any { it > 0 }
}

const val ConsistencyDays = 28

fun weekStartOf(date: LocalDate): LocalDate = date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber))

/**
 * @param weekCount weeks covered by the weekly figures, the current one included
 */
fun computeInsights(
    study: List<StudyLog>,
    completions: List<Completion>,
    today: LocalDate,
    weekCount: Int = 12,
): Insights {
    val thisWeek = weekStartOf(today)
    val firstWeek = thisWeek.minus(DatePeriod(days = 7 * (weekCount - 1)))
    val weekStarts = (0 until weekCount).map { firstWeek.plus(DatePeriod(days = 7 * it)) }
    val inWindow = study.filter { it.minutes > 0 && it.date >= firstWeek && it.date <= today }

    val byWeek = inWindow.groupBy { weekStartOf(it.date) }.mapValues { (_, logs) -> logs.sumOf { it.minutes } }
    val weeks = weekStarts.map { WeekTotal(it, byWeek[it] ?: 0) }
    val byCourse = inWindow.groupBy { it.courseId }
        .map { (course, logs) -> CourseTime(course, logs.sumOf { it.minutes }) }
        .sortedWith(compareByDescending<CourseTime> { it.minutes }.thenBy { it.courseId == null })

    val firstDay = today.minus(DatePeriod(days = ConsistencyDays - 1))
    val perDay = study.filter { it.minutes > 0 && it.date >= firstDay && it.date <= today }
        .groupBy { it.date }.mapValues { (_, logs) -> logs.sumOf { it.minutes } }
    val days = (0 until ConsistencyDays).map { perDay[firstDay.plus(DatePeriod(days = it))] ?: 0 }
    val studied = days.count { it > 0 }

    var longest = 0
    var run = 0
    for (minutes in days) {
        run = if (minutes > 0) run + 1 else 0
        longest = maxOf(longest, run)
    }
    val studyDates = study.filter { it.minutes > 0 }.map { it.date }.toSet()
    var day = if (today in studyDates) today else today.minus(DatePeriod(days = 1))
    var streak = 0
    while (day in studyDates) {
        streak++
        day = day.minus(DatePeriod(days = 1))
    }

    val doneInWindow = completions.filter { it.completedOn >= firstWeek && it.completedOn <= today }
    val doneByWeek = doneInWindow.groupBy { weekStartOf(it.completedOn) }.mapValues { it.value.size }
    val withDeadline = doneInWindow.filter { it.dueDate != null }

    return Insights(
        weeks = weeks,
        byCourse = byCourse,
        days = days,
        daysStudied = studied,
        currentStreak = streak,
        longestStreak = maxOf(longest, minOf(streak, ConsistencyDays)),
        minutesPerStudyDay = if (studied > 0) days.sum() / studied else null,
        weeklyAverageMinutes = weeks.sumOf { it.minutes } / weekCount,
        completedPerWeek = weekStarts.map { WeekCount(it, doneByWeek[it] ?: 0) },
        onTimeRate = if (withDeadline.isEmpty()) null else withDeadline.count { it.completedOn <= it.dueDate!! }.toDouble() / withDeadline.size,
    )
}

