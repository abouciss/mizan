package app.daybook.feature.importing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.daybook.domain.EditScope
import app.daybook.domain.formatEditableDate
import app.daybook.domain.formatTimeRange
import app.daybook.domain.importing.ConfirmedClass
import app.daybook.domain.importing.CourseRef
import app.daybook.domain.importing.IcsCalendar
import app.daybook.domain.importing.IcsEvent
import app.daybook.domain.importing.ScheduleImport
import app.daybook.domain.importing.ScheduleClass
import app.daybook.domain.importing.ScheduleReader
import app.daybook.domain.importing.SchoolCalendar
import app.daybook.domain.importing.SchoolDay
import app.daybook.domain.model.EventKind
import app.daybook.domain.parseDate
import app.daybook.domain.parseTimeRange
import app.daybook.domain.repository.CalendarFeeds
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.NewEvent
import app.daybook.platform.FileKind
import app.daybook.platform.ImportException
import app.daybook.platform.Importer
import app.daybook.platform.PickSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** A class in the review, as the user is editing it. Times and the day are text until saved. */
data class ClassDraft(
    val id: Int,
    val include: Boolean,
    val title: String,
    val code: String,
    val day: DayOfWeek,
    val times: String,
    val location: String,
    /** The times were measured from the grid, not read: worth a look. */
    val unsure: Boolean,
)

/** An event from a school calendar, in the review. */
data class CalendarDraft(val id: Int, val include: Boolean, val event: IcsEvent, val meaning: SchoolDay)

sealed interface ImportStep {
    /** Choosing what to import. */
    data object Choose : ImportStep
    data class Working(val what: String) : ImportStep
    /** Checking the classes read from a schedule. */
    data object ReviewSchedule : ImportStep
    /** Checking the events read from a school calendar. */
    data object ReviewCalendar : ImportStep
    data class Done(val summary: String) : ImportStep
}

data class ImportUiState(
    val step: ImportStep = ImportStep.Choose,
    val canReadDocuments: Boolean = Importer.canReadDocuments,
    val classes: List<ClassDraft> = emptyList(),
    val termStart: String = "",
    val termEnd: String = "",
    /** Where the term dates came from, said under them. */
    val termSource: String? = null,
    val calendar: List<CalendarDraft> = emptyList(),
    val link: String = "",
    val error: String? = null,
) {
    val includedClasses: Int get() = classes.count { it.include }
    val includedEvents: Int get() = calendar.count { it.include }
}

/**
 * Importing a student's life into the calendar: a class schedule read from a screenshot
 * or PDF on the device, and a school calendar from a file or link.
 *
 * Nothing is saved until the user has reviewed it. A schedule becomes weekly classes for
 * the term, filed under courses (existing ones matched by code or name, new ones made);
 * the school calendar's days without classes cancel the classes that fall on them,
 * whichever of the two is imported first, so the planner's free time is the real one.
 */
class ImportViewModel(
    private val courses: CourseRepository,
    private val calendar: CalendarRepository,
    private val feeds: CalendarFeeds,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : ViewModel() {
    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    private fun today(): LocalDate = clock.todayIn(timeZone)

    // region Schedule

    fun pickSchedule(source: PickSource) = work("Reading your schedule…") {
        val file = Importer.pick(source, setOf(FileKind.Image, FileKind.Pdf)) ?: return@work back()
        reviewSchedule(ScheduleReader.read(Importer.recognize(file)))
    }

    /** Puts classes read from a schedule up for review. */
    internal suspend fun reviewSchedule(classes: List<ScheduleClass>) {
        if (classes.isEmpty()) {
            fail("No classes found. A screenshot of the week view, with days across the top, reads best.")
            return
        }
        val (start, end, source) = termGuess()
        _state.update { s ->
            s.copy(
                step = ImportStep.ReviewSchedule,
                classes = classes.mapIndexed { i, c ->
                    ClassDraft(i, true, c.title, c.code.orEmpty(), c.day, formatTimeRange(c.start, c.end), c.location.orEmpty(), c.timesFromLayout)
                },
                termStart = start?.let(::formatEditableDate).orEmpty(),
                termEnd = end?.let(::formatEditableDate).orEmpty(),
                termSource = source,
                error = null,
            )
        }
    }

    /** Reviews [classes] as if read from a file: for tests, and for reading done elsewhere. */
    internal fun review(classes: List<ScheduleClass>) = work("Reading your schedule…") { reviewSchedule(classes) }

    fun editClass(draft: ClassDraft) = _state.update { s -> s.copy(classes = s.classes.map { if (it.id == draft.id) draft else it }) }

    fun setTerm(start: String? = null, end: String? = null) = _state.update { s ->
        s.copy(termStart = start ?: s.termStart, termEnd = end ?: s.termEnd, termSource = null)
    }

    fun saveSchedule() = work("Adding your classes…") {
        val s = _state.value
        val today = today()
        val start = parseDate(s.termStart, today) ?: return@work fail("When do classes start? e.g. 12 jan")
        val end = parseDate(s.termEnd, today) ?: return@work fail("When do classes end? e.g. 30 apr")
        if (end < start) return@work fail("The term ends before it starts.")
        val confirmed = s.classes.filter { it.include }.map { d ->
            val range = parseTimeRange(d.times)
            val times = range?.end?.let { range.start to it }
                ?: return@work fail("“${d.title.ifBlank { "A class" }}” needs a start and an end, like 8:30–10:20.")
            if (d.title.isBlank()) return@work fail("Every class needs a name.")
            ConfirmedClass(d.title.trim(), d.code.trim().ifEmpty { null }, d.day, times.first, times.second, d.location.trim().ifEmpty { null })
        }
        if (confirmed.isEmpty()) return@work fail("Choose at least one class.")

        val existingCourses = courses.observeAll().first().filterNot { it.archived }
        val offDays = existingNoClassDates(start, end)
        val plan = ScheduleImport.plan(confirmed, start, end, offDays, existingCourses, timeZone)
        val made = plan.newCourses.map { courses.add(it.name, it.code) }
        var cancelled = 0
        for (planned in plan.classes) {
            val courseId = when (val ref = planned.course) {
                is CourseRef.Existing -> ref.id
                is CourseRef.New -> made[ref.index].id
            }
            val event = calendar.add(planned.event.copy(courseId = courseId))
            cancelled += cancelOn(event.id, planned.cancelled.toSet())
        }
        val summary = buildString {
            append("Added ${confirmed.size} ${if (confirmed.size == 1) "class" else "classes"}")
            if (made.isNotEmpty()) append(" and ${made.size} new ${if (made.size == 1) "course" else "courses"}")
            append(", every week until ${formatEditableDate(end)}.")
            if (cancelled > 0) append(" $cancelled ${if (cancelled == 1) "meeting falls" else "meetings fall"} on days without classes and won't show.")
        }
        _state.update { it.copy(step = ImportStep.Done(summary), error = null) }
    }

    /**
     * The term to repeat classes over: from the school calendar's events already in the
     * calendar if it has them, otherwise from today for fifteen weeks, for the user to set.
     */
    private suspend fun termGuess(): Triple<LocalDate?, LocalDate?, String?> {
        val today = today()
        val events = schoolDays(today.minus(200, DateTimeUnit.DAY), today.plus(400, DateTimeUnit.DAY))
        val starts = events.filter { it.second == SchoolDay.TermStart }.map { it.first }.sorted()
        val ends = events.filter { it.second == SchoolDay.TermEnd }.map { it.first }.sorted()
        val start = starts.lastOrNull { it <= today } ?: starts.firstOrNull()
        val end = ends.firstOrNull { it >= (start ?: today) }
        return if (start != null && end != null) Triple(maxOf(start, today), end, "From your school calendar.")
        else Triple(today, today.plus(15 * 7, DateTimeUnit.DAY), "Set the term's first and last day of classes.")
    }

    /** Dates the calendar already marks as having no classes (a school calendar imported before). */
    private suspend fun existingNoClassDates(from: LocalDate, to: LocalDate): Set<LocalDate> =
        schoolDays(from, to).filter { it.second == SchoolDay.NoClasses }.map { it.first }.toSet()

    private suspend fun schoolDays(from: LocalDate, to: LocalDate): List<Pair<LocalDate, SchoolDay>> =
        calendar.observeOccurrences(from, to).first()
            .filter { it.isAllDay }
            .map { it.date to SchoolCalendar.classify(it.title) }

    // endregion

    // region School calendar

    fun setLink(text: String) = _state.update { it.copy(link = text, error = null) }

    fun pickCalendar() = work("Reading the calendar…") {
        val file = Importer.pick(PickSource.Files, setOf(FileKind.Calendar)) ?: return@work back()
        reviewCalendar(file.bytes.decodeToString())
    }

    fun fetchCalendar() = work("Fetching the calendar…") {
        reviewCalendar(feeds.download(_state.value.link))
    }

    private suspend fun reviewCalendar(text: String) {
        val events = IcsCalendar.parse(text, timeZone)
        val today = today()
        // What's already in the calendar isn't offered twice.
        val existing = calendar.observeOccurrences(today.minus(400, DateTimeUnit.DAY), today.plus(500, DateTimeUnit.DAY)).first()
            .map { Triple(it.title.lowercase(), it.slot.date, it.slot.start) }.toSet()
        val fresh = events.filter { e ->
            Triple(e.title.lowercase(), e.date, e.start) !in existing && (e.recurrence?.until ?: e.date) >= today.minus(30, DateTimeUnit.DAY)
        }
        if (fresh.isEmpty()) {
            fail(if (events.isEmpty()) "That calendar has no events." else "Everything in that calendar is already here, or already past.")
            return
        }
        _state.update { s ->
            s.copy(
                step = ImportStep.ReviewCalendar,
                calendar = fresh.mapIndexed { i, e -> CalendarDraft(i, true, e, SchoolCalendar.classify(e.title)) },
                error = null,
            )
        }
    }

    fun toggleEvent(id: Int) = _state.update { s -> s.copy(calendar = s.calendar.map { if (it.id == id) it.copy(include = !it.include) else it }) }

    fun toggleAllEvents(include: Boolean) = _state.update { s -> s.copy(calendar = s.calendar.map { it.copy(include = include) }) }

    fun saveCalendar() = work("Adding the calendar…") {
        val chosen = _state.value.calendar.filter { it.include }
        if (chosen.isEmpty()) return@work fail("Choose at least one event.")
        for (draft in chosen) {
            val e = draft.event
            val made = calendar.add(
                NewEvent(
                    title = e.title,
                    kind = EventKind.Appointment,
                    date = e.date,
                    start = e.start,
                    end = e.end,
                    timeZone = e.timeZone,
                    location = e.location,
                    notes = e.notes,
                    recurrence = e.recurrence,
                ),
            )
            if (e.exceptDates.isNotEmpty()) cancelOn(made.id, e.exceptDates)
        }
        // Days without classes cancel the classes already in the calendar on them.
        val last = chosen.maxOf { it.event.recurrence?.until ?: it.event.date }
        val offDays = SchoolCalendar.noClassDates(chosen.map { it.event }, last)
        val cancelled = if (offDays.isEmpty()) 0 else cancelClassesOn(offDays)
        val summary = buildString {
            append("Added ${chosen.size} ${if (chosen.size == 1) "event" else "events"}.")
            if (offDays.isNotEmpty()) append(" ${offDays.size} ${if (offDays.size == 1) "day" else "days"} without classes")
            if (cancelled > 0) append(": $cancelled ${if (cancelled == 1) "class" else "classes"} on them won't show.")
            else if (offDays.isNotEmpty()) append(" will clear any classes you add for the term.")
        }
        _state.update { it.copy(step = ImportStep.Done(summary), error = null) }
    }

    // endregion

    /** Cancels the occurrences of [eventId] on [dates]; how many there were. */
    private suspend fun cancelOn(eventId: String, dates: Set<LocalDate>): Int {
        if (dates.isEmpty()) return 0
        val occurrences = calendar.observeOccurrences(dates.min(), dates.max()).first()
            .filter { it.event.id == eventId && it.occurrenceDate in dates }
        occurrences.forEach { calendar.delete(it, EditScope.This) }
        return occurrences.size
    }

    /** Cancels every class meeting on [dates]; how many there were. */
    private suspend fun cancelClassesOn(dates: Set<LocalDate>): Int {
        val occurrences = calendar.observeOccurrences(dates.min(), dates.max()).first()
            .filter { it.kind == EventKind.Class && it.date in dates }
        occurrences.forEach { calendar.delete(it, EditScope.This) }
        return occurrences.size
    }

    fun back() = _state.update { it.copy(step = ImportStep.Choose, error = null) }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** A failure while working returns to the step the work started from, with the reason. */
    private fun fail(message: String) = _state.update { s ->
        s.copy(step = if (s.step is ImportStep.Working) returnStep else s.step, error = message)
    }

    /** Where to return when work fails: the step it started from. */
    private var returnStep: ImportStep = ImportStep.Choose

    private fun work(what: String, block: suspend () -> Unit) {
        val from = _state.value.step
        if (from is ImportStep.Working) return
        returnStep = from
        _state.update { it.copy(step = ImportStep.Working(what), error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                fail(e.message ?: "Couldn't read that file.")
            } catch (e: IllegalArgumentException) {
                fail(e.message ?: "Couldn't read that.")
            } catch (e: Exception) {
                fail("Something went wrong: ${e.message ?: "please try again"}.")
            }
            if (_state.value.step is ImportStep.Working) _state.update { it.copy(step = returnStep) }
        }
    }
}
