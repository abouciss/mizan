package app.daybook.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.Card
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.ContextMenu
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.DockSpacer
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.GroupPosition
import app.daybook.designsystem.Icon
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.MizanMark
import app.daybook.designsystem.Radius
import app.daybook.designsystem.RoundButton
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.courseColor
import app.daybook.designsystem.groupCell
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.model.Course
import app.daybook.domain.DayProgress
import app.daybook.domain.formatDate
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.minutesOfDay
import app.daybook.domain.startOfWeek
import app.daybook.feature.tasks.AddTaskRow
import app.daybook.feature.tasks.TaskDetailsSheet
import app.daybook.feature.tasks.TaskEditRow
import app.daybook.feature.tasks.TaskRow
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.plus
import org.koin.compose.viewmodel.koinViewModel

/**
 * Today on a phone, set as a page of a journal rather than a dashboard. Read from the top:
 *
 * 1. the mark, discreetly, and Settings;
 * 2. the day as a heading, its date, the greeting and what is left of it;
 * 3. the week, a day to a step, for going to another day;
 * 4. a line to write a task on;
 * 5. the day's schedule as a timeline, the present marked where it falls;
 * 6. what is overdue, what is due and the week ahead, grouped on cards of paper: the same
 *    tasks as everywhere, ticked, swiped done, opened and re-prioritised the same way;
 * 7. a note for the day.
 *
 * Everything is one scroll. The page itself stays open: only groups of rows sit on cards.
 */
@Composable
internal fun Journal(
    state: TodayUiState,
    courses: List<Course>,
    viewModel: TodayViewModel,
    onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
    onOpenPlan: () -> Unit,
) {
    val interactions = viewModel.interactions
    val all = state.rows.valueOrNull.orEmpty()
    // Today's events are on the journal's own timeline; the week ahead stays in the list.
    val rows = all.filterNot { (it is TodayRow.Event && !it.upcoming) || (it is TodayRow.Header && it.title == "Schedule") }
    val sections = remember(rows) { sectionsOf(rows) }
    var openTask by remember { mutableStateOf<String?>(null) }
    val courseNames = remember(courses) { courses.associate { it.id to it.name } }

    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.l),
    ) {
        item(key = "journal:head") { JournalHead(state, onOpenSettings) }
        item(key = "journal:week") { WeekStrip(state.today, onOpenDay = { onOpenDay(it, null) }) }
        item(key = "journal:capture") {
            // Close under the week: the strip and the line to write on are one head.
            Box(Modifier.padding(top = Spacing.m)) {
                AddTaskRow(
                    today = state.today,
                    onAdd = viewModel::add,
                    courses = courses,
                    onLeave = {},
                    placeholder = "Write a task for today…",
                )
            }
        }
        schedule(state, onOpenDay, onOpenPlan)
        if (state.rows.valueOrNull != null && rows.isEmpty()) {
            item(key = "journal:clear") { EmptyState("Nothing due. A clear page.", Modifier.padding(top = Spacing.l)) }
        }
        sections.forEach { section ->
            section.header?.let { header ->
                item(key = header.key) {
                    SectionHeader(
                        header.title,
                        detail = header.count?.toString(),
                        color = if (header.emphasis) Mizan.colors.danger else Mizan.colors.textPrimary,
                    )
                }
            }
            section.items.forEachIndexed { i, row ->
                val position = GroupPosition.of(i, section.items.size)
                item(key = row.key) {
                    Box(Modifier.animateItem().groupCell(position, Mizan.colors)) {
                        JournalRow(row, state, viewModel, position, onOpenTask = { openTask = it }, onOpenTasks = onOpenTasks, onOpenDay = onOpenDay)
                    }
                }
            }
        }
        item(key = "journal:note") { DayNote() }
        item(key = "journal:end") { DockSpacer() }
    }

    // A task opened from the page, in a sheet; it closes by itself if the task goes.
    val task = openTask?.let { id -> all.firstNotNullOfOrNull { (it as? TodayRow.TaskItem)?.task?.takeIf { t -> t.id == id } } }
    if (task != null) {
        TaskDetailsSheet(task, state.today, courses, courseNames, interactions, onDismiss = { openTask = null })
    }
}

/** The rows under each heading, so each group can sit on its own card. */
private data class Section(val header: TodayRow.Header?, val items: List<TodayRow>)

private fun sectionsOf(rows: List<TodayRow>): List<Section> {
    val out = mutableListOf<Section>()
    var header: TodayRow.Header? = null
    var items = mutableListOf<TodayRow>()
    fun flush() {
        if (items.isNotEmpty()) out += Section(header, items)
    }
    for (row in rows) {
        if (row is TodayRow.Header) {
            flush()
            header = row
            items = mutableListOf()
        } else {
            items += row
        }
    }
    flush()
    return out
}

@Composable
private fun JournalRow(
    row: TodayRow,
    state: TodayUiState,
    viewModel: TodayViewModel,
    position: GroupPosition,
    onOpenTask: (String) -> Unit,
    onOpenTasks: () -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
) {
    val interactions = viewModel.interactions
    when (row) {
        is TodayRow.TaskItem ->
            if (row.task.id == state.interaction.editingId) {
                TaskEditRow(row.task, state.today, interactions, onDone = {})
            } else {
                TaskRow(
                    row = row.row,
                    selected = false,
                    listFocused = false,
                    interactions = interactions,
                    onFocusList = {},
                    onOpenDetails = { onOpenTask(row.task.id) },
                    completing = row.task.id in state.interaction.completing,
                    ruled = !position.isLast,
                )
            }
        is TodayRow.AssignmentItem -> JournalAssignment(
            row,
            position,
            onToggle = { viewModel.toggle(row.assignment.id) },
            onOpen = { onOpenDay(row.assignment.dueDate, "assignment:${row.assignment.id}") },
        )
        is TodayRow.Event -> JournalEvent(row, state.today, position, onOpen = { onOpenDay(row.occurrence.date, "event:${row.occurrence.key}") })
        is TodayRow.ShowMore -> LinkCell("Show ${row.hidden} more", onClick = viewModel::toggleOverdueExpanded)
        is TodayRow.Later -> LinkCell("${row.count} more due later", onClick = onOpenTasks)
        is TodayRow.Header -> Unit
    }
}

/** The head of the day's page: the day as a title, its date, the greeting and what is left. */
@Composable
private fun JournalHead(state: TodayUiState, onOpenSettings: () -> Unit) {
    val colors = Mizan.colors
    Column(Modifier.fillMaxWidth().padding(top = Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MizanMark(30.dp)
            Spacer(Modifier.weight(1f))
            RoundButton(MizanIcon.Settings, "Settings", onOpenSettings)
        }
        Text(
            state.today.format(LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_FULL) }),
            Modifier.padding(top = Spacing.m),
            style = Mizan.type.title,
        )
        Text(
            state.today.format(LocalDate.Format { day(); chars(" "); monthName(MonthNames.ENGLISH_FULL) }) + " · Week ${isoWeekNumber(state.today)}",
            Modifier.padding(top = Spacing.xxs),
            style = Mizan.type.numeric,
            color = colors.textSecondary,
        )
        if (state.greeting.isNotEmpty()) {
            Text(state.greeting + ".", Modifier.padding(top = Spacing.l), style = Mizan.type.greeting, maxLines = 2)
        }
        state.dayLeft?.let {
            Text(it, Modifier.padding(top = Spacing.xxs), style = Mizan.type.body, color = colors.textSecondary, maxLines = 4)
        }
        DayProgressLine(state.progress, Modifier.padding(top = Spacing.m))
    }
}

/** How much of today's work is done: a sage line on a soft track, and the count. */
@Composable
private fun DayProgressLine(progress: DayProgress, modifier: Modifier = Modifier) {
    if (progress.total == 0) return
    val colors = Mizan.colors
    val shape = RoundedCornerShape(Radius.pill)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(6.dp).clip(shape).background(colors.separator)) {
            Box(Modifier.fillMaxWidth(progress.done.toFloat() / progress.total).fillMaxHeight().background(colors.accent, shape))
        }
        Text(
            if (progress.done == progress.total) "All ${progress.total} done" else "${progress.done} of ${progress.total} done",
            Modifier.padding(start = Spacing.m),
            style = Mizan.type.numeric,
            color = colors.textSecondary,
        )
    }
}

/**
 * The week the day falls in, Monday first: today in sage, the other days a tap away
 * (they open on the Calendar, which has every day's schedule).
 */
@Composable
private fun WeekStrip(today: LocalDate, onOpenDay: (LocalDate) -> Unit) {
    val colors = Mizan.colors
    val monday = today.startOfWeek()
    Row(Modifier.fillMaxWidth().padding(top = Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        for (i in 0 until 7) {
            val date = monday.plus(i, DateTimeUnit.DAY)
            val isToday = date == today
            val shape = RoundedCornerShape(Radius.large)
            Column(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (isToday) colors.accent else colors.card)
                    .clickable(enabled = !isToday, role = Role.Button, onClickLabel = "Open in Calendar") { onOpenDay(date) }
                    .padding(vertical = Spacing.s + Spacing.xxs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val ink = when {
                    isToday -> colors.onAccent
                    date < today -> colors.textTertiary
                    else -> colors.textPrimary
                }
                Text(
                    date.format(LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_ABBREVIATED) }),
                    style = Mizan.type.caption,
                    color = if (isToday) colors.onAccent else colors.textSecondary,
                )
                Text(date.day.toString(), Modifier.padding(top = 2.dp), style = Mizan.type.bodyStrong, color = ink)
            }
        }
    }
}

/**
 * The day's schedule as a timeline: the time in the margin, a fine line down the page
 * with a node for each entry, and the entry beside it, washed in its course's colour.
 * Past entries fade; the one under way is ringed in sage; the present is marked where it
 * falls between them. An entry opens where it lives: the Calendar, or the Plan for study.
 */
private fun LazyListScope.schedule(state: TodayUiState, onOpenDay: (LocalDate, String?) -> Unit, onOpenPlan: () -> Unit) {
    val agenda = state.agenda ?: return
    item(key = "journal:schedule") {
        SectionHeader("Schedule", detail = agenda.items.size.takeIf { it > 0 }?.toString())
    }
    if (agenda.allDay.isNotEmpty()) {
        item(key = "journal:allday") {
            Text(
                "All day · " + agenda.allDay.joinToString(", "),
                Modifier.padding(start = Spacing.xs, bottom = Spacing.s),
                style = Mizan.type.caption,
                color = Mizan.colors.textSecondary,
                maxLines = 3,
            )
        }
    }
    if (agenda.items.isEmpty()) {
        item(key = "journal:noschedule") { EmptyState("Nothing scheduled.") }
        return
    }
    val nowMinute = state.now.time.minutesOfDay()
    // The present goes before the first entry that hasn't started, unless one is under way;
    // after them all once the day's schedule is over.
    val underWay = agenda.items.any { it.current }
    val nowAt = when {
        underWay -> -1
        else -> agenda.items.indexOfFirst { it.startMinute > nowMinute }.let { if (it == -1) agenda.items.size else it }
    }
    val lastIndex = agenda.items.lastIndex
    agenda.items.forEachIndexed { i, entry ->
        if (i == nowAt) item(key = "journal:now") { NowNode(minuteLabel(nowMinute), first = i == 0, last = false) }
        item(key = "journal:${entry.key}") {
            TimelineEntry(
                entry,
                first = i == 0 && nowAt != 0,
                last = i == lastIndex && nowAt != agenda.items.size,
                onOpen = {
                    when {
                        entry.kind == AgendaKind.Study -> onOpenPlan()
                        entry.key.startsWith("event:") -> onOpenDay(state.today, entry.key)
                        else -> onOpenDay(state.today, null)
                    }
                },
            )
        }
    }
    if (nowAt == agenda.items.size) item(key = "journal:now") { NowNode(minuteLabel(nowMinute), first = false, last = true) }
}

private val TimeMargin = 52.dp
private val RailWidth = 22.dp

@Composable
private fun TimelineEntry(entry: AgendaItem, first: Boolean, last: Boolean, onOpen: () -> Unit) {
    val colors = Mizan.colors
    val ink = if (entry.past) colors.textTertiary else colors.textPrimary
    val deadline = entry.kind == AgendaKind.Deadline
    val tone = courseColor(entry.courseId)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        // The margin: when it starts, and when it ends in fainter ink.
        Column(Modifier.width(TimeMargin).padding(top = Spacing.m)) {
            Text(minuteLabel(entry.startMinute), style = Mizan.type.numeric, color = if (entry.current) colors.accent else ink)
            if (!deadline) Text(minuteLabel(entry.endMinute), style = Mizan.type.numeric, color = colors.textTertiary)
        }
        Rail(first, last) {
            when {
                entry.current -> Box(Modifier.size(14.dp).border(2.dp, colors.accent.copy(alpha = 0.35f), CircleShape).padding(3.dp).background(colors.accent, CircleShape))
                entry.past -> Box(Modifier.size(8.dp).background(colors.rule, CircleShape))
                else -> Box(Modifier.size(10.dp).border(1.5.dp, colors.textTertiary, CircleShape))
            }
        }
        val shape = RoundedCornerShape(Radius.large)
        Column(
            Modifier
                .weight(1f)
                .padding(start = Spacing.xs, bottom = Spacing.s)
                .clip(shape)
                .background(
                    when {
                        deadline -> colors.background
                        tone != null -> tone.copy(alpha = if (colors.isDark) 0.18f else 0.11f)
                        else -> colors.card
                    },
                )
                .then(if (entry.current) Modifier.border(1.5.dp, colors.accent, shape) else Modifier)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = Spacing.m + Spacing.xxs, vertical = Spacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (deadline) {
                    Icon(MizanIcon.Flag, if (entry.past) colors.textTertiary else colors.danger, Modifier.padding(end = Spacing.s), size = 16.dp)
                } else {
                    CourseMark(entry.courseId, Modifier.padding(end = Spacing.s))
                }
                Text(entry.title, style = if (entry.current) Mizan.type.bodyStrong else Mizan.type.body, color = ink, maxLines = 2)
            }
            val note = listOfNotNull(kindLabel(entry.kind), entry.detail).joinToString(" · ")
            if (note.isNotEmpty()) Text(note, Modifier.padding(top = Spacing.xxs), style = Mizan.type.caption, color = colors.textSecondary, maxLines = 2)
        }
    }
}

/** Where the present falls on the day: the time in sage, a sage node, and a fine sage rule. */
@Composable
private fun NowNode(time: String, first: Boolean, last: Boolean) {
    val accent = Mizan.colors.accent
    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time, Modifier.width(TimeMargin), style = Mizan.type.numeric, color = accent)
        Rail(first, last, nodeTop = 15.dp) { Box(Modifier.size(10.dp).background(accent, CircleShape)) }
        Box(Modifier.weight(1f).padding(start = Spacing.xs).height(1.5.dp).background(accent.copy(alpha = 0.7f)))
        Text("NOW", Modifier.padding(start = Spacing.s), style = Mizan.type.label, color = accent)
    }
}

/** The timeline's spine through an entry's height, with [node] on it near the top. */
@Composable
private fun Rail(first: Boolean, last: Boolean, nodeTop: androidx.compose.ui.unit.Dp = 17.dp, node: @Composable () -> Unit) {
    val line = Mizan.colors.separator
    Box(
        Modifier
            .width(RailWidth)
            .fillMaxHeight()
            .drawBehind {
                val x = size.width / 2
                val w = 1.5.dp.toPx()
                val top = if (first) nodeTop.toPx() + 4.dp.toPx() else 0f
                val bottom = if (last) nodeTop.toPx() + 4.dp.toPx() else size.height
                if (bottom > top) drawRect(line, Offset(x - w / 2, top), Size(w, bottom - top))
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.padding(top = nodeTop)) { node() }
    }
}

/** An assignment on the journal: the circle submits it; a tap opens it on the Calendar. */
@Composable
private fun JournalAssignment(row: TodayRow.AssignmentItem, position: GroupPosition, onToggle: () -> Unit, onOpen: () -> Unit) {
    val colors = Mizan.colors
    val a = row.assignment
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    ListRow(
        onClick = onOpen,
        onContextMenu = { menuAt = it },
        ruled = !position.isLast,
        leading = { Checkbox(a.isSubmitted, onCheckedChange = { onToggle() }) },
    ) {
        Column(Modifier.padding(vertical = Spacing.s)) {
            Text(
                a.title,
                style = if (a.isSubmitted) Mizan.type.body.copy(textDecoration = TextDecoration.LineThrough) else Mizan.type.body,
                color = if (a.isSubmitted) colors.textTertiary else colors.textPrimary,
                maxLines = 2,
            )
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                row.dueLabel?.let {
                    Text(
                        it,
                        style = Mizan.type.caption,
                        color = when {
                            a.isSubmitted -> colors.textTertiary
                            row.overdue -> colors.danger
                            else -> colors.accent
                        },
                    )
                    Text("  ·  ", style = Mizan.type.caption, color = colors.textTertiary)
                }
                CourseMark(a.courseId, Modifier.padding(end = Spacing.xs))
                Text(row.courseName?.let { "Assignment · $it" } ?: "Assignment", Modifier.weight(1f, fill = false), style = Mizan.type.caption, color = colors.textSecondary)
            }
        }
    }
    menuAt?.let { position ->
        ContextMenu(
            position,
            listOf(
                MenuEntry.Item(if (a.isSubmitted) "Mark as not submitted" else "Mark as submitted", onClick = onToggle),
                MenuEntry.Item("Open in Calendar", onClick = onOpen),
            ),
            onDismiss = { menuAt = null },
            title = a.title,
        )
    }
}

/** An event in the week ahead: its title, then the day, the time and where. */
@Composable
private fun JournalEvent(row: TodayRow.Event, today: LocalDate, position: GroupPosition, onOpen: () -> Unit) {
    val colors = Mizan.colors
    ListRow(onClick = onOpen, ruled = !position.isLast) {
        Row(Modifier.padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            CourseMark(row.occurrence.event.courseId, Modifier.padding(end = Spacing.m))
            Column(Modifier.weight(1f)) {
                Text(row.occurrence.title, style = if (row.isExam) Mizan.type.bodyStrong else Mizan.type.body, maxLines = 2)
                Text(
                    listOfNotNull(formatDate(row.occurrence.date, today), row.time, "Exam".takeIf { row.isExam }, row.detail).joinToString(" · "),
                    Modifier.padding(top = 2.dp),
                    style = Mizan.type.caption,
                    color = colors.textSecondary,
                    maxLines = 2,
                )
            }
            Icon(MizanIcon.Forward, colors.textTertiary, size = 16.dp)
        }
    }
}

/** A quiet way on, as the last row of a card: "Show 3 more", "2 more due later". */
@Composable
private fun LinkCell(text: String, onClick: () -> Unit) {
    val colors = Mizan.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = Mizan.type.caption, color = colors.accent)
        Icon(MizanIcon.Forward, colors.accent, size = 16.dp)
    }
}

/**
 * A note for the day, at the foot of its page: a few lines about how it went or what to
 * remember. Saved as you write (a moment after you stop) and when you leave the field.
 */
@Composable
private fun DayNote(viewModel: DayNoteViewModel = koinViewModel()) {
    val colors = Mizan.colors
    val date by viewModel.date.collectAsStateWithLifecycle()
    val stored by viewModel.note.collectAsStateWithLifecycle()
    Column {
        SectionHeader("Note")
        Card {
            val saved = stored
            if (saved == null) {
                Spacer(Modifier.height(96.dp))
            } else {
                // Read once per day, then the field owns the text: saving never resets what you type.
                var value by remember(date) { mutableStateOf(TextFieldValue(saved)) }
                LaunchedEffect(date, value.text) {
                    if (value.text == saved) return@LaunchedEffect
                    delay(700)
                    viewModel.save(date, value.text)
                }
                TextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = "How is the day going? Anything to remember…",
                    bare = true,
                    singleLine = false,
                    style = Mizan.type.entry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .padding(horizontal = Spacing.l, vertical = Spacing.m)
                        .onFocusChanged { if (!it.isFocused && value.text != saved) viewModel.save(date, value.text) },
                )
            }
        }
        Text("Kept on this device.", Modifier.padding(start = Spacing.xs, top = Spacing.xs), style = Mizan.type.caption, color = colors.textTertiary)
    }
}

private fun kindLabel(kind: AgendaKind): String? = when (kind) {
    AgendaKind.Class -> "Class"
    AgendaKind.Appointment -> null
    AgendaKind.Exam -> "Exam"
    AgendaKind.Study -> "Planned study"
    AgendaKind.Deadline -> "Due"
}

private fun minuteLabel(minute: Int): String {
    val m = minute.coerceIn(0, 24 * 60)
    return "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"
}
