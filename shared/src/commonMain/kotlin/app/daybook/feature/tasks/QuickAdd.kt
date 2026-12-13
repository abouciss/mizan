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
import app.daybook.designsystem.Daybook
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
    val colors = Daybook.colors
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
                    style = Daybook.type.heading.copy(fontWeight = null),
                    onSubmit = { viewModel.submit(text.text, onSaved = onClose) },
                    onCancel = onClose,
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                viewModel.preview(text.text)?.let {
                    Text(it, Modifier.padding(start = Spacing.m), style = Daybook.type.numeric, color = colors.accent)
                }
            }
            Hairline()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    error ?: "fri 17:00 · !! priority · ~1h estimate · #course · every mon",
                    style = Daybook.type.caption,
                    color = if (error != null) colors.danger else colors.textTertiary,
                )
                Text("Enter to add · Esc to close", style = Daybook.type.caption, color = colors.textTertiary)
            }
        }
    }
}
