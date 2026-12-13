package app.daybook.prototypes

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.DayOfWeek.FRIDAY
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.DayOfWeek.SATURDAY
import kotlinx.datetime.DayOfWeek.THURSDAY
import kotlinx.datetime.DayOfWeek.TUESDAY
import kotlinx.datetime.DayOfWeek.WEDNESDAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/*
 * PROTOTYPE DATA. Invented for the art-direction exploration only: one student's
 * autumn term, seen on Tuesday 10 November 2026 at 10:40. It mirrors what Daybook
 * actually stores (courses, classes, events, assignments, tasks, planned and logged
 * study) so the prototypes stay honest about what the product can show.
 */

data class Course(
    val id: String,
    val code: String,
    val name: String,
    val instructor: String,
    /** Position in the course palette; each direction maps it to its own colour. */
    val colorIndex: Int,
)

enum class EventKind { Class, Lab, Section, OfficeHours, Appointment, Exam }

/** A weekly meeting of a course: the source of its class events. */
data class Meeting(
    val courseId: String,
    val kind: EventKind,
    val days: List<DayOfWeek>,
    val start: LocalTime,
    val end: LocalTime,
    val location: String,
)

/** One occurrence on the calendar. [start] null means all day. */
data class Event(
    val id: String,
    val title: String,
    val kind: EventKind,
    val courseId: String?,
    val date: LocalDate,
    val start: LocalTime?,
    val end: LocalTime?,
    val location: String?,
)

data class Assignment(
    val id: String,
    val courseId: String,
    val title: String,
    val due: LocalDateTime,
    val estimateMinutes: Int,
    val loggedMinutes: Int,
    val submitted: Boolean = false,
    val isExam: Boolean = false,
)

enum class Priority { None, Low, Medium, High }

data class Task(
    val id: String,
    val title: String,
    val courseId: String? = null,
    val due: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val priority: Priority = Priority.None,
    val estimateMinutes: Int? = null,
    val subtasksDone: Int = 0,
    val subtasksTotal: Int = 0,
    val recurring: Boolean = false,
    val done: Boolean = false,
    val notes: String? = null,
)

/** A study session the planner placed; part [part] of [parts] for that piece of work. */
data class StudySession(
    val title: String,
    val courseId: String?,
    val date: LocalDate,
    val start: LocalTime,
    val end: LocalTime,
    val part: Int,
    val parts: Int,
)

/** Study logged for a course in the week starting [weekStart] (a Monday). */
data class StudyWeek(val courseId: String, val weekStart: LocalDate, val minutes: Int)

class SampleData(
    val now: LocalDateTime,
    val termName: String,
    val termWeek: Int,
    val termWeeks: Int,
    val courses: List<Course>,
    val meetings: List<Meeting>,
    /** Every occurrence in the displayed week, classes included. */
    val events: List<Event>,
    val assignments: List<Assignment>,
    val tasks: List<Task>,
    /** Planned study for the displayed week. */
    val plan: List<StudySession>,
    /** Eight weeks of logged study per course, oldest first, ending with the current week. */
    val studyLog: List<StudyWeek>,
    /** Daily limit the planner fills to. */
    val dailyStudyLimitMinutes: Int = 240,
) {
    val today: LocalDate get() = now.date
    /** Monday of the displayed week. */
    val weekStart: LocalDate get() = today.minusDays(today.dayOfWeek.ordinal)
    val weekDays: List<LocalDate> get() = (0 until 7).map { weekStart.plusDays(it) }
    val isEmpty: Boolean get() = courses.isEmpty() && events.isEmpty() && tasks.isEmpty()

    fun course(id: String?): Course? = courses.firstOrNull { it.id == id }
    fun eventsOn(date: LocalDate): List<Event> = events.filter { it.date == date }.sortedWith(compareBy(nullsFirst()) { it.start })
    fun planOn(date: LocalDate): List<StudySession> = plan.filter { it.date == date }.sortedBy { it.start }
    val openTasks: List<Task> get() = tasks.filterNot { it.done }
    fun overdue(task: Task): Boolean = !task.done && task.due != null && task.due < today
    fun meetingsOf(courseId: String) = meetings.filter { it.courseId == courseId }
    fun assignmentsOf(courseId: String) = assignments.filter { it.courseId == courseId }.sortedBy { it.due }
    fun tasksOf(courseId: String) = tasks.filter { it.courseId == courseId }
    fun studyOf(courseId: String) = studyLog.filter { it.courseId == courseId }.sortedBy { it.weekStart }

    companion object {
        val Sample: SampleData = sample()

        /** The same moment with nothing entered yet: a first launch. */
        val Empty: SampleData = SampleData(
            now = Sample.now, termName = Sample.termName, termWeek = Sample.termWeek, termWeeks = Sample.termWeeks,
            courses = emptyList(), meetings = emptyList(), events = emptyList(), assignments = emptyList(),
            tasks = emptyList(), plan = emptyList(), studyLog = emptyList(),
        )
    }
}

fun LocalDate.plusDays(n: Int): LocalDate = plus(DatePeriod(days = n))
fun LocalDate.minusDays(n: Int): LocalDate = plus(DatePeriod(days = -n))

private fun t(h: Int, m: Int = 0) = LocalTime(h, m)

private fun sample(): SampleData {
    val today = LocalDate(2026, 11, 10) // Tuesday, week 11 of 14
    val monday = today.minusDays(1)
    fun day(offset: Int) = monday.plusDays(offset) // 0 = Mon … 6 = Sun
    fun at(offset: Int, h: Int, m: Int = 0) = LocalDateTime(day(offset), t(h, m))

    val courses = listOf(
        Course("math", "MATH 221", "Linear Algebra", "Dr. Amara Okafor", 0),
        Course("hist", "HIST 140", "Modern European History", "Prof. Lena Varga", 1),
        Course("cs", "CS 260", "Algorithms", "Dr. Martin Holm", 2),
        Course("fren", "FREN 102", "French II", "Claire Dubois", 3),
    )
    val meetings = listOf(
        Meeting("fren", EventKind.Class, listOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY), t(8, 30), t(9, 20), "Languages 2.14"),
        Meeting("math", EventKind.Class, listOf(MONDAY, WEDNESDAY, FRIDAY), t(10), t(10, 50), "Hall B 104"),
        Meeting("hist", EventKind.Class, listOf(TUESDAY, THURSDAY), t(11), t(12, 15), "Arts 210"),
        Meeting("hist", EventKind.Section, listOf(FRIDAY), t(14), t(14, 50), "Arts 008"),
        Meeting("cs", EventKind.Class, listOf(TUESDAY, THURSDAY), t(13, 30), t(14, 45), "Engineering 105"),
        Meeting("cs", EventKind.Lab, listOf(WEDNESDAY), t(15), t(16, 50), "Engineering B12"),
    )
    val classEvents = meetings.flatMap { m ->
        val course = courses.first { it.id == m.courseId }
        val title = when (m.kind) {
            EventKind.Lab -> "${course.name} lab"
            EventKind.Section -> "${course.name} discussion"
            else -> course.name
        }
        m.days.map { d -> Event("${m.courseId}-${m.kind}-$d", title, m.kind, m.courseId, day(d.ordinal), m.start, m.end, m.location) }
    }
    val otherEvents = listOf(
        Event("oh", "Office hours, Dr. Holm", EventKind.OfficeHours, "cs", day(1), t(15, 30), t(16), "Engineering 318"),
        Event("group", "Algorithms study group", EventKind.Appointment, "cs", day(2), t(18), t(19, 30), "Library, room 3"),
        Event("dentist", "Dentist", EventKind.Appointment, null, day(3), t(16, 15), t(17), "Kerr Street Dental"),
        Event("quiz", "Quiz 4", EventKind.Exam, "math", day(4), t(10), t(10, 50), "Hall B 104"),
        Event("shift", "Library shift", EventKind.Appointment, null, day(5), t(10), t(14), "Main library desk"),
        Event("reading", "Reading week begins", EventKind.Appointment, null, day(6), null, null, null),
    )

    val assignments = listOf(
        Assignment("m6", "math", "Problem set 6", at(-6, 23, 59), 240, 255, submitted = true),
        Assignment("m7", "math", "Problem set 7", LocalDateTime(day(3), t(23, 59)), 240, 90),
        Assignment("mq", "math", "Quiz 4: eigenvalues", at(4, 10), 120, 30, isExam = true),
        Assignment("m8", "math", "Problem set 8", LocalDateTime(day(10), t(23, 59)), 240, 0),
        Assignment("h1", "hist", "Source analysis: the Frankfurt Parliament", at(-11, 17), 300, 320, submitted = true),
        Assignment("h2", "hist", "Essay: the revolutions of 1848", LocalDateTime(day(7), t(17)), 600, 210),
        Assignment("hm", "hist", "Midterm examination", LocalDateTime(day(10), t(11)), 480, 60, isExam = true),
        Assignment("c4", "cs", "Lab 4: shortest paths", at(-5, 17), 180, 200, submitted = true),
        Assignment("c5", "cs", "Lab 5: minimum spanning trees", LocalDateTime(today, t(17)), 180, 150),
        Assignment("c6", "cs", "Problem set: dynamic programming", LocalDateTime(day(8), t(23, 59)), 300, 0),
        Assignment("f1", "fren", "Composition: mon quartier", at(-1, 9), 90, 95, submitted = true),
        Assignment("f2", "fren", "Oral presentation", LocalDateTime(day(9), t(8, 30)), 150, 20),
    )

    val tasks = listOf(
        Task("t1", "Email advisor about spring registration", due = today.minusDays(2), priority = Priority.High),
        Task("t2", "Finish Lab 5 write-up", "cs", today, t(17), Priority.High, 60, 2, 3),
        Task("t3", "Renew library books", due = today, dueTime = t(18)),
        Task("t4", "Review lecture notes: Gram–Schmidt", "math", today, priority = Priority.Medium, estimateMinutes = 45),
        Task("t5", "Water plants", due = today, recurring = true),
        Task("t6", "Problem set 7, questions 4–6", "math", day(3), t(23, 59), Priority.Medium, 120, 1, 3),
        Task("t7", "Vocabulary list, chapter 9", "fren", day(2), estimateMinutes = 30, done = true),
        Task("t8", "Outline essay argument", "hist", day(4), priority = Priority.High, estimateMinutes = 90, subtasksDone = 1, subtasksTotal = 4,
            notes = "Frame 1848 as a crisis of liberalism, not only nationalism. Use Sperber ch. 3."),
        Task("t9", "Read Sperber, ch. 4–5", "hist", day(3), estimateMinutes = 120),
        Task("t10", "Pick up prescription", due = today.plusDays(1)),
        Task("t11", "Book a room for the study group", "cs", day(2)),
        Task("t12", "Read about graph colouring", "cs", priority = Priority.Low),
        Task("t13", "Buy a new notebook", priority = Priority.Low),
        Task("t14", "Submit housing form", due = today, done = true),
        Task("t15", "Plan reading-week schedule", due = day(6), estimateMinutes = 30),
    )

    val plan = listOf(
        StudySession("Lab 5: minimum spanning trees", "cs", today, t(9, 30), t(10, 20), 2, 2),
        StudySession("Review lecture notes: Gram–Schmidt", "math", today, t(12, 30), t(13, 15), 1, 1),
        StudySession("Problem set 7", "math", today, t(16, 10), t(17), 1, 3),
        StudySession("Essay: the revolutions of 1848", "hist", today, t(17, 10), t(18), 1, 4),
        StudySession("Problem set 7", "math", day(2), t(12), t(12, 50), 2, 3),
        StudySession("Essay: the revolutions of 1848", "hist", day(2), t(13), t(13, 50), 2, 4),
        StudySession("Problem set 7", "math", day(3), t(9, 30), t(10, 20), 3, 3),
        StudySession("Quiz 4: eigenvalues", "math", day(3), t(14, 50), t(15, 40), 1, 2),
        StudySession("Essay: the revolutions of 1848", "hist", day(3), t(19), t(19, 50), 3, 4),
        StudySession("Quiz 4: eigenvalues", "math", day(4), t(8, 30), t(9, 20), 2, 2),
        StudySession("Essay: the revolutions of 1848", "hist", day(4), t(15, 10), t(16), 4, 4),
        StudySession("Problem set: dynamic programming", "cs", day(5), t(15), t(15, 50), 1, 3),
        StudySession("Oral presentation", "fren", day(6), t(11), t(11, 50), 1, 2),
    )

    val log = mapOf(
        "math" to listOf(180, 210, 150, 240, 200, 260, 230, 90),
        "hist" to listOf(120, 90, 200, 180, 150, 120, 240, 150),
        "cs" to listOf(240, 260, 300, 220, 280, 250, 310, 140),
        "fren" to listOf(60, 75, 45, 90, 60, 50, 80, 20),
    )
    val studyLog = log.flatMap { (id, minutes) ->
        minutes.mapIndexed { i, m -> StudyWeek(id, monday.minusDays(7 * (7 - i)), m) }
    }

    return SampleData(
        now = LocalDateTime(today, t(10, 40)),
        termName = "Autumn 2026",
        termWeek = 11,
        termWeeks = 14,
        courses = courses,
        meetings = meetings,
        events = classEvents + otherEvents,
        assignments = assignments,
        tasks = tasks,
        plan = plan,
        studyLog = studyLog,
    )
}
