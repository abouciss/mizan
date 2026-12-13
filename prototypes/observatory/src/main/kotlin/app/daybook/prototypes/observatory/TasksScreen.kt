package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Priority
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minutesText
import app.daybook.prototypes.plusDays
import app.daybook.prototypes.relativeTo
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

private fun Priority.level() = when (this) { Priority.High -> 3; Priority.Medium -> 2; Priority.Low -> 1; Priority.None -> 0 }

@Composable
fun TasksScreen(data: SampleData) = ObservatoryShell(data, Nav.Tasks) { compact ->
    val done = remember { mutableStateMapOf<String, Boolean>() }
    fun isDone(t: Task) = done[t.id] ?: t.done
    var selected by remember { mutableStateOf("t8") }
    var filter by remember { mutableStateOf<String?>(null) } // null all, "" no course
    var sort by remember { mutableIntStateOf(0) }
    var showDone by remember { mutableStateOf(!compact) }

    val visible = data.tasks.filter { filter == null || (it.courseId ?: "") == filter }
    val open = visible.filterNot { isDone(it) }
    val groups: List<Pair<String, List<Task>>> = when (sort) {
        0 -> listOf(
            "Overdue" to open.filter { it.due != null && it.due!! < data.today },
            "Today" to open.filter { it.due == data.today },
            "Rest of the week" to open.filter { it.due != null && it.due!! > data.today && it.due!! <= data.weekDays.last() },
            "Later" to open.filter { it.due != null && it.due!! > data.weekDays.last() },
            "No date" to open.filter { it.due == null },
        )
        1 -> Priority.entries.reversed().map { p -> (if (p == Priority.None) "No priority" else "${p.name} priority") to open.filter { it.priority == p } }
        else -> data.courses.map { c -> c.code to open.filter { it.courseId == c.id } } + ("No course" to open.filter { it.courseId == null })
    }.map { (k, v) -> k to v.sortedWith(compareBy({ it.due?.toEpochDays() ?: Long.MAX_VALUE }, { it.dueTime?.mod ?: 1440 }, { -it.priority.level() })) }
        .filter { it.second.isNotEmpty() }
    val doneList = visible.filter { isDone(it) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Txt("Tasks", if (compact) Type.Title else Type.Display)
            Spacer(Modifier.width(14.dp))
            Txt("${data.tasks.count { !isDone(it) }} OPEN   ${data.tasks.count { isDone(it) }} DONE   ${data.tasks.count { data.overdue(it) && !isDone(it) }} OVERDUE", Type.mono(11.sp, Obs.Ink3), Modifier.padding(bottom = 6.dp))
            Spacer(Modifier.weight(1f))
            InstrumentButton("New task", mark = { Glyph(Mark.Task, Obs.Ink2, size = 10.dp) }, emphasised = true)
        }
        Spacer(Modifier.height(if (compact) 12.dp else 16.dp))
        // filters and sort
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Legend("Course", color = Obs.Ink4)
            Spacer(Modifier.width(10.dp))
            FilterChip("All", data.tasks.size, filter == null, null) { filter = null }
            data.courses.forEach { c ->
                FilterChip(c.code, data.tasks.count { it.courseId == c.id }, filter == c.id, Obs.ink(c)) { filter = if (filter == c.id) null else c.id }
            }
            FilterChip(if (compact) "None" else "No course", data.tasks.count { it.courseId == null }, filter == "", Obs.Ink3) { filter = if (filter == "") null else "" }
            Spacer(Modifier.weight(1f))
            Legend("Sort", color = Obs.Ink4)
            Spacer(Modifier.width(8.dp))
            Selector(listOf("Due", "Priority", "Course"), sort, { sort = it })
        }
        Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                ColumnHeads(compact)
                val rowH = if (compact) 30.dp else 32.dp
                groups.forEach { (label, tasks) ->
                    GroupRule(label, tasks.size, if (label == "Overdue") Obs.Signal else Obs.Ink3)
                    tasks.forEach { t -> TaskRow(data, t, isDone(t), t.id == selected, rowH, compact, { selected = t.id }) { done[t.id] = !isDone(t) } }
                }
                Box(Modifier.clickable { showDone = !showDone }) {
                    GroupRule(if (showDone) "Done" else "Done, hidden", doneList.size, Obs.Ink4)
                }
                if (showDone) doneList.forEach { t -> TaskRow(data, t, true, t.id == selected, rowH, compact, { selected = t.id }) { done[t.id] = !isDone(t) } }
            }
            Spacer(Modifier.width(if (compact) 20.dp else 32.dp))
            data.tasks.firstOrNull { it.id == selected }?.let {
                TaskDetail(data, it, isDone(it), compact, Modifier.width(if (compact) 330.dp else 410.dp).fillMaxHeight()) { done[it.id] = !isDone(it) }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, count: Int, active: Boolean, ink: androidx.compose.ui.graphics.Color?, onClick: () -> Unit) {
    val hover = rememberHover()
    Row(
        Modifier.padding(end = 4.dp).then(hover.modifier).clickable(onClick = onClick)
            .drawBehind { if (active) drawRect(Obs.NavyLift) }
            .reticle(active || hover.on, if (active) Obs.Ink2 else Obs.Ink4, 5.dp)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ink != null) { Box(Modifier.size(7.dp).background(ink)); Spacer(Modifier.width(6.dp)) }
        Txt(label, Type.mono(10.5.sp, if (active) Obs.Ink else Obs.Ink2))
        Spacer(Modifier.width(5.dp))
        Txt("$count", Type.mono(9.5.sp, Obs.Ink4))
    }
}

@Composable
private fun ColumnHeads(compact: Boolean) {
    Row(Modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(28.dp))
        Legend("Task", Modifier.weight(1f), color = Obs.Ink4)
        Legend("Est.", Modifier.width(if (compact) 48.dp else 60.dp), color = Obs.Ink4)
        Legend("Course", Modifier.width(if (compact) 66.dp else 78.dp), color = Obs.Ink4)
        Legend("Due", Modifier.width(if (compact) 92.dp else 116.dp), color = Obs.Ink4)
        Legend("Pri", Modifier.width(28.dp), color = Obs.Ink4)
    }
}

@Composable
private fun GroupRule(label: String, n: Int, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().height(26.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Legend(label, color = color)
        Spacer(Modifier.width(8.dp))
        Txt("$n", Type.mono(9.5.sp, Obs.Ink4))
        Spacer(Modifier.width(10.dp))
        Canvas(Modifier.weight(1f).height(1.dp)) { drawLine(Obs.Rule, Offset(0f, 0.5f), Offset(size.width, 0.5f), 1f) }
    }
}

@Composable
private fun TaskRow(
    data: SampleData, t: Task, isDone: Boolean, selected: Boolean, h: androidx.compose.ui.unit.Dp, compact: Boolean,
    onSelect: () -> Unit, onToggle: () -> Unit,
) {
    val hover = rememberHover()
    val c = data.course(t.courseId)
    val lead = if (isDone) Obs.Ink4 else Obs.Ink
    Row(
        Modifier.fillMaxWidth().height(h).then(hover.modifier).clickable(onClick = onSelect)
            .drawBehind {
                if (selected) drawRect(Obs.NavyLift) else if (hover.on) drawRect(Obs.NavyLift.copy(alpha = 0.6f))
                drawLine(Obs.Grid, Offset(28.dp.toPx(), size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            .reticle(selected, Obs.Ink, 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp).fillMaxHeight().clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
            Glyph(if (isDone) Mark.Done else Mark.Task, if (isDone) Obs.Ink4 else if (hover.on || selected) Obs.Ink else Obs.Ink2, size = 11.dp)
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Txt(t.title, Type.Body, Modifier.weight(1f, fill = false), color = lead)
            if (t.recurring) { Spacer(Modifier.width(8.dp)); Glyph(Mark.Recurring, Obs.Ink3, size = 10.dp) }
            if (t.subtasksTotal > 0) { Spacer(Modifier.width(10.dp)); SubtaskTally(t.subtasksDone, t.subtasksTotal, isDone) }
            if (t.notes != null) { Spacer(Modifier.width(8.dp)); Txt("note", Type.mono(9.sp, Obs.Ink4)) }
            Spacer(Modifier.width(8.dp))
        }
        Txt(t.estimateMinutes?.let { minutesText(it) } ?: "–", Type.mono(10.sp, if (isDone) Obs.Ink4 else Obs.Ink2), Modifier.width(if (compact) 48.dp else 60.dp))
        Txt(c?.code ?: "–", Type.mono(10.sp, if (isDone) Obs.Ink4 else if (c != null) Obs.ink(c) else Obs.Ink4), Modifier.width(if (compact) 66.dp else 78.dp))
        Txt(dueText(data, t, isDone), Type.mono(10.sp, if (!isDone && data.overdue(t)) Obs.Signal else if (isDone) Obs.Ink4 else Obs.Ink2), Modifier.width(if (compact) 92.dp else 116.dp))
        Canvas(Modifier.width(28.dp).height(12.dp).padding(end = 14.dp)) { drawPriority(t.priority.level(), if (isDone) Obs.Ink4 else Obs.Ink2, Obs.Grid) }
    }
}

private fun dueText(data: SampleData, t: Task, isDone: Boolean): String {
    val d = t.due ?: return "–"
    val rel = d.relativeTo(data.today)
    return when {
        !isDone && d < data.today -> "${d.dm()}  ${daysBetween(d, data.today)}d late"
        t.dueTime != null -> "$rel ${t.dueTime!!.hhmm()}"
        else -> rel
    }
}

/** Subtasks as a row of small squares, filled for each one done. */
@Composable
private fun SubtaskTally(done: Int, total: Int, faded: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width((total * 7).dp).height(8.dp)) {
            for (i in 0 until total) {
                val x = i * 7.dp.toPx()
                val col = if (faded) Obs.Ink4 else Obs.Ink3
                if (i < done) drawRect(col, Offset(x, 1f), androidx.compose.ui.geometry.Size(5.dp.toPx(), 5.dp.toPx()))
                else drawRect(col, Offset(x + 0.5f, 1.5f), androidx.compose.ui.geometry.Size(5.dp.toPx() - 1f, 5.dp.toPx() - 1f), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            }
        }
        Spacer(Modifier.width(4.dp))
        Txt("$done/$total", Type.mono(9.sp, Obs.Ink3))
    }
}

@Composable
private fun TaskDetail(data: SampleData, t: Task, isDone: Boolean, compact: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val c = data.course(t.courseId)
    val ink = Obs.ink(c)
    Column(modifier.ruleLeft(Obs.Rule).padding(start = if (compact) 20.dp else 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Legend("Selected task", color = Obs.Ink4)
            Spacer(Modifier.weight(1f))
            if (c != null) Txt(c.code, Type.mono(10.sp, ink, medium = true))
        }
        Spacer(Modifier.height(8.dp))
        Txt(t.title, Type.Title.copy(fontSize = if (compact) 22.sp else 25.sp, lineHeight = if (compact) 27.sp else 30.sp), maxLines = 2, color = if (isDone) Obs.Ink3 else Obs.Ink)
        Spacer(Modifier.height(14.dp))
        val dueLine = t.due?.let { d ->
            val target = LocalDateTime(d, t.dueTime ?: LocalTime(23, 59))
            "${d.wdm()}${t.dueTime?.let { " " + it.hhmm() } ?: ""}" to countdown(data.now, target)
        }
        Coord("Due", dueLine?.first ?: "No date", dueLine?.second)
        Coord("Priority", t.priority.name.let { if (it == "None") "None" else it }, null, priority = t.priority.level())
        Coord("Estimate", t.estimateMinutes?.let { minutesText(it) } ?: "None", null)
        Coord("Subtasks", if (t.subtasksTotal > 0) "${t.subtasksDone} of ${t.subtasksTotal} done" else "None", null, tally = (t.subtasksTotal > 0) to t)
        Coord("Course", c?.name ?: "None", null, ink = if (c != null) ink else null)
        Coord("Repeats", if (t.recurring) "Yes" else "No", null)
        if (t.notes != null) {
            Spacer(Modifier.height(14.dp))
            Legend("Notes", color = Obs.Ink4)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.ruleLeft(Obs.RuleStrong).padding(start = 12.dp)) {
                Txt(t.notes!!, Type.BodyLight.copy(color = Obs.Ink), maxLines = 4)
            }
        }
        if (t.due != null && c != null) {
            Spacer(Modifier.height(18.dp))
            Approach(data, t, compact)
        }
        if (c != null) {
            val ahead = data.assignmentsOf(c.id).filter { !it.submitted && it.due.absMinutes() >= data.now.absMinutes() }
            if (ahead.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Legend("${c.code} deadlines ahead", color = Obs.Ink4)
                }
                Spacer(Modifier.height(4.dp))
                ahead.take(if (compact) 1 else 2).forEach { a ->
                    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(if (a.isExam) Mark.Exam else Mark.Deadline, ink, size = 9.dp)
                        Spacer(Modifier.width(8.dp))
                        Txt(a.title, Type.Small.copy(color = Obs.Ink), Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Txt(countdown(data.now, a.due), Type.mono(10.sp, Obs.Ink2))
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 17.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt("${a.due.date.wdm()} ${a.due.time.hhmm()}", Type.mono(9.5.sp, Obs.Ink3), Modifier.width(110.dp))
                        EffortScale(a.loggedMinutes, a.estimateMinutes, ink, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Txt("${minutesText(a.loggedMinutes)}/${minutesText(a.estimateMinutes)}", Type.mono(9.5.sp, Obs.Ink3))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row {
            InstrumentButton(if (isDone) "Mark open" else "Mark done", mark = { Glyph(if (isDone) Mark.Task else Mark.Done, Obs.Ink2, size = 10.dp) }, onClick = onToggle)
            Spacer(Modifier.width(8.dp))
            InstrumentButton("Edit")
        }
    }
}

@Composable
private fun Coord(
    label: String, value: String, figure: String?, priority: Int? = null, tally: Pair<Boolean, Task>? = null,
    ink: androidx.compose.ui.graphics.Color? = null,
) {
    Row(Modifier.fillMaxWidth().height(26.dp).ruleBottom(Obs.Grid), verticalAlignment = Alignment.CenterVertically) {
        Legend(label, Modifier.width(84.dp), color = Obs.Ink3)
        if (ink != null) { Box(Modifier.size(7.dp).background(ink)); Spacer(Modifier.width(7.dp)) }
        Txt(value, Type.Small.copy(color = Obs.Ink), Modifier.weight(1f, fill = tally == null && (priority ?: 0) == 0))
        if (priority != null && priority > 0) {
            Spacer(Modifier.width(10.dp))
            Canvas(Modifier.width(12.dp).height(12.dp)) { drawPriority(priority, Obs.Ink2, Obs.Grid) }
        }
        if (tally != null && tally.first) { Spacer(Modifier.width(10.dp)); SubtaskTally(tally.second.subtasksDone, tally.second.subtasksTotal, false) }
        if (tally != null || (priority ?: 0) > 0) Spacer(Modifier.weight(1f))
        if (figure != null) Txt(figure, Type.mono(10.sp, Obs.Signal))
    }
}

/**
 * The run-up to the due date: days on a scale from today, the meridian at now, the due
 * mark, and the course's planned study sessions plotted where they fall.
 */
@Composable
private fun Approach(data: SampleData, t: Task, compact: Boolean) {
    val measurer = rememberTextMeasurer()
    val c = data.course(t.courseId)!!
    val ink = Obs.ink(c)
    val days = (daysBetween(data.today, t.due!!) + 1).toInt().coerceIn(2, 7)
    val sessions = data.plan.filter { it.courseId == c.id && it.date >= data.today && it.date <= t.due!! }
    val classes = data.events.filter { it.courseId == c.id && it.start != null && it.date >= data.today && it.date <= t.due!! }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Legend("Run-up to due date", color = Obs.Ink4)
            Spacer(Modifier.weight(1f))
            Txt("${sessions.size} study sessions  ${minutesText(sessions.sumOf { it.end.mod - it.start.mod })}", Type.mono(9.5.sp, Obs.Ink3))
        }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(70.dp)) {
            val left = 0f
            val w = size.width
            val t0 = absMinutes(data.today, LocalTime(0, 0))
            val span = days * 1440f
            fun x(abs: Long) = left + (abs - t0) / span * w
            val yClass = 12f; val yStudy = 30f; val axis = 46f
            drawLine(Obs.Rule, Offset(0f, axis), Offset(w, axis), 1f)
            for (i in 0..days) {
                val xx = i * 1440f / span * w
                drawLine(Obs.Ink3, Offset(xx.coerceAtMost(w - 0.5f), axis), Offset(xx.coerceAtMost(w - 0.5f), axis + 5f), 1f)
                drawLine(Obs.Grid, Offset(xx.coerceAtMost(w - 0.5f), 0f), Offset(xx.coerceAtMost(w - 0.5f), axis), 1f)
                if (i < days) {
                    val d = data.today.plusDays(i)
                    val lab = measurer.measure("${d.dayOfWeek.shortName.uppercase()} ${d.day}", Type.mono(9.sp, if (i == 0) Obs.Ink else Obs.Ink3))
                    drawText(lab, topLeft = Offset(xx + (1440f / span * w - lab.size.width) / 2f, axis + 7f))
                }
            }
            classes.forEach { e -> drawMark(Mark.Event, Offset(x(absMinutes(e.date, e.start!!)), yClass), 9f, ink) }
            sessions.forEach { s ->
                val a = x(absMinutes(s.date, s.start)); val b = x(absMinutes(s.date, s.end))
                drawMark(Mark.Study, Offset((a + b) / 2f, yStudy), 9f, ink)
            }
            val due = x(absMinutes(t.due!!, t.dueTime ?: LocalTime(23, 59)))
            drawLine(Obs.Signal, Offset(due, 2f), Offset(due, axis), 1f, pathEffect = Dashed)
            drawMark(Mark.Deadline, Offset(due, axis), 10f, Obs.Signal)
            val nx = x(data.now.absMinutes())
            drawLine(Obs.Signal, Offset(nx, 0f), Offset(nx, axis), 1.4f)
        }
        Spacer(Modifier.height(4.dp))
        Row {
            LegendKey(Mark.Event, "${c.code} class", ink)
            LegendKey(Mark.Study, "Planned study", ink)
            LegendKey(Mark.Deadline, "Due", Obs.Signal)
        }
    }
}
