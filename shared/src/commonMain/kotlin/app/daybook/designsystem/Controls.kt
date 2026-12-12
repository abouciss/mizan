package app.daybook.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

enum class ButtonStyle { Primary, Secondary, Plain }

/**
 * Compact, rectangular button. Primary is reserved for the one main action of a
 * surface; most buttons are Plain.
 */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Plain,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
) {
    val colors = Daybook.colors
    val shape = RoundedCornerShape(Radius.small)
    val (background, content) = when (style) {
        ButtonStyle.Primary -> colors.accent to colors.onAccent
        ButtonStyle.Secondary, ButtonStyle.Plain -> Color.Transparent to colors.textPrimary
    }
    Box(
        modifier
            .height(Dimension.controlHeight)
            .defaultMinSize(minWidth = Dimension.controlHeight)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .background(background, shape)
            .then(if (style == ButtonStyle.Secondary) Modifier.border(Stroke.hairline, colors.border, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Daybook.type.bodyStrong, color = if (color != Color.Unspecified) color else content)
    }
}

/**
 * Single-line text input. `bare` fields have no outline and sit inside rows that
 * already provide structure (inline add, inline edit); boxed fields stand alone.
 */
@Composable
fun TextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    bare: Boolean = false,
    style: TextStyle = Daybook.type.body,
    textColor: Color = Daybook.colors.textPrimary,
    onSubmit: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val colors = Daybook.colors
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(Radius.small)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onPreviewKeyEvent { event ->
            // Handled here rather than through IME actions so hardware Enter/Esc behave
            // the same on every platform and never fire twice.
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Enter, Key.NumPadEnter -> onSubmit?.let { it(); true } ?: false
                Key.Escape -> onCancel?.let { it(); true } ?: false
                else -> false
            }
        },
        singleLine = true,
        textStyle = style.copy(color = textColor),
        cursorBrush = SolidColor(colors.accent),
        interactionSource = interactionSource,
        keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
        decorationBox = { inner ->
            Box(
                if (bare) Modifier
                else Modifier
                    .height(Dimension.controlHeight)
                    .border(Stroke.hairline, if (focused) colors.accent else colors.border, shape)
                    .padding(horizontal = Spacing.s),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = style, color = colors.textTertiary)
                }
                inner()
            }
        },
    )
}

/** Square checkbox; the accent fill is the only place a completed item uses colour. */
@Composable
fun Checkbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = Daybook.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Radius.small - 1.dp)
    val fill by animateColorAsState(if (checked) colors.accent else Color.Transparent, tween(Motion.fast))
    val outline = when {
        checked -> colors.accent
        hovered -> colors.textSecondary
        else -> colors.border
    }
    Box(
        modifier
            .size(Dimension.checkbox)
            .background(fill, shape)
            .border(Stroke.hairline, outline, shape)
            .toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) GlyphIcon(Glyph.Check, colors.onAccent, size = Dimension.checkbox)
    }
}

/** A small set of mutually exclusive options, shown side by side. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = Daybook.colors
    val shape = RoundedCornerShape(Radius.small)
    Row(
        modifier
            .height(Dimension.controlHeight)
            .border(Stroke.hairline, colors.border, shape)
            .padding(Spacing.xxs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .height(Dimension.controlHeight - Spacing.xs - Stroke.hairline * 2)
                    .background(if (isSelected) colors.selected else Color.Transparent, RoundedCornerShape(Radius.small - Spacing.xxs))
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = Spacing.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = if (isSelected) Daybook.type.bodyStrong else Daybook.type.body,
                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                )
            }
        }
    }
}
