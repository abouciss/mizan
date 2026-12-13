package app.daybook.prototypes.archive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm

/* 03 Tasks */

private class TaskState {
    var selected by mutableStateOf<String?>("t8")
    var filter by mutableStateOf("all")
    var sort by mutableStateOf("Due date")
    var showDone by mutableStateOf(true)
    val done: SnapshotStateMap<String, Boolean> = mutableStateMapOf()
}

private fun TaskState.isDone(t: Task) = done[t.id] ?: t.done

@Composable
fun TasksScreen(data: SampleData) {
    val st = remember { TaskState() }
    ArchivePage(data, Section.Tasks, index = { TasksIndex(data, st) }) {
        val compact = LocalCompact.current
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) { TaskTable(data, st) }
            Spacer(Modifier.width(if (compact) 22.dp else 30.dp))
            VRule(Ink.Rule)
            Spacer(Modifier.width(if (compact) 22.dp else 30.dp))
            Column(Modifier.width(if (compact) 286.dp else 340.dp).fillMaxHeight()) {
                val t = data.tasks.firstOrNull { it.id == st.selected }
                if (t != null) TaskDetail(data, t, st)
            }
        }
    }
}

@Composable
private fun ColumnScope.TasksIndex(data: SampleData, st: TaskState) {
    val compact = LocalCompact.current
    val open = data.tasks.count { !st.isDone(it) }
    FolioHead(Section.Tasks, "$open open  ·  ${data.tasks.size - open} done")
    Label("Filter")
    Spacer(Modifier.height(6.dp))
    IndexOption("All tasks", data.tasks.size.toString(), st.filter == "all") { st.filter = "all" }
    data.courses.forEach { c ->
        IndexOption(c.code, data.tasksOf(c.id).size.toString(), st.filter == c.id, swatch = Ink.course(c)) { st.filter = c.id }
    }
    IndexOption("No course", data.tasks.count { it.courseId == null }.toString(), st.filter == "none") { st.filter = "none" }
    Spacer(Modifier.height(if (compact) 16.dp else 24.dp))
    Label("Order within groups")
    Spacer(Modifier.height(6.dp))
    listOf("Due date", "Priority", "Course").forEach { IndexOption(it, null, st.sort == it) { st.sort = it } }
    Spacer(Modifier.height(if (compact) 16.dp else 24.dp))
    Label("Completed")
    Spacer(Modifier.height(6.dp))
    IndexOption("Shown in place", null, st.showDone) { st.showDone = true }
    IndexOption("Hidden", null, !st.showDone) { st.showDone = false }
}

/** An entry in the index column: active carries a vermilion rule at the left edge. */
@Composable
fun IndexOption(text: String, count: String?, active: Boolean, swatch: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    val compact = LocalCompact.current
    val i = interaction(onClick)
    Row(
        Modifier.fillMaxWidth().height(if (compact) 23.dp else 25.dp).then(i.modifier).drawBehind {
            if (active) drawRect(Ink.Vermilion, Offset(0f, 3.dp.toPx()), Size(2.dp.toPx(), size.height - 6.dp.toPx()))
        }.padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swatch != null) { Mark(MarkKind.Swatch, color = swatch, size = 8.dp); Spacer(Modifier.width(7.dp)) }
        val c = if (active || i.hovered) Ink.Sumi else Ink.Ink2
        Txt(
            text,
            (if (active) Type.bodyStrong(c, 12.5.sp) else Type.body(c, 12.5.sp))
                .copy(textDecoration = if (i.hovered && !active) TextDecoration.Underline else null),
            Modifier.weight(1f),
        )
        if (count != null) Txt(count, Type.meta(Ink.Ink3, 10.5.sp))
    }
}

private class Cols(val mark: Dp, val ref: Dp, val course: Dp, val due: Dp, val est: Dp, val pri: Dp)

@Composable
private fun cols() = if (LocalCompact.current) Cols(20.dp, 40.dp, 76.dp, 102.dp, 44.dp, 22.dp)
else Cols(24.dp, 46.dp, 92.dp, 128.dp, 54.dp, 24.dp)

@Composable
private fun TaskTable(data: SampleData, st: TaskState) {
    val c = cols()
    val compact = LocalCompact.current
    // column heads, like a register
    Row(Modifier.fillMaxWidth().bottomRule(Ink.RuleStrong).padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Spacer(Modifier.width(c.mark))
        Label("Ref", Modifier.width(c.ref).padding(start = 4.dp))
        Label("Entry", Modifier.weight(1f))
        Label("Course", Modifier.width(c.course))
        Label("Due", Modifier.width(c.due))
        Label("Est.", Modifier.width(c.est))
        Label("Pri.", Modifier.width(c.pri))
    }
    val visible = data.tasks.filter {
        when (st.filter) { "all" -> true; "none" -> it.courseId == null; else -> it.courseId == st.filter }
    }.filter { st.showDone || !st.isDone(it) }
    val groups = listOf(
        "Overdue" to visible.filter { !st.isDone(it) && it.due != null && it.due!! < data.today },
        "Today" to visible.filter { it.due == data.today },
        "Upcoming" to visible.filter { it.due != null && it.due!! > data.today },
        "No date" to visible.filter { it.due == null },
    )
    val order: Comparator<Task> = when (st.sort) {
        "Priority" -> compareByDescending<Task> { it.priority.ordinal }.thenBy { it.due }.thenBy { it.dueTime }
        "Course" -> compareBy<Task> { data.course(it.courseId)?.code ?: "~" }.thenBy { it.due }
        else -> compareBy<Task>({ it.due }, { it.dueTime == null }, { it.dueTime }, { -it.priority.ordinal })
    }
    groups.forEachIndexed { gi, (name, items) ->
        Row(
            Modifier.fillMaxWidth().padding(top = if (gi == 0) 10.dp else if (compact) 12.dp else 16.dp, bottom = 3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Txt("03.${gi + 1}", Type.ref(if (name == "Overdue" && items.isNotEmpty()) Ink.Vermilion else Ink.Ink3, 9.5.sp), Modifier.width(c.mark + c.ref).padding(bottom = 3.dp))
            Txt(name, Type.bodyStrong(size = 13.5.sp))
            Spacer(Modifier.width(8.dp))
            Txt("${items.size}", Type.meta(Ink.Ink3, 10.5.sp), Modifier.padding(bottom = 1.dp))
        }
        HRule(Ink.Ink4)
        if (items.isEmpty()) {
            Row(Modifier.fillMaxWidth().height(26.dp).bottomRule(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(c.mark + c.ref))
                Txt("None under this filter", Type.meta(Ink.Ink4, 11.sp))
            }
        }
        items.sortedWith(compareBy<Task> { st.isDone(it) }.then(order)).forEach { t -> TaskRow(data, t, st, c) }
    }
}

@Composable
private fun TaskRow(data: SampleData, t: Task, st: TaskState, c: Cols) {
    val compact = LocalCompact.current
    val done = st.isDone(t)
    val due = t.due
    val overdue = !done && due != null && due < data.today
    val selected = st.selected == t.id
    val i = interaction { st.selected = t.id }
    val course = data.course(t.courseId)
    Row(
        Modifier.fillMaxWidth().height(if (compact) 28.dp else 31.dp).then(i.modifier)
            .background(if (selected) Ink.Sheet else androidx.compose.ui.graphics.Color.Transparent)
            .drawBehind {
                drawRect(Ink.Rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
                if (selected) drawRect(Ink.Vermilion, Offset.Zero, Size(2.dp.toPx(), size.height))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val mi = interaction { st.done[t.id] = !done }
        Box(Modifier.width(c.mark).fillMaxHeight().then(mi.modifier), contentAlignment = Alignment.Center) {
            Mark(
                when { done -> MarkKind.Done; overdue -> MarkKind.Overdue; else -> MarkKind.Open },
                color = when { done -> Ink.Ink4; mi.hovered -> Ink.Sumi; else -> Ink.Ink2 }, size = 9.dp,
            )
        }
        Txt(t.ref(), Type.ref(if (selected) Ink.Sumi else Ink.Ink3, 9.5.sp), Modifier.width(c.ref).padding(start = 4.dp))
        Row(Modifier.weight(1f).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(
                t.title,
                (if (selected) Type.bodyStrong(Ink.Sumi, 13.sp) else Type.body(if (done) Ink.Ink3 else Ink.Sumi, 13.sp)).copy(
                    textDecoration = when { done -> TextDecoration.LineThrough; i.hovered && !selected -> TextDecoration.Underline; else -> null },
                ),
                Modifier.weight(1f, fill = false),
            )
            if (t.subtasksTotal > 0) {
                Spacer(Modifier.width(10.dp))
                Txt("${t.subtasksDone}/${t.subtasksTotal}", Type.meta(Ink.Ink2, 10.sp))
                Spacer(Modifier.width(3.dp))
                Txt("parts", Type.meta(Ink.Ink3, 10.sp))
            }
            if (t.recurring) {
                Spacer(Modifier.width(10.dp))
                Txt("REPEATS", Type.label(Ink.Ink3, 8.sp))
            }
        }
        Row(Modifier.width(c.course), verticalAlignment = Alignment.CenterVertically) {
            if (course != null) {
                Mark(MarkKind.Swatch, color = Ink.course(course), size = 8.dp)
                Spacer(Modifier.width(6.dp))
                Txt(course.code, Type.meta(if (done) Ink.Ink3 else Ink.Ink2, 10.5.sp))
            } else Txt("—", Type.meta(Ink.Ink4, 10.5.sp))
        }
        val dueText = when {
            t.due == null -> "—"
            t.due == data.today -> "Today" + (t.dueTime?.let { " · ${it.hhmm()}" } ?: "")
            else -> t.due!!.shortDate().let { if (compact) it.substringBeforeLast(' ') else it } + (t.dueTime?.let { " · ${it.hhmm()}" } ?: "")
        }
        Txt(dueText, Type.meta(if (overdue) Ink.Vermilion else if (t.due == null) Ink.Ink4 else Ink.Ink2, 10.5.sp).copy(
            fontWeight = if (overdue) androidx.compose.ui.text.font.FontWeight.Medium else null,
        ), Modifier.width(c.due))
        Txt(t.estimateMinutes?.let { duration(it) } ?: "—", Type.meta(if (t.estimateMinutes == null) Ink.Ink4 else Ink.Ink2, 10.5.sp), Modifier.width(c.est))
        Box(Modifier.width(c.pri)) { PriorityTicks(t.priority) }
    }
}

@Composable
private fun ColumnScope.TaskDetail(data: SampleData, t: Task, st: TaskState) {
    val compact = LocalCompact.current
    val course = data.course(t.courseId)
    val done = st.isDone(t)
    Row(Modifier.fillMaxWidth().bottomRule(Ink.RuleStrong).padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Label("Entry", color = Ink.Ink2)
        Spacer(Modifier.weight(1f))
        Txt(t.ref(), Type.ref(Ink.Sumi, 10.sp))
    }
    Spacer(Modifier.height(if (compact) 12.dp else 16.dp))
    Txt(t.title, Type.title(if (compact) 20.sp else 23.sp), maxLines = 2)
    Spacer(Modifier.height(6.dp))
    if (course != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Mark(MarkKind.Swatch, color = Ink.course(course), size = 8.dp)
        Spacer(Modifier.width(7.dp))
        Txt("${course.code}  ·  ${course.name}", Type.meta(Ink.Ink2, 11.sp))
    }
    Spacer(Modifier.height(if (compact) 10.dp else 14.dp))
    val kw = 84.dp
    val vs = Type.body(size = 13.sp)
    val due = t.due
    if (due != null) Field(
        "Due", "${due.dayOfWeek.fullName} ${due.day} ${due.month.fullName}" + (t.dueTime?.let { ", ${it.hhmm()}" } ?: ""),
        keyWidth = kw, valueStyle = vs, note = daysFrom(due.toEpochDays() - data.today.toEpochDays()),
    ) else Field("Due", "No date", keyWidth = kw, valueStyle = vs)
    Row(Modifier.fillMaxWidth().bottomRule().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("Priority", Modifier.width(kw))
        Txt(priorityName(t.priority), vs)
        Spacer(Modifier.width(10.dp))
        PriorityTicks(t.priority)
    }
    Field("Estimate", t.estimateMinutes?.let { duration(it) } ?: "Not estimated", keyWidth = kw, valueStyle = vs)
    if (t.subtasksTotal > 0) Row(Modifier.fillMaxWidth().bottomRule().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("Parts", Modifier.width(kw))
        Txt("${t.subtasksDone} of ${t.subtasksTotal} complete", vs)
        Spacer(Modifier.width(10.dp))
        Row {
            repeat(t.subtasksTotal) { k ->
                Canvas(Modifier.padding(end = 3.dp).size(8.dp)) {
                    if (k < t.subtasksDone) drawRect(Ink.Ink2) else drawRect(Ink.Ink3, style = Stroke(1.dp.toPx()))
                }
            }
        }
    }
    Field("Repeats", if (t.recurring) "Yes" else "No", keyWidth = kw, valueStyle = vs)
    Field("Status", if (done) "Done" else if (data.overdue(t)) "Overdue" else "Open", keyWidth = kw, valueStyle = vs)
    Spacer(Modifier.height(if (compact) 14.dp else 18.dp))
    Label("Notes")
    Spacer(Modifier.height(4.dp))
    val lineH = 22.dp
    Box(
        Modifier.fillMaxWidth().height(lineH * (if (compact) 3 else 4)).drawBehind {
            var yy = lineH.toPx()
            while (yy <= size.height + 0.5f) { drawLine(Ink.Rule, Offset(0f, yy - 1), Offset(size.width, yy - 1), 1.dp.toPx()); yy += lineH.toPx() }
        },
    ) {
        Txt(t.notes ?: "", Type.body(Ink.Ink2, 13.sp).copy(lineHeight = 22.sp), maxLines = if (compact) 3 else 4)
    }
    // the course's nearest open coursework, for context
    val nearest = course?.let { c -> data.assignmentsOf(c.id).firstOrNull { !it.submitted && it.due >= data.now } }
    if (nearest != null) {
        Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
        Label("Nearest coursework in ${course.code}")
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mark(if (nearest.isExam) MarkKind.Exam else MarkKind.Deadline, color = Ink.course(course), size = 8.dp)
            Spacer(Modifier.width(8.dp))
            Txt(nearest.title, Type.body(size = 12.5.sp), Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("${nearest.due.date.shortDate()} · ${nearest.due.time.hhmm()}", Type.meta(Ink.Ink2, 10.5.sp), Modifier.padding(start = 16.dp).width(if (compact) 104.dp else 118.dp))
            ProgressRule(nearest.loggedMinutes, nearest.estimateMinutes, Modifier.weight(1f), Ink.course(course))
            Spacer(Modifier.width(8.dp))
            Txt("${duration(nearest.loggedMinutes)} / ${duration(nearest.estimateMinutes)}", Type.meta(Ink.Ink3, 10.sp))
        }
    }
    // other open entries filed under the same course
    val siblings = course?.let { cc -> data.tasksOf(cc.id).filter { it.id != t.id && !st.isDone(it) } }.orEmpty()
    if (siblings.isNotEmpty()) {
        Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
        Label("Also filed under ${course!!.code}")
        Spacer(Modifier.height(4.dp))
        siblings.forEach { s ->
            val si = interaction { st.selected = s.id }
            Row(Modifier.fillMaxWidth().height(24.dp).then(si.modifier), verticalAlignment = Alignment.CenterVertically) {
                Mark(MarkKind.Open, color = Ink.Ink2, size = 8.dp)
                Spacer(Modifier.width(8.dp))
                Txt(s.ref(), Type.ref(Ink.Ink3, 9.sp), Modifier.width(36.dp))
                Txt(s.title, Type.body(size = 12.5.sp).copy(textDecoration = if (si.hovered) TextDecoration.Underline else null), Modifier.weight(1f))
                Txt(s.due?.shortDate() ?: "—", Type.meta(Ink.Ink2, 10.5.sp))
            }
        }
    }
    Box(Modifier.fillMaxWidth().weight(1f))
    HRule(Ink.Rule)
    Spacer(Modifier.height(10.dp))
    Row {
        TextAction(if (done) "Reopen" else "Mark done", style = Type.bodyStrong(Ink.Sumi, 12.5.sp)) { st.done[t.id] = !done }
        Spacer(Modifier.width(20.dp))
        TextAction("Edit", style = Type.body(Ink.Ink2, 12.5.sp))
        Spacer(Modifier.width(20.dp))
        TextAction("Postpone a day", style = Type.body(Ink.Ink2, 12.5.sp))
    }
}

fun daysFrom(diff: Long): String = when {
    diff == 0L -> "Today"
    diff == 1L -> "Tomorrow"
    diff > 1 -> "In $diff days"
    diff == -1L -> "Yesterday"
    else -> "${-diff} days ago"
}
