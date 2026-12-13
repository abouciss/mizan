package app.daybook.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

enum class ButtonStyle { Primary, Secondary, Plain }

/**
 * Compact button with the small radius. Primary (ivory on sage) is reserved for the one
 * main action of a surface; Secondary is outlined; most buttons are Plain text.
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
    val colors = Mizan.colors
    val shape = RoundedCornerShape(Radius.small)
    val (background, content) = when (style) {
        ButtonStyle.Primary -> colors.accent to colors.onAccent
        ButtonStyle.Secondary, ButtonStyle.Plain -> Color.Transparent to colors.textPrimary
    }
    Box(
        modifier
            .height(if (LocalTouch.current) Dimension.touchRowHeight - Spacing.s else Dimension.controlHeight)
            .defaultMinSize(minWidth = Dimension.controlHeight)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .background(background, shape)
            .then(if (style == ButtonStyle.Secondary) Modifier.border(Stroke.hairline, colors.border, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Mizan.type.bodyStrong.copy(fontSize = Mizan.type.caption.fontSize * 1.08f), color = if (color != Color.Unspecified) color else content)
    }
}

/** A square button showing only a glyph, e.g. previous / next. [label] names it for accessibility. */
@Composable
fun IconButton(glyph: Glyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .size(if (LocalTouch.current) Dimension.touchRowHeight else Dimension.controlHeight)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, Mizan.colors.textSecondary, size = 12.dp)
    }
}

/**
 * Text input. `bare` fields have no outline and sit inside rows that already
 * provide structure (inline add, inline edit); boxed fields stand alone.
 * Multi-line fields ([singleLine] false) take Enter as a new line, so they have
 * no submit; save them when they lose focus.
 */
@Composable
fun TextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    bare: Boolean = false,
    style: TextStyle = Mizan.type.body,
    textColor: Color = Mizan.colors.textPrimary,
    onSubmit: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    singleLine: Boolean = true,
    /** E.g. PasswordVisualTransformation() for secrets. */
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = Mizan.colors
    val interactionSource = remember { MutableInteractionSource() }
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
                Key.Enter, Key.NumPadEnter -> if (singleLine) onSubmit?.let { it(); true } ?: false else false
                Key.Escape -> onCancel?.let { it(); true } ?: false
                else -> false
            }
        },
        singleLine = singleLine,
        minLines = 1,
        maxLines = if (singleLine) 1 else 12,
        textStyle = style.copy(color = textColor),
        cursorBrush = SolidColor(colors.textPrimary),
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
        decorationBox = { inner ->
            // A field is a line to write on: a hairline underneath, sage while focused.
            Box(
                if (bare) Modifier
                else Modifier
                    .heightIn(min = Dimension.controlHeight)
                    .drawBehind {
                        val w = if (focused) Stroke.mark.toPx() else Stroke.hairline.toPx()
                        drawRect(if (focused) colors.accent else colors.border, Offset(0f, size.height - w), Size(size.width, w))
                    }
                    .padding(horizontal = Spacing.xxs, vertical = if (singleLine) 0.dp else Spacing.xs),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.text.isEmpty() && placeholder.isNotEmpty()) {
                    // Full width, so a right- or centre-aligned field's hint sits where its text will.
                    Text(placeholder, Modifier.fillMaxWidth(), style = style, color = colors.textTertiary)
                }
                inner()
            }
        },
    )
}

/**
 * The open circle of an entry; ticking fills it with sage and draws the check in ivory.
 * The fill is the only colour a finished entry keeps: the row itself fades to faint ink.
 */
@Composable
fun Checkbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val shape = CircleShape
    val fill by animateColorAsState(if (checked) colors.accent else Color.Transparent, tween(Motion.fast))
    // Ticking draws the check left to right and gives the circle a small press-and-release;
    // a box that is already checked when it appears just shows it.
    val tick by animateFloatAsState(if (checked) 1f else 0f, tween(Motion.settle))
    val scale = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        if (checked && !previous) {
            scale.snapTo(0.72f)
            scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium))
        }
        previous = checked
    }
    val touch = LocalTouch.current
    val boxSize = if (touch) Dimension.touchCheckbox else Dimension.checkbox
    val outline = when {
        checked -> colors.accent
        hovered -> colors.textPrimary
        else -> colors.textSecondary
    }
    Box(
        modifier
            // On a touch screen the target is the whole checkbox column, a row tall;
            // the circle inside stays small.
            .then(if (touch) Modifier.size(ListLeadingWidth, Dimension.touchRowHeight) else Modifier.size(boxSize))
            .toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(boxSize)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .background(fill, shape)
                .border(Stroke.hairline, outline, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (tick > 0f) {
                Box(Modifier.drawWithContent { clipRect(right = size.width * tick) { this@drawWithContent.drawContent() } }) {
                    GlyphIcon(Glyph.Check, colors.onAccent, size = boxSize - 2.dp)
                }
            }
        }
    }
}

/**
 * A small set of mutually exclusive options, set as words side by side; the chosen one
 * is in full ink with a short sage rule beneath it.
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = Mizan.colors
    Row(
        modifier
            .height(if (LocalTouch.current) Dimension.touchRowHeight else Dimension.controlHeight)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .fillMaxHeight()
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .drawBehind {
                        if (isSelected) {
                            val w = Stroke.mark.toPx()
                            val inset = Spacing.s.toPx()
                            drawRect(colors.accent, Offset(inset, size.height - w), Size(size.width - inset * 2, w))
                        }
                    }
                    .padding(horizontal = Spacing.s),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = if (isSelected) Mizan.type.bodyStrong else Mizan.type.body,
                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                )
            }
        }
    }
}
