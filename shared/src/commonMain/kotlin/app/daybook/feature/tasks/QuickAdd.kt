package app.daybook.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.daybook.domain.DayTicker
import app.daybook.domain.repository.TaskRepository
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.floatingSurface
import app.daybook.domain.ValidationException
import app.daybook.domain.repository.CourseRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.TextRange
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Chip
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.SheetEnd
import app.daybook.designsystem.rememberHaptics

/** Adds tasks from anywhere in the app. */
class QuickAddViewModel(
    private val repository: TaskRepository,
    courses: CourseRepository,
    private val days: DayTicker,
) : ViewModel() {
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** Active courses, for resolving #tags. */
    private val courses = courses.observeActive()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun preview(input: String): String? = describeDraft(input, days.today(), courses.value)

    /** Saves the task; calls [onSaved] only once it is stored. */
    fun submit(input: String, onSaved: () -> Unit) {
        val draft = parseDraft(input, days.today(), courses.value) ?: return
        viewModelScope.launch {
            try {
                repository.add(draft.toNewTask())
                _error.value = null
                onSaved()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _error.value = (e as? ValidationException)?.message ?: "Couldn't add the task."
            }
        }
    }
}

@Composable
fun QuickAdd(onClose: () -> Unit, viewModel: QuickAddViewModel = koinViewModel()) {
    var text by remember { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }
    val error by viewModel.error.collectAsStateWithLifecycle()
    val colors = Mizan.colors
    if (LocalTouch.current) {
        PhoneQuickAdd(text, { text = it }, focus, error, viewModel, onClose)
        return
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    // Scrim: dims the app so the panel reads as modal; clicking it closes the panel.
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .padding(top = 96.dp)
                .width(Dimension.floatingWidth)
                .floatingSurface(colors)
                // Swallow clicks so they don't reach the scrim.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Row(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = "New task",
                    bare = true,
                    style = Mizan.type.heading.copy(fontWeight = null),
                    onSubmit = { viewModel.submit(text.text, onSaved = onClose) },
                    onCancel = onClose,
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                viewModel.preview(text.text)?.let {
                    Text(it, Modifier.padding(start = Spacing.m), style = Mizan.type.numeric, color = colors.accent)
                }
            }
            Hairline()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    error ?: "fri 17:00 · !! priority · ~1h estimate · #course · every mon",
                    style = Mizan.type.caption,
                    color = if (error != null) colors.danger else colors.textTertiary,
                )
                Text("Enter to add · Esc to close", style = Mizan.type.caption, color = colors.textTertiary)
            }
        }
    }
}

/** The usual ways to finish a task's line, as chips: each adds its words to the end. */
private val QuickTokens = listOf("today", "tomorrow", "mon", "fri", "17:00", "!", "!!", "!!!", "~30m", "~1h", "every mon")

/**
 * New task on a phone: a sheet with a large line to write on, what it will be read as
 * under it, and chips for the dates, priorities and estimates people type most, so most
 * tasks need few keys. Done on the keyboard, or Add, saves it.
 */
@Composable
private fun PhoneQuickAdd(
    text: TextFieldValue,
    onText: (TextFieldValue) -> Unit,
    focus: FocusRequester,
    error: String?,
    viewModel: QuickAddViewModel,
    onClose: () -> Unit,
) {
    val colors = Mizan.colors
    val haptics = rememberHaptics()
    val preview = viewModel.preview(text.text)
    val add = { if (text.text.isNotBlank()) viewModel.submit(text.text, onSaved = { haptics.confirm(); onClose() }) }
    Sheet(onDismiss = onClose, title = "New task") {
        // The sheet's content is composed in the overlay layer: focus is asked for from there,
        // once the field it names exists, so the keyboard comes up with the sheet.
        LaunchedEffect(Unit) { focus.requestFocus() }
        TextField(
            value = text,
            onValueChange = onText,
            placeholder = "What needs doing?",
            style = Mizan.type.heading.copy(fontWeight = null),
            onSubmit = add,
            keepKeyboard = true,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        Text(
            error ?: preview ?: "Write a date, !! for priority, ~1h for an estimate, #course, or every mon.",
            Modifier.padding(start = Spacing.xs, top = Spacing.s),
            style = Mizan.type.caption,
            color = when {
                error != null -> colors.danger
                preview != null -> colors.accent
                else -> colors.textTertiary
            },
            maxLines = 3,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = Spacing.l),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            QuickTokens.forEach { token ->
                Chip(token, selected = false, onClick = {
                    val base = text.text.trimEnd()
                    val next = if (base.isEmpty()) "$token " else "$base $token "
                    onText(TextFieldValue(next, TextRange(next.length)))
                    focus.requestFocus()
                })
            }
        }
        Button(
            "Add task",
            onClick = add,
            style = ButtonStyle.Primary,
            enabled = text.text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
        )
        SheetEnd()
    }
}
