package app.daybook.domain.importing

import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.repository.NewEvent
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

/** What a school calendar's event means for classes. */
enum class SchoolDay {
    /** No classes: a holiday, a break, a reading week. */
    NoClasses,
    /** Classes begin (the term's first day). */
    TermStart,
    /** Classes end (the term's last day of classes). */
    TermEnd,
    /** Anything else: an exam period, a deadline, an event to keep on the calendar. */
    Other,
}

/**
 * Reads a school calendar's events by their names, in English and French: which are
 * days without classes, and where the term's classes start and end.
 */
object SchoolCalendar {
    fun classify(title: String): SchoolDay {
        val t = fold(title)
        return when {
            TERM_END.any { it in t } -> SchoolDay.TermEnd
            TERM_START.any { it in t } -> SchoolDay.TermStart
            NO_CLASSES.any { it in t } -> SchoolDay.NoClasses
            else -> SchoolDay.Other
        }
    }

    /**
     * The term the calendar describes, for repeating classes: its first and last day of
     * classes. Either is null when the calendar doesn't say. A start or end before
     * [today] belongs to a past term and is passed over when a later one exists.
     */
    fun term(events: List<IcsEvent>, today: LocalDate): Pair<LocalDate?, LocalDate?> {
        val starts = events.filter { classify(it.title) == SchoolDay.TermStart }.map { it.date }.sorted()
        val ends = events.filter { classify(it.title) == SchoolDay.TermEnd }.map { it.date }.sorted()
        val start = starts.lastOrNull { it <= today } ?: starts.firstOrNull()
        val end = ends.firstOrNull { it >= (start ?: today) } ?: ends.lastOrNull()
        return start to end
    }

    /** Every date without classes, from the calendar's no-class events, through [through]. */
    fun noClassDates(events: List<IcsEvent>, through: LocalDate): Set<LocalDate> =
        events.filter { it.isAllDay && classify(it.title) == SchoolDay.NoClasses }
            .flatMap { it.dates(through) }
            .toSet()

    private fun fold(text: String): String = text.lowercase()
        .replace('é', 'e').replace('è', 'e').replace('ê', 'e').replace('à', 'a').replace('â', 'a').replace('ç', 'c').replace('ô', 'o').replace('û', 'u')

    private val NO_CLASSES = listOf(
        "holiday", "no class", "no school", "reading week", "study week", "break", "recess", "closed", "closure",
        "thanksgiving", "labour day", "labor day", "victoria day", "good friday", "easter", "christmas", "new year",
        "remembrance day", "family day", "independence day", "memorial day",
        "conge", "ferie", "relache", "pas de cours", "aucun cours", "fermeture", "ferme", "semaine de lecture",
        "journee pedagogique", "action de grace", "fete", "paques", "noel", "jour de l'an", "journee nationale des patriotes",
        "saint-jean", "st-jean",
    )
    private val TERM_START = listOf(
        "first day of class", "classes begin", "classes start", "start of classes", "beginning of classes", "term begins",
        "semester begins", "first day of term", "first day of semester", "debut des cours", "premier jour de cours",
        "debut de la session", "debut de session", "rentree",
    )
    private val TERM_END = listOf(
        "last day of class", "classes end", "end of classes", "term ends", "semester ends", "last day of term",
        "last day of semester", "fin des cours", "dernier jour de cours", "fin de la session", "fin de session",
    )
}

/** A class as the user confirmed it in the review. */
data class ConfirmedClass(
    val title: String,
    val code: String?,
    val day: DayOfWeek,
    val start: LocalTime,
    val end: LocalTime,
    val location: String?,
)

/** A course to create because no existing one matches a class. */
data class NewCourse(val name: String, val code: String?)

/** The course a class is filed under: one that exists, or one of the plan's [ScheduleImportPlan.newCourses]. */
sealed interface CourseRef {
    data class Existing(val id: String) : CourseRef
    data class New(val index: Int) : CourseRef
}

/**
 * One weekly class to create: [event] has no course yet; [course] says which it joins.
 * [cancelled] are its meetings that fall on days without classes.
 */
data class PlannedClass(val event: NewEvent, val course: CourseRef, val cancelled: List<LocalDate>)

/**
 * What importing a schedule saves: courses to create, and a weekly class for each
 * confirmed class, its first meeting on or after the term's start, repeating until its
 * end, with the meetings on days without classes to cancel.
 */
data class ScheduleImportPlan(val newCourses: List<NewCourse>, val classes: List<PlannedClass>)

object ScheduleImport {
    /**
     * Plans the import. Classes are matched to existing courses by code, then by name,
     * ignoring case and spacing; classes sharing a code or name share one new course.
     */
    fun plan(
        classes: List<ConfirmedClass>,
        termStart: LocalDate,
        termEnd: LocalDate,
        noClassDates: Set<LocalDate>,
        courses: List<Course>,
        timeZone: TimeZone?,
    ): ScheduleImportPlan {
        require(termEnd >= termStart) { "The term ends before it starts." }
        val newCourses = linkedMapOf<String, NewCourse>()
        val planned = classes.map { c ->
            val existing = courses.firstOrNull { course -> c.code != null && course.code != null && key(course.code) == key(c.code) }
                ?: courses.firstOrNull { course -> key(course.name) == key(c.title) }
            val owner: CourseRef = if (existing != null) CourseRef.Existing(existing.id) else {
                val k = key(c.code ?: c.title)
                newCourses.getOrPut(k) { NewCourse(c.title, c.code) }
                CourseRef.New(newCourses.keys.indexOf(k))
            }
            val first = firstOnOrAfter(termStart, c.day)
            val event = NewEvent(
                title = c.title,
                kind = EventKind.Class,
                date = first,
                start = c.start,
                end = c.end,
                timeZone = timeZone,
                location = c.location,
                recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(c.day), until = termEnd),
            )
            val cancelled = noClassDates.filter { it >= first && it <= termEnd && it.dayOfWeek == c.day }.sorted()
            PlannedClass(event, owner, cancelled)
        }
        return ScheduleImportPlan(newCourses.values.toList(), planned)
    }

    fun firstOnOrAfter(date: LocalDate, day: DayOfWeek): LocalDate {
        var d = date
        while (d.dayOfWeek != day) d = d.plus(1, DateTimeUnit.DAY)
        return d
    }

    private fun key(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }
}
