package app.daybook.prototypes.swiss

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.isoWeek
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/* Week: a timetable. Column 1 carries the hours; columns 2–12 are divided into seven days. */

private const val FirstHour = 8
private const val LastHour = 20

private enum class BlockStyle { Meeting, Study, Exam, Appointment, Personal }

private data class Block(
    val id: String, val date: LocalDate, val start: LocalTime, val end: LocalTime,
    val style: BlockStyle, val head: String, val title: String, val foot: String?,
) {
    var lane = 0
    var lanes = 1
}

private fun SampleData.weekBlocks(): List<Block> {
    val ev = events.filter { it.start != null }.map { e ->
        val style = when {
            e.kind == EventKind.Exam -> BlockStyle.Exam
            e.kind == EventKind.OfficeHours || (e.kind == EventKind.Appointment && e.courseId != null) -> BlockStyle.Appointment
            e.courseId == null -> BlockStyle.Personal
            else -> BlockStyle.Meeting
        }
        val kind = when (e.kind) {
            EventKind.Lab -> "Lab"; EventKind.Section -> "Section"; EventKind.Exam -> "Exam"
            EventKind.OfficeHours -> "Office hrs"; else -> null
        }
        val head = listOfNotNull(code(e.courseId).takeIf { e.courseId != null }, kind).joinToString(" ")
        val title = when (e.kind) { EventKind.Class, EventKind.Lab, EventKind.Section -> course(e.courseId)?.name ?: e.title; else -> e.title }
        Block(e.id, e.date, e.start!!, e.end!!, style, head.ifEmpty { "Personal" }, title, e.location)
    }
    val st = plan.map { s ->
        Block("p-${s.date}-${s.start}", s.date, s.start, s.end, BlockStyle.Study, "${code(s.courseId)} Study", s.title, "Part ${s.part} of ${s.parts}")
    }
    val all = (ev + st).sortedWith(compareBy({ it.date }, { it.start }))
    // Lanes for overlapping items (e.g. Friday's quiz during the maths class).
    for ((_, day) in all.groupBy { it.date }) {
        var cluster = mutableListOf<Block>()
        var clusterEnd = LocalTime(0, 0)
        fun flush() {
            val laneEnds = mutableListOf<LocalTime>()
            for (b in cluster) {
                val free = laneEnds.indexOfFirst { it <= b.start }
                if (free >= 0) { b.lane = free; laneEnds[free] = b.end } else { b.lane = laneEnds.size; laneEnds += b.end }
            }
            cluster.forEach { it.lanes = laneEnds.size }
            cluster = mutableListOf()
        }
        for (b in day) {
            if (cluster.isNotEmpty() && b.start >= clusterEnd) flush()
            cluster += b
            if (b.end > clusterEnd || cluster.size == 1) clusterEnd = maxOf(clusterEnd, b.end)
        }
        flush()
    }
    return all
}

@Composable
fun WeekScreen(data: SampleData) {
    val g = LocalGrid.current
    var view by remember { mutableStateOf(1) }
    // The week is its own sub-grid (hours + seven days), so the page guides are covered here.
    Column(Modifier.fillMaxSize().background(Sw.Paper).padding(top = if (g.wide) 24.dp else 18.dp, bottom = g.margin / 2)) {
        // Title band: the week as a figure, controls flush right on the same baseline band.
        val days = data.weekDays
        Box(Modifier.fillMaxWidth().height(if (g.wide) 64.dp else 54.dp)) {
            Row(Modifier.cols(g, 0, 7).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                T("${days.first().day}–${days.last().day}", Ty.fig(if (g.wide) 52 else 42))
                Spacer(Modifier.width(14.dp))
                Column {
                    T("${days.first().month.name.lowercase().replaceFirstChar { it.uppercase() }} ${days.first().year}", Ty.Title)
                    T("Calendar week ${data.today.isoWeek()} · term week ${data.termWeek} of ${data.termWeeks}", Ty.SmallM, color = Sw.Grey1)
                }
            }
            Row(
                Modifier.cols(g, 7, 5).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Segmented(listOf("Day", "Week", "Month"), view) { view = it }
                Spacer(Modifier.width(g.gutter))
                ArrowButton(GlyphKind.ArrowLeft)
                Control("This week", modifier = Modifier.border(1.dp, Sw.Ink))
                ArrowButton(GlyphKind.ArrowRight)
            }
        }
        Spacer(Modifier.height(if (g.wide) 16.dp else 12.dp))
        Calendar(data, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun ArrowButton(kind: GlyphKind) {
    Box(Modifier.size(30.dp).border(1.dp, Sw.Ink).hoverFill(color = Sw.Fill, onClick = {}), contentAlignment = Alignment.Center) {
        Glyph(kind, Sw.Ink, 12.dp)
    }
}

@Composable
private fun Calendar(data: SampleData, modifier: Modifier) {
    val g = LocalGrid.current
    val days = data.weekDays
    val blocks = remember(data) { data.weekBlocks() }
    var selected by remember { mutableStateOf<String?>(null) }
    val dayW = g.span(11) / 7
    val gx = g.x(1) // left edge of Monday
    val headH = if (g.wide) 58.dp else 50.dp
    val stripH = if (g.wide) 28.dp else 25.dp
    Column(modifier.background(Sw.Paper)) {
        // Day heads. Today is a black field.
        Box(Modifier.fillMaxWidth().height(headH)) {
            T("Hour", Ty.Label, Modifier.offset(x = g.margin).align(Alignment.BottomStart).padding(bottom = 6.dp), Sw.Grey1)
            days.forEachIndexed { i, d ->
                val isToday = d == data.today
                val fg = if (isToday) Sw.Paper else if (d < data.today) Sw.Grey1 else Sw.Ink
                Row(
                    Modifier.offset(x = gx + dayW * i).width(dayW).fillMaxHeight()
                        .then(if (isToday) Modifier.background(Sw.Ink) else Modifier)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    T(d.day.toString(), Ty.fig(if (g.wide) 34 else 28), color = fg)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.padding(bottom = 1.dp)) {
                        if (isToday) T("Today", Ty.LabelB, color = Sw.Signal)
                        T(d.dayOfWeek.shortName, Ty.SmallM, color = fg)
                    }
                }
            }
        }
        Rule(3.dp, modifier = Modifier.padding(horizontal = g.margin))
        // All-day strip and deadline strip.
        Strip("All day", stripH, gx, dayW) { i ->
            val e = data.eventsOn(days[i]).filter { it.start == null }
            e.firstOrNull()?.let {
                Box(Modifier.fillMaxSize().padding(2.dp).background(Sw.Fill).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                    T(it.title, Ty.s(11, FontWeight.SemiBold))
                }
            }
        }
        Strip("Due", stripH, gx, dayW) { i ->
            val due = data.assignments.filter { it.due.date == days[i] && !it.isExam && !it.submitted }
            due.firstOrNull()?.let { a ->
                Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(GlyphKind.Triangle, Sw.Ink, 8.dp)
                    Spacer(Modifier.width(6.dp))
                    T("${a.due.time.hhmm()} ${data.code(a.courseId).substringBefore(' ')} ${a.title.substringBefore(':')}", Ty.s(11, FontWeight.Medium, tnum = true))
                }
            }
        }
        Rule(1.dp, Sw.Ink, Modifier.padding(horizontal = g.margin))
        // Hour grid.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val hours = LastHour - FirstHour
            val hourH = maxHeight / hours
            fun y(t: LocalTime): Dp = hourH * ((t.minuteOfDay - FirstHour * 60) / 60f)
            val todayIdx = days.indexOf(data.today)
            Box(Modifier.fillMaxSize().drawBehind {
                val left = gx.toPx()
                val right = (g.x(11) + g.col).toPx()
                // today's column, faintly
                if (todayIdx >= 0) drawRect(Sw.Hover, Offset(left + dayW.toPx() * todayIdx, 0f), Size(dayW.toPx(), size.height))
                for (h in 0..hours) {
                    val yy = hourH.toPx() * h
                    drawRect(if (h == 0 || h == hours) Sw.Ink else Sw.Rule, Offset(g.margin.toPx(), yy), Size(right - g.margin.toPx(), 1f))
                    if (h < hours) drawRect(Sw.Rule, Offset(left, yy + hourH.toPx() / 2), Size(right - left, 1f),
                        alpha = 0.5f)
                }
                for (i in 0..7) drawRect(Sw.Rule, Offset(left + dayW.toPx() * i, 0f), Size(1f, size.height))
                // now: a hairline from the hour column to today's column, under the blocks
                if (todayIdx >= 0) drawRect(Sw.Ink, Offset(g.margin.toPx(), y(data.now.time).toPx()), Size(left + dayW.toPx() * todayIdx - g.margin.toPx(), 1f))
            })
            for (h in 0 until hours) {
                Row(Modifier.offset(x = g.margin, y = hourH * h + 4.dp), verticalAlignment = Alignment.Top) {
                    T((FirstHour + h).toString().padStart(2, '0'), Ty.s(if (g.wide) 16 else 14, FontWeight.SemiBold, tnum = true))
                    T(":00", Ty.s(11, FontWeight.Medium, tnum = true), color = Sw.Grey2, modifier = Modifier.padding(top = 1.dp))
                }
            }
            for (b in blocks) {
                val di = days.indexOf(b.date)
                if (di < 0) continue
                val laneW = (dayW - 4.dp) / b.lanes
                val x = gx + dayW * di + 2.dp + laneW * b.lane
                val top = y(b.start) + 1.dp
                val h = y(b.end) - y(b.start) - 2.dp
                val past = b.date < data.today || (b.date == data.today && b.end <= data.now.time)
                EventBlock(b, past, selected == b.id, Modifier.offset(x = x, y = top).width(laneW - if (b.lanes > 1) 2.dp else 0.dp).height(h)) {
                    selected = if (selected == b.id) null else b.id
                }
            }
            // Now: a black rule across today, the time on a signal field in the hour column.
            if (todayIdx >= 0) {
                val ny = y(data.now.time)
                Box(Modifier.offset(x = gx + dayW * todayIdx, y = ny - 1.dp).width(dayW).height(2.dp).background(Sw.Ink))
                Box(Modifier.offset(x = g.margin, y = ny - 10.dp).height(20.dp).background(Sw.Signal).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                    T(data.now.time.hhmm(), Ty.s(12, Heavy, tnum = true))
                }
            }
        }
    }
}

@Composable
private fun Strip(label: String, h: Dp, gx: Dp, dayW: Dp, cell: @Composable (Int) -> Unit) {
    val g = LocalGrid.current
    Box(Modifier.fillMaxWidth().height(h)) {
        T(label, Ty.Label, Modifier.offset(x = g.margin).align(Alignment.CenterStart), Sw.Grey1)
        for (i in 0 until 7) Box(Modifier.offset(x = gx + dayW * i).width(dayW).fillMaxHeight()) { cell(i) }
        Box(Modifier.offset(x = g.margin).align(Alignment.BottomStart).width(g.span(12)).height(1.dp).background(Sw.Rule))
    }
}

@Composable
private fun EventBlock(b: Block, past: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val inverted = selected || b.style == BlockStyle.Exam
    val bg = when {
        selected -> Sw.Ink
        b.style == BlockStyle.Exam -> Sw.Ink
        hovered -> Sw.Fill
        b.style == BlockStyle.Meeting -> if (past) Sw.Hover else Sw.Fill
        else -> Sw.Paper
    }
    val fg = when {
        inverted -> Sw.Paper
        past -> Sw.Grey1
        else -> Sw.Ink
    }
    val lineH = 13f
    BoxWithConstraints(
        modifier.clipToBounds().background(bg)
            .drawBehind {
                when (b.style) {
                    BlockStyle.Meeting -> drawRect(if (past) Sw.Grey2 else Sw.Ink, Offset.Zero, Size(size.width, 2f))
                    BlockStyle.Study -> drawRect(
                        if (past) Sw.Grey2 else Sw.Ink, Offset(0.5f, 0.5f), Size(size.width - 1f, size.height - 1f),
                        style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))),
                    )
                    BlockStyle.Appointment -> if (!selected) drawRect(Sw.Ink, Offset(0.5f, 0.5f), Size(size.width - 1f, size.height - 1f), style = Stroke(1f))
                    BlockStyle.Personal -> if (!selected) drawRect(Sw.Grey2, Offset(0.5f, 0.5f), Size(size.width - 1f, size.height - 1f), style = Stroke(1f))
                    BlockStyle.Exam -> {}
                }
            }
            .hoverable(src).clickable(src, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        val narrow = maxWidth < 100.dp
        val lines = ((maxHeight.value) / lineH).toInt().coerceAtLeast(1)
        Column {
            Row {
                if (!narrow) {
                    T(b.start.hhmm(), Ty.s(11, FontWeight.Medium, tnum = true, line = 1.18f), color = fg)
                    Spacer(Modifier.width(5.dp))
                }
                T(b.head, Ty.s(11, FontWeight.ExtraBold, line = 1.18f), color = fg)
            }
            if (lines >= 2) T(b.title, Ty.s(11, FontWeight.Medium, line = 1.18f), color = fg, maxLines = if (lines >= 4) 2 else 1)
            if (lines >= 3 && b.foot != null) T(b.foot, Ty.s(11, line = 1.18f), color = if (inverted) Sw.Paper else Sw.Grey1)
        }
    }
}

