package app.daybook.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/*
 * Sheets: what a phone uses where the desktop opens a pane beside the list, a menu at the
 * pointer, or a floating panel. A sheet rises from the bottom over a dimmed page, is
 * dragged down or tapped away to close, and stays above the keyboard while you type in it.
 *
 * A screen declares a sheet where it is ([Overlay]); the phone frame draws it at the top,
 * above the dock, so every sheet shares one layer and one way of handling the keyboard.
 */

@Stable
class OverlayHost {
    internal val entries = mutableStateListOf<OverlayEntry>()
    val isEmpty: Boolean get() = entries.isEmpty()
}

internal class OverlayEntry {
    var content: @Composable () -> Unit by mutableStateOf({})
}

/** Set by the phone frame; null on the desktop, where overlays draw in place. */
val LocalOverlayHost = staticCompositionLocalOf<OverlayHost?> { null }

/** Draws what screens have put on the overlay layer, in the order they did. */
@Composable
fun OverlayLayer(host: OverlayHost) {
    host.entries.forEach { entry -> key(entry) { entry.content() } }
}

/**
 * Puts [content] on the frame's overlay layer for as long as this is composed, kept up to
 * date as the screen recomposes. Without a layer (the desktop) it is drawn in place.
 */
@Composable
fun Overlay(content: @Composable () -> Unit) {
    val host = LocalOverlayHost.current
    if (host == null) {
        content()
        return
    }
    val entry = remember { OverlayEntry().also { it.content = content } }
    SideEffect { entry.content = content }
    DisposableEffect(host, entry) {
        host.entries += entry
        onDispose { host.entries -= entry }
    }
}

/**
 * A sheet rising from the bottom. Composed, it shows; [onDismiss] is called when it is
 * dragged down, its scrim tapped, or its close button pressed, after it has slid away.
 *
 * @param title set in Garamond at the head of the sheet, beside the close button
 * @param actions buttons beside the title (Delete, Done)
 * @param scroll whether the sheet scrolls its own content; off for content that scrolls itself
 */
@Composable
fun Sheet(
    onDismiss: () -> Unit,
    title: String? = null,
    actions: (@Composable () -> Unit)? = null,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Overlay {
        SheetFrame(onDismiss, title, actions, scroll, content)
    }
}

@Composable
private fun SheetFrame(
    onDismiss: () -> Unit,
    title: String?,
    actions: (@Composable () -> Unit)?,
    scroll: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Mizan.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissKeyboard = rememberDismissKeyboard()
    // 1 = off the bottom of the screen, 0 = in place.
    val shown = remember { Animatable(1f) }
    val drag = remember { Animatable(0f) }
    var height by remember { mutableStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(0f, tween(Motion.sheet, easing = FastOutSlowInEasing)) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            // Focus goes before the sheet does, so no keyboard outlives it.
            dismissKeyboard()
            scope.launch {
                shown.animateTo(1f, tween(Motion.sheet - 80, easing = FastOutSlowInEasing))
                onDismiss()
            }
        }
    }
    val dragState = rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sheetMax = maxHeight
        // The scrim: dims the page; a tap on it closes the sheet.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - shown.value }
                .background(colors.scrim)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .imePadding()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .heightIn(max = sheetMax - with(density) { WindowInsets.statusBars.getTop(this).toDp() } - Spacing.s)
                .graphicsLayer {
                    height = size.height
                    translationY = shown.value * size.height + drag.value
                }
                .clip(RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet))
                .background(colors.background)
                // Swallow taps, so they don't reach the scrim behind.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .dismissKeyboardOnTap(),
        ) {
            // The grabber and the head: drag them down to close.
            Column(
                Modifier
                    .fillMaxWidth()
                    .draggable(
                        dragState,
                        Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (drag.value > height * 0.25f || velocity > 1200f) close()
                            else drag.animateTo(0f, tween(Motion.standard))
                        },
                    ),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = Spacing.s, bottom = Spacing.xs), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 38.dp, height = 5.dp).background(colors.rule, RoundedCornerShape(Radius.pill)))
                }
                if (title != null || actions != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = Spacing.xl, end = Spacing.m, top = Spacing.xs, bottom = Spacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    ) {
                        Text(title.orEmpty(), Modifier.weight(1f), style = Mizan.type.heading, maxLines = 2)
                        actions?.invoke()
                        RoundButton(MizanIcon.Close, "Close", onClick = close)
                    }
                }
            }
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = Spacing.l)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .padding(bottom = Spacing.l),
                content = content,
            )
        }
    }
}

/**
 * A menu as a phone shows one: its choices as large rows on a card rising from the
 * bottom, the current choice ticked, destructive ones in clay, and Cancel apart below.
 * No keyboard shortcuts: a phone has no keys to press.
 */
@Composable
fun ActionSheet(entries: List<MenuEntry>, onDismiss: () -> Unit, title: String? = null) {
    val colors = Mizan.colors
    val haptics = rememberHaptics()
    Overlay {
        val scope = rememberCoroutineScope()
        val shown = remember { Animatable(1f) }
        LaunchedEffect(Unit) { shown.animateTo(0f, tween(Motion.sheet - 60, easing = FastOutSlowInEasing)) }
        var closing by remember { mutableStateOf(false) }
        fun close(then: () -> Unit = {}) {
            if (closing) return
            closing = true
            scope.launch {
                shown.animateTo(1f, tween(Motion.standard, easing = FastOutSlowInEasing))
                onDismiss()
                then()
            }
        }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - shown.value }
                    .background(colors.scrim)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = shown.value * size.height }
                    .padding(horizontal = Spacing.s)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .padding(bottom = Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .clip(RoundedCornerShape(Radius.large + 4.dp))
                        .background(colors.dock)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (title != null) {
                        Text(
                            title,
                            Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.m),
                            style = Mizan.type.caption,
                            color = colors.textSecondary,
                            maxLines = 2,
                        )
                        Hairline()
                    }
                    var lastWasItem = false
                    entries.forEach { entry ->
                        when (entry) {
                            MenuEntry.Separator -> if (lastWasItem) {
                                Box(Modifier.fillMaxWidth().height(Spacing.s).background(colors.card))
                                lastWasItem = false
                            }
                            is MenuEntry.Item -> {
                                if (lastWasItem) Hairline(Modifier.padding(start = Spacing.l))
                                ActionRow(entry) { close { haptics.select(); entry.onClick() } }
                                lastWasItem = true
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(Dimension.touchControlHeight + 6.dp)
                        .clip(RoundedCornerShape(Radius.large + 4.dp))
                        .background(colors.dock)
                        .clickable(role = Role.Button) { close() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cancel", style = Mizan.type.bodyStrong, color = colors.accent)
                }
            }
        }
    }
}

@Composable
private fun ActionRow(entry: MenuEntry.Item, onClick: () -> Unit) {
    val colors = Mizan.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            entry.label,
            Modifier.weight(1f),
            style = if (entry.checked) Mizan.type.bodyStrong else Mizan.type.body,
            color = if (entry.destructive) colors.danger else colors.textPrimary,
        )
        if (entry.checked) Icon(MizanIcon.Check, colors.accent, size = 20.dp)
    }
}

/** A heading for a group of fields inside a sheet, in spaced capitals. */
@Composable
fun SheetLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(start = Spacing.xs, top = Spacing.l, bottom = Spacing.xs),
        style = Mizan.type.label,
        color = Mizan.colors.textTertiary,
    )
}

/** Space under the last thing in a sheet, so nothing sits flush with the bottom. */
@Composable
fun SheetEnd() = Spacer(Modifier.height(Spacing.s))

