package app.daybook.prototypes.swiss

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import kotlinx.datetime.LocalDateTime

/* Today reads as a departures board: date block | board | what is due. */

@Composable
fun TodayScreen(data: SampleData) {
    val g = LocalGrid.current
    val top = if (g.wide) 28.dp else 20.dp
    Box(Modifier.fillMaxSize().padding(top = top)) {
        DateBlock(data, Modifier.cols(g, 0, 3))
        Board(data, Modifier.cols(g, 3, 6))
        DueColumn(data, Modifier.cols(g, 9, 3))
    }
}

/* ---------------- date block (cols 1–3) ---------------- */

@Composable
fun DateBlock(data: SampleData, modifier: Modifier, empty: Boolean = false) {
    val g = LocalGrid.current
    Column(modifier) {
        ColumnTitle(data.today.dayOfWeek.fullName, data.termName)
        Spacer(Modifier.height(if (g.wide) 10.dp else 6.dp))
        T(data.today.day.toString(), Ty.fig(if (g.wide) 184 else 148))
        Spacer(Modifier.height(if (g.wide) 6.dp else 4.dp))
        T("${data.today.month.fullName} ${data.today.year}", Ty.Title)
        Spacer(Modifier.height(if (g.wide) 32.dp else 20.dp))
        TermStrip(data)
        Spacer(Modifier.height(if (g.wide) 28.dp else 18.dp))
        if (!empty) Progress(data) else {
            SectionHead("Progress")
            T("Study time, tasks done and logged hours appear here once courses and tasks exist.", Ty.Small, color = Sw.Grey1, maxLines = 3)
        }
    }
}

/** Term weeks as 14 cells: past black, current signal, future outline. */
@Composable
fun TermStrip(data: SampleData) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            T("Term week", Ty.BodyB, Modifier.weight(1f))
            T("${data.termWeek}", Ty.fig(22))
            T(" / ${data.termWeeks}", Ty.Num, color = Sw.Grey1)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (w in 1..data.termWeeks) {
                val m = Modifier.weight(1f).height(14.dp)
                when {
                    w < data.termWeek -> Box(m.background(Sw.Ink))
                    w == data.termWeek -> Box(m.background(Sw.Signal))
                    else -> Box(m.background(Sw.Fill))
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth()) {
            T("${data.termWeeks - data.termWeek} weeks left in ${data.termName}", Ty.Small, color = Sw.Grey1)
        }
    }
}

@Composable
private fun Progress(data: SampleData) {
    val g = LocalGrid.current
    val planned = data.plannedMinutes(data.today)
    val dayTasks = data.tasksOfDay()
    val done = dayTasks.count { it.done }
    val gap = if (g.wide) 18.dp else 12.dp
    Column(Modifier.fillMaxWidth()) {
        SectionHead("Progress")
        Figure("Study planned today", dur(planned), "of ${dur(data.dailyStudyLimitMinutes)} daily limit")
        Spacer(Modifier.height(6.dp))
        Meter(planned, data.dailyStudyLimitMinutes, Modifier.fillMaxWidth())
        Spacer(Modifier.height(gap))
        Figure("Study logged this week", dur(data.weekLogged()), "${data.courses.size} courses")
        Spacer(Modifier.height(gap))
        Figure("Tasks due today", "$done / ${dayTasks.size}", "done")
        Spacer(Modifier.height(6.dp))
        SubtaskSquares(done, dayTasks.size, cell = 10.dp)
    }
}

@Composable
private fun Figure(label: String, value: String, caption: String) {
    val g = LocalGrid.current
    Column(Modifier.fillMaxWidth()) {
        T(label, Ty.SmallM, color = Sw.Grey1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            T(value, Ty.fig(if (g.wide) 32 else 26))
            Spacer(Modifier.width(8.dp))
            T(caption, Ty.Small, color = Sw.Grey1, modifier = Modifier.padding(bottom = 1.dp))
        }
    }
}

/** The head every Today column shares: title flush left, note flush right, a 3px rule. Same height in all three. */
@Composable
fun ColumnTitle(title: String, right: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            T(title, Ty.Title, Modifier.weight(1f))
            T(right, Ty.SmallM, color = Sw.Grey1)
        }
        Spacer(Modifier.height(6.dp))
        Rule(3.dp)
    }
}

/* ---------------- departures board (cols 4–9) ---------------- */

/** Column widths of the board, shared by the head row and the lines. */
class BoardCols(val time: Dp, val glyph: Dp, val where: Dp, val line: Dp, val status: Dp, val showWhere: Boolean)

@Composable
fun boardCols(): BoardCols {
    val g = LocalGrid.current
    return if (g.wide) BoardCols(70.dp, 22.dp, 132.dp, 82.dp, 92.dp, true)
    else BoardCols(60.dp, 20.dp, 0.dp, 74.dp, 84.dp, false)
}

@Composable
fun BoardHead(c: BoardCols, title: String, right: String) {
    Column(Modifier.fillMaxWidth()) {
        ColumnTitle(title, right)
        Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Time", Ty.Label, Modifier.width(c.time), Sw.Grey1)
            Spacer(Modifier.width(c.glyph))
            T("What", Ty.Label, Modifier.weight(1f), Sw.Grey1)
            if (c.showWhere) T("Where", Ty.Label, Modifier.width(c.where), Sw.Grey1)
            T("Course", Ty.Label, Modifier.width(c.line), Sw.Grey1)
            T("Status", Ty.Label, Modifier.width(c.status), Sw.Grey1, align = TextAlign.End)
        }
    }
}

@Composable
private fun Board(data: SampleData, modifier: Modifier) {
    val g = LocalGrid.current
    val c = boardCols()
    val rows = data.departures()
    val now = data.now
    val firstFuture = rows.indexOfFirst { LocalDateTime(data.today, it.start) > now }
    val nowIndex = rows.indexOfFirst { LocalDateTime(data.today, it.end ?: it.start) > now }.let { if (it < 0) rows.size else it }
    val rowH = if (g.wide) 55.dp else 44.dp
    Column(modifier) {
        val classes = rows.count { it.kind == RowKind.Meeting || it.kind == RowKind.Appointment || it.kind == RowKind.Exam }
        BoardHead(c, "Departures", "$classes events · ${rows.count { it.kind == RowKind.Study }} study · ${rows.count { it.kind == RowKind.Deadline || it.kind == RowKind.Task }} due")
        rows.forEachIndexed { i, d ->
            if (i == nowIndex) NowLine(data, c)
            val endT = LocalDateTime(data.today, d.end ?: d.start)
            val startT = LocalDateTime(data.today, d.start)
            val past = endT <= now
            val live = startT <= now && endT > now
            DepartureRow(data, d, c, rowH, past) {
                when {
                    past -> T("Past", Ty.SmallM, color = Sw.Grey2, align = TextAlign.End)
                    live -> SignalTag("Now")
                    i == firstFuture -> SignalTag("in ${untilText(minutesBetween(now, startT))}")
                    else -> T("in ${untilText(minutesBetween(now, startT))}", Ty.Num, color = Sw.Ink, align = TextAlign.End)
                }
            }
        }
        if (nowIndex == rows.size) NowLine(data, c)
        Rule(1.dp, Sw.Ink)
    }
}

@Composable
fun NowLine(data: SampleData, c: BoardCols) {
    Box(Modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Sw.Ink))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Sw.Signal).padding(horizontal = 6.dp, vertical = 3.dp)) {
                T(data.now.time.hhmm(), Ty.s(13, Heavy, tnum = true))
            }
            Box(Modifier.background(Sw.Ink).padding(horizontal = 6.dp, vertical = 3.dp)) {
                T("Now", Ty.s(13, FontWeight.SemiBold), color = Sw.Paper)
            }
        }
    }
}

@Composable
private fun DepartureRow(data: SampleData, d: Departure, c: BoardCols, h: Dp, past: Boolean, status: @Composable RowScope.() -> Unit) {
    val ink = if (past) Sw.Grey2 else Sw.Ink
    val sub = if (past) Sw.Grey2 else Sw.Grey1
    Column(Modifier.fillMaxWidth().hoverFill(onClick = {})) {
        Rule(1.dp, Sw.Rule)
        Row(Modifier.fillMaxWidth().height(h - 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(c.time)) {
                T(d.start.hhmm(), Ty.Time, color = ink)
                if (d.end != null) T(d.end.hhmm(), Ty.TimeS, color = sub)
            }
            Box(Modifier.width(c.glyph).padding(top = 1.dp), contentAlignment = Alignment.CenterStart) {
                Glyph(d.kind.glyph(), ink, 10.dp)
            }
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                T(d.title, Ty.BodyB, color = ink)
                val detail = if (!c.showWhere && d.where != null) "${d.detail} · ${d.where}" else d.detail
                T(detail, Ty.Small, color = sub)
            }
            if (c.showWhere) T(d.where ?: "", Ty.Body, Modifier.width(c.where).padding(end = 8.dp), ink)
            T(if (d.courseId == null) "—" else data.code(d.courseId), Ty.s(13, FontWeight.SemiBold), Modifier.width(c.line), ink)
            Row(Modifier.width(c.status), horizontalArrangement = Arrangement.End, content = status)
        }
    }
}

/* ---------------- due column (cols 10–12) ---------------- */

@Composable
private fun DueColumn(data: SampleData, modifier: Modifier) {
    val g = LocalGrid.current
    val overdue = data.tasks.filter { data.overdue(it) }
    val today = data.tasksOfDay().sortedWith(compareBy({ it.done }, { it.dueTime == null }, { it.dueTime }))
    val rowH = if (g.wide) 36.dp else 30.dp
    Column(modifier) {
        ColumnTitle("Due", "${overdue.size} overdue · ${today.count { !it.done }} today")
        for (t in overdue) TaskLine(t.title, rowH, done = false) {
            SignalTag("${data.daysUntil(t.due!!).let { -it }} days late")
        }
        for (t in today) TaskLine(t.title, rowH, done = t.done) {
            when {
                t.done -> T("Done", Ty.SmallM, color = Sw.Grey2)
                t.dueTime != null -> T(t.dueTime!!.hhmm(), Ty.Num)
                t.recurring -> Glyph(GlyphKind.Repeat, Sw.Ink, 11.dp)
                t.estimateMinutes != null -> T(dur(t.estimateMinutes!!), Ty.Num, color = Sw.Grey1)
            }
        }
        Spacer(Modifier.height(if (g.wide) 28.dp else 18.dp))
        val ahead = data.deadlinesAhead()
        SectionHead("Deadlines ahead", right = "${ahead.size}")
        val dlH = if (g.wide) 50.dp else 39.dp
        for (a in ahead) {
            val days = data.daysUntil(a.due.date)
            Column(Modifier.fillMaxWidth().hoverFill(onClick = {})) {
                Rule(1.dp, Sw.Rule)
                Row(Modifier.fillMaxWidth().height(dlH - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(if (g.wide) 44.dp else 38.dp)) {
                        T(days.toString(), Ty.fig(if (g.wide) 24 else 20), color = Sw.Ink)
                        T(if (days == 0L) "today" else if (days == 1L) "day" else "days", Ty.Label, color = Sw.Grey1)
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (a.isExam) { InkTag("Exam"); Spacer(Modifier.width(6.dp)) }
                            T(a.title, Ty.SmallM.copy(fontWeight = FontWeight.SemiBold))
                        }
                        T("${data.code(a.courseId)} · ${a.due.date.short()} ${a.due.time.hhmm()}", Ty.Small, color = Sw.Grey1)
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskLine(title: String, h: Dp, done: Boolean, meta: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().hoverFill(onClick = {})) {
        Rule(1.dp, Sw.Rule)
        Row(Modifier.fillMaxWidth().height(h - 1.dp), verticalAlignment = Alignment.CenterVertically) {
            CheckSquare(done, if (done) Sw.Grey2 else Sw.Ink, size = 12.dp)
            Spacer(Modifier.width(10.dp))
            T(title, Ty.SmallM, Modifier.weight(1f).padding(end = 8.dp), if (done) Sw.Grey2 else Sw.Ink, strike = done)
            meta()
        }
    }
}

/* ---------------- empty state ---------------- */

/**
 * First launch: the board keeps its columns and its now-line, so the structure teaches
 * itself; a large 0 states the fact, and three numbered steps say what to do.
 */
@Composable
fun EmptyTodayScreen(data: SampleData) {
    val g = LocalGrid.current
    val c = boardCols()
    val top = if (g.wide) 28.dp else 20.dp
    val rowH = if (g.wide) 50.dp else 43.dp
    Box(Modifier.fillMaxSize().padding(top = top)) {
        DateBlock(data, Modifier.cols(g, 0, 3), empty = true)
        Column(Modifier.cols(g, 3, 6).fillMaxHeight().padding(bottom = g.margin / 2)) {
            BoardHead(c, "Departures", "Nothing scheduled")
            Rule(1.dp, Sw.Rule)
            Row(Modifier.fillMaxWidth().padding(top = if (g.wide) 20.dp else 14.dp), verticalAlignment = Alignment.Top) {
                T("0", Ty.fig(if (g.wide) 184 else 148), Modifier.width(g.span(2)))
                Column(Modifier.weight(1f).padding(top = 8.dp)) {
                    T("No departures today.", Ty.s(if (g.wide) 30 else 25, FontWeight.SemiBold, track = -0.5f, line = 1.15f), maxLines = 2)
                    Spacer(Modifier.height(10.dp))
                    T("Daybook builds this board from your courses' weekly meetings, planned study and deadlines. Start with a course.", Ty.Body, color = Sw.Grey1, maxLines = 3)
                }
            }
            Spacer(Modifier.height(if (g.wide) 24.dp else 16.dp))
            val steps = listOf(
                Triple("01", "Add a course", "Code, name and instructor"),
                Triple("02", "Add its weekly meetings", "Classes, labs and sections fill this board and the week"),
                Triple("03", "Add assignments and tasks", "Deadlines are counted down on the right and in Tasks"),
            )
            for ((i, s) in steps.withIndex()) {
                Column(Modifier.fillMaxWidth().hoverFill(onClick = {})) {
                    Rule(if (i == 0) 2.dp else 1.dp, if (i == 0) Sw.Ink else Sw.Rule)
                    Row(Modifier.fillMaxWidth().height(rowH - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(s.first, Ty.Time, Modifier.width(c.time), if (i == 0) Sw.Ink else Sw.Grey2)
                        Box(Modifier.width(c.glyph)) { Glyph(GlyphKind.SquareLine, if (i == 0) Sw.Ink else Sw.Grey2, 10.dp) }
                        Column(Modifier.weight(1f)) {
                            T(s.second, Ty.BodyB, color = if (i == 0) Sw.Ink else Sw.Grey1)
                            T(s.third, Ty.Small, color = Sw.Grey1)
                        }
                        if (i == 0) Action("Start", height = 34.dp)
                    }
                }
            }
            Spacer(Modifier.height(if (g.wide) 28.dp else 18.dp))
            // The rest of the day as an empty timetable: real hours, nothing on them.
            T("Rest of today", Ty.Label, color = Sw.Grey1, modifier = Modifier.padding(bottom = 4.dp))
            NowLine(data, c)
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val slotH = if (g.wide) 40.dp else 34.dp
                val n = (maxHeight / slotH).toInt()
                Column {
                    for (i in 0 until n) {
                        val hour = data.now.time.hour + 1 + i
                        if (hour > 23) break
                        Rule(1.dp, Sw.Rule)
                        Row(Modifier.fillMaxWidth().height(slotH - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            T("${hour.toString().padStart(2, '0')}:00", Ty.s(15, FontWeight.Medium, tnum = true), Modifier.width(c.time), Sw.Grey2)
                        }
                    }
                }
            }
        }
        Column(Modifier.cols(g, 9, 3)) {
            ColumnTitle("Due", "Nothing yet")
            EmptyLine("0", "Nothing due today", "Tasks with a date appear here; overdue ones are marked in yellow.")
            Spacer(Modifier.height(8.dp))
            Action("Add a task", primary = false, height = 32.dp)
            Spacer(Modifier.height(if (g.wide) 28.dp else 18.dp))
            SectionHead("Deadlines ahead", right = "0")
            EmptyLine("0", "No deadlines", "Assignments and exams are listed with the days that remain.")
        }
    }
}

@Composable
private fun EmptyLine(fig: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        T(fig, Ty.fig(24), Modifier.width(40.dp), Sw.Grey2)
        Column(Modifier.weight(1f)) {
            T(title, Ty.BodyB)
            T(body, Ty.Small, color = Sw.Grey1, maxLines = 3)
        }
    }
}

