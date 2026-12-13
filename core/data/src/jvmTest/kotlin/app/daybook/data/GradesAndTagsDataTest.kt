package app.daybook.data

import app.daybook.domain.ValidationException
import app.daybook.domain.repository.GradeInput
import app.daybook.domain.repository.NewTask
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class GradesAndTagsDataTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock(step = 1.seconds)
    private val courses = LocalCourseRepository(db, clock, testDispatchers)
    private val grades = LocalGradeRepository(db, clock, testDispatchers)
    private val tasks = LocalTaskRepository(db, clock, testDispatchers, TimeZone.UTC)
    private val settings = LocalSettingsRepository(db, testDispatchers)

    private fun input(title: String, score: Double, date: Int, weight: Double = 20.0, classAverage: Double? = null) =
        GradeInput(title, score, 20.0, weight, classAverage, LocalDate(2026, 11, date))

    @Test fun gradesAreKeptInDateOrderEditedAndRemovedWithTheirCourse() = runTest {
        val course = courses.add("Algebra")
        grades.add(course.id, input("Midterm", 15.0, 20, weight = 30.0, classAverage = 12.5))
        val quiz = grades.add(course.id, input(" Quiz 1 ", 18.0, 3))
        assertEquals(listOf("Quiz 1", "Midterm"), grades.observeForCourse(course.id).first().map { it.title })

        grades.update(quiz.id, input("Quiz 1", 19.5, 3))
        assertEquals(19.5, grades.observeForCourse(course.id).first().first().score)

        val removed = grades.delete(quiz.id)!!
        grades.restore(removed)
        assertEquals(2, grades.observeForCourse(course.id).first().size)

        courses.delete(course.id)
        assertTrue(grades.observeForCourse(course.id).first().isEmpty())
    }

    @Test fun impossibleGradesAreRefused() = runTest {
        val course = courses.add("Algebra")
        assertFailsWith<ValidationException> { grades.add(course.id, input("Quiz", 5.0, 1).copy(outOf = 0.0)) }
        assertFailsWith<ValidationException> { grades.add(course.id, input("Quiz", 5.0, 1, weight = 120.0)) }
        assertFailsWith<ValidationException> { grades.add(course.id, input(" ", 5.0, 1)) }
    }

    @Test fun tagsAreNormalizedStoredAndEdited() = runTest {
        val task = tasks.add(NewTask("Return books", tags = listOf("#Errands", "home", "errands", "not a tag!")))
        assertEquals(listOf("errands", "home"), tasks.observeOpen().first().single().tags)
        tasks.update(task.copy(tags = listOf("reading")))
        assertEquals(listOf("reading"), tasks.observeOpen().first().single().tags)
    }

    @Test fun displayNameIsTrimmedAndEmptyByDefault() = runTest {
        assertEquals("", settings.displayName.first())
        settings.setDisplayName("  Sam ")
        assertEquals("Sam", settings.displayName.first())
    }
}
