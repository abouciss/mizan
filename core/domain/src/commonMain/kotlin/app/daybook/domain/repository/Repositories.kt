package app.daybook.domain.repository

import app.daybook.domain.model.Assignment
import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Grade
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.model.StudySession
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.model.Subtask
import app.daybook.domain.model.Task
import app.daybook.domain.EditScope
import app.daybook.domain.EventEdit
import app.daybook.domain.EventSnapshot
import app.daybook.domain.planEventEdit
import app.daybook.domain.planning.StudyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/*
 * Repository contracts. Presentation code depends only on these; the data module
 * supplies local (SQLite) implementations, and a synced implementation could later
 * sit behind the same contracts without touching screens.
 *
 * Conventions:
 * - observe* returns a Flow that re-emits whenever the underlying data changes.
 * - Writes are suspend functions; they validate input and throw ValidationException
 *   for data that breaks a domain rule.
 * - delete returns the removed value so callers can offer undo via restore.
 */

/** Everything needed to create a task. A [recurrence] makes it the first occurrence of a new series. */
data class NewTask(
    val title: String,
    val dueDate: LocalDate? = null,
    val priority: Priority = Priority.None,
    val dueTime: LocalTime? = null,
    val description: String? = null,
    val courseId: String? = null,
    val estimateMinutes: Int? = null,
    val recurrence: RecurrenceRule? = null,
    val tags: List<String> = emptyList(),
)

/**
 * Tasks, their subtasks and their recurrence.
 *
 * Recurring tasks: a series stores only the rule. Each occurrence is a task row
 * linked to the series with the date it was scheduled for, and at most one
 * occurrence of a series is open at a time. The next occurrence is created when the
 * open one is completed or skipped, copying its content (subtasks unchecked), and
 * the database refuses a second occurrence for the same date, so completing twice
 * or racing can never produce duplicates.
 */
interface TaskRepository {
    /** Open tasks, with subtasks and recurrence. */
    fun observeOpen(): Flow<List<Task>>

    /** The most recently completed tasks, newest first. */
    fun observeCompleted(limit: Long): Flow<List<Task>>
    fun observeCompletedCount(): Flow<Long>

    /** Tasks completed at or after [since], e.g. the start of today. */
    fun observeCompletedSince(since: Instant): Flow<List<Task>>

    /** Tasks, open or completed, due within [from]..[to] inclusive: what a calendar shows. */
    fun observeDueBetween(from: LocalDate, to: LocalDate): Flow<List<Task>>

    /**
     * Creates a task. With a recurrence, its due date becomes the rule's first date on
     * or after the given date (today if none). Throws [app.daybook.domain.ValidationException]
     * for a blank title, an estimate out of range, a time without a date, or a rule that
     * has already ended.
     */
    suspend fun add(task: NewTask): Task

    /**
     * Saves the editable content of [task]: title, description, due date and time,
     * priority, course and estimate. Completion, subtasks and recurrence have their
     * own operations. Same validation as [add].
     */
    suspend fun update(task: Task)
    suspend fun setDueDate(id: String, dueDate: LocalDate?)
    suspend fun setPriority(id: String, priority: Priority)

    /**
     * Completes or reopens a task. Completing an occurrence creates the series' next
     * occurrence, if the rule has one, and returns it. Reopening removes that next
     * occurrence again if it hasn't been touched, so "undo" leaves no trace.
     */
    suspend fun setCompleted(id: String, completed: Boolean): Task?

    /**
     * Makes a task repeat by [rule], or stop repeating when null. A new rule starts a
     * new series from this task (moving its date to the rule's first date on or after
     * it); earlier, completed occurrences keep their old series.
     */
    suspend fun setRecurrence(id: String, rule: RecurrenceRule?)

    /** Replaces an open occurrence by the series' next one, without completing it. Returns the next occurrence. */
    suspend fun skipOccurrence(id: String): Task?

    /** Deletes the task and its subtasks; deleting a series' open occurrence ends the series. */
    suspend fun delete(id: String): Task?

    /** Puts back a deleted task exactly as it was, subtasks included. */
    suspend fun restore(task: Task)

    suspend fun addSubtask(taskId: String, title: String): Subtask
    suspend fun renameSubtask(id: String, title: String)
    suspend fun setSubtaskDone(id: String, done: Boolean)
    suspend fun deleteSubtask(id: String): Subtask?
    suspend fun restoreSubtask(subtask: Subtask)
}

/** Shorthand for the common case. */
suspend fun TaskRepository.add(title: String, dueDate: LocalDate? = null, priority: Priority = Priority.None): Task =
    add(NewTask(title, dueDate, priority))

interface CourseRepository {
    /** Non-archived courses, by name. */
    fun observeActive(): Flow<List<Course>>
    fun observeAll(): Flow<List<Course>>
    fun observe(id: String): Flow<Course?>
    suspend fun add(name: String, code: String? = null, instructor: String? = null): Course
    suspend fun update(course: Course)
    suspend fun setArchived(id: String, archived: Boolean)

    /** Also deletes the course's assignments and classes; study sessions are kept, unlinked. */
    suspend fun delete(id: String)
}

interface AssignmentRepository {
    /** Unsubmitted assignments of active courses, soonest deadline first. */
    fun observeOpen(): Flow<List<Assignment>>
    fun observeForCourse(courseId: String): Flow<List<Assignment>>

    /** Assignments submitted at or after [since]. */
    fun observeSubmittedSince(since: Instant): Flow<List<Assignment>>

    /** Assignments of active courses, submitted or not, due within [from]..[to] inclusive. */
    fun observeDueBetween(from: LocalDate, to: LocalDate): Flow<List<Assignment>>
    suspend fun add(
        courseId: String,
        title: String,
        dueDate: LocalDate,
        dueTime: LocalTime? = null,
        notes: String? = null,
    ): Assignment
    suspend fun update(assignment: Assignment)
    suspend fun setSubmitted(id: String, submitted: Boolean)
    suspend fun delete(id: String): Assignment?
    suspend fun restore(assignment: Assignment)
}

/** Everything needed to create an event. A timed event without a [timeZone] is in the device's zone. */
data class NewEvent(
    val title: String,
    val kind: EventKind,
    val date: LocalDate,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val timeZone: TimeZone? = null,
    val courseId: String? = null,
    val location: String? = null,
    val notes: String? = null,
    val recurrence: RecurrenceRule? = null,
)

/** How to undo a calendar change: the events it touched as they were, and the ones it created. */
data class CalendarChange(val before: List<EventSnapshot>, val created: List<String>)

/**
 * Calendar events: classes, appointments and exams. Separate from tasks and
 * assignments; screens that show them together read each repository.
 *
 * Changes to a repeating event name the occurrence they start from and an
 * [EditScope]. Each write returns a [CalendarChange] that [revert] undoes exactly.
 */
interface CalendarRepository {
    /**
     * Every occurrence the device's user sees on a date within [from]..[to] inclusive,
     * repeating events expanded and exceptions applied, times in the device's zone.
     */
    fun observeOccurrences(from: LocalDate, to: LocalDate): Flow<List<EventOccurrence>>
    fun observeForCourse(courseId: String): Flow<List<CalendarEvent>>

    /** Creates an event; a repeating one starts on its rule's first date on or after [NewEvent.date]. */
    suspend fun add(event: NewEvent): CalendarEvent

    /** Changes [occurrence] (and, by [scope], others of its series) to [edit]. See [planEventEdit]. */
    suspend fun update(occurrence: EventOccurrence, edit: EventEdit, scope: EditScope): CalendarChange

    /** Deletes [occurrence], the following ones too, or the whole event, by [scope]. */
    suspend fun delete(occurrence: EventOccurrence, scope: EditScope): CalendarChange

    /** Puts every event a change touched back as it was, and removes events it created. */
    suspend fun revert(change: CalendarChange)

    /** Sets an exam's study estimate and priority, for the whole series. */
    suspend fun setPrep(eventId: String, minutes: Int?, priority: Priority)
}

/** What a study session is for; at most one of assignment, task or exam. */
data class StudyFor(
    val courseId: String? = null,
    val assignmentId: String? = null,
    val taskId: String? = null,
    val examEventId: String? = null,
    val examDate: LocalDate? = null,
)

/** What a grade is made of, as entered; validated by the repository. */
data class GradeInput(
    val title: String,
    val score: Double,
    val outOf: Double,
    val weight: Double,
    val classAverage: Double?,
    val date: LocalDate,
)

interface GradeRepository {
    /** A course's grades, oldest first. */
    fun observeForCourse(courseId: String): Flow<List<Grade>>
    suspend fun add(courseId: String, input: GradeInput): Grade
    suspend fun update(id: String, input: GradeInput)
    suspend fun delete(id: String): Grade?
    suspend fun restore(grade: Grade)
}

interface StudySessionRepository {
    fun observeBetween(from: LocalDate, to: LocalDate): Flow<List<StudySession>>
    fun observeForCourse(courseId: String): Flow<List<StudySession>>

    /** Logged minutes per assignment, task and exam occurrence. */
    fun observeTotals(): Flow<List<StudyTotal>>
    suspend fun plan(
        date: LocalDate,
        plannedMinutes: Int,
        start: LocalTime? = null,
        courseId: String? = null,
        assignmentId: String? = null,
        notes: String? = null,
    ): StudySession

    /** Records study that happened: a session already logged with [minutes]. */
    suspend fun logStudy(date: LocalDate, start: LocalTime?, minutes: Int, studyFor: StudyFor): StudySession
    suspend fun log(id: String, minutes: Int)
    suspend fun update(session: StudySession)
    suspend fun delete(id: String): StudySession?
}

enum class ThemePreference(val label: String) { Dark("Dark"), Light("Light"), System("System") }

interface SettingsRepository {
    val theme: Flow<ThemePreference>
    suspend fun setTheme(theme: ThemePreference)

    val studyPreferences: Flow<StudyPreferences>
    suspend fun setStudyPreferences(preferences: StudyPreferences)

    /** What greetings call the user; empty when not set. */
    val displayName: Flow<String>
    suspend fun setDisplayName(name: String)

    /**
     * A free note for [date]: how the day went, what to remember. Empty when none. Kept on
     * this device only: sync carries preferences, not these.
     */
    fun dayNote(date: LocalDate): Flow<String>

    /** Saves the note for [date]; blank text removes it. */
    suspend fun setDayNote(date: LocalDate, text: String)

    /** The study timer as [app.daybook.domain.StudyTimer.encode] left it, or null when none is running. On this device only. */
    val timerState: Flow<String?>
    suspend fun setTimerState(encoded: String?)
}

/**
 * Calendars published at a link: a school's calendar feed. Only the calendar is
 * fetched; nothing about the user is sent.
 */
interface CalendarFeeds {
    /**
     * The calendar at [url] (https, or webcal, which is fetched over https). Throws
     * [IllegalArgumentException] with a message for the user when it can't be read.
     */
    suspend fun download(url: String): String
}
