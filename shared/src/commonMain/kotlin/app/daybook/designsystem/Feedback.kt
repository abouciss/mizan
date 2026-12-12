package app.daybook.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.daybook.core.Async
import kotlinx.coroutines.delay

/**
 * Renders an [Async] value. Loading shows nothing for the first moment because
 * local reads are usually instant, and a flashing indicator reads as a glitch.
 */
@Composable
fun <T> AsyncContent(
    state: Async<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    Box(modifier) {
        when (state) {
            Async.Loading -> DelayedLoading()
            is Async.Failed -> ErrorState(state.message, onRetry)
            is Async.Ready -> content(state.value)
        }
    }
}

@Composable
private fun DelayedLoading() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        visible = true
    }
    if (visible) {
        Text("Loading…", Modifier.padding(Spacing.l), color = Daybook.colors.textTertiary)
    }
}

/** One line of text in place of a list. No illustrations. */
@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier, hint: Shortcut? = null, hintLabel: String? = null) {
    Row(modifier.padding(vertical = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(message, color = Daybook.colors.textTertiary)
        if (hint != null && hintLabel != null) {
            Text(hintLabel, color = Daybook.colors.textTertiary)
            ShortcutHint(hint)
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text("Something went wrong", style = Daybook.type.bodyStrong)
        Text(message, color = Daybook.colors.textSecondary, maxLines = 4)
        Button("Try again", onRetry, style = ButtonStyle.Secondary)
    }
}

/**
 * Transient message at the bottom of a screen, with at most one action (usually
 * Undo). It dismisses itself; timing is owned by the ViewModel.
 */
@Composable
fun Notice(
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String? = null,
    actionShortcut: Shortcut? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val colors = Daybook.colors
    Row(
        modifier
            .widthIn(max = Dimension.floatingWidth)
            .floatingSurface(colors)
            .height(Dimension.rowHeight + Spacing.s)
            .padding(start = Spacing.m, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(message, Modifier.weight(1f, fill = false), color = if (isError) colors.danger else colors.textPrimary)
        if (actionLabel != null && onAction != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(actionLabel, onAction, color = colors.accent)
                actionShortcut?.let { ShortcutHint(it, Modifier.padding(end = Spacing.s)) }
            }
        }
        Button("Dismiss", onDismiss, color = colors.textSecondary)
    }
}

/** Title block at the top of every screen: one title, one optional supporting line. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.fillMaxWidth().padding(top = Spacing.xl, bottom = Spacing.m)) {
        Text(title, style = Daybook.type.title)
        if (subtitle != null) Text(subtitle, style = Daybook.type.caption, color = Daybook.colors.textSecondary)
    }
}
