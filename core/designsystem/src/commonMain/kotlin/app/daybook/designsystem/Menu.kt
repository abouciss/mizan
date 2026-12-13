package app.daybook.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

sealed interface MenuEntry {
    data class Item(
        val label: String,
        val shortcut: Shortcut? = null,
        val destructive: Boolean = false,
        /** Shows a check mark: the item is the current choice in its group. */
        val checked: Boolean = false,
        val onClick: () -> Unit,
    ) : MenuEntry

    data object Separator : MenuEntry
}

/** Shared look for anything floating above content: menus, quick-add, notices. */
fun Modifier.floatingSurface(colors: MizanColors): Modifier {
    val shape = RoundedCornerShape(Radius.medium)
    return this
        // Separated by its border and a lighter sheet; at night a faint shadow helps the edge.
        .then(if (colors.isDark) Modifier.shadow(8.dp, shape, ambientColor = Color.Black, spotColor = Color.Black) else Modifier)
        .background(colors.elevated, shape)
        .border(Stroke.hairline, colors.border, shape)
}

/**
 * Context menu opened at [position] (relative to the composable that hosts it).
 * Keyboard: Up/Down to move, Enter to choose, Esc to close.
 */
@Composable
fun ContextMenu(position: Offset, entries: List<MenuEntry>, onDismiss: () -> Unit, title: String? = null) {
    // A phone has no pointer to open a menu at: the same choices rise as an action sheet.
    if (LocalTouch.current) {
        val haptics = rememberHaptics()
        LaunchedEffect(Unit) { haptics.hold() }
        ActionSheet(entries, onDismiss, title)
        return
    }
    val colors = Mizan.colors
    val items = entries.filterIsInstance<MenuEntry.Item>()
    var highlighted by remember { mutableIntStateOf(-1) }
    val focus = remember { FocusRequester() }

    Popup(
        offset = IntOffset(position.x.toInt(), position.y.toInt()),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = Dimension.menuMinWidth)
                .floatingSurface(colors)
                .padding(Spacing.xs)
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> { highlighted = (highlighted + 1).mod(items.size); true }
                        Key.DirectionUp -> { highlighted = (if (highlighted < 0) items.size - 1 else highlighted - 1).mod(items.size); true }
                        Key.Enter, Key.NumPadEnter -> {
                            items.getOrNull(highlighted)?.let { onDismiss(); it.onClick() }
                            true
                        }
                        Key.Escape -> { onDismiss(); true }
                        else -> false
                    }
                },
        ) {
            entries.forEach { entry ->
                when (entry) {
                    MenuEntry.Separator -> Hairline(Modifier.padding(vertical = Spacing.xs))
                    is MenuEntry.Item -> {
                        val index = items.indexOf(entry)
                        MenuItemRow(
                            entry,
                            highlighted = index == highlighted,
                            onHover = { if (it) highlighted = index },
                            onClick = { onDismiss(); entry.onClick() },
                        )
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun MenuItemRow(entry: MenuEntry.Item, highlighted: Boolean, onHover: (Boolean) -> Unit, onClick: () -> Unit) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    LaunchedEffect(hovered) { onHover(hovered) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(Dimension.controlHeight)
            .background(if (highlighted) colors.selected else Color.Transparent, RoundedCornerShape(Radius.small))
            .hoverable(source)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Spacing.l), contentAlignment = Alignment.CenterStart) {
            if (entry.checked) GlyphIcon(Glyph.Check, colors.textPrimary)
        }
        Text(entry.label, color = if (entry.destructive) colors.danger else colors.textPrimary)
        Spacer(Modifier.weight(1f).widthIn(min = Spacing.xl))
        entry.shortcut?.let { ShortcutHint(it) }
    }
}

/**
 * A compact "Label  Value ⌄" control that opens a menu of choices below itself.
 * Used for filters and sort order. [highlighted] sets the value in the primary
 * text colour when it differs from the default, so an active filter is visible.
 */
@Composable
fun MenuButton(
    label: String?,
    value: String,
    entries: List<MenuEntry>,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = Mizan.colors
    var open by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(0) }
    if (LocalTouch.current) {
        // A chip that names the choice; the choices rise as an action sheet.
        val shape = RoundedCornerShape(Radius.pill)
        Row(
            modifier
                .height(40.dp)
                .clip(shape)
                .background(colors.card)
                .border(Stroke.hairline, colors.separator, shape)
                .clickable(role = Role.Button) { open = true }
                .padding(start = Spacing.m + Spacing.xxs, end = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs + Spacing.xxs),
        ) {
            if (label != null) Text(label, style = Mizan.type.caption, color = colors.textSecondary)
            Text(value, style = Mizan.type.bodyStrong.copy(fontSize = Mizan.type.caption.fontSize), color = if (highlighted) colors.accent else colors.textPrimary)
            Icon(MizanIcon.Down, colors.textSecondary, size = 16.dp)
        }
        if (open) ActionSheet(entries, onDismiss = { open = false }, title = label)
        return
    }
    Box(modifier) {
        Row(
            Modifier
                .height(Dimension.controlHeight)
                .onSizeChanged { height = it.height }
                .clip(RoundedCornerShape(Radius.small))
                .clickable(role = Role.Button) { open = true }
                .padding(horizontal = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (label != null) Text(label, style = Mizan.type.body, color = colors.textTertiary)
            Text(value, style = Mizan.type.body, color = if (highlighted) colors.textPrimary else colors.textSecondary)
            GlyphIcon(Glyph.ChevronDown, colors.textTertiary, size = 9.dp)
        }
        if (open) ContextMenu(Offset(0f, height.toFloat()), entries, onDismiss = { open = false })
    }
}
