package app.daybook.domain.planning

import app.daybook.domain.MinutesPerDay
import app.daybook.domain.minutesOfDay
import app.daybook.domain.requireValid
import app.daybook.domain.model.Priority
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/*
 * The study planner: spreads the work left on exams, assignments and tasks over the
 * user's free study time, before each deadline. Pure and deterministic: the same input
 * always gives the same plan, whatever order the items and events arrive in.
 *
 * Time is civil time in the viewer's zone: callers convert events to local date-times
 * first. Internally a moment is a minute index (epoch day × 1440 + minute of day) and
 * everything is placed on a 5-minute grid.
 *
 * How a plan is made:
 * 1. Free slots: the study hours of each day from now to the last deadline, minus every
 *    busy time widened by the event buffer. Pieces shorter than a minimum session are
 *    dropped.
 * 2. Ranking by importance: priority, then deadline, then kind (exam, assignment, task),
 *    then the larger job. The ranking only matters when not everything fits.
 * 3. Admission: items are added in rank order. After each one the whole set is placed
 *    again; if it no longer fits, the newcomer gets the largest amount that still lets
 *    everything ranked above it finish, so a lower-ranked item never takes time a
 *    higher-ranked one needs.
 * 4. Placement: walk the free slots in time order; at each point start a session for
 *    the admitted item with the earliest deadline (EDF). Sessions are the preferred
 *    length, separated by breaks, within the daily limit, and one item gets at most its
 *    own daily limit so large jobs spread over several days. That spread is lifted, for
 *    that item only, when it would otherwise miss its deadline.
 */

/** Placement grid, in minutes. */
const val PlanStep = 5

/** What a piece of work is. Order breaks ties in the ranking: exams first. */
enum class WorkKind(val label: String) { Exam("Exam"), Assignment("Assignment"), Task("Task") }

/**
 * Something to study for or work on.
 *
 * @param id unique among the items of one plan
 * @param deadline when the work must be finished: an exam's start, an assignment's due
 *   time, or the end of its due day (midnight that follows)
 * @param estimateMinutes the whole job, as estimated; null means not estimated, which
 *   the planner reports instead of guessing
 * @param doneMinutes already studied (logged), deducted from the estimate
 */
data class WorkItem(
    val id: String,
    val title: String,
    val kind: WorkKind,
    val deadline: LocalDateTime,
    val estimateMinutes: Int?,
    val priority: Priority = Priority.None,
    val doneMinutes: Int = 0,
    val courseId: String? = null,
) {
    val remainingMinutes: Int get() = ((estimateMinutes ?: 0) - doneMinutes).coerceAtLeast(0)
}

/** Part of a day available for study, in minutes after midnight; [endMinute] may be 1440. */
data class StudyWindow(val startMinute: Int, val endMinute: Int) {
    init {
        require(startMinute in 0 until MinutesPerDay && endMinute in 1..MinutesPerDay && endMinute > startMinute) {
            "Study window must be within a day and end after it starts."
        }
    }

    companion object {
        /** [end] null or 00:00 means midnight at the end of the day. */
        fun of(start: LocalTime, end: LocalTime?): StudyWindow {
            val e = end?.minutesOfDay()?.takeIf { it > 0 } ?: MinutesPerDay
            return StudyWindow(start.minutesOfDay(), e)
        }
    }
}

/** 09:00–21:00 every day: wide hours, kept in check by the daily limit. */
val DefaultStudyHours: Map<DayOfWeek, List<StudyWindow>> =
    DayOfWeek.entries.associateWith { listOf(StudyWindow(9 * 60, 21 * 60)) }

/**
 * How the user likes to study.
 *
 * @param hours when study is possible, per weekday; a missing day has no study time
 * @param sessionMinutes preferred session length; the longest a session normally gets
 * @param minSessionMinutes shortest worthwhile session; free time shorter is not used
 * @param breakMinutes rest between two study sessions
 * @param eventBufferMinutes kept free before and after every event, for travel or rest
 * @param dailyLimitMinutes most study in a day, logged study included
 * @param itemDailyLimitMinutes most one item gets in a day, so large jobs are spread
 */
data class StudyPreferences(
    val hours: Map<DayOfWeek, List<StudyWindow>> = DefaultStudyHours,
    val sessionMinutes: Int = 50,
    val minSessionMinutes: Int = 25,
    val breakMinutes: Int = 10,
    val eventBufferMinutes: Int = 10,
    val dailyLimitMinutes: Int = 240,
    val itemDailyLimitMinutes: Int = 120,
)

/** Time already taken: an event, or a study session that was fixed by hand. */
data class BusyTime(val start: LocalDateTime, val end: LocalDateTime, val title: String)

/**
 * @param now planning starts here, rounded up to the grid
 * @param studiedMinutes minutes already studied on a date; they count toward that day's limit
 * @param maxHorizonDays the plan never reaches further than this many days ahead
 */
data class PlanningInput(
    val now: LocalDateTime,
    val items: List<WorkItem>,
    val busy: List<BusyTime> = emptyList(),
    val preferences: StudyPreferences = StudyPreferences(),
    val studiedMinutes: Map<LocalDate, Int> = emptyMap(),
    val maxHorizonDays: Int = 120,
)

data class PlannedSession(
    val itemId: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    /** 1-based position among this item's sessions, and their count. */
    val part: Int,
    val parts: Int,
) {
    val minutes: Int get() = (end.toMinute() - start.toMinute()).toInt()
    val key: String get() = "$itemId@$start"
}

data class FreeSlot(val start: LocalDateTime, val end: LocalDateTime) {
    val minutes: Int get() = (end.toMinute() - start.toMinute()).toInt()
}

enum class PlanStatus {
    /** Every minute left is planned before the deadline. */
    Planned,

    /** Some of it fits; [ItemPlan.shortMinutes] does not. */
    Partial,

    /** Nothing fits before the deadline. */
    NotPlanned,
    Overdue,
    NoEstimate,

    /** The logged time covers the estimate. */
    Done,
}

/**
 * What the planner did with one item, and the facts behind it.
 *
 * @param rank 1-based place in the importance ranking; null when the item wasn't planned
 *   at all (overdue, not estimated, done)
 * @param freeBeforeDeadline free study time from now to the deadline
 * @param usableBeforeDeadline the part of it the daily limit allows (logged study included)
 * @param takenBy minutes of that time given to each item ranked higher, by id
 * @param spreadLifted the item needed more than its daily limit on some day to finish in time
 */
data class ItemPlan(
    val item: WorkItem,
    val status: PlanStatus,
    val rank: Int?,
    val sessions: List<PlannedSession>,
    val shortMinutes: Int,
    val freeBeforeDeadline: Int,
    val usableBeforeDeadline: Int,
    val takenBy: Map<String, Int>,
    val spreadLifted: Boolean,
) {
    val plannedMinutes: Int get() = sessions.sumOf { it.minutes }
}

data class StudyPlan(
    val from: LocalDateTime,
    /** End of the planned period: the last deadline considered; null when nothing is planned. */
    val until: LocalDateTime?,
    val preferences: StudyPreferences,
    val slots: List<FreeSlot>,
    /** Every session, in time order. */
    val sessions: List<PlannedSession>,
    /** Ranked items first, in rank order; then the rest by deadline. */
    val items: List<ItemPlan>,
) {
    val freeMinutes: Int get() = slots.sumOf { it.minutes }
    val neededMinutes: Int get() = items.filter { it.rank != null }.sumOf { roundUp(it.item.remainingMinutes) }
    val plannedMinutes: Int get() = sessions.sumOf { it.minutes }
    val shortMinutes: Int get() = items.sumOf { it.shortMinutes }
    val fitsEverything: Boolean get() = items.none { it.status == PlanStatus.Partial || it.status == PlanStatus.NotPlanned }
    fun item(id: String): ItemPlan? = items.firstOrNull { it.item.id == id }
}

/** Importance: higher priority, then sooner deadline, then exams before assignments before tasks, then the larger job. */
val ImportanceOrder: Comparator<WorkItem> =
    compareByDescending<WorkItem> { it.priority.level }
        .thenBy { it.deadline }
        .thenBy { it.kind.ordinal }
        .thenByDescending { it.remainingMinutes }
        .thenBy { it.id }

fun planStudy(input: PlanningInput): StudyPlan {
    val prefs = input.preferences.normalized()
    val from = roundUp(input.now.toMinute())
    val horizonCap = (input.now.date.toEpochDays() + input.maxHorizonDays + 1) * MinutesPerDay

    val unranked = mutableListOf<ItemPlan>()
    val eligible = mutableListOf<WorkItem>()
    for (item in input.items.distinctBy { it.id }) {
        val status = when {
            item.estimateMinutes == null -> PlanStatus.NoEstimate
            item.remainingMinutes == 0 -> PlanStatus.Done
            item.deadline.toMinute() <= from -> PlanStatus.Overdue
            else -> null
        }
        if (status == null) eligible += item else unranked += ItemPlan(item, status, null, emptyList(), 0, 0, 0, emptyMap(), false)
    }

    val ranked = eligible.sortedWith(ImportanceOrder)
    val deadlines = ranked.associate { it.id to minOf(it.deadline.toMinute(), horizonCap) }
    val until = deadlines.values.maxOrNull()
    val slots = if (until == null) emptyList() else freeSlots(from, until, prefs, input.busy)
    val studied = input.studiedMinutes.mapKeys { it.key.toEpochDays() }
    val placer = Placer(ranked, deadlines, slots, prefs, studied)

    // Admission, in rank order: each item gets what fits without costing anyone above it.
    val targets = LinkedHashMap<String, Int>()
    var settled = placer.settle(targets, emptySet())
    for (item in ranked) {
        val need = roundUp(item.remainingMinutes)
        targets[item.id] = need
        val attempt = placer.settle(targets, settled.lifted)
        if (attempt.meets(targets)) {
            settled = attempt
            continue
        }
        var low = 0
        var high = need / PlanStep - 1
        var best = 0
        var bestAttempt: Placement? = null
        while (low <= high) {
            val mid = (low + high) / 2
            targets[item.id] = mid * PlanStep
            val trial = placer.settle(targets, settled.lifted)
            if (trial.meets(targets)) {
                best = mid
                bestAttempt = trial
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        targets[item.id] = best * PlanStep
        settled = bestAttempt ?: placer.settle(targets, settled.lifted)
    }

    val sessions = settled.sessions.sortedWith(compareBy({ it.start }, { it.itemId }))
    val byItem = sessions.groupBy { it.itemId }
    val numbered = byItem.mapValues { (_, list) ->
        list.mapIndexed { i, s -> s.copy(part = i + 1, parts = list.size) }
    }

    val rankedPlans = ranked.mapIndexed { index, item ->
        val mine = numbered[item.id].orEmpty()
        val placed = mine.sumOf { it.minutes }
        val short = (roundUp(item.remainingMinutes) - placed).coerceAtLeast(0)
        val deadline = deadlines.getValue(item.id)
        val higher = ranked.subList(0, index).map { it.id }.toSet()
        val takenBy = sessions.filter { it.itemId in higher && it.end.toMinute() <= deadline }
            .groupBy { it.itemId }.mapValues { (_, s) -> s.sumOf { it.minutes } }
        ItemPlan(
            item = item,
            status = when {
                short == 0 -> PlanStatus.Planned
                placed == 0 -> PlanStatus.NotPlanned
                else -> PlanStatus.Partial
            },
            rank = index + 1,
            sessions = mine,
            shortMinutes = short,
            freeBeforeDeadline = slots.sumOf { overlap(it.start.toMinute(), it.end.toMinute(), from, deadline) },
            usableBeforeDeadline = slots
                .groupBy { floorDiv(it.start.toMinute(), MinutesPerDay) }
                .entries.sumOf { (day, daySlots) ->
                    val free = daySlots.sumOf { overlap(it.start.toMinute(), it.end.toMinute(), from, deadline) }
                    minOf(free, (prefs.dailyLimitMinutes - (studied[day] ?: 0)).coerceAtLeast(0))
                },
            takenBy = takenBy,
            spreadLifted = item.id in settled.lifted,
        )
    }
    val rest = unranked.sortedWith(compareBy({ it.item.deadline }, { it.item.id }))

    return StudyPlan(
        from = from.toLocalDateTime(),
        until = until?.toLocalDateTime(),
        preferences = prefs,
        slots = slots,
        sessions = numbered.values.flatten().sortedWith(compareBy({ it.start }, { it.itemId })),
        items = rankedPlans + rest,
    )
}

/** Rejects preferences a person could not have meant; shown as field errors. */
fun validateStudyPreferences(p: StudyPreferences) {
    requireValid(p.sessionMinutes in 15..240) { "Sessions must be 15 minutes to 4 hours." }
    requireValid(p.minSessionMinutes in PlanStep..p.sessionMinutes) { "The shortest session can't be longer than a session." }
    requireValid(p.breakMinutes in 0..120) { "Breaks must be 2 hours or less." }
    requireValid(p.eventBufferMinutes in 0..120) { "The gap around events must be 2 hours or less." }
    requireValid(p.dailyLimitMinutes in 0..MinutesPerDay) { "The daily limit must be within a day." }
    requireValid(p.itemDailyLimitMinutes >= p.minSessionMinutes) { "One item's daily limit must fit at least the shortest session." }
}

/** Clamps preferences into a range the planner can work with, on the 5-minute grid. */
fun StudyPreferences.normalized(): StudyPreferences {
    val session = roundDown(sessionMinutes).coerceIn(15, 240)
    val min = roundDown(minSessionMinutes).coerceIn(PlanStep, session)
    return copy(
        sessionMinutes = session,
        minSessionMinutes = min,
        breakMinutes = roundDown(breakMinutes).coerceIn(0, 120),
        eventBufferMinutes = roundDown(eventBufferMinutes).coerceIn(0, 120),
        dailyLimitMinutes = roundDown(dailyLimitMinutes).coerceIn(0, MinutesPerDay),
        itemDailyLimitMinutes = roundDown(itemDailyLimitMinutes).coerceIn(min, MinutesPerDay),
    )
}

/**
 * Free study time in [from, until): each day's study windows, minus busy times widened by
 * the event buffer, cut to the grid. Pieces shorter than a minimum session are dropped.
 */
internal fun freeSlots(from: Long, until: Long, prefs: StudyPreferences, busy: List<BusyTime>): List<FreeSlot> {
    if (until <= from) return emptyList()
    val blocked = busy.map { (it.start.toMinute() - prefs.eventBufferMinutes) to (it.end.toMinute() + prefs.eventBufferMinutes) }
        .filter { it.second > it.first }
        .sortedBy { it.first }
    val result = mutableListOf<FreeSlot>()
    for (day in floorDiv(from, MinutesPerDay)..floorDiv(until - 1, MinutesPerDay)) {
        val dayOfWeek = LocalDate.fromEpochDays(day).dayOfWeek
        val windows = mergeWindows(prefs.hours[dayOfWeek].orEmpty())
        for ((ws, we) in windows) {
            var pieces = listOf(maxOf(from, day * MinutesPerDay + ws) to minOf(until, day * MinutesPerDay + we))
            pieces = pieces.filter { it.second > it.first }
            for ((bs, be) in blocked) {
                if (pieces.isEmpty()) break
                pieces = pieces.flatMap { (s, e) ->
                    if (be <= s || bs >= e) listOf(s to e) else listOf(s to bs, be to e).filter { it.second > it.first }
                }
            }
            for ((s, e) in pieces) {
                val start = roundUp(s)
                val end = roundDown(e)
                if (end - start >= prefs.minSessionMinutes) result += FreeSlot(start.toLocalDateTime(), end.toLocalDateTime())
            }
        }
    }
    return result
}

private fun mergeWindows(windows: List<StudyWindow>): List<Pair<Int, Int>> {
    val merged = mutableListOf<Pair<Int, Int>>()
    for (w in windows.sortedBy { it.startMinute }) {
        val last = merged.lastOrNull()
        if (last != null && w.startMinute <= last.second) merged[merged.lastIndex] = last.first to maxOf(last.second, w.endMinute)
        else merged += w.startMinute to w.endMinute
    }
    return merged
}

/** One placement run: sessions, and the items whose daily spread was lifted. */
internal class Placement(val sessions: List<PlannedSession>, val placed: Map<String, Int>, val lifted: Set<String>) {
    fun meets(targets: Map<String, Int>): Boolean = targets.all { (id, want) -> (placed[id] ?: 0) >= want }
}

/** Earliest-deadline-first placement over fixed free slots. */
internal class Placer(
    items: List<WorkItem>,
    private val deadlines: Map<String, Long>,
    private val slots: List<FreeSlot>,
    private val prefs: StudyPreferences,
    private val studied: Map<Long, Int>,
) {
    private val order = items.sortedWith(
        compareBy<WorkItem> { deadlines.getValue(it.id) }
            .thenByDescending { it.priority.level }
            .thenBy { it.kind.ordinal }
            .thenBy { it.id },
    )

    /** Places [targets]; any item that falls short gets its daily spread lifted and everything is placed again. */
    fun settle(targets: Map<String, Int>, lifted: Set<String>): Placement {
        var spread = lifted
        while (true) {
            val run = place(targets, spread)
            val short = targets.filter { (id, want) -> (run.placed[id] ?: 0) < want && id !in spread }.keys
            if (short.isEmpty()) return run
            spread = spread + short
        }
    }

    private fun place(targets: Map<String, Int>, lifted: Set<String>): Placement {
        val left = targets.filterValues { it > 0 }.toMutableMap()
        val dayUsed = studied.toMutableMap()
        val itemDayUsed = HashMap<Pair<String, Long>, Int>()
        val lastEnd = HashMap<Long, Long>()
        val sessions = mutableListOf<PlannedSession>()
        for (slot in slots) {
            val slotStart = slot.start.toMinute()
            val slotEnd = slot.end.toMinute()
            val day = floorDiv(slotStart, MinutesPerDay)
            // A break follows every session, even when the next one is in a later slot.
            var t = maxOf(slotStart, lastEnd[day]?.plus(prefs.breakMinutes) ?: slotStart)
            while (left.isNotEmpty()) {
                val room = (slotEnd - t).toInt()
                val dayLeft = roundDown(prefs.dailyLimitMinutes - (dayUsed[day] ?: 0))
                if (room < PlanStep || dayLeft < PlanStep) break
                var chosen: Pair<WorkItem, Int>? = null
                for (item in order) {
                    val remaining = left[item.id] ?: continue
                    val itemLeft = if (item.id in lifted) Int.MAX_VALUE
                    else roundDown(prefs.itemDailyLimitMinutes - (itemDayUsed[item.id to day] ?: 0))
                    val untilDeadline = roundDown((deadlines.getValue(item.id) - t).coerceIn(0, MinutesPerDay.toLong()).toInt())
                    val room4Item = minOf(room, dayLeft, itemLeft)
                    val length = sessionLength(remaining, minOf(room4Item, untilDeadline), prefs, lastChance = untilDeadline <= room4Item)
                        ?: continue
                    chosen = item to length
                    break
                }
                val (item, length) = chosen ?: break
                sessions += PlannedSession(item.id, t.toLocalDateTime(), (t + length).toLocalDateTime(), 0, 0)
                dayUsed[day] = (dayUsed[day] ?: 0) + length
                itemDayUsed[item.id to day] = (itemDayUsed[item.id to day] ?: 0) + length
                lastEnd[day] = t + length
                val remaining = left.getValue(item.id) - length
                if (remaining <= 0) left.remove(item.id) else left[item.id] = remaining
                t += length + prefs.breakMinutes
            }
        }
        val placed = sessions.groupBy { it.itemId }.mapValues { (_, s) -> s.sumOf { it.minutes } }
        return Placement(sessions, placed, lifted)
    }
}

/**
 * How long the next session of an item is, given [remaining] work and [available] room;
 * null if no worthwhile session fits. Avoids leaving a remainder shorter than a minimum
 * session: the last session absorbs it when it fits, otherwise this one is shortened so
 * the remainder is exactly a minimum session, unless [lastChance] (the deadline is what
 * limits the room, so there is no later session to leave anything for).
 */
internal fun sessionLength(remaining: Int, available: Int, prefs: StudyPreferences, lastChance: Boolean = false): Int? {
    val smallest = minOf(prefs.minSessionMinutes, remaining)
    if (available < smallest || remaining <= 0) return null
    var length = minOf(prefs.sessionMinutes, remaining, available)
    val rest = remaining - length
    if (rest in 1 until prefs.minSessionMinutes && !(lastChance && remaining > available)) {
        length = if (remaining <= available) remaining else maxOf(length - (prefs.minSessionMinutes - rest), smallest)
    }
    return length
}

internal fun LocalDateTime.toMinute(): Long = date.toEpochDays() * MinutesPerDay + time.minutesOfDay()

internal fun Long.toLocalDateTime(): LocalDateTime {
    val day = floorDiv(this, MinutesPerDay)
    val minute = (this - day * MinutesPerDay).toInt()
    return LocalDateTime(LocalDate.fromEpochDays(day), LocalTime(minute / 60, minute % 60))
}

private fun floorDiv(a: Long, b: Int): Long = a.floorDiv(b.toLong())

internal fun roundUp(minutes: Int): Int = (minutes + PlanStep - 1).floorDiv(PlanStep) * PlanStep
internal fun roundUp(minute: Long): Long = (minute + PlanStep - 1).floorDiv(PlanStep.toLong()) * PlanStep
internal fun roundDown(minutes: Int): Int = minutes.floorDiv(PlanStep) * PlanStep
internal fun roundDown(minute: Long): Long = minute.floorDiv(PlanStep.toLong()) * PlanStep

private fun overlap(s: Long, e: Long, from: Long, to: Long): Int = (minOf(e, to) - maxOf(s, from)).coerceAtLeast(0).toInt()
