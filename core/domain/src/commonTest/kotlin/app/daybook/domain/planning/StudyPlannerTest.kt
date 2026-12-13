package app.daybook.domain.planning

import app.daybook.domain.ValidationException
import app.daybook.domain.model.Priority
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.measureTime

class StudyPlannerTest {
    /** A Monday. */
    private val mon = LocalDate(2026, 12, 14)
    private fun day(n: Int) = mon.plus(n, DateTimeUnit.DAY)
    private fun at(n: Int, h: Int, m: Int = 0) = LocalDateTime(day(n), LocalTime(h, m))
    private fun endOf(n: Int) = LocalDateTime(day(n + 1), LocalTime(0, 0))

    /** 09:00–12:00 every day, no item limit, no gap around events: easy arithmetic. */
    private val mornings = StudyPreferences(
        hours = DayOfWeek.entries.associateWith { listOf(StudyWindow(9 * 60, 12 * 60)) },
        sessionMinutes = 50,
        minSessionMinutes = 25,
        breakMinutes = 10,
        eventBufferMinutes = 0,
        dailyLimitMinutes = 240,
        itemDailyLimitMinutes = 24 * 60,
    )

    private fun item(
        id: String,
        minutes: Int?,
        deadline: LocalDateTime,
        priority: Priority = Priority.None,
        kind: WorkKind = WorkKind.Assignment,
        done: Int = 0,
    ) = WorkItem(id, id.replaceFirstChar { it.uppercase() }, kind, deadline, minutes, priority, done)

    private fun busy(start: LocalDateTime, end: LocalDateTime, title: String = "Event") = BusyTime(start, end, title)

    private fun plan(
        vararg items: WorkItem,
        now: LocalDateTime = at(0, 8),
        busy: List<BusyTime> = emptyList(),
        prefs: StudyPreferences = mornings,
        studied: Map<LocalDate, Int> = emptyMap(),
    ): StudyPlan {
        val input = PlanningInput(now, items.toList(), busy, prefs, studied)
        return planStudy(input).also { assertValid(input, it) }
    }

    private fun StudyPlan.of(id: String) = item(id)!!
    private fun StudyPlan.times(id: String) = of(id).sessions.map { "${it.start.date.day} ${it.start.time}-${it.end.time}" }

    // --- Basic allocation ---

    @Test
    fun nothingToPlan() {
        val p = plan()
        assertTrue(p.sessions.isEmpty())
        assertEquals(null, p.until)
        assertEquals(listOf("Nothing to plan: no estimated work with a deadline ahead."), explainPlan(p, mon))
    }

    @Test
    fun smallJobIsSplitIntoSessionsWithBreaks() {
        val p = plan(item("essay", 100, endOf(2)))
        assertEquals(listOf("14 09:00-09:50", "14 10:00-10:50"), p.times("essay"))
        assertEquals(PlanStatus.Planned, p.of("essay").status)
        assertEquals(listOf(1 to 2, 2 to 2), p.of("essay").sessions.map { it.part to it.parts })
    }

    @Test
    fun loggedTimeIsDeductedFromTheEstimate() {
        val p = plan(item("essay", 120, endOf(2), done = 70))
        assertEquals(listOf("14 09:00-09:50"), p.times("essay"))
    }

    @Test
    fun planningStartsNowOnTheGrid() {
        val p = plan(item("essay", 50, endOf(2)), now = at(0, 9, 2))
        assertEquals(listOf("14 09:05-09:55"), p.times("essay"))
    }

    @Test
    fun pastTimeIsNeverUsed() {
        val p = plan(item("essay", 200, endOf(3)), now = at(0, 11, 30))
        assertTrue(p.sessions.all { it.start >= at(0, 11, 30) })
        assertEquals("14 11:30-12:00", p.times("essay").first())
    }

    // --- Existing commitments ---

    @Test
    fun sessionsAvoidEventsAndTheirBuffer() {
        val p = plan(
            item("essay", 50, endOf(2)),
            busy = listOf(busy(at(0, 9, 30), at(0, 10, 30))),
            prefs = mornings.copy(eventBufferMinutes = 10),
        )
        // 09:00–09:20 is too short for a session; the buffer pushes the start to 10:40.
        assertEquals(listOf("14 10:40-11:30"), p.times("essay"))
    }

    @Test
    fun overlappingAndMidnightCrossingEventsBlockCorrectly() {
        val p = plan(
            item("essay", 100, endOf(2)),
            now = at(-1, 20),
            busy = listOf(
                busy(at(-1, 23), at(0, 10)),
                busy(at(0, 9, 30), at(0, 11)),
            ),
        )
        assertEquals("14 11:00-11:50", p.times("essay").first())
    }

    @Test
    fun aWindowFullyTakenByAnEventHasNoFreeTime() {
        val p = plan(
            item("essay", 50, endOf(0)),
            busy = listOf(busy(at(0, 8), at(0, 13), "Exam marking")),
        )
        val e = p.of("essay")
        assertEquals(PlanStatus.NotPlanned, e.status)
        assertEquals(0, e.freeBeforeDeadline)
        assertTrue(explainItem(p, e, mon).any { "no free study time" in it })
    }

    @Test
    fun freeTimeShorterThanAMinimumSessionIsLeftAlone() {
        val p = plan(
            item("essay", 50, endOf(0)),
            busy = listOf(busy(at(0, 9, 20), at(0, 12))),
        )
        assertEquals(PlanStatus.NotPlanned, p.of("essay").status)
        assertTrue(p.slots.isEmpty())
    }

    @Test
    fun shortfallReasonsNameTheLimitThatBinds() {
        val onlyMonday = mornings.copy(hours = mapOf(DayOfWeek.MONDAY to listOf(StudyWindow(9 * 60, 12 * 60))), dailyLimitMinutes = 120)
        val alone = plan(item("essay", 300, endOf(0)), prefs = onlyMonday)
        assertEquals(180 to 120, alone.of("essay").freeBeforeDeadline to alone.of("essay").usableBeforeDeadline)
        assertEquals("Before then you can study only 2h, within your daily limit of 2h.", explainItem(alone, alone.of("essay"), mon).last())

        val shared = plan(item("essay", 300, endOf(0)), item("exam", 60, endOf(0), Priority.High, WorkKind.Exam), prefs = onlyMonday)
        assertEquals(
            "Of the 2h you can study before then, within your daily limit of 2h, 1h goes to work ranked higher: Exam.",
            explainItem(shared, shared.of("essay"), mon).last(),
        )
    }

    @Test
    fun shortDeadlinesForLists() {
        assertEquals("Tomorrow", formatDeadlineShort(endOf(1), mon))
        assertEquals("Wed 17:00", formatDeadlineShort(at(2, 17), mon))
    }

    @Test
    fun overlappingStudyWindowsAreMerged() {
        val prefs = mornings.copy(hours = mapOf(DayOfWeek.MONDAY to listOf(StudyWindow(9 * 60, 12 * 60), StudyWindow(11 * 60, 14 * 60))))
        val p = plan(item("essay", 300, endOf(0)), prefs = prefs.copy(dailyLimitMinutes = 600))
        assertEquals(listOf(FreeSlot(at(0, 9), at(0, 14))), p.slots)
    }

    @Test
    fun windowsRunningToMidnightEndOnTheNextDay() {
        val prefs = mornings.copy(hours = mapOf(DayOfWeek.MONDAY to listOf(StudyWindow.of(LocalTime(23, 0), null))))
        val p = plan(item("essay", 60, endOf(1)), prefs = prefs)
        assertEquals(listOf(PlannedSession("essay", at(0, 23), at(1, 0), 1, 1)), p.of("essay").sessions)
    }

    // --- Deadlines ---

    @Test
    fun noSessionEndsAfterTheDeadline() {
        val p = plan(item("quiz", 100, at(0, 10, 30)))
        assertEquals(listOf("14 09:00-09:50", "14 10:00-10:30"), p.times("quiz"))
        assertEquals(PlanStatus.Partial, p.of("quiz").status)
        assertEquals(20, p.of("quiz").shortMinutes)
    }

    @Test
    fun anExamIsStudiedForBeforeItStarts() {
        val exam = item("midterm", 120, at(1, 10), kind = WorkKind.Exam)
        val p = plan(exam, busy = listOf(busy(at(1, 10), at(1, 12), "Midterm")))
        assertTrue(p.of("midterm").sessions.all { it.end <= at(1, 10) })
        assertEquals(PlanStatus.Planned, p.of("midterm").status)
    }

    @Test
    fun overdueWorkIsReportedNotPlanned() {
        val p = plan(item("late", 60, at(0, 7)))
        assertEquals(PlanStatus.Overdue, p.of("late").status)
        assertEquals(null, p.of("late").rank)
        assertEquals(listOf("Its deadline, today 07:00, has passed, so it isn't planned."), explainItem(p, p.of("late"), mon))
    }

    @Test
    fun deadlineBeforeTheNextStudyWindowIsImpossible() {
        val p = plan(item("early", 30, at(0, 8, 45)))
        assertEquals(PlanStatus.NotPlanned, p.of("early").status)
        assertEquals(0, p.of("early").freeBeforeDeadline)
    }

    @Test
    fun deadlinesFarAheadArePlannedWithinTheHorizon() {
        val far = item("thesis", 60, endOf(400))
        val p = planStudy(PlanningInput(at(0, 8), listOf(far), preferences = mornings, maxHorizonDays = 30))
        assertEquals(PlanStatus.Planned, p.of("thesis").status)
        assertTrue(p.until!! <= LocalDateTime(day(31), LocalTime(0, 0)))
    }

    // --- Unplannable inputs ---

    @Test
    fun missingEstimateAndFinishedWorkAreReported() {
        val p = plan(item("vague", null, endOf(2)), item("finished", 60, endOf(2), done = 90))
        assertEquals(PlanStatus.NoEstimate, p.of("vague").status)
        assertEquals(PlanStatus.Done, p.of("finished").status)
        assertTrue(p.sessions.isEmpty())
        assertTrue(explainPlan(p, mon).last().startsWith("1 item has no estimate"))
    }

    @Test
    fun noStudyHoursAtAllMeansNothingFits() {
        val p = plan(item("essay", 60, endOf(6)), prefs = mornings.copy(hours = emptyMap()))
        assertEquals(PlanStatus.NotPlanned, p.of("essay").status)
        assertTrue(!p.fitsEverything)
        assertEquals(60, p.shortMinutes)
    }

    @Test
    fun zeroDailyLimitMeansNothingFits() {
        val p = plan(item("essay", 60, endOf(6)), prefs = mornings.copy(dailyLimitMinutes = 0))
        assertEquals(PlanStatus.NotPlanned, p.of("essay").status)
        assertTrue(explainItem(p, p.of("essay"), mon).any { "daily limit" in it })
    }

    @Test
    fun duplicateIdsArePlannedOnce() {
        val p = plan(item("essay", 50, endOf(2)), item("essay", 50, endOf(2)))
        assertEquals(1, p.sessions.size)
    }

    // --- Ranking and conflicts between items ---

    @Test
    fun earliestDeadlineGoesFirst() {
        val p = plan(item("later", 50, endOf(2)), item("sooner", 50, endOf(1)))
        assertEquals("14 09:00-09:50", p.times("sooner").single())
        assertEquals("14 10:00-10:50", p.times("later").single())
    }

    @Test
    fun rankingIsPriorityThenDeadlineThenKind() {
        val p = plan(
            item("task", 30, endOf(3), kind = WorkKind.Task),
            item("exam", 30, endOf(3), kind = WorkKind.Exam),
            item("urgent", 30, endOf(1)),
            item("important", 30, endOf(5), Priority.High),
        )
        assertEquals(listOf("important", "urgent", "exam", "task"), p.items.map { it.item.id })
        assertEquals(listOf(1, 2, 3, 4), p.items.map { it.rank })
    }

    @Test
    fun whenTimeIsShortHigherPriorityKeepsItsTime() {
        val onlyMonday = mornings.copy(hours = mapOf(DayOfWeek.MONDAY to listOf(StudyWindow(9 * 60, 12 * 60))))
        // The low-priority item is due first, so it would take Monday under pure EDF.
        val p = plan(
            item("reading", 100, endOf(0), Priority.Low),
            item("project", 100, endOf(1), Priority.High),
            prefs = onlyMonday,
        )
        assertEquals(PlanStatus.Planned, p.of("project").status)
        assertEquals(PlanStatus.Partial, p.of("reading").status)
        // 3h of mornings, less two breaks, less the project's 1h 40m: 1h, as one session
        // (a 50m session plus a 10m remainder is merged rather than left stranded).
        assertEquals(60, p.of("reading").plannedMinutes)
        assertEquals(mapOf("project" to 100), p.of("reading").takenBy)
        // The low-priority item still goes first in the day: it is due sooner.
        assertEquals("14 09:00-10:00", p.times("reading").first())
        val why = explainItem(p, p.of("reading"), mon)
        assertTrue(why.any { "goes to work ranked higher: Project" in it }, why.toString())
    }

    @Test
    fun aLowerRankedItemCannotPushAHigherRankedOneOut() {
        val p = plan(
            item("a", 150, endOf(0), Priority.High),
            item("b", 150, endOf(0), Priority.Medium),
            item("c", 150, endOf(0), Priority.Low),
        )
        assertEquals(PlanStatus.Planned, p.of("a").status)
        assertEquals(PlanStatus.NotPlanned, p.of("b").status)
        assertEquals(PlanStatus.NotPlanned, p.of("c").status)
        assertEquals("Short by 5h: not everything fits before its deadline.", explainPlan(p, mon)[3])
    }

    @Test
    fun equalItemsAreTieBrokenByKindThenId() {
        val p = plan(
            item("b", 50, endOf(1), kind = WorkKind.Task),
            item("a", 50, endOf(1), kind = WorkKind.Task),
            item("z", 50, endOf(1), kind = WorkKind.Exam),
        )
        assertEquals(listOf("z", "a", "b"), p.sessions.map { it.itemId })
    }

    // --- Splitting and daily limits ---

    @Test
    fun largeJobsAreSpreadAcrossDays() {
        val p = plan(item("report", 300, endOf(6)), prefs = mornings.copy(itemDailyLimitMinutes = 100))
        val perDay = p.of("report").sessions.groupBy { it.start.date }.mapValues { (_, s) -> s.sumOf { it.minutes } }
        assertEquals(listOf(100, 100, 100), perDay.values.toList())
        assertTrue(!p.of("report").spreadLifted)
    }

    @Test
    fun spreadIsLiftedOnlyWhenNeededToFinishInTime() {
        val p = plan(
            item("cram", 250, endOf(1)),
            item("calm", 100, endOf(6)),
            prefs = mornings.copy(itemDailyLimitMinutes = 100),
        )
        assertEquals(PlanStatus.Planned, p.of("cram").status)
        assertTrue(p.of("cram").spreadLifted)
        assertTrue(!p.of("calm").spreadLifted)
        assertTrue(explainItem(p, p.of("cram"), mon).any { "spread doesn't apply" in it })
    }

    @Test
    fun dailyLimitCountsTimeAlreadyStudied() {
        val p = plan(item("essay", 200, endOf(6)), studied = mapOf(mon to 200))
        val monday = p.of("essay").sessions.filter { it.start.date == mon }.sumOf { it.minutes }
        assertEquals(40, monday)
    }

    @Test
    fun sessionLengthAvoidsTinyRemainders() {
        val prefs = mornings
        assertEquals(50, sessionLength(100, 180, prefs))
        assertEquals(60, sessionLength(60, 180, prefs), "a 10-minute leftover is absorbed")
        assertEquals(35, sessionLength(60, 50, prefs), "shortened so the rest is a whole minimum session")
        assertEquals(50, sessionLength(60, 50, prefs, lastChance = true), "no later session to leave time for")
        assertEquals(10, sessionLength(10, 180, prefs), "small jobs may be shorter than the minimum")
        assertEquals(null, sessionLength(60, 20, prefs))
        assertEquals(null, sessionLength(0, 180, prefs))
    }

    @Test
    fun estimatesAreRoundedUpToTheGrid() {
        val p = plan(item("essay", 43, endOf(2)))
        assertEquals(45, p.of("essay").plannedMinutes)
        assertEquals(PlanStatus.Planned, p.of("essay").status)
    }

    // --- Recalculation ---

    @Test
    fun movingADeadlineEarlierReplans() {
        val before = plan(item("essay", 300, endOf(6)), prefs = mornings.copy(itemDailyLimitMinutes = 100))
        assertEquals(PlanStatus.Planned, before.of("essay").status)
        val after = plan(item("essay", 300, endOf(0)), prefs = mornings.copy(itemDailyLimitMinutes = 100))
        assertEquals(PlanStatus.Partial, after.of("essay").status)
        assertEquals(160, after.of("essay").plannedMinutes)
        assertTrue(after.of("essay").spreadLifted)
    }

    @Test
    fun aNewEventMovesSessionsOutOfTheWay() {
        val before = plan(item("essay", 50, endOf(2)))
        assertEquals("14 09:00-09:50", before.times("essay").single())
        val after = plan(item("essay", 50, endOf(2)), busy = listOf(busy(at(0, 9), at(0, 10))))
        assertEquals("14 10:00-10:50", after.times("essay").single())
    }

    @Test
    fun changingStudyHoursReplans() {
        val evenings = mornings.copy(hours = DayOfWeek.entries.associateWith { listOf(StudyWindow(18 * 60, 20 * 60)) })
        val p = plan(item("essay", 50, endOf(2)), prefs = evenings)
        assertEquals("14 18:00-18:50", p.times("essay").single())
    }

    @Test
    fun theSamePlanForTheSameInputInAnyOrder() {
        val items = listOf(
            item("a", 120, endOf(1), Priority.High),
            item("b", 200, endOf(3)),
            item("c", 90, endOf(2), Priority.Low, WorkKind.Task),
            item("d", 60, at(2, 10), kind = WorkKind.Exam),
        )
        val events = listOf(busy(at(0, 10), at(0, 11)), busy(at(1, 9), at(1, 9, 45)), busy(at(2, 11), at(2, 12)))
        val reference = planStudy(PlanningInput(at(0, 8), items, events, mornings))
        repeat(10) { seed ->
            val r = Random(seed)
            val shuffled = planStudy(PlanningInput(at(0, 8), items.shuffled(r), events.shuffled(r), mornings))
            assertEquals(reference, shuffled)
        }
    }

    // --- Preferences ---

    @Test
    fun preferencesAreClampedToWorkableValues() {
        val p = StudyPreferences(sessionMinutes = 7, minSessionMinutes = 90, breakMinutes = -5, itemDailyLimitMinutes = 1).normalized()
        assertEquals(15, p.sessionMinutes)
        assertEquals(15, p.minSessionMinutes)
        assertEquals(0, p.breakMinutes)
        assertEquals(15, p.itemDailyLimitMinutes)
    }

    @Test
    fun unreasonablePreferencesAreRejected() {
        assertFailsWith<ValidationException> { validateStudyPreferences(StudyPreferences(sessionMinutes = 5)) }
        assertFailsWith<ValidationException> { validateStudyPreferences(StudyPreferences(sessionMinutes = 30, minSessionMinutes = 45)) }
        assertFailsWith<ValidationException> { validateStudyPreferences(StudyPreferences(breakMinutes = 300)) }
        validateStudyPreferences(StudyPreferences())
    }

    @Test
    fun studyWindowsMustBeWithinADay() {
        assertFailsWith<IllegalArgumentException> { StudyWindow(600, 600) }
        assertFailsWith<IllegalArgumentException> { StudyWindow(-1, 60) }
        assertEquals(StudyWindow(20 * 60, 24 * 60), StudyWindow.of(LocalTime(20, 0), LocalTime(0, 0)))
    }

    // --- Explanations ---

    @Test
    fun explanationsDescribeThePlan() {
        val p = plan(item("essay", 100, endOf(2), Priority.Medium), item("vague", null, endOf(2)))
        assertEquals(
            listOf(
                "From today 08:00 until end of Wed, the last deadline.",
                "Free study time: 9h. That's your study hours, less events with no gap either side.",
                "Work left: 1h 40m. Planned: 1h 40m, in sessions of up to 50m with 10m breaks, at most 4h a day.",
                "Everything fits before its deadline.",
                "Each free slot goes to the work due soonest. When not everything fits, higher priority keeps its time first.",
                "1 item has no estimate, so it isn't planned.",
            ),
            explainPlan(p, mon),
        )
        assertEquals(
            listOf("Ranked 1 of 1: medium priority, due end of Wed.", "1h 40m in 2 sessions, today. Finishes 2 days ahead."),
            explainItem(p, p.of("essay"), mon),
        )
    }

    // --- Properties over many random inputs ---

    @Test
    fun randomInputsAlwaysGiveValidPlans() {
        repeat(150) { seed ->
            val r = Random(seed)
            val prefs = StudyPreferences(
                hours = DayOfWeek.entries.associateWith {
                    List(r.nextInt(0, 3)) {
                        val s = r.nextInt(6, 20) * 60 + r.nextInt(0, 12) * 5
                        StudyWindow(s, minOf(24 * 60, s + r.nextInt(3, 48) * 5))
                    }
                },
                sessionMinutes = r.nextInt(3, 13) * 5 + 15,
                minSessionMinutes = r.nextInt(1, 4) * 5 + 10,
                breakMinutes = r.nextInt(0, 4) * 5,
                eventBufferMinutes = r.nextInt(0, 4) * 5,
                dailyLimitMinutes = r.nextInt(0, 9) * 30,
                itemDailyLimitMinutes = r.nextInt(2, 8) * 30,
            )
            val items = List(r.nextInt(0, 9)) { i ->
                WorkItem(
                    "i$i", "Item $i", WorkKind.entries.random(r),
                    at(r.nextInt(-1, 10), r.nextInt(0, 24), r.nextInt(0, 60)),
                    if (r.nextInt(8) == 0) null else r.nextInt(1, 600),
                    Priority.entries.random(r),
                    if (r.nextInt(5) == 0) r.nextInt(0, 200) else 0,
                )
            }
            val events = List(r.nextInt(0, 15)) {
                val s = at(r.nextInt(-1, 10), r.nextInt(0, 24), r.nextInt(0, 12) * 5)
                busy(s, s.date.atMinute(s.time.hour * 60 + s.time.minute + r.nextInt(1, 300)))
            }
            val input = PlanningInput(at(0, r.nextInt(0, 24), r.nextInt(0, 60)), items, events, prefs, mapOf(mon to r.nextInt(0, 200)))
            val p = planStudy(input)
            assertValid(input, p, "seed $seed")
        }
    }

    @Test
    fun aBusyTermPlansQuickly() {
        val r = Random(7)
        val items = List(40) { i -> item("i$i", r.nextInt(30, 900), endOf(r.nextInt(1, 60)), Priority.entries.random(r)) }
        val events = List(200) { val s = at(r.nextInt(0, 60), r.nextInt(8, 20)); busy(s, s.date.atMinute(s.time.hour * 60 + 90)) }
        val prefs = StudyPreferences()
        lateinit var p: StudyPlan
        val took = measureTime { p = planStudy(PlanningInput(at(0, 8), items, events, prefs)) }
        assertValid(PlanningInput(at(0, 8), items, events, prefs), p)
        assertTrue(took.inWholeSeconds < 5, "took $took")
    }

    private fun LocalDate.atMinute(minute: Int): LocalDateTime =
        LocalDateTime(plus(minute / (24 * 60), DateTimeUnit.DAY), LocalTime((minute % (24 * 60)) / 60, minute % 60))

    private fun merged(windows: List<StudyWindow>): List<Pair<Int, Int>> =
        windows.sortedBy { it.startMinute }.fold(mutableListOf()) { acc, w ->
            val last = acc.lastOrNull()
            if (last != null && w.startMinute <= last.second) acc[acc.lastIndex] = last.first to maxOf(last.second, w.endMinute)
            else acc += w.startMinute to w.endMinute
            acc
        }

    /** Everything a plan must satisfy, whatever the input. */
    private fun assertValid(input: PlanningInput, p: StudyPlan, context: String = "") {
        val prefs = input.preferences.normalized()
        val now = input.now
        val items = input.items.associateBy { it.id }
        val sorted = p.sessions.sortedBy { it.start }
        for (s in sorted) {
            val item = items.getValue(s.itemId)
            assertTrue(s.start >= now, "$context: session before now: $s")
            assertTrue(s.end > s.start, "$context: empty session: $s")
            assertTrue(s.end <= item.deadline, "$context: session after deadline: $s")
            assertTrue(s.minutes <= prefs.sessionMinutes + prefs.minSessionMinutes, "$context: session too long: $s")
            assertTrue(s.start.time.minute % PlanStep == 0 && s.minutes % PlanStep == 0, "$context: off the grid: $s")
            for (b in input.busy) {
                val bs = b.start.toMinute() - prefs.eventBufferMinutes
                val be = b.end.toMinute() + prefs.eventBufferMinutes
                assertTrue(s.end.toMinute() <= bs || s.start.toMinute() >= be, "$context: $s overlaps $b")
            }
            val dayStart = LocalDateTime(s.start.date, LocalTime(0, 0)).toMinute()
            val window = merged(prefs.hours[s.start.date.dayOfWeek].orEmpty()).any { (ws, we) ->
                s.start.toMinute() >= dayStart + ws && s.end.toMinute() <= dayStart + we
            }
            assertTrue(window, "$context: outside study hours: $s")
        }
        sorted.zipWithNext().forEach { (a, b) ->
            assertTrue(b.start.toMinute() >= a.end.toMinute() + prefs.breakMinutes || b.start.date != a.start.date && b.start >= a.end, "$context: no break between $a and $b")
        }
        sorted.groupBy { it.start.date }.forEach { (date, s) ->
            val studied = input.studiedMinutes[date] ?: 0
            assertTrue(s.sumOf { it.minutes } + studied <= maxOf(prefs.dailyLimitMinutes, studied), "$context: daily limit broken on $date")
        }
        for (entry in p.items) {
            val item = entry.item
            assertTrue(entry.plannedMinutes <= roundUp(item.remainingMinutes), "$context: overplanned ${item.id}")
            if (entry.status == PlanStatus.Planned) assertEquals(0, entry.shortMinutes, context)
            if (!entry.spreadLifted && entry.rank != null) {
                entry.sessions.groupBy { it.start.date }.forEach { (_, s) ->
                    assertTrue(s.sumOf { it.minutes } <= prefs.itemDailyLimitMinutes, "$context: spread broken for ${item.id}")
                }
            }
            assertTrue(explainItem(p, entry, input.now.date).isNotEmpty(), context)
        }
        // Admission: removing any lower-ranked item never helps a higher-ranked one, i.e.
        // a higher-ranked item falls short only of time nobody ranked lower is using.
        val ranked = p.items.filter { it.rank != null }
        for (entry in ranked.filter { it.shortMinutes > 0 }) {
            val lower = ranked.filter { it.rank!! > entry.rank!! }.map { it.item.id }.toSet()
            if (lower.isEmpty()) continue
            val without = planStudy(input.copy(items = input.items.filter { it.id !in lower }))
            assertEquals(entry.plannedMinutes, without.item(entry.item.id)!!.plannedMinutes, "$context: ${entry.item.id} lost time to lower-ranked work")
        }
        assertEquals(p.sessions, p.items.flatMap { it.sessions }.sortedWith(compareBy({ it.start }, { it.itemId })), context)
    }
}
