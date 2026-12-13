package app.daybook.feature.calendar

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Button
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Glyph
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.IconButton
import app.daybook.designsystem.MenuButton
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.floatingSurface
import app.daybook.domain.CalendarView
import app.daybook.feature.tasks.ActionNotice
import app.daybook.feature.tasks.ActionNoticeHost
import app.daybook.feature.tasks.handleUndoKey
import org.koin.compose.viewmodel.koinViewModel
import org.koin.compose.koinInject
import app.daybook.navigation.CalendarRequests
import app.daybook.designsystem.LocalTouch

/** Below this width the details pane floats over the calendar instead of sitting beside it. */
private val SideBySideMinWidth = 840.dp
private val DetailsWidth = 320.dp
/** Below this width the "Go to…" field is hidden until G opens it. */
private val CompactWidth = 600.dp

/**
 * The calendar. Keyboard, while the grid has focus: ← → previous / next period,
 * T today, D W M day / week / month, N new item, G go to a date, Space completes the
 * selected task or assignment, Delete removes the selection, Esc clears it.
 */
@Composable
fun CalendarScreen(viewModel: CalendarViewModel = koinViewModel(), requests: CalendarRequests = koinInject()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // A day another screen asked for (the journal's week, an entry on its timeline).
    val request by requests.request.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        val asked = request ?: return@LaunchedEffect
        viewModel.openDay(asked.date)
        viewModel.select(asked.selectKey)
        requests.taken(asked)
    }
    if (LocalTouch.current) {
        PhoneCalendar(state, viewModel)
        return
    }
    val gridFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    val goToFocus = remember { FocusRequester() }
    var addText by remember { mutableStateOf(TextFieldValue("")) }
    LaunchedEffect(Unit) { gridFocus.requestFocus() }

    val actions = remember(viewModel) {
        CalendarActions(
            select = { key -> viewModel.select(key); gridFocus.requestFocus() },
            openDay = { date -> viewModel.openDay(date); gridFocus.requestFocus() },
            focusDay = { date -> viewModel.focusDay(date); gridFocus.requestFocus() },
            startAt = { date, time ->
                val text = viewModel.slotText(date, time)
                viewModel.focusDay(date)
                if (viewModel.state.value.position.newKind.eventKind == null) viewModel.setNewKind(NewItemKind.Appointment)
                addText = TextFieldValue(text, TextRange(0))
                addFocus.requestFocus()
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().onKeyEvent { handleUndoKey(it, viewModel.interactions.state.value, viewModel.interactions) }) {
        val sideBySide = maxWidth >= SideBySideMinWidth
        // In a narrow window the date field gives its room to the view switcher until G asks for it.
        val compact = maxWidth < CompactWidth
        var goToOpen by remember { mutableStateOf(false) }
        val showGoTo = !compact || goToOpen
        LaunchedEffect(goToOpen) { if (goToOpen) goToFocus.requestFocus() }
        val openGoTo: () -> Unit = { if (showGoTo) goToFocus.requestFocus() else goToOpen = true }
        val phone = maxWidth < Dimension.phoneMaxWidth
        // The phone's own views (several days sideways, the list) become the week here.
        LaunchedEffect(state.view) {
            if (state.view !in CalendarView.desktop) viewModel.setView(CalendarView.Week)
        }
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = if (phone) Spacing.l else Spacing.xl)) {
                val navigator = @Composable { modifier: Modifier ->
                    Navigator(state, viewModel, goToFocus, showGoTo, onDone = { goToOpen = false; gridFocus.requestFocus() }, modifier, spread = phone)
                }
                // A phone header has no room beside the title: the navigator takes a line of its own.
                ScreenHeader("Calendar", subtitle = state.title, trailing = if (phone) null else ({ navigator(Modifier) }))
                if (phone) navigator(Modifier.fillMaxWidth().padding(bottom = Spacing.xs))
                AddRow(state, viewModel, addText, { addText = it }, addFocus, onLeave = { gridFocus.requestFocus() })
                Hairline()
                AsyncContent(state.content, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { content ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            // On a phone a sideways swipe turns the page: the next or previous day, week or month.
                            .then(if (phone) Modifier.swipeToStep { viewModel.step(it) } else Modifier)
                            .focusRequester(gridFocus)
                            .focusable()
                            .onKeyEvent { handleCalendarKey(it, state, viewModel, addFocus, openGoTo) },
                    ) {
                        when (state.view) {
                            CalendarView.Month -> MonthGrid(content, state, actions, Modifier.fillMaxSize())
                            else -> TimeGrid(content, state, actions, Modifier.fillMaxSize())
                        }
                    }
                }
            }
            if (sideBySide && state.hasSelection) {
                VerticalHairline()
                CalendarDetails(state, viewModel, onDone = { gridFocus.requestFocus() }, Modifier.width(DetailsWidth).fillMaxHeight())
            }
        }
        if (!sideBySide && state.hasSelection) {
            CalendarDetails(
                state,
                viewModel,
                onDone = { gridFocus.requestFocus() },
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(Spacing.l)
                    .width(DetailsWidth)
                    .fillMaxHeight()
                    .floatingSurface(Mizan.colors),
            )
        }
        ActionNoticeHost(state.notice, viewModel.interactions)
    }
}

/** Today, previous / next, a go-to field and the view switch. */
@Composable
private fun Navigator(
    state: CalendarUiState,
    viewModel: CalendarViewModel,
    goToFocus: FocusRequester,
    showGoTo: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    spread: Boolean = false,
) {
    var goTo by remember { mutableStateOf(TextFieldValue("")) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (showGoTo) TextField(
            value = goTo,
            onValueChange = { goTo = it },
            placeholder = "Go to…",
            onSubmit = {
                if (viewModel.goTo(goTo.text)) {
                    goTo = TextFieldValue("")
                    onDone()
                } else if (goTo.text.isNotBlank()) {
                    viewModel.interactions.showNotice(ActionNotice("“${goTo.text.trim()}” isn't a date MIZAN understands.", isError = true))
                }
            },
            onCancel = { goTo = TextFieldValue(""); onDone() },
            modifier = Modifier.width(88.dp).focusRequester(goToFocus),
        )
        Button("Today", onClick = viewModel::goToToday, enabled = !state.showsToday)
        IconButton(Glyph.ChevronLeft, "Previous ${state.view.label.lowercase()}", onClick = { viewModel.step(-1) })
        IconButton(Glyph.ChevronRight, "Next ${state.view.label.lowercase()}", onClick = { viewModel.step(1) })
        // On its own line (phone), the view switcher goes to the far end.
        Spacer(if (spread) Modifier.weight(1f) else Modifier.width(Spacing.xs))
        SegmentedControl(CalendarView.desktop, state.view, viewModel::setView, label = { it.label })
    }
}

/** What to add (event kinds, an assignment or a task), then one line describing it. */
@Composable
private fun AddRow(
    state: CalendarUiState,
    viewModel: CalendarViewModel,
    text: TextFieldValue,
    onText: (TextFieldValue) -> Unit,
    focus: FocusRequester,
    onLeave: () -> Unit,
) {
    val kind = state.position.newKind
    val preview = if (text.text.isBlank()) null else viewModel.describe(text.text)
    Row(Modifier.fillMaxWidth().height(Dimension.rowHeight), verticalAlignment = Alignment.CenterVertically) {
        MenuButton(
            label = "Add",
            value = kind.label,
            entries = NewItemKind.entries.flatMap { k ->
                listOfNotNull(
                    MenuEntry.Separator.takeIf { k == NewItemKind.Assignment },
                    MenuEntry.Item(k.label, checked = k == kind) { viewModel.setNewKind(k); focus.requestFocus() },
                )
            },
            modifier = Modifier.padding(end = Spacing.xs),
        )
        TextField(
            value = text,
            onValueChange = onText,
            placeholder = when (kind) {
                NewItemKind.Task -> "e.g. “Read chapter 4 #alg fri !!”"
                NewItemKind.Assignment -> "e.g. “Problem set 3 #alg fri 17:00”"
                NewItemKind.Class -> "e.g. “Algebra lecture mon 9:00–10:30 every week #alg”"
                NewItemKind.Exam -> "e.g. “Algebra midterm 18 jan 9:00–11:00 #alg”"
                NewItemKind.Appointment -> "e.g. “Dentist fri 14:00”, or double-click the grid"
            },
            bare = true,
            onSubmit = { if (viewModel.add(text.text)) onText(TextFieldValue("")) },
            onCancel = { onText(TextFieldValue("")); onLeave() },
            modifier = Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) { onLeave(); true } else false
            },
        )
        if (preview != null) {
            Text(preview, Modifier.padding(start = Spacing.m), style = Mizan.type.numeric, color = Mizan.colors.accent)
        }
    }
}

private fun handleCalendarKey(
    event: KeyEvent,
    state: CalendarUiState,
    viewModel: CalendarViewModel,
    addFocus: FocusRequester,
    openGoTo: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
    when (event.key) {
        Key.DirectionLeft -> viewModel.step(-1)
        Key.DirectionRight -> viewModel.step(1)
        Key.T -> viewModel.goToToday()
        Key.D -> viewModel.setView(CalendarView.Day)
        Key.W -> viewModel.setView(CalendarView.Week)
        Key.M -> viewModel.setView(CalendarView.Month)
        Key.N -> addFocus.requestFocus()
        Key.G -> openGoTo()
        Key.Escape -> if (state.position.selectedKey != null) viewModel.select(null) else return false
        Key.Spacebar -> {
            state.selectedTask?.let { viewModel.toggleTask(it.id) }
                ?: state.selectedAssignment?.let { viewModel.toggleAssignment(it.id) }
                ?: return false
        }
        Key.Delete, Key.Backspace -> {
            state.selectedOccurrence?.let { viewModel.deleteEvent(it) }
                ?: state.selectedTask?.let { viewModel.deleteTask(it.id) }
                ?: state.selectedAssignment?.let { viewModel.deleteAssignment(it.id) }
                ?: return false
        }
        else -> return false
    }
    return true
}

/**
 * Calls [onStep] with +1 or -1 when a drag ends far enough sideways (a quarter of an inch
 * or so), and leaves vertical drags to the scroll beneath.
 */
internal fun Modifier.swipeToStep(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    val threshold = 56.dp.toPx()
    var travelled = 0f
    detectHorizontalDragGestures(
        onDragStart = { travelled = 0f },
        onDragEnd = { if (kotlin.math.abs(travelled) > threshold) onStep(if (travelled < 0) 1 else -1) },
        onHorizontalDrag = { change, amount -> travelled += amount; change.consume() },
    )
}
