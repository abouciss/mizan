package app.daybook.domain

import app.daybook.domain.model.Grade
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class GradesTest {
    private fun grade(score: Double, outOf: Double, weight: Double, classAverage: Double? = null, day: Int = 1) =
        Grade("g$day", "c", "G$day", score, outOf, weight, classAverage, LocalDate(2026, 11, day), Instant.fromEpochMilliseconds(day.toLong()))

    @Test fun averageIsWeightedOverWhatIsGraded() {
        // 90% on 20%, 60% on 40%: (18 + 24) / 60 = 70%, with 42 points secured.
        val summary = summarizeGrades(listOf(grade(18.0, 20.0, 20.0, day = 1), grade(30.0, 50.0, 40.0, day = 2)))
        assertEquals(70.0, summary.average!!, 1e-9)
        assertEquals(60.0, summary.gradedWeight)
        assertEquals(42.0, summary.earned, 1e-9)
        assertEquals(40.0, summary.remainingWeight)
    }

    @Test fun classAverageCountsOnlyGradesThatHaveOne() {
        val summary = summarizeGrades(listOf(grade(18.0, 20.0, 20.0, classAverage = 14.0), grade(30.0, 50.0, 40.0, day = 2)))
        assertEquals(70.0, summary.classAverage!!, 1e-9)
        assertNull(summarizeGrades(emptyList()).average)
    }

    @Test fun evolutionIsTheRunningAverageInDateOrder() {
        val points = gradeEvolution(listOf(grade(30.0, 50.0, 40.0, classAverage = 35.0, day = 9), grade(18.0, 20.0, 20.0, day = 2)))
        assertEquals(listOf(LocalDate(2026, 11, 2), LocalDate(2026, 11, 9)), points.map { it.date })
        assertEquals(90.0, points[0].average, 1e-9)
        assertNull(points[0].classAverage)
        assertEquals(70.0, points[1].average, 1e-9)
        assertEquals(70.0, points[1].classAverage!!, 1e-9)
    }

    @Test fun neededScoreForATarget() {
        val summary = summarizeGrades(listOf(grade(18.0, 20.0, 20.0), grade(30.0, 50.0, 40.0, day = 2))) // 42 of 60
        assertEquals(GradeTarget.Needs(70.0), gradeNeeded(summary, 70.0)) // (70 - 42) / 40
        assertEquals(GradeTarget.Secured, gradeNeeded(summary, 40.0))
        assertEquals(GradeTarget.OutOfReach(82.0), gradeNeeded(summary, 90.0))
        val done = summarizeGrades(listOf(grade(16.0, 20.0, 100.0)))
        assertEquals(GradeTarget.Complete(80.0), gradeNeeded(done, 90.0))
    }

    @Test fun numbersReadAndPrintAsPeopleWriteThem() {
        assertEquals(17.5, parseNumber(" 17,5 "))
        assertNull(parseNumber("abc"))
        assertEquals("17", formatNumber(17.0))
        assertEquals("17.5", formatNumber(17.5))
        assertEquals("17.25", formatNumber(17.25))
        assertEquals("84.2%", formatPercent(84.21))
        assertEquals("90%", formatPercent(89.98))
    }

    @Test fun scoresAndClassAveragesAsTyped() {
        assertEquals(ScoreEntry(17.5, 20.0), parseScore(" 17,5 / 20 "))
        assertEquals(ScoreEntry(85.0, 100.0), parseScore("85%"))
        assertEquals(ScoreEntry(85.0, 100.0), parseScore("85"))
        assertNull(parseScore("17/0"))
        assertNull(parseScore("a/20"))
        assertEquals(14.0, parseClassAverage("70%", 20.0)!!, 1e-9)
        assertEquals(14.0, parseClassAverage("7/10", 20.0)!!, 1e-9)
        assertEquals(14.0, parseClassAverage("14", 20.0))
        assertEquals("17.5/20", formatScore(17.5, 20.0))
        assertEquals("85%", formatScore(85.0, 100.0))
    }
}
