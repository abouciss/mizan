package app.daybook.prototypes.swiss

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.Priority
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.plusDays
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size

/* Tasks: a register in groups, filters as segmented controls, the selected task inverted with its data sheet on the right. */

private class TaskCols(val check: Dp, val course: Dp, val due: Dp, val est: Dp, val sub: Dp, val prio: Dp, val rep: Dp)

@Composable
fun TasksScreen(data: SampleData) {
    val g = LocalGrid.current
    var selectedId by remember { mutableStateOf("t8") }
    var show by remember { mutableStateOf(0) }
    var courseFilter by remember { mutableStateOf(0) }
    var sort by remember { mutableStateOf(0) }
    val open = data.openTasks
    Column(Modifier.fillMaxSize().padding(top = if (g.wide) 24.dp else 18.dp)) {
        // Control band: the count as a figure on cols 1–3, filters on 4–12.
        Box(Modifier.fillMaxWidth().height(if (g.wide) 72.dp else 66.dp)) {
            Row(Modifier.cols(g, 0, 3).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                T(open.size.toString(), Ty.fig(if (g.wide) 68 else 56))
                Spacer(Modifier.width(12.dp))
                Column {
                    T("open tasks", Ty.Lead)
                    T("${data.tasks.count { data.overdue(it) }} overdue · ${data.tasks.count { it.done }} done", Ty.SmallM, color = Sw.Grey1)
                }
            }
            // Labels sit in column 4, controls start on column 5; the right-hand group ends on column 12.
            Column(Modifier.cols(g, 3, 1).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.height(29.dp), contentAlignment = Alignment.CenterStart) { T("Show", Ty.Label, color = Sw.Grey1) }
                Box(Modifier.height(29.dp), contentAlignment = Alignment.CenterStart) { T("Sort", Ty.Label, color = Sw.Grey1) }
            }
            Column(Modifier.cols(g, 4, 4).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Segmented(listOf("All", "Overdue", "Today", "Upcoming", "No date"), show, height = 29.dp) { show = it }
                Segmented(listOf("Due date", "Priority", "Course", "Estimate"), sort, height = 29.dp) { sort = it }
            }
            Column(Modifier.cols(g, 8, 4).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Course", Ty.Label, Modifier.padding(end = 10.dp), Sw.Grey1)
                    Segmented(listOf("All") + data.courses.map { it.code.substringBefore(' ') } + "Personal", courseFilter, height = 29.dp) { courseFilter = it }
                }
                Action("New task", primary = true, height = 29.dp)
            }
        }
        Spacer(Modifier.height(if (g.wide) 20.dp else 14.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            TaskList(data, Modifier.cols(g, 0, 8).fillMaxHeight(), selectedId) { selectedId = it }
            data.tasks.firstOrNull { it.id == selectedId }?.let { Detail(data, it, Modifier.cols(g, 8, 4)) }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    val g = LocalGrid.current
    T(text, Ty.Label, Modifier.width(if (g.wide) 52.dp else 46.dp), Sw.Grey1)
}

@Composable
private fun taskCols(): TaskCols {
    val g = LocalGrid.current
    return if (g.wide) TaskCols(30.dp, 92.dp, 120.dp, 62.dp, 74.dp, 34.dp, 22.dp)
    else TaskCols(28.dp, 74.dp, 100.dp, 58.dp, 74.dp, 30.dp, 20.dp)
}

@Composable
private fun TaskList(data: SampleData, modifier: Modifier, selected: String, onSelect: (String) -> Unit) {
    val g = LocalGrid.current
    val c = taskCols()
    val open = data.openTasks
    val groups = listOf(
        "Overdue" to open.filter { data.overdue(it) },
        "Today" to open.filter { it.due == data.today },
        "Upcoming" to open.filter { it.due != null && it.due!! > data.today }.sortedWith(compareBy({ it.due }, { it.dueTime })),
        "No date" to open.filter { it.due == null },
        "Done" to data.tasks.filter { it.done },
    )
    val rowH = if (g.wide) 33.dp else 28.dp
    Column(modifier.verticalScroll(rememberScrollState())) {
        Rule(3.dp)
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(c.check))
            T("Task", Ty.Label, Modifier.weight(1f), Sw.Grey1)
            T("Course", Ty.Label, Modifier.width(c.course), Sw.Grey1)
            T("Due", Ty.Label, Modifier.width(c.due), Sw.Grey1)
            T("Estimate", Ty.Label, Modifier.width(c.est), Sw.Grey1, align = TextAlign.End)
            T("Subtasks", Ty.Label, Modifier.width(c.sub).padding(start = 14.dp), Sw.Grey1)
            T("Prio.", Ty.Label, Modifier.width(c.prio), Sw.Grey1)
            Spacer(Modifier.width(c.rep))
        }
        for ((name, items) in groups) {
            if (items.isEmpty()) continue
            Row(
                Modifier.fillMaxWidth().height(rowH).topLine(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T(name, Ty.BodyB, Modifier.padding(end = 8.dp))
                T(items.size.toString(), Ty.Num, color = Sw.Grey1)
            }
            for (t in items) TaskRow(data, t, c, rowH, t.id == selected) { onSelect(t.id) }
        }
        Rule(1.dp)
    }
}

private fun Modifier.topLine(thick: Dp): Modifier = this.drawBehind {
    drawRect(Sw.Ink, size = Size(size.width, thick.toPx()))
}

@Composable
private fun TaskRow(data: SampleData, t: Task, c: TaskCols, h: Dp, selected: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val bg = when { selected -> Sw.Ink; hovered -> Sw.Hover; else -> Sw.Paper }
    val ink = when { selected -> Sw.Paper; t.done -> Sw.Grey2; else -> Sw.Ink }
    val sub = when { selected -> Sw.Paper; t.done -> Sw.Grey2; else -> Sw.Grey1 }
    Column(Modifier.fillMaxWidth().background(bg).hoverable(src).clickable(src, indication = null, onClick = onClick)) {
        Rule(1.dp, if (selected) Sw.Ink else Sw.Rule)
        Row(Modifier.fillMaxWidth().height(h - 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(c.check).padding(start = 2.dp)) { CheckSquare(t.done, ink, size = 12.dp) }
            T(t.title, Ty.s(14, if (t.done) FontWeight.Normal else FontWeight.Medium), Modifier.weight(1f).padding(end = 10.dp), ink, strike = t.done)
            T(if (t.courseId == null) "—" else data.code(t.courseId), Ty.s(12, FontWeight.SemiBold), Modifier.width(c.course), ink)
            Box(Modifier.width(c.due)) {
                val due = t.due
                when {
                    due == null -> T("—", Ty.Num, color = sub)
                    data.overdue(t) && !selected -> SignalTag(due.short())
                    else -> {
                        val day = if (due == data.today) "Today" else if (due == data.today.plusDays(1)) "Tomorrow" else due.short()
                        T(day + (t.dueTime?.let { " ${it.hhmm()}" } ?: ""), Ty.s(12, FontWeight.Medium, tnum = true), color = ink)
                    }
                }
            }
            T(t.estimateMinutes?.let { hm(it) } ?: "—", Ty.Num, Modifier.width(c.est), if (t.estimateMinutes == null) sub else ink, align = TextAlign.End)
            Row(Modifier.width(c.sub).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (t.subtasksTotal > 0) {
                    T("${t.subtasksDone}/${t.subtasksTotal}", Ty.s(12, FontWeight.Medium, tnum = true), color = ink)
                    Spacer(Modifier.width(6.dp))
                    SubtaskSquares(t.subtasksDone, t.subtasksTotal, cell = 5.dp, color = ink)
                }
            }
            Box(Modifier.width(c.prio)) { PriorityBars(t.priority, color = ink) }
            Box(Modifier.width(c.rep)) { if (t.recurring) Glyph(GlyphKind.Repeat, ink, 11.dp) }
        }
    }
}

/** The selected task as a data sheet: label column + value column, big figures for the quantities. */
@Composable
private fun Detail(data: SampleData, t: Task, modifier: Modifier) {
    val g = LocalGrid.current
    val course = data.course(t.courseId)
    val labelW = g.col
    Column(modifier) {
        Rule(3.dp)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            InkTag("Selected")
            Spacer(Modifier.width(8.dp))
            T(course?.let { "${it.code} · ${it.name}" } ?: "Personal", Ty.SmallM, color = Sw.Grey1)
        }
        Spacer(Modifier.height(10.dp))
        T(t.title, Ty.s(if (g.wide) 30 else 25, FontWeight.SemiBold, track = -0.5f, line = 1.1f), maxLines = 2)
        Spacer(Modifier.height(if (g.wide) 18.dp else 12.dp))
        Sheet("Due", labelW) {
            val due = t.due
            if (due == null) T("No date", Ty.BodyM) else {
                T(due.short() + (t.dueTime?.let { ", ${it.hhmm()}" } ?: ""), Ty.BodyB)
                val d = data.daysUntil(due)
                T(if (d < 0) "${-d} days overdue" else if (d == 0L) "today" else "in $d day" + if (d == 1L) "" else "s", Ty.Small, color = Sw.Grey1)
            }
        }
        Sheet("Priority", labelW) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PriorityBars(t.priority); Spacer(Modifier.width(8.dp))
                T(t.priority.name.takeIf { t.priority != Priority.None } ?: "None", Ty.BodyB)
            }
        }
        Sheet("Estimate", labelW) { T(t.estimateMinutes?.let { dur(it) } ?: "—", Ty.fig(if (g.wide) 30 else 26)) }
        Sheet("Subtasks", labelW) {
            if (t.subtasksTotal == 0) T("None", Ty.BodyM) else Row(verticalAlignment = Alignment.CenterVertically) {
                T("${t.subtasksDone}/${t.subtasksTotal}", Ty.fig(if (g.wide) 30 else 26))
                Spacer(Modifier.width(12.dp))
                SubtaskSquares(t.subtasksDone, t.subtasksTotal, cell = 12.dp)
            }
        }
        Sheet("Repeats", labelW) { T(if (t.recurring) "Recurring" else "Does not repeat", Ty.BodyM) }
        Sheet("Notes", labelW, last = true) {
            T(t.notes ?: "No notes", Ty.s(14, line = 1.45f), color = if (t.notes == null) Sw.Grey1 else Sw.Ink, maxLines = 5)
        }
        // Context from the course record: the next coursework deadline.
        val next = course?.let { c -> data.assignmentsOf(c.id).firstOrNull { !it.submitted && it.due > data.now } }
        if (next != null) {
            Spacer(Modifier.height(if (g.wide) 16.dp else 10.dp))
            Row(Modifier.fillMaxWidth().background(Sw.Fill).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Next ${course.code} deadline", Ty.Label, color = Sw.Grey1)
                    T(next.title, Ty.SmallM.copy(fontWeight = FontWeight.SemiBold))
                    T("${next.due.date.short()} ${next.due.time.hhmm()}", Ty.Small, color = Sw.Grey1)
                }
                T(data.daysUntil(next.due.date).toString(), Ty.fig(28))
                Spacer(Modifier.width(4.dp))
                T("days", Ty.Label, color = Sw.Grey1)
            }
        }
        Spacer(Modifier.height(if (g.wide) 16.dp else 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(g.gutter)) {
            Action("Mark done", height = 32.dp)
            Action("Edit", primary = false, height = 32.dp)
        }
    }
}

@Composable
private fun Sheet(label: String, labelW: Dp, last: Boolean = false, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Rule(1.dp, Sw.Rule)
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
            T(label, Ty.Label, Modifier.width(labelW).padding(top = 3.dp), Sw.Grey1)
            Column(Modifier.weight(1f)) { content() }
        }
        if (last) Rule(1.dp, Sw.Rule)
    }
}
