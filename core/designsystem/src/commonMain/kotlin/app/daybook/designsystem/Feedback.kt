package app.daybook.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
        // The Meem, faint, beside the word: the one place the mark appears inside a page.
        Row(Modifier.padding(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Meem(Modifier.size(width = 10.dp, height = 18.dp), Mizan.colors.textTertiary)
            Text("Loading…", Modifier.padding(start = Spacing.s), style = Mizan.type.annotation, color = Mizan.colors.textTertiary)
        }
    }
}

/**
 * One line in place of a list, set in upright Garamond like a note in a margin, lined up
 * with the text of the rows it stands in for, and at most one [action] beside it.
 * No illustrations.
 */
@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.padding(horizontal = Spacing.s, vertical = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f, fill = false), style = Mizan.type.annotation, color = Mizan.colors.textSecondary, maxLines = 3)
        action?.invoke()
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text("Something went wrong", style = Mizan.type.heading)
        Text(message, color = Mizan.colors.textSecondary, maxLines = 4)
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
    val colors = Mizan.colors
    if (LocalTouch.current) {
        // A capsule of paper floating over the page, the action in sage beside the message.
        val shape = RoundedCornerShape(Radius.pill)
        Row(
            modifier
                .widthIn(max = Dimension.floatingWidth)
                .fillMaxWidth()
                .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.1f), spotColor = Color.Black.copy(alpha = 0.18f))
                .background(colors.dock, shape)
                .border(Stroke.hairline, colors.separator, shape)
                .heightIn(min = 52.dp)
                .padding(start = Spacing.l + Spacing.xs, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, Modifier.weight(1f).padding(vertical = Spacing.s), style = Mizan.type.caption, color = if (isError) colors.danger else colors.textPrimary, maxLines = 3)
            if (actionLabel != null && onAction != null) Button(actionLabel, onAction)
            RoundButton(MizanIcon.Close, "Dismiss", onDismiss, tonal = false, tint = colors.textSecondary, size = 40.dp)
        }
        return
    }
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

/**
 * The head of every page: one Garamond title, one optional supporting line, and an
 * optional [trailing] slot aligned to the bottom of the title block, over a fine rule.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** On a phone: a way back, at the head of the page (a round back button). */
    navigation: (@Composable () -> Unit)? = null,
    /**
     * On a phone: the title and [trailing] share one line, for pages whose content needs the
     * height (a calendar, a list of cards) more than the title needs a line of its own.
     */
    compact: Boolean = false,
) {
    val colors = Mizan.colors
    if (LocalTouch.current) {
        // A phone's page head, as iOS sets one: its actions in a row along the top, then
        // a large title, here in Garamond, with a line under it in plain text.
        if (compact && navigation == null) {
            Column(modifier.fillMaxWidth().padding(top = Spacing.m, bottom = Spacing.m)) {
                Row(Modifier.fillMaxWidth().heightIn(min = Dimension.touchRowHeight), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).padding(end = Spacing.m), style = Mizan.type.title, maxLines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) { trailing?.invoke() }
                }
                if (subtitle != null) Text(subtitle, style = Mizan.type.caption, color = colors.textSecondary, maxLines = 1)
            }
            return
        }
        Column(modifier.fillMaxWidth().padding(top = Spacing.s, bottom = Spacing.m)) {
            if (navigation != null || trailing != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = Dimension.touchRowHeight), verticalAlignment = Alignment.CenterVertically) {
                    navigation?.invoke()
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) { trailing?.invoke() }
                }
            }
            Text(title, Modifier.padding(top = if (navigation != null || trailing != null) Spacing.s else Spacing.l), style = Mizan.type.title, maxLines = 2)
            if (subtitle != null) Text(subtitle, Modifier.padding(top = Spacing.xs), style = Mizan.type.caption, color = colors.textSecondary, maxLines = 2)
        }
        return
    }
    // The title is measured first, so controls give way to it in a narrow window, not the other way round.
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = if (LocalTouch.current) Spacing.l else Spacing.xl + Spacing.s)
            .drawBehind { drawRect(colors.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(bottom = Spacing.m),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.padding(end = Spacing.l)) {
            Text(title, style = Mizan.type.title, maxLines = 1)
            if (subtitle != null) Text(subtitle, Modifier.padding(top = Spacing.xxs), style = Mizan.type.caption, color = colors.textSecondary, maxLines = 1)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomEnd) { trailing?.invoke() }
    }
}
