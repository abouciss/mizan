package app.daybook.feature.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Button
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListLeadingWidth
import app.daybook.designsystem.MenuButton
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.floatingSurface
import app.daybook.domain.TaskView
import app.daybook.designsystem.VerticalTab
import app.daybook.designsystem.VerticalTabHeading
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.daybook.domain.StatusFilter
import app.daybook.domain.TaskSort
import app.daybook.domain.formatDuration
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import app.daybook.designsystem.DockSpacer
import app.daybook.designsystem.GroupPosition
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.groupCell
import app.daybook.designsystem.valueOrNull

/**
 * Below this width the details pane floats over the list instead of sitting beside
 * it, with the tabs on the left. The default window (1100 wide) is just above it.
 */
private val SideBySideMinWidth = 1040.dp
private val DetailsWidth = 320.dp
private val RailWidth = 208.dp
private val RailCompactWidth = 176.dp

@Composable
fun TasksScreen(viewModel: TasksViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val interactions = viewModel.interactions
    val listFocus = remember { FocusRequester() }
    // Narrow windows: the floating pane is opened on request only, never by default.
    var overlayOpen by remember { mutableStateOf(false) }
    if (LocalTouch.current) {
        PhoneTasks(state, viewModel)
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideBySide = maxWidth >= SideBySideMinWidth
        // A phone has no room for the tabs beside the list; they become a menu above it.
        val phone = maxWidth < Dimension.phoneMaxWidth
        // No empty pane waiting for a selection: it appears when there is something to show.
        val showDetails = state.selectedTask != null && if (sideBySide) state.detailsOpen else overlayOpen
        val toggleDetails = { if (sideBySide) viewModel.toggleDetails() else overlayOpen = !overlayOpen }
        val openDetails = { if (sideBySide) viewModel.openDetails() else overlayOpen = true }

        Row(
            Modifier.fillMaxSize().onKeyEvent { event ->
                when {
                    AppShortcuts.ToggleDetails.matches(event) -> { toggleDetails(); true }
                    else -> handleUndoKey(event, state.interaction, interactions)
                }
            },
        ) {
            if (!phone) {
                TaskTabsRail(state, viewModel, Modifier.width(if (sideBySide) RailWidth else RailCompactWidth).fillMaxHeight())
                VerticalHairline()
            }
            // The list keeps its reading width; the pane sits right beside it, not at the window's edge.
            Column(Modifier.weight(1f, fill = false).fillMaxHeight()) {
                Column(Modifier.widthIn(max = Dimension.contentMaxWidth).fillMaxSize().padding(horizontal = if (phone) Spacing.l else Spacing.xl)) {
                    ScreenHeader(
                        if (state.isFiltered) "Tasks · ${state.viewLabel}" else "Tasks",
                        subtitle = state.summary,
                    )
                    FilterBar(state, viewModel, phone)
                    AddTaskRow(
                        today = state.today,
                        onAdd = viewModel::add,
                        courses = state.courses,
                        onLeave = {
                            if (state.selectedId == null) interactions.moveSelection(1)
                            listFocus.requestFocus()
                        },
                    )
                    Hairline()
                    AsyncContent(state.rows, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { rows ->
                        if (rows.isEmpty()) EmptyTasks(state, viewModel) else TaskList(rows, state, viewModel, listFocus, openDetails)
                    }
                }
            }
            if (sideBySide && showDetails) {
                VerticalHairline()
                DetailsPane(state, interactions, onDone = { listFocus.requestFocus() }, Modifier.width(DetailsWidth).fillMaxHeight())
            } else if (sideBySide && state.workload.isNotEmpty()) {
                VerticalHairline()
                WorkloadPane(state, viewModel, Modifier.width(DetailsWidth).fillMaxHeight())
            }
        }
        if (!sideBySide && showDetails) {
            DetailsPane(
                state,
                interactions,
                onDone = { overlayOpen = false; listFocus.requestFocus() },
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(Spacing.l)
                    .width(DetailsWidth)
                    .fillMaxHeight()
                    .floatingSurface(Mizan.colors),
            )
        }
        ActionNoticeHost(state.notice, interactions)
    }
}

/** Status on the left, grouping at the end, in one quiet line. Views are the tabs beside the list. */
@Composable
private fun FilterBar(state: TasksUiState, viewModel: TasksViewModel, phone: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        SegmentedControl(StatusFilter.entries, state.filter.status, viewModel::setStatus, label = { it.label })
        Spacer(Modifier.weight(1f))
        if (phone) ViewMenu(state, viewModel) else GroupByMenu(state, viewModel)
    }
}

/** The tabs as a menu, for a phone: the same views, groups divided by rules. */
@Composable
private fun ViewMenu(state: TasksUiState, viewModel: TasksViewModel) {
    MenuButton(
        label = "View",
        value = state.viewLabel,
        highlighted = state.isFiltered,
        entries = buildList {
            state.tabs.forEachIndexed { i, group ->
                if (i > 0) add(MenuEntry.Separator)
                group.tabs.forEach { tab ->
                    val label = if (tab.count > 0) "${tab.label}  ${tab.count}" else tab.label
                    add(MenuEntry.Item(label, checked = state.filter.view == tab.view) { viewModel.setView(tab.view) })
                }
            }
        },
    )
}

/**
 * The tasks by date, priority, course and tag as vertical tabs, each with its count of
 * open tasks. Choosing one shows just those tasks; the list keeps its grouping.
 */
@Composable
private fun TaskTabsRail(state: TasksUiState, viewModel: TasksViewModel, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(start = Spacing.m, end = Spacing.s, top = Spacing.xl, bottom = Spacing.l)) {
        state.tabs.forEach { group ->
            group.title?.let { VerticalTabHeading(it) }
            group.tabs.forEach { tab ->
                VerticalTab(
                    label = tab.label,
                    selected = state.filter.view == tab.view,
                    onClick = { viewModel.setView(tab.view) },
                    detail = tab.count.takeIf { it > 0 }?.toString(),
                    leading = (tab.view as? TaskView.OfCourse)?.let { view -> { CourseMark(view.courseId) } },
                )
            }
        }
    }
}

@Composable
private fun GroupByMenu(state: TasksUiState, viewModel: TasksViewModel) {
    MenuButton(
        label = "Group by",
        value = state.sort.label,
        entries = TaskSort.entries.map { sort ->
            MenuEntry.Item(sort.label, checked = state.sort == sort) { viewModel.setSort(sort) }
        },
    )
}

@Composable
private fun EmptyTasks(state: TasksUiState, viewModel: TasksViewModel) {
    when {
        state.isFiltered -> EmptyState("Nothing here under ${state.viewLabel}.") { Button("Show all tasks", onClick = viewModel::clearFilters) }
        state.filter.status == StatusFilter.Completed -> EmptyState("Nothing completed yet.")
        else -> EmptyState("No open tasks.")
    }
}

/**
 * Beside the list while no task is selected: the open work in the list by course.
 * Choosing a course filters the list to it.
 */
@Composable
private fun WorkloadPane(state: TasksUiState, viewModel: TasksViewModel, modifier: Modifier) {
    val colors = Mizan.colors
    Column(modifier.padding(horizontal = Spacing.l, vertical = Spacing.xl)) {
        SectionHeader("By course", inset = false)
        state.workload.forEach { load ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Dimension.rowHeight + Spacing.m)
                    .clickable(role = Role.Button) {
                        viewModel.setView(TaskView.OfCourse(load.courseId))
                    }
                    .padding(horizontal = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(14.dp)) { CourseMark(load.courseId) }
                Column(Modifier.weight(1f)) {
                    Text(load.name, color = colors.textPrimary)
                    Text(
                        listOfNotNull(
                            if (load.open == 1) "1 open" else "${load.open} open",
                            load.overdue.takeIf { it > 0 }?.let { "$it overdue" },
                            load.nextDue?.let { "next due $it" },
                        ).joinToString(" · "),
                        style = Mizan.type.caption,
                        color = if (load.overdue > 0) colors.danger else colors.textTertiary,
                    )
                }
                if (load.estimateMinutes > 0) Text(formatDuration(load.estimateMinutes), style = Mizan.type.numeric, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun DetailsPane(state: TasksUiState, interactions: TaskInteractions, onDone: () -> Unit, modifier: Modifier) {
    val task = state.selectedTask ?: return
    TaskDetails(task, state.today, state.courses, state.courseNames, interactions, onDone, modifier)
}

@Composable
private fun TaskList(
    rows: List<TaskListRow>,
    state: TasksUiState,
    viewModel: TasksViewModel,
    focus: FocusRequester,
    onOpenDetails: () -> Unit,
) {
    val interactions = viewModel.interactions
    val listState = rememberLazyListState()
    var listFocused by remember { mutableStateOf(false) }
    KeepSelectionVisible(listState, rows.map { it.key }, state.selectedId)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onFocusChanged { listFocused = it.hasFocus }
            .focusable()
            .onKeyEvent { handleTaskListKey(it, state.interaction, interactions) },
    ) {
        items(rows, key = { it.key }) { row ->
            when (row) {
                is TaskListRow.Header -> SectionHeader(
                    title = row.title,
                    detail = row.count.toString(),
                    color = if (row.emphasis) Mizan.colors.danger else Mizan.colors.textPrimary,
                    leading = row.courseId?.let { id -> { CourseMark(id) } },
                    modifier = Modifier.animateItem(),
                )
                is TaskListRow.Item -> Box(Modifier.animateItem()) {
                    if (row.task.id == state.editingId) {
                        TaskEditRow(row.task, state.today, interactions, onDone = { focus.requestFocus() })
                    } else {
                        TaskRow(
                            row = row.row,
                            selected = row.task.id == state.selectedId,
                            listFocused = listFocused,
                            interactions = interactions,
                            onFocusList = { focus.requestFocus() },
                            completing = row.task.id in state.interaction.completing,
                            onOpenDetails = { interactions.select(row.task.id); onOpenDetails() },
                        )
                    }
                }
                is TaskListRow.Note -> Text(
                    row.text,
                    Modifier.heightIn(min = Dimension.rowHeight).padding(start = Spacing.s + ListLeadingWidth, top = Spacing.s),
                    style = Mizan.type.caption,
                    color = Mizan.colors.textTertiary,
                )
            }
        }
    }
}

/**
 * Tasks on a phone: a large title, the line to write on, status as a full-width switch,
 * the view and grouping as chips that open choices from below, and then the tasks in
 * rounded groups. A task opens in a sheet; a swipe completes it; a long press offers
 * the rest. Nothing waits on a keyboard shortcut or a pointer.
 */
@Composable
private fun PhoneTasks(state: TasksUiState, viewModel: TasksViewModel) {
    val interactions = viewModel.interactions
    var openTask by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = Spacing.l)) {
            ScreenHeader(
                if (state.isFiltered) state.viewLabel else "Tasks",
                subtitle = state.summary,
            )
            AddTaskRow(today = state.today, onAdd = viewModel::add, courses = state.courses, onLeave = {})
            SegmentedControl(
                StatusFilter.entries,
                state.filter.status,
                viewModel::setStatus,
                label = { it.label },
                fill = true,
                modifier = Modifier.padding(top = Spacing.l),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = Spacing.m, bottom = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewMenu(state, viewModel)
                GroupByMenu(state, viewModel)
            }
            AsyncContent(state.rows, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { rows ->
                if (rows.isEmpty()) {
                    Column {
                        EmptyTasks(state, viewModel)
                        DockSpacer()
                    }
                } else {
                    PhoneTaskList(rows, state, viewModel, onOpen = { openTask = it })
                }
            }
        }
        ActionNoticeHost(state.notice, interactions)
    }
    val task = openTask?.let { id ->
        state.rows.valueOrNull?.firstNotNullOfOrNull { (it as? TaskListRow.Item)?.task?.takeIf { t -> t.id == id } }
    }
    if (task != null) {
        TaskDetailsSheet(task, state.today, state.courses, state.courseNames, interactions, onDismiss = { openTask = null })
    }
}

@Composable
private fun PhoneTaskList(rows: List<TaskListRow>, state: TasksUiState, viewModel: TasksViewModel, onOpen: (String) -> Unit) {
    val interactions = viewModel.interactions
    // Each task knows where it stands in its group, so the group can be drawn as one card.
    val positions = remember(rows) {
        buildMap {
            var run = mutableListOf<String>()
            fun flush() {
                run.forEachIndexed { i, id -> put(id, GroupPosition.of(i, run.size)) }
                run = mutableListOf()
            }
            rows.forEach { row -> if (row is TaskListRow.Item) run += row.key else flush() }
            flush()
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState()) {
        items(rows, key = { it.key }) { row ->
            when (row) {
                is TaskListRow.Header -> SectionHeader(
                    title = row.title,
                    detail = row.count.toString(),
                    color = if (row.emphasis) Mizan.colors.danger else Mizan.colors.textPrimary,
                    leading = row.courseId?.let { id -> { CourseMark(id) } },
                    modifier = Modifier.animateItem(),
                )
                is TaskListRow.Item -> {
                    val position = positions[row.key] ?: GroupPosition.Only
                    Box(Modifier.animateItem().groupCell(position, Mizan.colors)) {
                        if (row.task.id == state.editingId) {
                            TaskEditRow(row.task, state.today, interactions, onDone = {})
                        } else {
                            TaskRow(
                                row = row.row,
                                selected = false,
                                listFocused = false,
                                interactions = interactions,
                                onFocusList = {},
                                completing = row.task.id in state.interaction.completing,
                                onOpenDetails = { onOpen(row.task.id) },
                                ruled = !position.isLast,
                            )
                        }
                    }
                }
                is TaskListRow.Note -> Text(
                    row.text,
                    Modifier.padding(start = Spacing.xs, top = Spacing.m),
                    style = Mizan.type.caption,
                    color = Mizan.colors.textTertiary,
                )
            }
        }
        item(key = "end") { DockSpacer() }
    }
}
