package app.daybook.feature.tasks

import androidx.compose.foundation.background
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
import app.daybook.designsystem.Daybook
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
import app.daybook.domain.CourseFilter
import app.daybook.domain.StatusFilter
import app.daybook.domain.TaskSort
import app.daybook.domain.formatDuration
import app.daybook.domain.model.Priority
import org.koin.compose.viewmodel.koinViewModel

/**
 * Below this width the details pane floats over the list instead of sitting beside
 * it. The default window (1100 wide, less the sidebar) is just above it.
 */
private val SideBySideMinWidth = 840.dp
private val DetailsWidth = 320.dp

@Composable
fun TasksScreen(viewModel: TasksViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val interactions = viewModel.interactions
    val listFocus = remember { FocusRequester() }
    // Narrow windows: the floating pane is opened on request only, never by default.
    var overlayOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideBySide = maxWidth >= SideBySideMinWidth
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
            // The list keeps its reading width; the pane sits right beside it, not at the window's edge.
            Column(Modifier.weight(1f, fill = false).fillMaxHeight()) {
                Column(Modifier.widthIn(max = Dimension.contentMaxWidth).fillMaxSize().padding(horizontal = Spacing.xl)) {
                    ScreenHeader("Tasks", subtitle = state.summary)
                    FilterBar(state, viewModel)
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
                    .floatingSurface(Daybook.colors),
            )
        }
        ActionNoticeHost(state.notice, interactions)
    }
}

/** Status, course and priority filters, and grouping at the end, in one quiet line. */
@Composable
private fun FilterBar(state: TasksUiState, viewModel: TasksViewModel) {
    val filter = state.filter
    Row(
        Modifier.fillMaxWidth().padding(bottom = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        SegmentedControl(StatusFilter.entries, filter.status, viewModel::setStatus, label = { it.label })
        Spacer(Modifier.width(Spacing.s))
        val courseLabel = when (val c = filter.course) {
            CourseFilter.Any -> "Any"
            CourseFilter.NoCourse -> "None"
            is CourseFilter.Only -> state.courseNames[c.courseId] ?: "Any"
        }
        MenuButton(
            label = "Course",
            value = courseLabel,
            highlighted = filter.course != CourseFilter.Any,
            entries = buildList {
                add(MenuEntry.Item("Any course", checked = filter.course == CourseFilter.Any) { viewModel.setCourseFilter(CourseFilter.Any) })
                add(MenuEntry.Item("No course", checked = filter.course == CourseFilter.NoCourse) { viewModel.setCourseFilter(CourseFilter.NoCourse) })
                if (state.courses.isNotEmpty()) add(MenuEntry.Separator)
                state.courses.forEach { course ->
                    val option = CourseFilter.Only(course.id)
                    add(MenuEntry.Item(course.name, checked = filter.course == option) { viewModel.setCourseFilter(option) })
                }
            },
        )
        MenuButton(
            label = "Priority",
            value = if (filter.minPriority == Priority.None) "Any" else "${filter.minPriority.label}+".replace("High+", "High"),
            highlighted = filter.minPriority != Priority.None,
            entries = Priority.entries.map { p ->
                val label = when (p) {
                    Priority.None -> "Any priority"
                    Priority.High -> "High only"
                    else -> "${p.label} and above"
                }
                MenuEntry.Item(label, checked = filter.minPriority == p) { viewModel.setMinPriority(p) }
            },
        )
        Spacer(Modifier.weight(1f))
        GroupByMenu(state, viewModel)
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
    val narrowed = state.filter.course != CourseFilter.Any || state.filter.minPriority != Priority.None
    when {
        narrowed -> EmptyState("No tasks match these filters.") { Button("Clear filters", onClick = viewModel::clearFilters) }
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
    val colors = Daybook.colors
    Column(modifier.padding(horizontal = Spacing.l, vertical = Spacing.xl)) {
        SectionHeader("By course", inset = false)
        state.workload.forEach { load ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Dimension.rowHeight + Spacing.m)
                    .clickable(role = Role.Button) {
                        viewModel.setCourseFilter(load.courseId?.let { CourseFilter.Only(it) } ?: CourseFilter.NoCourse)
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
                        style = Daybook.type.caption,
                        color = if (load.overdue > 0) colors.danger else colors.textTertiary,
                    )
                }
                if (load.estimateMinutes > 0) Text(formatDuration(load.estimateMinutes), style = Daybook.type.numeric, color = colors.textSecondary)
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
                    color = if (row.emphasis) Daybook.colors.danger else Daybook.colors.textTertiary,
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
                            onOpenDetails = { interactions.select(row.task.id); onOpenDetails() },
                        )
                    }
                }
                is TaskListRow.Note -> Text(
                    row.text,
                    Modifier.heightIn(min = Dimension.rowHeight).padding(start = Spacing.s + ListLeadingWidth, top = Spacing.s),
                    style = Daybook.type.caption,
                    color = Daybook.colors.textTertiary,
                )
            }
        }
    }
}
