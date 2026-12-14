package app.daybook.feature.tasks

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import app.daybook.domain.formatDateTime
import app.daybook.domain.RepeatInput
import app.daybook.domain.parseRepeatInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.ContextMenu
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.RoundButton
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.MenuButton
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.domain.describe
import app.daybook.domain.formatDate
import app.daybook.domain.formatDuration
import app.daybook.domain.formatTags
import app.daybook.domain.parseTags
import app.daybook.domain.formatEditableDue
import app.daybook.domain.formatTimestamp
import app.daybook.domain.model.Course
import app.daybook.domain.model.Priority
import app.daybook.domain.model.Subtask
import app.daybook.domain.model.Task
import app.daybook.domain.parseDue
import app.daybook.domain.parseDuration
import app.daybook.domain.parseRecurrence
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.ImeAction
import app.daybook.designsystem.Card
import app.daybook.designsystem.Chip
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.SheetLabel

/*
 * The details pane: every field of the selected task, edited in place. Text fields
 * save on Enter or when they lose focus and revert on Esc; unreadable input is
 * explained in a notice and the field goes back to the saved value.
 */

internal val LabelWidth = 76.dp

/**
 * How far a phone's [Field] row sets in its label and rule: a card's own inset, or none
 * when the column it is in is already set in (the calendar's details).
 */
internal val LocalFieldInset = staticCompositionLocalOf { Spacing.l }
private val TouchLabelWidth = 96.dp

@Composable
fun TaskDetails(
    task: Task,
    today: LocalDate,
    courses: List<Course>,
    courseNames: Map<String, String>,
    interactions: TaskInteractions,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Mizan.colors
    fun reject(message: String) = interactions.showNotice(ActionNotice(message, isError = true))
    val recurrence = task.recurrence
    if (LocalTouch.current) {
        TouchTaskDetails(task, today, courses, courseNames, interactions, onDone, ::reject)
        return
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        // Title and notes, as plain text.
        CommitField(
            key = task.id to task.title,
            initial = task.title,
            placeholder = "Title",
            style = Mizan.type.entry,
            wrap = true,
            onDone = onDone,
        ) { text ->
            if (text.isBlank()) reject("A task needs a title.") else interactions.update(task.copy(title = text))
            text.isNotBlank()
        }
        CommitField(
            key = task.id to task.description,
            initial = task.description.orEmpty(),
            placeholder = "Notes",
            singleLine = false,
            textColor = colors.textSecondary,
            onDone = onDone,
            modifier = Modifier.padding(top = Spacing.s),
        ) { text -> interactions.update(task.copy(description = text.ifBlank { null })); true }

        Hairline(Modifier.padding(vertical = Spacing.m))

        Field("Due") {
            CommitField(
                key = Triple(task.id, task.dueDate, task.dueTime),
                initial = task.dueDate?.let { formatEditableDue(it, task.dueTime) }.orEmpty(),
                display = task.dueDate?.let { formatDateTime(it, task.dueTime, today) },
                placeholder = "No date — e.g. fri 14:00",
                preview = { describeDueInput(it, today)?.takeIf { p -> p.valid }?.label },
                onDone = onDone,
            ) { text ->
                val due = if (text.isBlank()) null else parseDue(text, today)
                when {
                    text.isNotBlank() && due == null -> { reject("“${text.trim()}” isn't a date MIZAN understands."); false }
                    due == null && task.recurrence != null -> { reject("A repeating task needs a date. Stop repeating first."); false }
                    else -> { interactions.update(task.copy(dueDate = due?.date, dueTime = due?.time)); true }
                }
            }
        }
        Field("Priority") {
            MenuButton(
                label = null,
                value = if (task.priority == Priority.None) "None" else task.priority.label,
                highlighted = task.priority != Priority.None,
                entries = Priority.entries.reversed().map { p ->
                    MenuEntry.Item(if (p == Priority.None) "None" else p.label, AppShortcuts.priority(p.level), checked = p == task.priority) {
                        interactions.setPriority(task.id, p)
                    }
                },
                modifier = Modifier.offset(x = -Spacing.s),
            )
        }
        Field("Course") {
            val current = task.courseId?.let(courseNames::get)
            MenuButton(
                label = null,
                value = current ?: "None",
                highlighted = current != null,
                entries = buildList {
                    add(MenuEntry.Item("None", checked = task.courseId == null) { interactions.update(task.copy(courseId = null)) })
                    if (courses.isNotEmpty()) add(MenuEntry.Separator)
                    courses.forEach { course ->
                        add(MenuEntry.Item(course.name, checked = course.id == task.courseId) { interactions.update(task.copy(courseId = course.id)) })
                    }
                },
                // Align the value with the text fields above, not the button's padding.
                modifier = Modifier.offset(x = -Spacing.s),
            )
        }
        Field("Tags") {
            CommitField(
                key = task.id to task.tags,
                initial = formatTags(task.tags),
                placeholder = "None — e.g. #reading #errands",
                onDone = onDone,
            ) { text ->
                interactions.update(task.copy(tags = parseTags(text))); true
            }
        }
        Field("Estimate") {
            CommitField(
                key = task.id to task.estimateMinutes,
                initial = task.estimateMinutes?.let(::formatDuration).orEmpty(),
                placeholder = "None — e.g. 45m, 1h30",
                onDone = onDone,
            ) { text ->
                val minutes = if (text.isBlank()) null else parseDuration(text)
                if (text.isNotBlank() && minutes == null) {
                    reject("“${text.trim()}” isn't a duration between 1 minute and 24 hours."); false
                } else {
                    interactions.update(task.copy(estimateMinutes = minutes)); true
                }
            }
        }
        Field("Repeat") {
            val current = recurrence?.let { it.rule.describe(it.start) }.orEmpty()
            CommitField(
                key = task.id to recurrence?.rule,
                initial = current,
                placeholder = if (task.isCompleted) "Doesn't repeat" else "Never — e.g. every mon",
                preview = { text -> parseRecurrence(text, today)?.describe(task.dueDate ?: today)?.takeIf { it != text } },
                enabled = !task.isCompleted,
                onDone = onDone,
            ) { text ->
                if (text == current) return@CommitField true
                when (val input = parseRepeatInput(text, today)) {
                    null -> { reject("Try “every day”, “every 2 weeks”, “every mon, thu” or “every month”."); false }
                    else -> { interactions.setRecurrence(task.id, (input as? RepeatInput.Rule)?.rule); true }
                }
            }
        }
        if (recurrence != null && task.dueDate != null && task.dueDate != recurrence.occurrenceDate) {
            Text(
                "Moved from ${formatDate(recurrence.occurrenceDate, today)}; the series keeps its schedule.",
                Modifier.padding(start = LabelWidth, top = Spacing.xxs),
                style = Mizan.type.caption,
                color = colors.textTertiary,
            )
        }

        Hairline(Modifier.padding(top = Spacing.m))
        Subtasks(task, interactions, onDone)

        Hairline(Modifier.padding(vertical = Spacing.m))
        Timestamps(task, today)
    }
}

/**
 * A task's details on a phone, for a sheet: what it is, when, its particulars and its
 * subtasks, each a card. Dates take a chip as well as words; priority is a choice of four.
 */
@Composable
private fun TouchTaskDetails(
    task: Task,
    today: LocalDate,
    courses: List<Course>,
    courseNames: Map<String, String>,
    interactions: TaskInteractions,
    onDone: () -> Unit,
    reject: (String) -> Unit,
) {
    val colors = Mizan.colors
    val recurrence = task.recurrence
    Card {
        Box(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            CommitField(
                key = task.id to task.title,
                initial = task.title,
                placeholder = "Title",
                style = Mizan.type.entry,
                wrap = true,
                onDone = onDone,
            ) { text ->
                if (text.isBlank()) reject("A task needs a title.") else interactions.update(task.copy(title = text))
                text.isNotBlank()
            }
        }
        Hairline(Modifier.padding(start = Spacing.l))
        Box(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            CommitField(
                key = task.id to task.description,
                initial = task.description.orEmpty(),
                placeholder = "Notes",
                singleLine = false,
                textColor = colors.textSecondary,
                onDone = onDone,
            ) { text -> interactions.update(task.copy(description = text.ifBlank { null })); true }
        }
    }

    SheetLabel("When")
    Card {
        Field("Due") {
            CommitField(
                key = Triple(task.id, task.dueDate, task.dueTime),
                initial = task.dueDate?.let { formatEditableDue(it, task.dueTime) }.orEmpty(),
                display = task.dueDate?.let { formatDateTime(it, task.dueTime, today) },
                placeholder = "No date",
                preview = { describeDueInput(it, today)?.takeIf { p -> p.valid }?.label },
                onDone = onDone,
            ) { text ->
                val due = if (text.isBlank()) null else parseDue(text, today)
                when {
                    text.isNotBlank() && due == null -> { reject("“${text.trim()}” isn't a date MIZAN understands."); false }
                    due == null && task.recurrence != null -> { reject("A repeating task needs a date. Stop repeating first."); false }
                    else -> { interactions.update(task.copy(dueDate = due?.date, dueTime = due?.time)); true }
                }
            }
        }
        if (!task.isCompleted) {
            // The common dates as chips, so most dates never need the keyboard.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                DuePreset.entries
                    .filter { it != DuePreset.None || (task.dueDate != null && task.recurrence == null) }
                    .forEach { preset ->
                        val label = when (preset) {
                            DuePreset.Today -> "Today"
                            DuePreset.Tomorrow -> "Tomorrow"
                            DuePreset.NextWeek -> "Next week"
                            DuePreset.None -> "No date"
                        }
                        Chip(label, selected = false, onClick = { interactions.setDue(task.id, preset) })
                    }
            }
            Hairline(Modifier.padding(start = Spacing.l))
        }
        Field("Repeat", last = true) {
            val current = recurrence?.let { it.rule.describe(it.start) }.orEmpty()
            CommitField(
                key = task.id to recurrence?.rule,
                initial = current,
                placeholder = if (task.isCompleted) "Doesn't repeat" else "Never, e.g. every mon",
                preview = { text -> parseRecurrence(text, today)?.describe(task.dueDate ?: today)?.takeIf { it != text } },
                enabled = !task.isCompleted,
                onDone = onDone,
            ) { text ->
                if (text == current) return@CommitField true
                when (val input = parseRepeatInput(text, today)) {
                    null -> { reject("Try “every day”, “every 2 weeks”, “every mon, thu” or “every month”."); false }
                    else -> { interactions.setRecurrence(task.id, (input as? RepeatInput.Rule)?.rule); true }
                }
            }
        }
    }
    if (recurrence != null && task.dueDate != null && task.dueDate != recurrence.occurrenceDate) {
        Text(
            "Moved from ${formatDate(recurrence.occurrenceDate, today)}; the series keeps its schedule.",
            Modifier.padding(start = Spacing.l, top = Spacing.xs),
            style = Mizan.type.caption,
            color = colors.textTertiary,
            maxLines = 2,
        )
    }

    SheetLabel("Details")
    Card {
        Box(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            SegmentedControl(
                Priority.entries,
                task.priority,
                { interactions.setPriority(task.id, it) },
                label = { if (it == Priority.None) "None" else it.label },
                fill = true,
            )
        }
        Hairline(Modifier.padding(start = Spacing.l))
        Field("Course") {
            val current = task.courseId?.let(courseNames::get)
            MenuButton(
                label = null,
                value = current ?: "None",
                highlighted = current != null,
                entries = buildList {
                    add(MenuEntry.Item("None", checked = task.courseId == null) { interactions.update(task.copy(courseId = null)) })
                    if (courses.isNotEmpty()) add(MenuEntry.Separator)
                    courses.forEach { course ->
                        add(MenuEntry.Item(course.name, checked = course.id == task.courseId) { interactions.update(task.copy(courseId = course.id)) })
                    }
                },
            )
        }
        Field("Tags") {
            CommitField(key = task.id to task.tags, initial = formatTags(task.tags), placeholder = "#reading #errands", onDone = onDone) { text ->
                interactions.update(task.copy(tags = parseTags(text))); true
            }
        }
        Field("Estimate", last = true) {
            CommitField(
                key = task.id to task.estimateMinutes,
                initial = task.estimateMinutes?.let(::formatDuration).orEmpty(),
                placeholder = "e.g. 45m, 1h30",
                onDone = onDone,
            ) { text ->
                val minutes = if (text.isBlank()) null else parseDuration(text)
                if (text.isNotBlank() && minutes == null) {
                    reject("“${text.trim()}” isn't a duration between 1 minute and 24 hours."); false
                } else {
                    interactions.update(task.copy(estimateMinutes = minutes)); true
                }
            }
        }
    }

    SheetLabel("Subtasks" + if (task.subtasks.isNotEmpty()) "  ${task.subtasksDone}/${task.subtasks.size}" else "")
    Card { Subtasks(task, interactions, onDone, heading = false) }

    Box(Modifier.padding(start = Spacing.l, top = Spacing.l)) { Timestamps(task, today) }
}

/**
 * A labelled line of a details pane. Shared by task, event and assignment details. On a
 * phone it is a row of a card: the label on the left, the value taking the rest, a rule
 * under it unless it is the card's [last].
 */
@Composable
internal fun Field(label: String, last: Boolean = false, content: @Composable () -> Unit) {
    if (LocalTouch.current) {
        val colors = Mizan.colors
        val inset = LocalFieldInset.current
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Dimension.touchRowHeight + Spacing.s)
                .drawBehind {
                    if (!last) {
                        val start = inset.toPx()
                        drawRect(colors.separator, Offset(start, size.height - 1.dp.toPx()), Size(size.width - start, 1.dp.toPx()))
                    }
                }
                .padding(horizontal = inset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.width(TouchLabelWidth), style = Mizan.type.body, color = colors.textSecondary)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) { content() }
        }
        return
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(LabelWidth), style = Mizan.type.body, color = Mizan.colors.textTertiary)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/**
 * A bare text field that saves through [onCommit] on Enter or when focus leaves it,
 * and reverts on Esc. [onCommit] returns false to put the saved value back.
 * [key] identifies the saved value: when it changes the field shows the new value.
 */
@Composable
internal fun CommitField(
    key: Any?,
    initial: String,
    placeholder: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = Mizan.type.body,
    textColor: androidx.compose.ui.graphics.Color = Mizan.colors.textPrimary,
    singleLine: Boolean = true,
    /** One line that wraps, for a title: see [TextField]'s wrap. */
    wrap: Boolean = false,
    enabled: Boolean = true,
    preview: ((String) -> String?)? = null,
    /** Friendlier text shown while the field isn't being edited, e.g. "Tue 15 Dec". */
    display: String? = null,
    onCommit: (String) -> Boolean,
) {
    var value by remember(key) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    var focused by remember { mutableStateOf(false) }
    fun commit() {
        if (value.text == initial) return
        if (!onCommit(value.text)) value = TextFieldValue(initial, TextRange(initial.length))
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!enabled) {
            Text(initial.ifEmpty { placeholder }, Modifier.weight(1f), color = Mizan.colors.textTertiary)
            return@Row
        }
        TextField(
            value = if (!focused && display != null && value.text == initial) TextFieldValue(display) else value,
            onValueChange = { value = it },
            placeholder = placeholder,
            bare = true,
            style = style,
            textColor = textColor,
            singleLine = singleLine,
            wrap = wrap,
            onSubmit = { commit(); onDone() },
            onCancel = { value = TextFieldValue(initial, TextRange(initial.length)); onDone() },
            modifier = Modifier.weight(1f).onFocusChanged {
                if (focused && !it.isFocused) commit()
                focused = it.isFocused
            },
        )
        if (focused) {
            preview?.invoke(value.text)?.let {
                Text(it, Modifier.padding(start = Spacing.s), style = Mizan.type.numeric, color = Mizan.colors.accent)
            }
        }
    }
}

@Composable
private fun Subtasks(task: Task, interactions: TaskInteractions, onDone: () -> Unit, heading: Boolean = true) {
    if (heading) Row(verticalAlignment = Alignment.CenterVertically) {
        SectionHeader("Subtasks", Modifier.weight(1f))
        if (task.subtasks.isNotEmpty()) {
            Text("${task.subtasksDone}/${task.subtasks.size}", style = Mizan.type.numeric, color = Mizan.colors.textTertiary)
        }
    }
    task.subtasks.forEach { subtask -> SubtaskRow(subtask, interactions, onDone) }

    var text by remember(task.id) { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }
    ListRow(leading = {}, ruled = false) {
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = "Add a subtask",
            bare = true,
            imeAction = ImeAction.Next,
            keepKeyboard = true,
            onSubmit = {
                // Stay in the field: subtasks are usually added several at a time.
                interactions.addSubtask(task.id, text.text)
                text = TextFieldValue("")
            },
            onCancel = { text = TextFieldValue(""); onDone() },
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
    }
}

@Composable
private fun SubtaskRow(subtask: Subtask, interactions: TaskInteractions, onDone: () -> Unit) {
    val colors = Mizan.colors
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    var value by remember(subtask.id, subtask.title) { mutableStateOf(TextFieldValue(subtask.title)) }
    var focused by remember { mutableStateOf(false) }
    ListRow(
        onContextMenu = { menuAt = it },
        leading = { Checkbox(subtask.done, onCheckedChange = { interactions.setSubtaskDone(subtask, it) }) },
    ) {
        TextField(
            value = value,
            onValueChange = { value = it },
            bare = true,
            style = if (subtask.done) Mizan.type.body.copy(textDecoration = TextDecoration.LineThrough) else Mizan.type.body,
            textColor = if (subtask.done) colors.textTertiary else colors.textPrimary,
            // Clearing a subtask's text and pressing Enter deletes it.
            onSubmit = { interactions.renameSubtask(subtask, value.text); onDone() },
            onCancel = { value = TextFieldValue(subtask.title); onDone() },
            modifier = Modifier.weight(1f).onFocusChanged {
                if (focused && !it.isFocused && value.text != subtask.title) interactions.renameSubtask(subtask, value.text)
                focused = it.isFocused
            },
        )
    }
    menuAt?.let { position ->
        ContextMenu(
            position,
            listOf(
                MenuEntry.Item(if (subtask.done) "Mark as not done" else "Mark as done") { interactions.setSubtaskDone(subtask, !subtask.done) },
                MenuEntry.Separator,
                MenuEntry.Item("Delete", destructive = true) { interactions.deleteSubtask(subtask) },
            ),
            onDismiss = { menuAt = null },
        )
    }
}

/** "Created Fri 4 Dec 10:42 · Modified today 11:05 · Completed today 11:05". */
@Composable
private fun Timestamps(task: Task, today: LocalDate) =
    Timestamps(today, "Created" to task.createdAt, "Modified" to task.updatedAt.takeIf { it != task.createdAt }, "Completed" to task.completedAt)

/** Record timestamps in the device's zone, one per line; null ones are skipped. */
@Composable
internal fun Timestamps(today: LocalDate, vararg stamps: Pair<String, kotlin.time.Instant?>) {
    val zone = TimeZone.currentSystemDefault()
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        stamps.forEach { (label, instant) ->
            if (instant != null) {
                Text("$label ${formatTimestamp(instant.toLocalDateTime(zone), today)}", style = Mizan.type.caption, color = Mizan.colors.textTertiary)
            }
        }
    }
}

/**
 * A task's details as a phone shows them: in a sheet over the list, with Delete at its
 * head. Deleting closes it, and the list's notice offers Undo.
 */
@Composable
fun TaskDetailsSheet(
    task: Task,
    today: LocalDate,
    courses: List<Course>,
    courseNames: Map<String, String>,
    interactions: TaskInteractions,
    onDismiss: () -> Unit,
) {
    Sheet(
        onDismiss = onDismiss,
        title = if (task.isCompleted) "Done" else "Task",
        actions = {
            RoundButton(MizanIcon.Trash, "Delete task", onClick = { interactions.delete(task.id); onDismiss() }, tint = Mizan.colors.danger)
        },
    ) {
        TaskDetails(task, today, courses, courseNames, interactions, onDone = {})
    }
}
