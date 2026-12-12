package app.daybook.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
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
        val onClick: () -> Unit,
    ) : MenuEntry

    data object Separator : MenuEntry
}

/** Shared look for anything floating above content: menus, quick-add, notices. */
fun Modifier.floatingSurface(colors: DaybookColors): Modifier {
    val shape = RoundedCornerShape(Radius.medium)
    return this
        .shadow(if (colors.isDark) 16.dp else 10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
        .background(colors.elevated, shape)
        .border(Stroke.hairline, colors.border, shape)
}

/**
 * Context menu opened at [position] (relative to the composable that hosts it).
 * Keyboard: Up/Down to move, Enter to choose, Esc to close.
 */
@Composable
fun ContextMenu(position: Offset, entries: List<MenuEntry>, onDismiss: () -> Unit) {
    val colors = Daybook.colors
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
    val colors = Daybook.colors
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
        Text(entry.label, color = if (entry.destructive) colors.danger else colors.textPrimary)
        Spacer(Modifier.weight(1f).widthIn(min = Spacing.xl))
        entry.shortcut?.let { ShortcutHint(it) }
    }
}
