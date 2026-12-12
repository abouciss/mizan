package app.daybook.feature.tasks

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.ContextMenu
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.Notice
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.domain.formatEditableDate
import app.daybook.domain.formatLongDate
import kotlinx.datetime.LocalDate
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun TasksScreen(viewModel: TasksViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listFocus = remember { FocusRequester() }

    Box(
        Modifier.fillMaxSize().onKeyEvent { event ->
            if (AppShortcuts.Undo.matches(event) && state.notice?.undoable == true) {
                viewModel.undo(); true
            } else false
        },
    ) {
        Column(Modifier.widthIn(max = Dimension.contentMaxWidth).fillMaxSize().padding(horizontal = Spacing.xxl)) {
            ScreenHeader("Tasks", subtitle = formatLongDate(state.today))
            AddTaskRow(
                today = state.today,
                onAdd = viewModel::add,
                onLeave = {
                    if (state.selectedId == null) viewModel.moveSelection(1)
                    listFocus.requestFocus()
                },
            )
            Hairline()
            AsyncContent(state.rows, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { rows ->
                if (rows.isEmpty()) {
                    EmptyState("No tasks.", hint = AppShortcuts.NewTask, hintLabel = "Add one above, or press")
                } else {
                    TaskList(rows, state, viewModel, listFocus)
                }
            }
        }

        state.notice?.let { notice ->
            Notice(
                message = notice.message,
                isError = notice is TaskNotice.Error,
                actionLabel = if (notice.undoable) "Undo" else null,
                actionShortcut = AppShortcuts.Undo,
                onAction = viewModel::undo,
                onDismiss = viewModel::dismissNotice,
                modifier = Modifier.align(Alignment.BottomStart).padding(Spacing.l),
            )
        }
    }
}

@Composable
private fun AddTaskRow(today: LocalDate, onAdd: (String) -> Boolean, onLeave: () -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue("")) }
    val preview = describeDraftDate(text.text, today)
    ListRow {
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = "Add a task, e.g. “Essay draft fri”",
            bare = true,
            onSubmit = { if (onAdd(text.text)) text = TextFieldValue("") },
            onCancel = { text = TextFieldValue(""); onLeave() },
            modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) { onLeave(); true } else false
            },
        )
        if (preview != null) {
            Text(preview, Modifier.padding(start = Spacing.m), style = Daybook.type.numeric, color = Daybook.colors.accent)
        }
    }
}

@Composable
private fun TaskList(rows: List<TaskListRow>, state: TasksUiState, viewModel: TasksViewModel, focus: FocusRequester) {
    val listState = rememberLazyListState()
    var listFocused by remember { mutableStateOf(false) }

    // Keep the keyboard selection on screen.
    LaunchedEffect(state.selectedId, rows) {
        val index = rows.indexOfFirst { it.key == state.selectedId }
        if (index < 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        val fullyVisible = visible.any {
            it.index == index && it.offset >= 0 && it.offset + it.size <= listState.layoutInfo.viewportEndOffset
        }
        if (!fullyVisible) listState.animateScrollToItem((index - 2).coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onFocusChanged { listFocused = it.hasFocus }
            .focusable()
            .onKeyEvent { handleListKey(it, state, viewModel) },
    ) {
        items(rows, key = { it.key }) { row ->
            when (row) {
                is TaskListRow.Header -> SectionHeader(
                    title = row.title,
                    count = row.count,
                    color = if (row.emphasis) Daybook.colors.danger else Daybook.colors.textTertiary,
                    expanded = row.expanded,
                    onToggle = if (row.expanded != null) viewModel::toggleShowCompleted else null,
                    modifier = Modifier.animateItem(),
                )
                is TaskListRow.Item -> Box(Modifier.animateItem()) {
                    if (row.task.id == state.editingId) {
                        TaskEditRow(
                            row = row,
                            today = state.today,
                            onCommit = { title, due -> viewModel.commitEdit(row.task.id, title, due) },
                            onCancel = { viewModel.cancelEdit(); focus.requestFocus() },
                        )
                    } else {
                        TaskRow(
                            row = row,
                            selected = row.task.id == state.selectedId,
                            listFocused = listFocused,
                            viewModel = viewModel,
                            onFocusList = { focus.requestFocus() },
                        )
                    }
                }
            }
        }
    }
}

private fun handleListKey(event: KeyEvent, state: TasksUiState, viewModel: TasksViewModel): Boolean {
    if (event.type != KeyEventType.KeyDown || state.editingId != null) return false
    if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
    val selected = state.selectedId
    when (event.key) {
        Key.DirectionDown, Key.J -> viewModel.moveSelection(1)
        Key.DirectionUp, Key.K -> viewModel.moveSelection(-1)
        Key.Spacebar -> selected?.let(viewModel::toggleCompleted) ?: return false
        Key.Enter, Key.NumPadEnter -> selected?.let(viewModel::startEdit) ?: return false
        Key.Delete, Key.Backspace -> selected?.let(viewModel::delete) ?: return false
        Key.Escape -> if (selected != null) viewModel.select(null) else return false
        else -> return false
    }
    return true
}

@Composable
private fun TaskRow(
    row: TaskListRow.Item,
    selected: Boolean,
    listFocused: Boolean,
    viewModel: TasksViewModel,
    onFocusList: () -> Unit,
) {
    val colors = Daybook.colors
    val task = row.task
    var menuAt by remember { mutableStateOf<Offset?>(null) }

    ListRow(
        selected = selected,
        listFocused = listFocused,
        onClick = { viewModel.select(task.id); onFocusList() },
        onDoubleClick = { viewModel.startEdit(task.id) },
        onContextMenu = { position -> viewModel.select(task.id); menuAt = position },
        leading = { Checkbox(task.isCompleted, onCheckedChange = { viewModel.toggleCompleted(task.id) }) },
        trailing = row.dueLabel?.let { label ->
            {
                Text(
                    label,
                    style = Daybook.type.numeric,
                    color = when {
                        task.isCompleted -> colors.textTertiary
                        row.overdue -> colors.danger
                        else -> colors.textSecondary
                    },
                )
            }
        },
    ) {
        Text(
            task.title,
            style = if (task.isCompleted) Daybook.type.body.copy(textDecoration = TextDecoration.LineThrough) else Daybook.type.body,
            color = if (task.isCompleted) colors.textTertiary else colors.textPrimary,
        )
    }

    menuAt?.let { position ->
        ContextMenu(position, taskMenu(row, viewModel), onDismiss = { menuAt = null; onFocusList() })
    }
}

private fun taskMenu(row: TaskListRow.Item, viewModel: TasksViewModel): List<MenuEntry> {
    val task = row.task
    return buildList {
        add(MenuEntry.Item("Edit", AppShortcuts.Edit) { viewModel.startEdit(task.id) })
        add(
            MenuEntry.Item(if (task.isCompleted) "Mark as not done" else "Mark as done", AppShortcuts.Complete) {
                viewModel.toggleCompleted(task.id)
            },
        )
        if (!task.isCompleted) {
            add(MenuEntry.Separator)
            DuePreset.entries
                .filter { it != DuePreset.None || task.dueDate != null }
                .forEach { preset -> add(MenuEntry.Item(preset.label) { viewModel.setDue(task.id, preset) }) }
        }
        add(MenuEntry.Separator)
        add(MenuEntry.Item("Delete", AppShortcuts.Delete, destructive = true) { viewModel.delete(task.id) })
    }
}

@Composable
private fun TaskEditRow(
    row: TaskListRow.Item,
    today: LocalDate,
    onCommit: (title: String, due: String) -> Unit,
    onCancel: () -> Unit,
) {
    val task = row.task
    var title by remember { mutableStateOf(TextFieldValue(task.title, TextRange(task.title.length))) }
    var due by remember {
        val text = task.dueDate?.let(::formatEditableDate).orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { titleFocus.requestFocus() }
    val preview = describeDateInput(due.text, today)
    val commit = { onCommit(title.text, due.text) }

    ListRow(
        selected = true,
        listFocused = true,
        leading = { Checkbox(task.isCompleted, onCheckedChange = {}) },
    ) {
        TextField(
            value = title,
            onValueChange = { title = it },
            bare = true,
            onSubmit = commit,
            onCancel = onCancel,
            modifier = Modifier.weight(1f).focusRequester(titleFocus),
        )
        TextField(
            value = due,
            onValueChange = { due = it },
            placeholder = "No date",
            bare = true,
            style = Daybook.type.numeric.copy(textAlign = TextAlign.End),
            textColor = Daybook.colors.textSecondary,
            onSubmit = commit,
            onCancel = onCancel,
            modifier = Modifier.width(110.dp).padding(start = Spacing.m),
        )
        Text(
            preview?.label.orEmpty(),
            Modifier.width(96.dp).padding(start = Spacing.m),
            style = Daybook.type.numeric,
            color = if (preview?.valid == false) Daybook.colors.danger else Daybook.colors.accent,
        )
    }
}
