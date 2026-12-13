package app.daybook.prototypes.academic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Priority
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.hhmm
import kotlinx.datetime.LocalTime

private enum class Show(val label: String) { All("everything"), Open("open"), Done("done") }
private enum class Order(val label: String) { Due("due date"), Priority("priority"), Course("course") }

private class Cols(val ribbon: Dp, val tick: Dp, val course: Dp, val due: Dp, val est: Dp, val parts: Dp, val prio: Dp)

@Composable
fun TasksPage(data: SampleData) {
    val compact = LocalCompact.current
    var selected by remember { mutableStateOf("t8") }
    var show by remember { mutableStateOf(Show.All) }
    var course by remember { mutableStateOf<String?>(null) }
    var order by remember { mutableStateOf(Order.Due) }
    val doneState = remember { mutableStateOf(data.tasks.filter { it.done }.map { it.id }.toSet()) }
    val isDone = { t: Task -> t.id in doneState.value }

    val notes = data.tasks.filter { it.notes != null }.mapIndexed { i, t -> t.id to i + 1 }.toMap()
    val visible = data.tasks.filter { course == null || it.courseId == course }.filter {
        when (show) { Show.All -> true; Show.Open -> !isDone(it); Show.Done -> isDone(it) }
    }
    val sorter: Comparator<Task> = when (order) {
        Order.Due -> compareBy<Task>({ it.due }, { it.dueTime ?: LocalTime(23, 59) })
        Order.Priority -> compareBy<Task>({ -it.priority.ordinal }, { it.due })
        Order.Course -> compareBy<Task>({ data.course(it.courseId)?.code ?: "~" }, { it.due })
    }
    val open = visible.filterNot(isDone)
    val groups = listOf(
        "Overdue" to open.filter { it.due.let { d -> d != null && d < data.today } },
        "Today, ${data.today.longName()}" to open.filter { it.due == data.today },
        "In the days ahead" to open.filter { it.due.let { d -> d != null && d > data.today } },
        "Without a date" to open.filter { it.due == null },
        "Done" to visible.filter(isDone),
    ).map { (k, v) -> k to v.sortedWith(sorter) }.filter { it.second.isNotEmpty() }

    val cols = if (compact) Cols(10.dp, 26.dp, 60.dp, 118.dp, 50.dp, 38.dp, 54.dp) else Cols(12.dp, 30.dp, 84.dp, 142.dp, 60.dp, 46.dp, 66.dp)
    val sel = data.tasks.firstOrNull { it.id == selected }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Txt("Tasks", T.display(compact))
            HSpace(if (compact) 20.dp else 28.dp)
            val overdue = data.tasks.count { data.overdue(it) && !isDone(it) }
            val nOpen = data.tasks.count { !isDone(it) }
            val nDone = data.tasks.size - nOpen
            Txt("${Word(nOpen)} open, ${word(overdue)} of them overdue; ${word(nDone)} done.", T.lede(compact), Modifier.weight(1f).padding(bottom = if (compact) 6.dp else 8.dp))
            TextAction("Write a new task", style = T.body(compact).c(Ac.Ink), active = true, modifier = Modifier.padding(bottom = 6.dp))
        }
        VSpace(if (compact) 12.dp else 18.dp)
        // Filters and order, as a line of choices.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Choice("Show", Show.entries.map { it.label }, show.label) { l -> show = Show.entries.first { it.label == l } }
            HSpace(if (compact) 26.dp else 40.dp)
            Choice("Course", listOf("all") + data.courses.map { it.code.substringBefore(" ") }, data.course(course)?.code?.substringBefore(" ") ?: "all") { l ->
                course = data.courses.firstOrNull { it.code.startsWith("$l ") }?.id
            }
            HSpace(if (compact) 26.dp else 40.dp)
            Choice("Order by", Order.entries.map { it.label }, order.label) { l -> order = Order.entries.first { it.label == l } }
        }
        VSpace(if (compact) 10.dp else 16.dp)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                ColumnHeads(cols)
                groups.forEach { (title, list) ->
                    GroupHead(title, list.size, title == "Overdue")
                    if (title == "Done") {
                        DoneLine(list) { t -> doneState.value = doneState.value - t.id }
                    } else list.forEach { t ->
                        TaskRow(data, t, cols, isDone(t), t.id == selected, notes[t.id],
                            onSelect = { selected = t.id },
                            onToggle = { doneState.value = if (isDone(t)) doneState.value - t.id else doneState.value + t.id })
                    }
                }
            }
            HSpace(if (compact) 28.dp else 44.dp)
            if (sel != null) Annotation(data, sel, isDone(sel), notes[sel.id], Modifier.width(if (compact) 292.dp else 350.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun Choice(label: String, options: List<String>, current: String, onPick: (String) -> Unit) {
    val compact = LocalCompact.current
    Row(verticalAlignment = Alignment.Bottom) {
        Txt(label, T.meta(compact).c(Ac.Ink3), Modifier.padding(bottom = 2.dp))
        options.forEach { o ->
            HSpace(if (compact) 10.dp else 13.dp)
            TextAction(o, style = T.body(compact).c(Ac.Ink2).copy(fontSize = if (compact) 15.sp else 16.sp), active = o == current) { onPick(o) }
        }
    }
}

@Composable
private fun ColumnHeads(c: Cols) {
    val compact = LocalCompact.current
    val s = T.small(compact).italic()
    Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(c.ribbon + c.tick))
        Txt("Task", s, Modifier.weight(1f))
        Txt("Course", s, Modifier.width(c.course))
        Txt("Due", s, Modifier.width(c.due))
        Txt("Time", s.copy(textAlign = TextAlign.End), Modifier.width(c.est))
        Txt("Parts", s.copy(textAlign = TextAlign.End), Modifier.width(c.parts))
        Txt("Priority", s.copy(textAlign = TextAlign.End), Modifier.width(c.prio))
    }
}

@Composable
private fun GroupHead(title: String, n: Int, overdue: Boolean) {
    val compact = LocalCompact.current
    Column(Modifier.fillMaxWidth().padding(top = if (compact) 8.dp else 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), verticalAlignment = Alignment.Bottom) {
            Txt("§", T.figure(compact).c(if (overdue) Ac.Burgundy else Ac.GreenText), Modifier.width(if (compact) 36.dp else 42.dp).padding(start = 12.dp))
            Txt(title, T.section(compact).copy(fontSize = if (compact) 17.5.sp else 19.sp, color = if (overdue) Ac.Burgundy else Ac.Ink), Modifier.weight(1f))
            Txt(n.toString(), T.small(compact))
        }
        HRule(Ac.RuleStrong)
    }
}

@Composable
private fun TaskRow(data: SampleData, t: Task, c: Cols, done: Boolean, selected: Boolean, note: Int?, onSelect: () -> Unit, onToggle: () -> Unit) {
    val compact = LocalCompact.current
    val (src, hovered) = rememberHover()
    val overdue = data.overdue(t) && !done
    val ink = if (done) Ac.Ink3 else Ac.Ink
    val co = data.course(t.courseId)
    Column(Modifier.fillMaxWidth().background(if (selected) Ac.PaperDeep else Ac.Paper).press(src, onSelect)) {
        Row(Modifier.fillMaxWidth().height(if (compact) 28.dp else 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(c.ribbon).fillMaxHeight()) {
                if (selected) Box(Modifier.width(4.dp).fillMaxHeight().background(Ac.Burgundy))
            }
            val (tsrc, _) = rememberHover()
            Box(Modifier.width(c.tick).fillMaxHeight().press(tsrc, onToggle), contentAlignment = Alignment.CenterStart) { TickBox(done, overdue) }
            val st = T.body(compact).c(ink).copy(
                fontStyle = if (hovered || selected) FontStyle.Italic else FontStyle.Normal,
            )
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Txt(if (done) struck(t.title) else withNote(t.title, note), st, Modifier.weight(1f, fill = false))
                if (t.recurring) {
                    HSpace(8.dp)
                    Txt("recurring", T.meta(compact).c(Ac.Ink3))
                }
            }
            HSpace(8.dp)
            Row(Modifier.width(c.course), verticalAlignment = Alignment.CenterVertically) {
                if (co != null) {
                    Box(Modifier.size(6.dp, 12.dp).background(Ac.cloth(co.colorIndex)))
                    HSpace(6.dp)
                    Txt(if (compact) co.code.substringBefore(" ") else co.code, T.small(compact).c(if (done) Ac.Ink3 else Ac.Ink2))
                }
            }
            val dueText = when {
                t.due == null -> ""
                t.due == data.today -> t.dueTime?.let { "today, ${it.hhmm()}" } ?: "today"
                else -> t.due!!.mediumName() + (t.dueTime?.let { ", ${it.hhmm()}" } ?: "")
            }
            Txt(dueText, T.figure(compact).c(if (overdue) Ac.Burgundy else if (done) Ac.Ink3 else Ac.Ink2), Modifier.width(c.due))
            Txt(t.estimateMinutes?.let { dur(it) } ?: "", T.figure(compact).c(if (done) Ac.Ink3 else Ac.Ink2).copy(textAlign = TextAlign.End), Modifier.width(c.est))
            Txt(if (t.subtasksTotal > 0) "${t.subtasksDone}/${t.subtasksTotal}" else "", T.figure(compact).c(if (done) Ac.Ink3 else Ac.Ink2).copy(textAlign = TextAlign.End), Modifier.width(c.parts))
            val p = when (t.priority) { Priority.High -> "high"; Priority.Medium -> "medium"; Priority.Low -> "low"; else -> "" }
            Txt(p, T.meta(compact).copy(
                textAlign = TextAlign.End,
                color = if (done) Ac.Ink3 else if (t.priority == Priority.High) Ac.Ink else Ac.Ink2,
                fontWeight = if (t.priority == Priority.High) FontWeight.Medium else FontWeight.Normal,
                fontStyle = if (t.priority == Priority.High) FontStyle.Normal else FontStyle.Italic,
            ), Modifier.width(c.prio))
        }
        HRule(if (hovered) Ac.Ink2 else Ac.Rule)
    }
}

/** The selected task, written out in the margin as an annotation. */
@Composable
private fun Annotation(data: SampleData, t: Task, done: Boolean, note: Int?, modifier: Modifier) {
    val compact = LocalCompact.current
    val co = data.course(t.courseId)
    Row(modifier) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(Ac.RuleStrong))
        Column(Modifier.weight(1f).padding(start = if (compact) 20.dp else 26.dp)) {
            Txt("Selected task", T.meta(compact).c(Ac.Ink3))
            VSpace(2.dp)
            Txt(t.title, T.section(compact).copy(fontSize = if (compact) 23.sp else 26.sp, lineHeight = if (compact) 27.sp else 31.sp), maxLines = 2)
            VSpace(if (compact) 10.dp else 14.dp)
            Field("Course", co?.let { "${it.code}, ${it.name}" } ?: "none")
            Field("Due", t.due?.let { it.longName() + (t.dueTime?.let { tm -> ", ${tm.hhmm()}" } ?: "") } ?: "no date", if (data.overdue(t) && !done) Ac.Burgundy else Ac.Ink)
            Field("Priority", t.priority.name.lowercase().let { if (it == "none") "none set" else it })
            Field("Estimate", t.estimateMinutes?.let { dur(it) } ?: "none")
            if (t.recurring) Field("Repeats", "yes")
            if (t.subtasksTotal > 0) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("Subtasks", T.meta(compact).c(Ac.Ink3), Modifier.width(if (compact) 78.dp else 88.dp))
                    repeat(t.subtasksTotal) { i ->
                        TickBox(i < t.subtasksDone, size = 12.dp)
                        HSpace(6.dp)
                    }
                    HSpace(6.dp)
                    Txt("${t.subtasksDone} of ${t.subtasksTotal} done", T.body(compact).tnum())
                }
            }
            if (t.notes != null) {
                VSpace(if (compact) 12.dp else 18.dp)
                HRule()
                VSpace(if (compact) 8.dp else 12.dp)
                Row {
                    Txt("¶" + (note?.let { " $it" } ?: ""), T.figure(compact).c(Ac.GreenText), Modifier.width(if (compact) 30.dp else 34.dp))
                    Txt(t.notes!!, T.lede(compact).c(Ac.Ink).copy(fontSize = if (compact) 16.5.sp else 18.sp, lineHeight = if (compact) 22.sp else 25.sp), Modifier.weight(1f), maxLines = 5)
                }
            }
            val related = if (co != null) data.assignmentsOf(co.id).firstOrNull { !it.submitted && it.due >= data.now } else null
            if (related != null) {
                VSpace(if (compact) 12.dp else 18.dp)
                HRule()
                VSpace(if (compact) 8.dp else 12.dp)
                Txt("Next deadline in ${co!!.code}", T.meta(compact).c(Ac.Ink3))
                VSpace(2.dp)
                Row {
                    Txt(if (related.isExam) "‡" else "†", T.body(compact).c(Ac.GreenText), Modifier.width(16.dp))
                    Column {
                        Txt(related.title, T.body(compact), maxLines = 2)
                        Txt("${related.due.date.longName()}, ${related.due.time.hhmm()}", T.meta(compact).tnum())
                        VSpace(6.dp)
                        Measure(related.loggedMinutes / related.estimateMinutes.toFloat(), Ac.cloth(co.colorIndex), Modifier.fillMaxWidth())
                        Txt("${dur(related.loggedMinutes)} logged of ${dur(related.estimateMinutes)} estimated", T.small(compact).c(Ac.Ink2))
                    }
                }
            }
            VSpace(if (compact) 14.dp else 22.dp)
            Row(verticalAlignment = Alignment.Bottom) {
                TextAction(if (done) "Mark open" else "Mark done", style = T.body(compact).c(Ac.Ink), active = true)
                HSpace(18.dp)
                TextAction("Edit", style = T.body(compact).c(Ac.Ink2))
                HSpace(18.dp)
                TextAction("Plan a session", style = T.body(compact).c(Ac.Ink2))
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, color: androidx.compose.ui.graphics.Color = Ac.Ink) {
    val compact = LocalCompact.current
    Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 2.dp else 3.dp), verticalAlignment = Alignment.Top) {
        Txt(label, T.meta(compact).c(Ac.Ink3), Modifier.width(if (compact) 78.dp else 88.dp).padding(top = 2.dp))
        Txt(value, T.body(compact).c(color).tnum(), Modifier.weight(1f), maxLines = 2)
    }
}

@Composable
private fun DoneLine(list: List<Task>, onReopen: (Task) -> Unit) {
    val compact = LocalCompact.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(if (compact) 28.dp else 32.dp), verticalAlignment = Alignment.CenterVertically) {
            HSpace(if (compact) 10.dp else 12.dp)
            list.forEach { t ->
                val (src, hovered) = rememberHover()
                Row(Modifier.press(src) { onReopen(t) }, verticalAlignment = Alignment.CenterVertically) {
                    TickBox(true)
                    HSpace(if (compact) 13.dp else 17.dp)
                    Txt(struck(t.title), T.body(compact).c(if (hovered) Ac.Ink2 else Ac.Ink3))
                }
                HSpace(if (compact) 28.dp else 36.dp)
            }
        }
        HRule()
    }
}
