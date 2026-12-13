package app.daybook.domain

import app.daybook.domain.model.Grade
import kotlinx.datetime.LocalDate

/*
 * Grade arithmetic for a course. A grade counts for its weight in percent of the final
 * grade; the running average is over the weight graded so far, so 90% on a 20% quiz
 * reads as 90% until something else is graded.
 */

/** Where a course stands. Percentages are 0–100; null where nothing is graded yet. */
data class GradeSummary(
    /** Your weighted average over what has been graded. */
    val average: Double?,
    /** The class's weighted average, over the grades that have one. */
    val classAverage: Double?,
    /** Percent of the final grade graded so far (may exceed 100 if weights do). */
    val gradedWeight: Double,
    /** What you have secured towards the final grade, in points out of 100. */
    val earned: Double,
) {
    val remainingWeight: Double get() = (100.0 - gradedWeight).coerceAtLeast(0.0)

    /** The final grade if the rest goes as everything so far has. */
    val projectedFinal: Double? get() = average?.let { earned + it * remainingWeight / 100 }
}

fun summarizeGrades(grades: List<Grade>): GradeSummary {
    val weighted = grades.filter { it.weight > 0 }
    val graded = weighted.sumOf { it.weight }
    val earned = weighted.sumOf { it.percent * it.weight / 100 }
    val withClass = weighted.filter { it.classPercent != null }
    val classWeight = withClass.sumOf { it.weight }
    return GradeSummary(
        average = if (graded > 0) earned / graded * 100 else null,
        classAverage = if (classWeight > 0) withClass.sumOf { it.classPercent!! * it.weight } / classWeight else null,
        gradedWeight = graded,
        earned = earned,
    )
}

/** One point of the running averages, after the grade of [date] was added. */
data class GradePoint(val date: LocalDate, val title: String, val average: Double, val classAverage: Double?)

/**
 * The running weighted averages, yours and the class's, after each grade in date order:
 * how the course has gone, not just where it stands.
 */
fun gradeEvolution(grades: List<Grade>): List<GradePoint> {
    val sorted = grades.filter { it.weight > 0 }.sortedWith(compareBy<Grade> { it.date }.thenBy { it.createdAt })
    return sorted.indices.map { i ->
        val upTo = sorted.subList(0, i + 1)
        val summary = summarizeGrades(upTo)
        GradePoint(sorted[i].date, sorted[i].title, summary.average!!, summary.classAverage)
    }
}

/** What the rest of the course takes to reach a final grade. */
sealed interface GradeTarget {
    /** Needs [percent] average on the remaining weight. */
    data class Needs(val percent: Double) : GradeTarget
    /** Reached whatever happens next (even 0% on the rest). */
    data object Secured : GradeTarget
    /** Out of reach even with 100% on the rest; the best possible final is [best]. */
    data class OutOfReach(val best: Double) : GradeTarget
    /** Nothing left to grade; the final is [final]. */
    data class Complete(val final: Double) : GradeTarget
}

/** The average needed on what is not yet graded to finish with [target] percent. */
fun gradeNeeded(summary: GradeSummary, target: Double): GradeTarget {
    val remaining = summary.remainingWeight
    if (remaining <= 0.0) return GradeTarget.Complete(summary.earned)
    val needed = (target - summary.earned) / remaining * 100
    return when {
        needed <= 0.0 -> GradeTarget.Secured
        needed > 100.0 -> GradeTarget.OutOfReach(summary.earned + remaining)
        else -> GradeTarget.Needs(needed)
    }
}

/** "84.2%", "90%": one decimal only where it says something. */
fun formatPercent(value: Double): String {
    val tenths = kotlin.math.round(value * 10).toLong()
    return if (tenths % 10 == 0L) "${tenths / 10}%" else "${tenths / 10}.${tenths % 10}%"
}

/** A number as typed: "17", "17.5", "17,5" all read; anything else is null. */
fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

/** "17", "17.5", "17.25": at most two decimals, no trailing zeros. */
fun formatNumber(value: Double): String {
    val hundredths = kotlin.math.round(kotlin.math.abs(value) * 100).toLong()
    val sign = if (value < 0 && hundredths > 0) "-" else ""
    val frac = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
    return sign + (hundredths / 100) + if (frac.isEmpty()) "" else ".$frac"
}

/** Grades outside sense are refused before they are saved. */
fun validateGrade(score: Double, outOf: Double, weight: Double, classAverage: Double?) {
    requireValid(outOf > 0) { "A grade needs a maximum above 0." }
    requireValid(score >= 0) { "A score can't be negative." }
    requireValid(weight in 0.0..100.0) { "A weight is a percentage of the final grade, 0 to 100." }
    requireValid(classAverage == null || classAverage >= 0) { "A class average can't be negative." }
}

/** A score as typed: "17/20", "17.5 / 20", or a percentage, "85%" or plain "85" (out of 100). */
data class ScoreEntry(val score: Double, val outOf: Double)

fun parseScore(text: String): ScoreEntry? {
    val t = text.trim()
    if ('/' in t) {
        val (a, b) = t.split('/', limit = 2)
        val score = parseNumber(a) ?: return null
        val outOf = parseNumber(b) ?: return null
        return ScoreEntry(score, outOf).takeIf { outOf > 0 && score >= 0 }
    }
    val percent = parseNumber(t.removeSuffix("%")) ?: return null
    return ScoreEntry(percent, 100.0).takeIf { percent >= 0 }
}

/**
 * A class average as typed, on the scale of a score out of [outOf]: "14/20" and "70%" are
 * converted; a plain "14" is taken on that scale already.
 */
fun parseClassAverage(text: String, outOf: Double): Double? {
    val t = text.trim()
    return when {
        '/' in t -> parseScore(t)?.let { it.score / it.outOf * outOf }
        t.endsWith("%") -> parseNumber(t.removeSuffix("%"))?.let { it / 100 * outOf }
        else -> parseNumber(t)
    }?.takeIf { it >= 0 }
}

/** "17/20", or "85%" for a score out of 100. */
fun formatScore(score: Double, outOf: Double): String =
    if (outOf == 100.0) formatNumber(score) + "%" else "${formatNumber(score)}/${formatNumber(outOf)}"
