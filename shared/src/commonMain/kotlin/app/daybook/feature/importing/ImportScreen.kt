package app.daybook.feature.importing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Card
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.MenuButton
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Notice
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.SheetEnd
import app.daybook.designsystem.SheetLabel
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.floatingSurface
import app.daybook.designsystem.groupCell
import app.daybook.designsystem.GroupPosition
import app.daybook.domain.formatEditableDate
import app.daybook.domain.formatTimeRange
import app.daybook.domain.importing.SchoolDay
import app.daybook.domain.model.Frequency
import app.daybook.platform.PickSource
import kotlinx.datetime.DayOfWeek
import org.koin.compose.viewmodel.koinViewModel

/**
 * Importing a schedule or a school calendar: a sheet on the phone, a panel over the page
 * on the desktop. What's read is always shown for review before anything is saved.
 */
@Composable
fun ImportSheet(onDismiss: () -> Unit, viewModel: ImportViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val title = when (state.step) {
        ImportStep.ReviewSchedule -> "Your classes"
        ImportStep.ReviewCalendar -> "School calendar"
        else -> "Import"
    }
    if (LocalTouch.current) {
        Sheet(onDismiss = onDismiss, title = title) { ImportContent(state, viewModel, onDismiss) }
        return
    }
    val colors = Mizan.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .padding(top = 64.dp, bottom = 32.dp)
                .width(Dimension.floatingWidth + 80.dp)
                .floatingSurface(colors)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(Spacing.l),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = Mizan.type.heading)
                Button("Close", onClick = onDismiss)
            }
            ImportContent(state, viewModel, onDismiss)
        }
    }
}

@Composable
private fun ColumnScope.ImportContent(state: ImportUiState, viewModel: ImportViewModel, onDismiss: () -> Unit) {
    state.error?.let {
        Notice(it, Modifier.padding(top = Spacing.s), isError = true, onDismiss = viewModel::dismissError)
    }
    when (val step = state.step) {
        ImportStep.Choose -> Choose(state, viewModel)
        is ImportStep.Working -> Text(
            step.what,
            Modifier.padding(vertical = Spacing.xl, horizontal = Spacing.xs),
            style = Mizan.type.annotation,
            color = Mizan.colors.textSecondary,
            maxLines = 2,
        )
        ImportStep.ReviewSchedule -> ReviewSchedule(state, viewModel)
        ImportStep.ReviewCalendar -> ReviewCalendar(state, viewModel)
        is ImportStep.Done -> {
            Text(step.summary, Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.l), style = Mizan.type.body, maxLines = 6)
            Button("Done", onClick = onDismiss, style = ButtonStyle.Primary, modifier = Modifier.fillMaxWidth())
            Button("Import something else", onClick = viewModel::back, modifier = Modifier.fillMaxWidth().padding(top = Spacing.s))
        }
    }
    SheetEnd()
}

@Composable
private fun Choose(state: ImportUiState, viewModel: ImportViewModel) {
    val colors = Mizan.colors
    SheetLabel("Class schedule")
    Card {
        Column(Modifier.padding(Spacing.l)) {
            Text(
                "A screenshot or PDF of your week. It's read on this device; nothing is sent anywhere. You check every class before it's added.",
                style = Mizan.type.body,
                color = colors.textSecondary,
                maxLines = 6,
            )
            if (state.canReadDocuments) {
                Button(
                    "Choose a screenshot",
                    onClick = { viewModel.pickSchedule(PickSource.Photos) },
                    style = ButtonStyle.Primary,
                    icon = MizanIcon.Import,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.m),
                )
                Button(
                    "Choose a PDF or image file",
                    onClick = { viewModel.pickSchedule(PickSource.Files) },
                    style = ButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                )
            } else {
                Text(
                    "Reading screenshots and PDFs works on the iPhone.",
                    Modifier.padding(top = Spacing.s),
                    style = Mizan.type.caption,
                    color = colors.textTertiary,
                    maxLines = 2,
                )
            }
        }
    }
    SheetLabel("School calendar")
    Card {
        Column(Modifier.padding(Spacing.l)) {
            Text(
                "Your school's calendar link (iCal or webcal) or an .ics file. Its holidays clear the classes on them, and its first and last days of classes set your term.",
                style = Mizan.type.body,
                color = colors.textSecondary,
                maxLines = 6,
            )
            TextField(
                TextFieldValue(state.link, androidx.compose.ui.text.TextRange(state.link.length)),
                { viewModel.setLink(it.text) },
                Modifier.fillMaxWidth().padding(top = Spacing.m),
                placeholder = "https://… or webcal://…",
                keyboardType = KeyboardType.Uri,
                onSubmit = viewModel::fetchCalendar,
            )
            Button(
                "Fetch the calendar",
                onClick = viewModel::fetchCalendar,
                style = ButtonStyle.Primary,
                enabled = state.link.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
            )
            Button(
                "Choose an .ics file",
                onClick = viewModel::pickCalendar,
                style = ButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
            )
        }
    }
}

@Composable
private fun ReviewSchedule(state: ImportUiState, viewModel: ImportViewModel) {
    val colors = Mizan.colors
    SheetLabel("Term")
    Card {
        TermRow("Classes start", state.termStart, GroupPosition.First) { viewModel.setTerm(start = it) }
        TermRow("Classes end", state.termEnd, GroupPosition.Last) { viewModel.setTerm(end = it) }
    }
    state.termSource?.let {
        Text(it, Modifier.padding(start = Spacing.xs, top = Spacing.xs), style = Mizan.type.caption, color = colors.textTertiary, maxLines = 2)
    }
    SheetLabel("${state.classes.size} ${if (state.classes.size == 1) "class" else "classes"} found")
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        state.classes.forEach { draft -> ClassCard(draft, viewModel::editClass) }
    }
    Button(
        if (state.includedClasses == 0) "Choose a class" else "Add ${state.includedClasses} ${if (state.includedClasses == 1) "class" else "classes"}",
        onClick = viewModel::saveSchedule,
        style = ButtonStyle.Primary,
        enabled = state.includedClasses > 0,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.l),
    )
    Button("Back", onClick = viewModel::back, modifier = Modifier.fillMaxWidth().padding(top = Spacing.s))
}

@Composable
private fun TermRow(label: String, value: String, position: GroupPosition, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().groupCell(position, Mizan.colors).heightIn(min = Dimension.touchRowHeight).padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(120.dp), style = Mizan.type.body)
        TextField(
            TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length)),
            { onChange(it.text) },
            Modifier.weight(1f),
            placeholder = "e.g. 12 jan",
            bare = true,
        )
    }
}

/** One class to check: whether to add it, its name, day, times, code and room. */
@Composable
private fun ClassCard(draft: ClassDraft, onEdit: (ClassDraft) -> Unit) {
    val colors = Mizan.colors
    Card {
        Row(Modifier.padding(start = Spacing.l, end = Spacing.l, top = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.include, { onEdit(draft.copy(include = it)) })
            TextField(
                TextFieldValue(draft.title, androidx.compose.ui.text.TextRange(draft.title.length)),
                { onEdit(draft.copy(title = it.text)) },
                Modifier.weight(1f).padding(start = Spacing.m),
                placeholder = "Class name",
                style = Mizan.type.entry,
                bare = true,
                wrap = true,
            )
        }
        if (!draft.include) return@Card
        Column(Modifier.padding(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                MenuButton(
                    null,
                    dayName(draft.day),
                    DayOfWeek.entries.map { day -> MenuEntry.Item(dayName(day)) { onEdit(draft.copy(day = day)) } },
                )
                TextField(
                    TextFieldValue(draft.times, androidx.compose.ui.text.TextRange(draft.times.length)),
                    { onEdit(draft.copy(times = it.text, unsure = false)) },
                    Modifier.weight(1f),
                    placeholder = "8:30–10:20",
                    keyboardType = KeyboardType.Text,
                )
            }
            if (draft.unsure) {
                Text("Check the times: they were measured from the grid.", style = Mizan.type.caption, color = colors.accent, maxLines = 2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                TextField(
                    TextFieldValue(draft.code, androidx.compose.ui.text.TextRange(draft.code.length)),
                    { onEdit(draft.copy(code = it.text)) },
                    Modifier.weight(1f),
                    placeholder = "Code",
                )
                TextField(
                    TextFieldValue(draft.location, androidx.compose.ui.text.TextRange(draft.location.length)),
                    { onEdit(draft.copy(location = it.text)) },
                    Modifier.weight(1f),
                    placeholder = "Room",
                )
            }
        }
    }
}

@Composable
private fun ReviewCalendar(state: ImportUiState, viewModel: ImportViewModel) {
    val colors = Mizan.colors
    val all = state.includedEvents == state.calendar.size
    Row(Modifier.fillMaxWidth().padding(top = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${state.calendar.size} ${if (state.calendar.size == 1) "event" else "events"} to add",
            Modifier.weight(1f).padding(start = Spacing.xs),
            style = Mizan.type.caption,
            color = colors.textSecondary,
        )
        Button(if (all) "Select none" else "Select all", onClick = { viewModel.toggleAllEvents(!all) })
    }
    Card(Modifier.padding(top = Spacing.xs)) {
        state.calendar.forEachIndexed { i, draft ->
            val position = when {
                state.calendar.size == 1 -> GroupPosition.Only
                i == 0 -> GroupPosition.First
                i == state.calendar.lastIndex -> GroupPosition.Last
                else -> GroupPosition.Middle
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .groupCell(position, colors)
                    .clickable { viewModel.toggleEvent(draft.id) }
                    .heightIn(min = Dimension.touchRowHeight)
                    .padding(horizontal = Spacing.l, vertical = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(draft.include, { viewModel.toggleEvent(draft.id) })
                Column(Modifier.weight(1f).padding(start = Spacing.m)) {
                    Text(draft.event.title, style = Mizan.type.body, maxLines = 2)
                    Text(whenText(draft), style = Mizan.type.caption, color = colors.textSecondary, maxLines = 1)
                }
                meaning(draft.meaning)?.let {
                    Text(it, Modifier.padding(start = Spacing.s), style = Mizan.type.captionStrong, color = colors.accent)
                }
            }
        }
    }
    Button(
        if (state.includedEvents == 0) "Choose an event" else "Add ${state.includedEvents} ${if (state.includedEvents == 1) "event" else "events"}",
        onClick = viewModel::saveCalendar,
        style = ButtonStyle.Primary,
        enabled = state.includedEvents > 0,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.l),
    )
    Button("Back", onClick = viewModel::back, modifier = Modifier.fillMaxWidth().padding(top = Spacing.s))
}

private fun whenText(draft: CalendarDraft): String {
    val e = draft.event
    val date = formatEditableDate(e.date)
    val until = e.recurrence?.until
    val span = when {
        e.recurrence?.frequency == Frequency.Daily && until != null -> "$date – ${formatEditableDate(until)}"
        e.recurrence != null -> "From $date, repeating"
        else -> date
    }
    return e.start?.let { "$span · ${formatTimeRange(it, e.end)}" } ?: span
}

private fun meaning(day: SchoolDay): String? = when (day) {
    SchoolDay.NoClasses -> "No classes"
    SchoolDay.TermStart -> "Term starts"
    SchoolDay.TermEnd -> "Term ends"
    SchoolDay.Other -> null
}

private fun dayName(day: DayOfWeek): String = day.name.lowercase().replaceFirstChar { it.uppercase() }
