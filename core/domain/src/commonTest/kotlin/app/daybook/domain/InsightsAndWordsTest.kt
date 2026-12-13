package app.daybook.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InsightsAndWordsTest {
    private val today = LocalDate(2026, 12, 15) // a Tuesday
    private fun day(d: Int) = LocalDate(2026, 12, d)

    @Test fun weeklyTotalsCoursesAndStreaks() {
        val study = listOf(
            StudyLog(day(15), 30, "math"),
            StudyLog(day(14), 60, "math"),
            StudyLog(day(13), 45, "hist"),
            StudyLog(day(10), 20, null),
            StudyLog(day(9), 0, "math"), // planned, never logged
        )
        val insights = computeInsights(study, emptyList(), today, weekCount = 2)
        assertEquals(listOf(day(7) to 65, day(14) to 90), insights.weeks.map { it.weekStart to it.minutes })
        assertEquals(listOf(CourseTime("math", 90), CourseTime("hist", 45), CourseTime(null, 20)), insights.byCourse)
        assertEquals(3, insights.currentStreak)
        assertEquals(3, insights.longestStreak)
        assertEquals(4, insights.daysStudied)
        assertEquals(38, insights.minutesPerStudyDay) // 155 / 4
        assertEquals(30, insights.days.last())
    }

    @Test fun streakSurvivesATodayNotYetStudied() {
        val insights = computeInsights(listOf(StudyLog(day(14), 30, null), StudyLog(day(13), 30, null)), emptyList(), today)
        assertEquals(2, insights.currentStreak)
    }

    @Test fun completionsPerWeekAndOnTimeRate() {
        val done = listOf(Completion(day(15), day(16)), Completion(day(14), day(12)), Completion(day(8), null))
        val insights = computeInsights(emptyList(), done, today, weekCount = 2)
        assertEquals(listOf(1, 2), insights.completedPerWeek.map { it.count })
        assertEquals(0.5, insights.onTimeRate)
        assertNull(computeInsights(emptyList(), emptyList(), today).onTimeRate)
    }

    @Test fun greetingsFollowTheClock() {
        assertEquals("Good morning, Sam", greetingFor(LocalTime(8, 0), " Sam "))
        assertEquals("Good afternoon", greetingFor(LocalTime(12, 0)))
        assertEquals("Good evening", greetingFor(LocalTime(21, 59)))
        assertEquals("Working late", greetingFor(LocalTime(2, 0)))
    }

    @Test fun whatIsLeftOfTheDay() {
        assertEquals("You have 3 things left today, 1 of them overdue. Next: Algorithms at 13:00.", describeDayLeft(DayLeft(1, 1, 1, 0, "Algorithms at 13:00")))
        assertEquals("You have 1 thing left today, and it's overdue.", describeDayLeft(DayLeft(0, 1, 0, 2)))
        assertEquals("Everything for today is done.", describeDayLeft(DayLeft(0, 0, 0, 2)))
        assertEquals("Nothing left on today.", describeDayLeft(DayLeft(0, 0, 0, 0)))
    }

    @Test fun deadlinesInWords() {
        val now = LocalDateTime(today, LocalTime(10, 40))
        fun due(date: LocalDate, time: LocalTime? = null, implied: Boolean = false) = formatDueRelative(date, time, now, implied)
        assertEquals("due today", due(today))
        assertEquals("due 17:00", due(today, LocalTime(17, 0)))
        assertEquals("overdue since 09:00", due(today, LocalTime(9, 0)))
        assertEquals("due tomorrow", due(day(16)))
        assertEquals("due Fri 14:00", due(day(18), LocalTime(14, 0)))
        assertEquals("due in 9 days", due(day(24)))
        assertEquals("due 3 Jan 2027", due(LocalDate(2027, 1, 3)))
        assertEquals("overdue by 1 day", due(day(14)))
        assertEquals("overdue by 3 days", due(day(12)))
        assertEquals("overdue by 2 weeks", due(day(1)))
        assertNull(due(today, implied = true))
    }

    @Test fun tagsAreWordsWithoutTheHash() {
        assertEquals(listOf("errands", "home", "reading"), parseTags("#Reading, errands  home #errands"))
        assertNull(normalizeTag("#1st"))
        assertEquals("#errands #home", formatTags(listOf("errands", "home")))
    }
}
