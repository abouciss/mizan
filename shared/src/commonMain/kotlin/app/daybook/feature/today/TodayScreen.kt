package app.daybook.feature.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.CourseLabel
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.ContextMenu
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListLeadingWidth
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.EventTiming
import app.daybook.domain.formatLongDate
import app.daybook.feature.tasks.ActionNoticeHost
import app.daybook.feature.tasks.AddTaskRow
import app.daybook.feature.tasks.KeepSelectionVisible
import app.daybook.feature.tasks.TaskEditRow
import app.daybook.feature.tasks.TaskRow
import app.daybook.feature.tasks.handleTaskListKey
import app.daybook.feature.tasks.handleUndoKey
import org.koin.compose.viewmodel.koinViewModel
import kotlinx.datetime.LocalDate
import androidx.compose.runtime.key

/**
 * The day at a glance, in time order: what's late, what's on, what's due, and the
 * week ahead. Every row is live data; tasks can be completed, edited, deleted and
 * re-prioritised here exactly as on the Tasks screen.
 *
 * A desktop window sets it as a workspace: the day's entries on the page, its timeline
 * in the margin beside it. A phone sets it as a journal: one page for the day (see
 * [Journal]).
 */
@Composable
fun TodayScreen(
    onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit = {},
    /** Opens the Calendar on a day, with an item on it selected when the key is given. */
    onOpenDay: (LocalDate, String?) -> Unit = { _, _ -> },
    onOpenPlan: () -> Unit = {},
    viewModel: TodayViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val interactions = viewModel.interactions
    val listFocus = remember { FocusRequester() }

    BoxWithConstraints(Modifier.fillMaxSize().onKeyEvent { handleUndoKey(it, state.interaction, interactions) }) {
        if (maxWidth < Dimension.phoneMaxWidth) {
            Journal(state, courses, viewModel, onOpenTasks, onOpenSettings, onOpenDay, onOpenPlan)
            ActionNoticeHost(state.interaction.notice, interactions)
            return@BoxWithConstraints
        }
        // With room for it, the day's events move out of the list onto a timeline beside it.
        val withRail = maxWidth >= RailMinWidth
        val railWidth = (maxWidth - Dimension.contentMaxWidth).coerceIn(RailWidth, RailMaxWidth)
        Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).widthIn(max = Dimension.contentMaxWidth).fillMaxHeight().padding(horizontal = Spacing.xxl)) {
            ScreenHeader(
                state.greeting.ifEmpty { formatLongDate(state.today) },
                subtitle = listOfNotNull(formatLongDate(state.today), state.agenda?.summary).joinToString(" · "),
                trailing = { ProgressMeter(state.progress, Modifier.padding(bottom = 3.dp)) },
            )
            state.dayLeft?.let { DayLeftLine(it) }
            AddTaskRow(
                today = state.today,
                onAdd = viewModel::add,
                courses = courses,
                onLeave = {
                    if (state.interaction.selectedId == null) interactions.moveSelection(1)
                    listFocus.requestFocus()
                },
                placeholder = "Add a task for today, e.g. “Email tutor !!”",
            )
            Hairline()
            AsyncContent(state.rows, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { all ->
                val rows = if (withRail) all.filterNot { it is TodayRow.Event || (it is TodayRow.Header && it.events) } else all
                when {
                    rows.isNotEmpty() -> TodayList(rows, state, viewModel, listFocus, onOpenTasks)
                    withRail && all.isNotEmpty() -> EmptyState("Nothing due.")
                    else -> EmptyState("Nothing due and nothing scheduled.")
                }
            }
        }
        if (withRail) {
            VerticalHairline()
            val week = state.rows.valueOrNull.orEmpty().filterIsInstance<TodayRow.Event>().filter { it.upcoming }
            DayRail(state.agenda, week, state.now, Modifier.width(railWidth).fillMaxHeight())
        }
        }
        ActionNoticeHost(state.interaction.notice, interactions)
    }
}

/** Below this width Today is one column, with the day's events in the list. */
private val RailMinWidth = 860.dp
private val RailWidth = 300.dp
private val RailMaxWidth = 420.dp

/**
 * The day's rows as one list. [lead] puts items before them in the same scroll: the
 * journal's head and its schedule, on a phone.
 */
@Composable
internal fun TodayList(
    rows: List<TodayRow>,
    state: TodayUiState,
    viewModel: TodayViewModel,
    focus: FocusRequester,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier,
    lead: LazyListScope.() -> Unit = {},
) {
    val interactions = viewModel.interactions
    val listState = rememberLazyListState()
    var listFocused by remember { mutableStateOf(false) }
    KeepSelectionVisible(listState, rows.map { it.key }, state.interaction.selectedId)

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onFocusChanged { listFocused = it.hasFocus }
            .focusable()
            .onKeyEvent { handleTaskListKey(it, state.interaction, interactions, onToggle = viewModel::toggle) },
    ) {
        lead()
        items(rows, key = { it.key }) { row ->
            Box(Modifier.animateItem()) {
                when (row) {
                    is TodayRow.Header -> SectionHeader(
                        row.title,
                        detail = row.count?.toString(),
                        color = if (row.emphasis) Mizan.colors.danger else Mizan.colors.textPrimary,
                    )
                    is TodayRow.Event -> EventRow(row)
                    is TodayRow.TaskItem ->
                        if (row.task.id == state.interaction.editingId) {
                            TaskEditRow(row.task, state.today, interactions, onDone = { focus.requestFocus() })
                        } else {
                            TaskRow(
                                row = row.row,
                                selected = row.task.id == state.interaction.selectedId,
                                listFocused = listFocused,
                                interactions = interactions,
                                onFocusList = { focus.requestFocus() },
                                completing = row.task.id in state.interaction.completing,
                            )
                        }
                    is TodayRow.AssignmentItem -> AssignmentRow(
                        row,
                        selected = row.assignment.id == state.interaction.selectedId,
                        listFocused = listFocused,
                        onSelect = { interactions.select(row.assignment.id); focus.requestFocus() },
                        onToggle = { viewModel.toggle(row.assignment.id) },
                    )
                    is TodayRow.ShowMore -> LinkRow("Show ${row.hidden} more", onClick = viewModel::toggleOverdueExpanded)
                    is TodayRow.Later -> LinkRow("${row.count} more due later — open Tasks", onClick = onOpenTasks)
                }
            }
        }
    }
}

/**
 * A scheduled event: time column, title, course and location. Past events fade;
 * the one happening now has its time in the accent colour.
 */
@Composable
private fun EventRow(row: TodayRow.Event) {
    val colors = Mizan.colors
    val past = row.timing == EventTiming.Past
    val primary = if (past) colors.textTertiary else colors.textPrimary
    val secondary = if (past) colors.textTertiary else colors.textSecondary
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimension.rowHeight).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Today's schedule aligns its times with task titles; the week ahead adds a day column.
        Text(
            row.dateLabel.orEmpty(),
            Modifier.width(if (row.upcoming) 72.dp else ListLeadingWidth),
            style = Mizan.type.numeric,
            color = secondary,
        )
        Text(
            row.time,
            Modifier.width(96.dp),
            style = Mizan.type.numeric,
            color = if (row.timing == EventTiming.Now) colors.accent else secondary,
        )
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            CourseMark(row.occurrence.event.courseId, Modifier.padding(end = 6.dp))
            Text(row.occurrence.title, color = primary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            row.detail?.let { Text(it, style = Mizan.type.caption, color = secondary) }
            if (row.isExam) Text("Exam", style = Mizan.type.label, color = secondary)
        }
    }
}

/** An assignment: the checkbox submits it; the course name sits beside the deadline. */
@Composable
private fun AssignmentRow(
    row: TodayRow.AssignmentItem,
    selected: Boolean,
    listFocused: Boolean,
    onSelect: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = Mizan.colors
    val a = row.assignment
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    ListRow(
        selected = selected,
        listFocused = listFocused,
        onClick = onSelect,
        onContextMenu = { onSelect(); menuAt = it },
        leading = { Checkbox(a.isSubmitted, onCheckedChange = { onToggle() }) },
        trailing = {
            row.courseName?.let { CourseLabel(a.courseId, it) }
            row.dueLabel?.let {
                Text(
                    it,
                    style = Mizan.type.numeric,
                    color = when {
                        a.isSubmitted -> colors.textTertiary
                        row.overdue -> colors.danger
                        else -> colors.textSecondary
                    },
                )
            }
        },
    ) {
        Text(
            a.title,
            style = if (a.isSubmitted) Mizan.type.body.copy(textDecoration = TextDecoration.LineThrough) else Mizan.type.body,
            color = if (a.isSubmitted) colors.textTertiary else colors.textPrimary,
        )
    }
    menuAt?.let { position ->
        ContextMenu(
            position,
            listOf(MenuEntry.Item(if (a.isSubmitted) "Mark as not submitted" else "Mark as submitted", AppShortcuts.Complete, onClick = onToggle)),
            onDismiss = { menuAt = null },
        )
    }
}

/** A quiet text action inside a list, aligned with row titles. */
@Composable
private fun LinkRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Dimension.rowHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = Spacing.s + ListLeadingWidth, end = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = Mizan.type.caption, color = Mizan.colors.textSecondary)
    }
}

/** What is left of today, in a sentence under the header, like a note in the margin. */
@Composable
internal fun DayLeftLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = Spacing.s, top = Spacing.m, bottom = Spacing.s),
        style = Mizan.type.annotation,
        color = Mizan.colors.textSecondary,
        maxLines = 3,
    )
}
