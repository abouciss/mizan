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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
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

/**
 * One line of text in place of a list, lined up with the text of the rows it stands
 * in for, and at most one [action] beside it. No illustrations.
 */
@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.padding(horizontal = Spacing.s, vertical = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f, fill = false), color = Daybook.colors.textTertiary, maxLines = 3)
        action?.invoke()
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text("Something went wrong", style = Daybook.type.heading)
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

/** The current screen's number in the masthead index ("01"), shown by [ScreenHeader]. */
val LocalFolio = staticCompositionLocalOf<String?> { null }

/**
 * The folio head of every screen: its number, one title, one optional supporting line,
 * and an optional [trailing] slot aligned to the subtitle's row, over a structural rule.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = Daybook.colors
    val folio = LocalFolio.current
    // The title is measured first, so controls give way to it in a narrow window, not the other way round.
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = Spacing.xl)
            .drawBehind { drawRect(colors.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(bottom = Spacing.m),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.padding(end = Spacing.l)) {
            Row(verticalAlignment = Alignment.Bottom) {
                if (folio != null) Text(folio, Modifier.padding(end = Spacing.m, bottom = 5.dp), style = Daybook.type.index, color = colors.textTertiary)
                Text(title, style = Daybook.type.title, maxLines = 1)
            }
            if (subtitle != null) Text(subtitle, Modifier.padding(top = Spacing.xxs), style = Daybook.type.caption, color = colors.textSecondary, maxLines = 1)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomEnd) { trailing?.invoke() }
    }
}
