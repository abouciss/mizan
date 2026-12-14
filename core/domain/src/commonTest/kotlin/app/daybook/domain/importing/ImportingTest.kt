package app.daybook.domain.importing

import app.daybook.domain.model.Course
import app.daybook.domain.model.Frequency
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ScheduleReaderTest {
    private fun b(text: String, x: Float, y: Float, w: Float = 0.1f, h: Float = 0.02f) = TextBlock(text, x, y, w, h)

    /** A five-day grid: weekdays across, hour labels down the left, classes in cells. */
    private val grid = listOf(
        b("Mon", 0.15f, 0.05f), b("Tue", 0.32f, 0.05f), b("Wed", 0.49f, 0.05f), b("Thu", 0.66f, 0.05f), b("Fri", 0.83f, 0.05f),
        // Hour labels: 8:00 at y 0.10, one hour = 0.08 of the page.
        b("8:00", 0.01f, 0.10f, 0.06f), b("9:00", 0.01f, 0.18f, 0.06f), b("10:00", 0.01f, 0.26f, 0.06f),
        b("11:00", 0.01f, 0.34f, 0.06f), b("12:00", 0.01f, 0.42f, 0.06f), b("13:00", 0.01f, 0.50f, 0.06f),
        // Monday: times written in the cell.
        b("MAT101", 0.15f, 0.11f), b("Calculus I", 0.15f, 0.135f), b("8:30-10:20", 0.15f, 0.16f), b("B-204", 0.15f, 0.185f),
        // Wednesday: no times in the cell; measured from 9:00 (0.18) to 11:00 (0.34).
        b("PHY 201", 0.49f, 0.18f), b("Mechanics", 0.49f, 0.205f), b("Room 310", 0.49f, 0.23f),
        // A room set apart at the bottom of a tall cell still belongs to its class.
        b("Lab 2", 0.66f, 0.18f), b("Biology", 0.66f, 0.205f), b("9:00-10:50", 0.66f, 0.23f), b("Room 115", 0.66f, 0.32f),
        // Friday: two classes stacked in one column.
        b("ENG 110 Writing", 0.83f, 0.10f), b("8:00-9:20", 0.83f, 0.125f),
        b("CHM 120 Chemistry", 0.83f, 0.26f), b("10:00 - 11:50", 0.83f, 0.285f),
    )

    @Test
    fun readsAGrid() {
        val classes = ScheduleReader.read(listOf(grid))
        val mon = classes.single { it.day == DayOfWeek.MONDAY }
        assertEquals("Calculus I", mon.title)
        assertEquals("MAT101", mon.code)
        assertEquals("B-204", mon.location)
        assertEquals(LocalTime(8, 30) to LocalTime(10, 20), mon.start to mon.end)
        assertTrue(!mon.timesFromLayout)

        val wed = classes.single { it.day == DayOfWeek.WEDNESDAY }
        assertEquals("Mechanics", wed.title)
        assertEquals("PHY 201", wed.code)
        assertEquals("Room 310", wed.location)
        assertEquals(LocalTime(9, 0), wed.start)
        assertTrue(wed.timesFromLayout)

        assertEquals("Room 115", classes.single { it.day == DayOfWeek.THURSDAY }.location)

        val fri = classes.filter { it.day == DayOfWeek.FRIDAY }
        assertEquals(listOf("Writing", "Chemistry"), fri.map { it.title })
        assertEquals(listOf(LocalTime(8, 0), LocalTime(10, 0)), fri.map { it.start })
        assertEquals(LocalTime(11, 50), fri[1].end)
    }

    @Test
    fun readsAFrenchList() {
        val lines = listOf(
            "Lundi", "8h30 à 10h20 201-NYA-05 Calcul différentiel", "Local A-1234",
            "Mardi 13h00-14h50 Philosophie", "Jeudi", "1:00 - 2:50 pm Français, salle B.210",
        )
        val blocks = lines.mapIndexed { i, t -> b(t, 0.05f, 0.05f + i * 0.04f, 0.8f, 0.025f) }
        val classes = ScheduleReader.read(listOf(blocks))
        assertEquals(3, classes.size)
        classes[0].let {
            assertEquals(DayOfWeek.MONDAY, it.day)
            assertEquals("Calcul différentiel", it.title)
            assertEquals("201-NYA-05", it.code)
            assertEquals("Local A-1234", it.location)
            assertEquals(LocalTime(8, 30) to LocalTime(10, 20), it.start to it.end)
        }
        assertEquals(DayOfWeek.TUESDAY to LocalTime(13, 0), classes[1].day to classes[1].start)
        classes[2].let {
            assertEquals(DayOfWeek.THURSDAY, it.day)
            assertEquals(LocalTime(13, 0) to LocalTime(14, 50), it.start to it.end)
            assertEquals("Français", it.title)
        }
    }

    @Test
    fun readsTimesAsSchedulesWriteThem() {
        fun r(t: String) = TimeText.range(t)?.let { it.start to it.end }
        assertEquals(LocalTime(13, 0) to LocalTime(15, 0), r("1-3 pm"))
        assertEquals(LocalTime(11, 0) to LocalTime(13, 0), r("11-1 pm"))
        assertEquals(LocalTime(11, 30) to LocalTime(13, 20), r("11:30-1:20"))
        assertEquals(LocalTime(8, 0) to LocalTime(9, 15), r("8h à 9h15"))
        assertEquals(LocalTime(9, 0) to LocalTime(10, 30), r("9:00 AM – 10:30 AM"))
        assertNull(r("Group 2-4"), "bare numbers aren't times")
        assertEquals(LocalTime(14, 0), TimeText.single("14h"))
        assertNull(TimeText.single("204"))
    }

    @Test
    fun aHeadingIsOnlyAWeekday() {
        assertEquals(DayOfWeek.MONDAY, ScheduleReader.headingDay("Lundi 8 sept."))
        assertEquals(DayOfWeek.THURSDAY, ScheduleReader.headingDay("Thu 9/11"))
        assertNull(ScheduleReader.headingDay("Monday meeting with tutor"))
    }
}

class IcsCalendarTest {
    private val zone = TimeZone.of("America/Toronto")

    private val school = """
        BEGIN:VCALENDAR
        VERSION:2.0
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270111
        DTEND;VALUE=DATE:20270112
        SUMMARY:Début des cours
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270301
        DTEND;VALUE=DATE:20270306
        SUMMARY:Semaine de relâche
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270402
        SUMMARY:Good Friday – no classes
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270430
        SUMMARY:Last day of classes
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;TZID=America/Toronto:20270113T140000
        DTEND;TZID=America/Toronto:20270113T155000
        RRULE:FREQ=WEEKLY;BYDAY=WE;COUNT=3
        EXDATE;TZID=America/Toronto:20270120T140000
        SUMMARY:Office hours\, Prof. Roy
        LOCATION:B-204
        DESCRIPTION:Bring questions.\nDrop in.
        BEGIN:VALARM
        TRIGGER:-PT15M
        SUMMARY:ignored
        END:VALARM
        END:VEVENT
        BEGIN:VEVENT
        DTSTART:20270115T170000Z
        DTEND:20270115T180000Z
        SUMMARY:Info session with a very long title that is fol
         ded onto two lines
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()

    @Test
    fun readsASchoolCalendar() {
        val events = IcsCalendar.parse(school, zone)
        assertEquals(6, events.size)
        val reading = events[1]
        assertEquals(LocalDate(2027, 3, 1), reading.date)
        assertEquals(Frequency.Daily, reading.recurrence?.frequency)
        assertEquals(LocalDate(2027, 3, 5), reading.recurrence?.until)

        val office = events[4]
        assertEquals("Office hours, Prof. Roy", office.title)
        assertEquals("Bring questions.\nDrop in.", office.notes)
        assertEquals(LocalTime(14, 0) to LocalTime(15, 50), office.start to office.end)
        assertEquals(zone, office.timeZone)
        assertEquals(setOf(DayOfWeek.WEDNESDAY), office.recurrence?.weekdays)
        assertEquals(LocalDate(2027, 1, 27), office.recurrence?.until, "COUNT=3 ends on the third Wednesday")
        assertEquals(listOf(LocalDate(2027, 1, 13), LocalDate(2027, 1, 27)), office.dates(LocalDate(2027, 12, 31)))

        val info = events[5]
        assertEquals("Info session with a very long title that is folded onto two lines", info.title)
        assertEquals(LocalTime(12, 0), info.start, "17:00 UTC is noon in Toronto in winter")
    }

    @Test
    fun findsTheTermAndItsDaysOff() {
        val events = IcsCalendar.parse(school, zone)
        assertEquals(LocalDate(2027, 1, 11) to LocalDate(2027, 4, 30), SchoolCalendar.term(events, today = LocalDate(2026, 12, 14)))
        val off = SchoolCalendar.noClassDates(events, LocalDate(2027, 4, 30))
        assertEquals((1..5).map { LocalDate(2027, 3, it) }.toSet() + LocalDate(2027, 4, 2), off)
    }

    @Test
    fun refusesWhatIsntACalendar() {
        assertFailsWith<IllegalArgumentException> { IcsCalendar.parse("hello", zone) }
    }
}

class ScheduleImportTest {
    @Test
    fun plansWeeklyClassesForTheTerm() {
        val existing = Course("c1", "Calculus I", "MAT 101", null, archived = false, createdAt = Instant.fromEpochMilliseconds(0))
        val classes = listOf(
            ConfirmedClass("Calculus I", "MAT101", DayOfWeek.MONDAY, LocalTime(8, 30), LocalTime(10, 20), "B-204"),
            ConfirmedClass("Mechanics", "PHY 201", DayOfWeek.WEDNESDAY, LocalTime(9, 0), LocalTime(11, 0), null),
            ConfirmedClass("Mechanics lab", "PHY201", DayOfWeek.FRIDAY, LocalTime(13, 0), LocalTime(15, 0), null),
        )
        val off = setOf(LocalDate(2027, 3, 1), LocalDate(2027, 3, 3), LocalDate(2027, 1, 4))
        val plan = ScheduleImport.plan(classes, LocalDate(2027, 1, 11), LocalDate(2027, 4, 30), off, listOf(existing), null)

        assertEquals(listOf(NewCourse("Mechanics", "PHY 201")), plan.newCourses, "one new course for both PHY 201 classes")
        assertEquals(CourseRef.Existing("c1"), plan.classes[0].course, "matched by code despite the space")
        assertEquals(CourseRef.New(0), plan.classes[1].course)
        assertEquals(CourseRef.New(0), plan.classes[2].course)

        val wed = plan.classes[1].event
        assertEquals(LocalDate(2027, 1, 13), wed.date, "first Wednesday on or after the term's start")
        assertEquals(LocalDate(2027, 4, 30), wed.recurrence?.until)
        assertEquals(listOf(LocalDate(2027, 3, 1)), plan.classes[0].cancelled)
        assertEquals(listOf(LocalDate(2027, 3, 3)), plan.classes[1].cancelled)
        assertEquals(emptyList(), plan.classes[2].cancelled, "a day off before the term changes nothing")
    }
}
