package app.daybook.feature.tasks

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import app.daybook.designsystem.Motion
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.ContextMenu
import app.daybook.designsystem.CourseLabel
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Glyph
import app.daybook.designsystem.GlyphIcon
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.Notice
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.domain.formatEditableDue
import app.daybook.domain.model.Course
import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import kotlinx.datetime.LocalDate
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Icon
import app.daybook.designsystem.LocalDockClearance
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Radius
import app.daybook.designsystem.rememberHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * Task-list building blocks shared by the Tasks and Today screens, so a task looks
 * and behaves the same wherever it appears.
 */

/** Inline quick-add: "Essay draft fri !!" → title, date and priority, previewed as you type. */
@Composable
fun AddTaskRow(
    today: LocalDate,
    onAdd: (String) -> Boolean,
    onLeave: () -> Unit,
    courses: List<Course> = emptyList(),
    placeholder: String = "Add a task, e.g. “Essay draft #hist fri 17:00 !!”",
) {
    var text by remember { mutableStateOf(TextFieldValue("")) }
    val preview = describeDraft(text.text, today, courses)
    if (LocalTouch.current) {
        CaptureField(text, { text = it }, placeholder, preview, onSubmit = { if (onAdd(text.text)) text = TextFieldValue("") })
        return
    }
    ListRow {
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = placeholder,
            bare = true,
            onSubmit = { if (onAdd(text.text)) text = TextFieldValue("") },
            onCancel = { text = TextFieldValue(""); onLeave() },
            modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) { onLeave(); true } else false
            },
        )
        if (preview != null) {
            Text(preview, Modifier.padding(start = Spacing.m), style = Mizan.type.numeric, color = Mizan.colors.accent)
        }
    }
}

/**
 * A phone's line to write on: a rounded well with a sage plus, the parsed date, priority
 * and course previewed under it as you type. The keyboard's Done adds the task.
 */
@Composable
fun CaptureField(
    text: TextFieldValue,
    onText: (TextFieldValue) -> Unit,
    placeholder: String,
    preview: String?,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Mizan.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Dimension.touchControlHeight + Spacing.xs)
                .clip(RoundedCornerShape(Radius.large))
                .background(colors.card)
                .padding(start = Spacing.m, end = Spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp).background(colors.accentSubtle, CircleShape), contentAlignment = Alignment.Center) {
                Icon(MizanIcon.Add, colors.accent, size = 18.dp)
            }
            TextField(
                value = text,
                onValueChange = onText,
                placeholder = placeholder,
                bare = true,
                // Writing the day's entry: the type for writing, and room for a long title.
                style = Mizan.type.entry,
                wrap = true,
                onSubmit = onSubmit,
                onCancel = { onText(TextFieldValue("")) },
                modifier = Modifier.weight(1f).padding(start = Spacing.m, top = Spacing.m, bottom = Spacing.m),
            )
        }
        if (preview != null) {
            Text(preview, Modifier.padding(start = Spacing.l, top = Spacing.xs), style = Mizan.type.caption, color = colors.accent, maxLines = 2)
        }
    }
}

/**
 * A task: checkbox and title, then whatever it has of course, subtask progress,
 * estimate, repetition, priority and deadline, quietest first. Right-click for the menu.
 *
 * On a phone the row is two lines, the title and then what it has, and it is handled by
 * touch: a tap opens its details ([onOpenDetails]), a swipe to the right completes it, a
 * long press brings up its actions.
 */
@Composable
fun TaskRow(
    row: TaskRowModel,
    selected: Boolean,
    listFocused: Boolean,
    interactions: TaskInteractions,
    onFocusList: () -> Unit,
    onOpenDetails: (() -> Unit)? = null,
    /** Just ticked: shown done while the completion settles (see [ListInteractionState.completing]). */
    completing: Boolean = false,
    /** On a phone: false for the last row of its card, which the card's edge ends. */
    ruled: Boolean = true,
) {
    val colors = Mizan.colors
    val task = row.task
    val done = task.isCompleted || completing
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    val quiet = colors.textTertiary
    if (LocalTouch.current) {
        SwipeToComplete(done, onToggle = { if (!completing) interactions.toggleCompleted(task.id) }) {
            TouchTaskRow(row, done, completing, ruled, interactions, onOpen = { onOpenDetails?.invoke() ?: interactions.startEdit(task.id) }, onMenu = { menuAt = it })
        }
        menuAt?.let { position ->
            ContextMenu(position, taskMenu(task, interactions, onOpenDetails), onDismiss = { menuAt = null }, title = task.title)
        }
        return
    }

    ListRow(
        selected = selected,
        listFocused = listFocused,
        onClick = { interactions.select(task.id); onFocusList() },
        onDoubleClick = { if (onOpenDetails != null) onOpenDetails() else interactions.startEdit(task.id) },
        onContextMenu = { position -> interactions.select(task.id); menuAt = position },
        leading = { Checkbox(done, onCheckedChange = { if (!completing) interactions.toggleCompleted(task.id) }) },
        trailing = {
            row.tags?.let { Text(it, style = Mizan.type.caption, color = quiet) }
            row.courseName?.let { CourseLabel(task.courseId, it) }
            row.subtasks?.let { Text(it, style = Mizan.type.numeric, color = quiet) }
            row.estimate?.let { Text(it, style = Mizan.type.numeric, color = quiet) }
            if (row.repeats) GlyphIcon(Glyph.Repeat, quiet, size = 11.dp)
            PriorityMark(task.priority, dimmed = done)
            row.dueLabel?.let {
                Text(
                    it,
                    style = Mizan.type.numeric,
                    color = when {
                        done -> quiet
                        row.overdue -> colors.danger
                        else -> colors.textSecondary
                    },
                )
            }
        },
    ) {
        // Done work is struck through; ticking draws the line across as the ink fades.
        val strike by animateFloatAsState(if (done) 1f else 0f, if (completing) tween(Motion.settle) else snap())
        val ink by animateColorAsState(if (done) quiet else colors.textPrimary, if (completing) tween(Motion.settle) else snap())
        Text(
            task.title,
            modifier = Modifier.drawWithContent {
                drawContent()
                if (strike > 0f) {
                    val y = size.height / 2 + 1.dp.toPx()
                    drawLine(ink, Offset(0f, y), Offset(size.width * strike, y), strokeWidth = 1.dp.toPx())
                }
            },
            style = Mizan.type.body,
            color = ink,
        )
    }

    menuAt?.let { position ->
        ContextMenu(position, taskMenu(task, interactions, onOpenDetails), onDismiss = { menuAt = null; onFocusList() })
    }
}

@Composable
private fun TouchTaskRow(
    row: TaskRowModel,
    done: Boolean,
    completing: Boolean,
    ruled: Boolean,
    interactions: TaskInteractions,
    onOpen: () -> Unit,
    onMenu: (Offset) -> Unit,
) {
    val colors = Mizan.colors
    val task = row.task
    val strike by animateFloatAsState(if (done) 1f else 0f, if (completing) tween(Motion.settle) else snap())
    val ink by animateColorAsState(if (done) colors.textTertiary else colors.textPrimary, if (completing) tween(Motion.settle) else snap())
    ListRow(
        onClick = onOpen,
        onContextMenu = onMenu,
        ruled = ruled,
        leading = { Checkbox(done, onCheckedChange = { if (!completing) interactions.toggleCompleted(task.id) }) },
        trailing = { PriorityMark(task.priority, dimmed = done) },
    ) {
        Column(Modifier.padding(vertical = Spacing.s)) {
            Text(
                task.title,
                modifier = Modifier.drawWithContent {
                    drawContent()
                    if (strike > 0f) {
                        val y = size.height / 2 + 1.dp.toPx()
                        drawLine(ink, Offset(0f, y), Offset(size.width * strike, y), strokeWidth = 1.2.dp.toPx())
                    }
                },
                style = Mizan.type.body,
                color = ink,
                maxLines = 2,
            )
            val meta = listOfNotNull(row.courseName, row.estimate, row.subtasks?.let { "$it subtasks" }, "repeats".takeIf { row.repeats }, row.tags)
            if (row.dueLabel != null || meta.isNotEmpty()) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    row.dueLabel?.let {
                        Text(
                            it,
                            style = Mizan.type.caption,
                            color = when {
                                done -> colors.textTertiary
                                row.overdue -> colors.danger
                                else -> colors.accent
                            },
                        )
                    }
                    if (meta.isNotEmpty()) {
                        if (row.dueLabel != null) Text("  ·  ", style = Mizan.type.caption, color = colors.textTertiary)
                        CourseMark(task.courseId.takeIf { row.courseName != null }, Modifier.padding(end = Spacing.xs))
                        Text(meta.joinToString(" · "), Modifier.weight(1f, fill = false), style = Mizan.type.caption, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}

/**
 * On a phone: drag a row to the right to complete it (or reopen it, if done). Sage rises
 * behind it with a check; past the threshold the phone ticks, and letting go there does
 * it. The checkbox stays the visible way to do the same.
 */
@Composable
fun SwipeToComplete(done: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val colors = Mizan.colors
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val density = LocalDensity.current
    val threshold = with(density) { 88.dp.toPx() }
    var armed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        if (offset.value > 0f) {
            Row(
                Modifier.matchParentSize().background(if (done) colors.textTertiary else colors.accent).padding(start = Spacing.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (done) MizanIcon.Replan else MizanIcon.Check, colors.onAccent, size = 22.dp)
                Text(if (done) "Reopen" else "Done", Modifier.padding(start = Spacing.s), style = Mizan.type.bodyStrong, color = colors.onAccent)
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(colors.card)
                .pointerInput(done) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val go = offset.value > threshold
                            scope.launch { offset.animateTo(0f, tween(Motion.settle)) }
                            if (go) { haptics.toggle(!done); onToggle() }
                            armed = false
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) }; armed = false },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            val next = (offset.value + amount).coerceIn(0f, size.width * 0.7f)
                            scope.launch { offset.snapTo(next) }
                            val past = next > threshold
                            if (past != armed) { armed = past; if (past) haptics.select() }
                        },
                    )
                },
        ) { content() }
    }
}

/** "!", "!!" or "!!!": typographic, no icon. High priority is set in the primary text colour. */
@Composable
fun PriorityMark(priority: Priority, dimmed: Boolean = false) {
    if (priority == Priority.None) return
    val colors = Mizan.colors
    Text(
        "!".repeat(priority.level),
        style = Mizan.type.numeric,
        color = when {
            dimmed -> colors.textTertiary
            priority == Priority.High -> colors.textPrimary
            else -> colors.textSecondary
        },
    )
}

private val priorityKeys = mapOf(Key.Zero to Priority.None, Key.One to Priority.Low, Key.Two to Priority.Medium, Key.Three to Priority.High)

fun taskMenu(task: Task, interactions: TaskInteractions, onOpenDetails: (() -> Unit)? = null): List<MenuEntry> = buildList {
    if (onOpenDetails != null) add(MenuEntry.Item("Details", AppShortcuts.ToggleDetails, onClick = onOpenDetails))
    add(MenuEntry.Item("Edit title and date", AppShortcuts.Edit) { interactions.startEdit(task.id) })
    add(
        MenuEntry.Item(if (task.isCompleted) "Mark as not done" else "Mark as done", AppShortcuts.Complete) {
            interactions.toggleCompleted(task.id)
        },
    )
    if (!task.isCompleted) {
        add(MenuEntry.Separator)
        Priority.entries.reversed().forEach { priority ->
            val label = if (priority == Priority.None) priority.label else "${priority.label} priority"
            add(MenuEntry.Item(label, AppShortcuts.priority(priority.level), checked = task.priority == priority) {
                interactions.setPriority(task.id, priority)
            })
        }
        add(MenuEntry.Separator)
        DuePreset.entries
            .filter { it != DuePreset.None || (task.dueDate != null && task.recurrence == null) }
            .forEach { preset -> add(MenuEntry.Item(preset.label) { interactions.setDue(task.id, preset) }) }
        if (task.recurrence != null) {
            add(MenuEntry.Separator)
            add(MenuEntry.Item("Skip to next occurrence") { interactions.skipOccurrence(task.id) })
            add(MenuEntry.Item("Stop repeating") { interactions.setRecurrence(task.id, null) })
        }
    }
    add(MenuEntry.Separator)
    // Deleting the open occurrence of a series ends the series; say so.
    val deleteLabel = if (task.recurrence != null && !task.isCompleted) "Delete and stop repeating" else "Delete"
    add(MenuEntry.Item(deleteLabel, AppShortcuts.Delete, destructive = true) { interactions.delete(task.id) })
}

@Composable
fun TaskEditRow(task: Task, today: LocalDate, interactions: TaskInteractions, onDone: () -> Unit) {
    var title by remember { mutableStateOf(TextFieldValue(task.title, TextRange(task.title.length))) }
    var due by remember {
        val text = task.dueDate?.let { formatEditableDue(it, task.dueTime) }.orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { titleFocus.requestFocus() }
    val preview = describeDueInput(due.text, today)
    val commit = { interactions.commitEdit(task.id, title.text, due.text) }
    val cancel = { interactions.cancelEdit(); onDone() }
    if (LocalTouch.current) {
        // Stacked on a phone: the title across the row, the date under it with its reading.
        Column(Modifier.fillMaxWidth().background(Mizan.colors.accentSubtle).padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            TextField(value = title, onValueChange = { title = it }, bare = true, onSubmit = commit, onCancel = cancel, imeAction = ImeAction.Next, keepKeyboard = true, modifier = Modifier.fillMaxWidth().focusRequester(titleFocus))
            Row(Modifier.padding(top = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                TextField(value = due, onValueChange = { due = it }, placeholder = "No date, e.g. fri 14:00", bare = true, style = Mizan.type.caption, textColor = Mizan.colors.textSecondary, onSubmit = commit, onCancel = cancel, modifier = Modifier.weight(1f))
                Text(preview?.label.orEmpty(), Modifier.padding(start = Spacing.s), style = Mizan.type.caption, color = if (preview?.valid == false) Mizan.colors.danger else Mizan.colors.accent)
            }
            Row(Modifier.padding(top = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button("Save", onClick = commit, style = ButtonStyle.Primary)
                Button("Cancel", onClick = cancel)
            }
        }
        return
    }

    ListRow(selected = true, listFocused = true, leading = { Checkbox(task.isCompleted, onCheckedChange = {}) }) {
        TextField(
            value = title,
            onValueChange = { title = it },
            bare = true,
            onSubmit = commit,
            onCancel = cancel,
            modifier = Modifier.weight(1f).focusRequester(titleFocus),
        )
        TextField(
            value = due,
            onValueChange = { due = it },
            placeholder = "No date",
            bare = true,
            style = Mizan.type.numeric.copy(textAlign = TextAlign.End),
            textColor = Mizan.colors.textSecondary,
            onSubmit = commit,
            onCancel = cancel,
            modifier = Modifier.width(150.dp).padding(start = Spacing.m),
        )
        Text(
            preview?.label.orEmpty(),
            Modifier.width(132.dp).padding(start = Spacing.m),
            style = Mizan.type.numeric,
            color = if (preview?.valid == false) Mizan.colors.danger else Mizan.colors.accent,
        )
    }
}

/**
 * List keyboard handling: ↑↓/J K move, Space completes, Enter edits, Del deletes,
 * 0–3 set priority, Esc clears the selection. [onToggle] lets a screen route Space
 * to non-task rows (e.g. submitting an assignment).
 */
fun handleTaskListKey(
    event: KeyEvent,
    state: ListInteractionState,
    interactions: TaskInteractions,
    onToggle: (String) -> Unit = interactions::toggleCompleted,
): Boolean {
    if (event.type != KeyEventType.KeyDown || state.editingId != null) return false
    if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
    val selected = state.selectedId
    priorityKeys[event.key]?.let { priority ->
        selected?.let { interactions.setPriority(it, priority) } ?: return false
        return true
    }
    when (event.key) {
        Key.DirectionDown, Key.J -> interactions.moveSelection(1)
        Key.DirectionUp, Key.K -> interactions.moveSelection(-1)
        Key.Spacebar -> selected?.let(onToggle) ?: return false
        Key.Enter, Key.NumPadEnter -> selected?.let(interactions::startEdit) ?: return false
        Key.Delete, Key.Backspace -> selected?.let(interactions::delete) ?: return false
        Key.Escape -> if (selected != null) interactions.select(null) else return false
        else -> return false
    }
    return true
}

/** Undo with the keyboard from anywhere on the screen. */
fun handleUndoKey(event: KeyEvent, state: ListInteractionState, interactions: TaskInteractions): Boolean =
    if (AppShortcuts.Undo.matches(event) && state.notice?.undoable == true) {
        interactions.undo(); true
    } else false

@Composable
fun BoxScope.ActionNoticeHost(notice: ActionNotice?, interactions: TaskInteractions) {
    notice ?: return
    val touch = LocalTouch.current
    Notice(
        message = notice.message,
        isError = notice.isError,
        actionLabel = if (notice.undoable) "Undo" else null,
        actionShortcut = AppShortcuts.Undo,
        onAction = interactions::undo,
        onDismiss = interactions::dismissNotice,
        // On a phone it floats just above the dock, centred.
        modifier = if (touch) {
            Modifier.align(Alignment.BottomCenter).padding(horizontal = Spacing.l).padding(bottom = LocalDockClearance.current - Spacing.s)
        } else {
            Modifier.align(Alignment.BottomStart).padding(Spacing.l)
        },
    )
}

/** Keeps the row with [key] fully visible as the keyboard selection moves. */
@Composable
fun KeepSelectionVisible(listState: LazyListState, keys: List<String>, selectedKey: String?) {
    LaunchedEffect(selectedKey, keys) {
        val index = keys.indexOf(selectedKey)
        if (index < 0) return@LaunchedEffect
        val info = listState.layoutInfo
        val fullyVisible = info.visibleItemsInfo.any {
            it.index == index && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
        }
        if (!fullyVisible) listState.animateScrollToItem((index - 2).coerceAtLeast(0))
    }
}
