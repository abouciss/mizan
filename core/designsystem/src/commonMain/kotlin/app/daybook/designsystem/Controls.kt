package app.daybook.designsystem

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ButtonStyle { Primary, Secondary, Plain }

/**
 * A button. On the desktop: compact, with the small radius; Primary (ivory on sage) is
 * reserved for the one main action of a surface, Secondary is outlined, most are Plain
 * text. On a phone the same three become a sage capsule, a tonal capsule and a sage word,
 * tall enough for a thumb, and give a little under the finger.
 */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Plain,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
    icon: MizanIcon? = null,
) {
    if (LocalTouch.current) {
        TouchButton(text, onClick, modifier, style, enabled, color, icon)
        return
    }
    val colors = Mizan.colors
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
        Text(text, style = Mizan.type.control, color = if (color != Color.Unspecified) color else content)
    }
}

@Composable
private fun TouchButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    style: ButtonStyle,
    enabled: Boolean,
    color: Color,
    icon: MizanIcon?,
) {
    val colors = Mizan.colors
    val shape = RoundedCornerShape(Radius.pill)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium))
    val (background, content) = when (style) {
        ButtonStyle.Primary -> colors.accent to colors.onAccent
        ButtonStyle.Secondary -> colors.accentSubtle to colors.accent
        ButtonStyle.Plain -> Color.Transparent to colors.accent
    }
    val ink = if (color != Color.Unspecified) color else content
    Row(
        modifier
            .height(if (style == ButtonStyle.Plain) Dimension.touchRowHeight else Dimension.touchControlHeight)
            .defaultMinSize(minWidth = Dimension.touchRowHeight)
            .graphicsLayer { scaleX = press; scaleY = press }
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled, interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (style == ButtonStyle.Plain) Spacing.s else Spacing.l + Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, ink, Modifier.padding(end = Spacing.s), size = 20.dp)
        Text(text, style = Mizan.type.bodyStrong, color = ink)
    }
}

/**
 * A round button holding one icon, for a phone's top bar and sheets: a soft disc of
 * [MizanColors.card] (or none, when [tonal] is false), 44 points across. [label] names it
 * for VoiceOver.
 */
@Composable
fun RoundButton(
    icon: MizanIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = true,
    tint: Color = Mizan.colors.textPrimary,
    size: Dp = Dimension.touchRowHeight,
    enabled: Boolean = true,
) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.9f else 1f, spring(stiffness = Spring.StiffnessMedium))
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = press; scaleY = press }
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(CircleShape)
            .background(if (tonal) colors.card else Color.Transparent)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, tint, size = size * 0.48f)
    }
}

/** A square button showing only a glyph, e.g. previous / next. [label] names it for accessibility. */
@Composable
fun IconButton(glyph: Glyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (LocalTouch.current) {
        val icon = when (glyph) {
            Glyph.ChevronLeft -> MizanIcon.Back
            Glyph.ChevronRight -> MizanIcon.Forward
            Glyph.ChevronDown -> MizanIcon.Down
            Glyph.Check -> MizanIcon.Check
            Glyph.Repeat -> MizanIcon.Replan
        }
        RoundButton(icon, label, onClick, modifier, enabled = enabled)
        return
    }
    Box(
        modifier
            .size(Dimension.controlHeight)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, Mizan.colors.textSecondary, size = 12.dp)
    }
}

/**
 * Text input. `bare` fields have no outline and sit inside rows that already provide
 * structure (inline add, inline edit); boxed fields stand alone: a line to write on at the
 * desktop, a soft rounded well on a phone.
 *
 * Keys: Enter submits a single-line field and Esc cancels, from a hardware keyboard. The
 * software keyboard always offers its action key on a single-line field: it submits, then
 * puts the keyboard away (unless [keepKeyboard], for fields that take several entries in a
 * row). Multi-line fields take Return as a new line; they save when they lose focus, and
 * the keyboard goes with a tap elsewhere or a pull of the page.
 *
 * A [wrap] field is one line of text that wraps onto as many as it needs (up to six) so a
 * long title stays readable while it is written; Return still submits it, as in a
 * single-line field, and a line break pasted into it becomes a space.
 */
/** What a wrapping [TextField] makes of an edit. */
internal sealed interface WrapEdit {
    /** Return was typed: submit, as a single-line field would. */
    data object Submit : WrapEdit
    /** Ordinary text, with any line break (from a paste) turned into a space. */
    data class Accept(val value: TextFieldValue) : WrapEdit
}

/**
 * A software keyboard's Return reaches a wrapping field as a line break inserted into the
 * text. A lone break added to otherwise unchanged text is that Return; breaks arriving
 * with other text are pasted, and become spaces, since a title is one line.
 */
internal fun wrapEdit(old: TextFieldValue, next: TextFieldValue): WrapEdit {
    if ('\n' !in next.text) return WrapEdit.Accept(next)
    val typedReturn = next.text.length == old.text.length + 1 && next.text.replace("\n", "") == old.text
    return if (typedReturn) WrapEdit.Submit else WrapEdit.Accept(next.copy(text = next.text.replace('\n', ' ')))
}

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
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    imeAction: ImeAction = ImeAction.Done,
    keepKeyboard: Boolean = false,
    wrap: Boolean = false,
) {
    val colors = Mizan.colors
    // A wrapping field behaves as a single line in everything but its layout.
    val oneLine = singleLine || wrap
    val touch = LocalTouch.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val dismiss = rememberDismissKeyboard()
    val focusManager = LocalFocusManager.current
    val keyAction = {
        onSubmit?.invoke()
        if (touch && !keepKeyboard) dismiss()
    }
    BasicTextField(
        value = value,
        onValueChange = { next ->
            if (!wrap) onValueChange(next)
            else when (val edit = wrapEdit(value, next)) {
                WrapEdit.Submit -> keyAction()
                is WrapEdit.Accept -> onValueChange(edit.value)
            }
        },
        modifier = modifier.onPreviewKeyEvent { event ->
            // A hardware keyboard's Enter and Esc, the same on every platform and never twice.
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Enter, Key.NumPadEnter -> if (oneLine) onSubmit?.let { it(); true } ?: false else false
                Key.Escape -> onCancel?.let { it(); true } ?: false
                else -> false
            }
        },
        singleLine = singleLine && !wrap,
        minLines = 1,
        maxLines = when {
            wrap -> 6
            singleLine -> 1
            else -> 12
        },
        textStyle = style.copy(color = textColor),
        cursorBrush = SolidColor(if (touch) colors.accent else colors.textPrimary),
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboardType == KeyboardType.Text) capitalization else KeyboardCapitalization.None,
            keyboardType = keyboardType,
            imeAction = if (oneLine) imeAction else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(
            onDone = { keyAction() },
            onGo = { keyAction() },
            onSearch = { keyAction() },
            onSend = { keyAction() },
            // Next goes on to the following field, unless the field has its own use for it.
            onNext = { onSubmit?.invoke() ?: focusManager.moveFocus(FocusDirection.Next) },
        ),
        decorationBox = { inner ->
            val wellShape = RoundedCornerShape(Radius.large)
            Box(
                when {
                    bare -> Modifier
                    touch -> Modifier
                        .heightIn(min = Dimension.touchControlHeight)
                        .clip(wellShape)
                        .background(colors.card)
                        .border(if (focused) Stroke.mark else Stroke.hairline, if (focused) colors.accent else colors.separator, wellShape)
                        .padding(horizontal = Spacing.l, vertical = if (singleLine) 0.dp else Spacing.m)
                    // A field is a line to write on: a hairline underneath, sage while focused.
                    else -> Modifier
                        .heightIn(min = Dimension.controlHeight)
                        .drawBehind {
                            val w = if (focused) Stroke.mark.toPx() else Stroke.hairline.toPx()
                            drawRect(if (focused) colors.accent else colors.border, Offset(0f, size.height - w), Size(size.width, w))
                        }
                        .padding(horizontal = Spacing.xxs, vertical = if (singleLine) 0.dp else Spacing.xs)
                },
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
 * On a phone the circle is larger, its target the whole leading column of the row, and
 * ticking it taps the hand.
 */
@Composable
fun Checkbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val shape = CircleShape
    val haptics = rememberHaptics()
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
            .then(if (touch) Modifier.size(ListLeadingWidth, Dimension.touchRowHeight) else Modifier.size(boxSize))
            .toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                role = Role.Checkbox,
                onValueChange = {
                    if (touch) haptics.toggle(it)
                    onCheckedChange(it)
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(boxSize)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .background(fill, shape)
                .border(if (touch) 1.5.dp else Stroke.hairline, outline, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (tick > 0f) {
                Box(Modifier.drawWithContent { clipRect(right = size.width * tick) { this@drawWithContent.drawContent() } }) {
                    GlyphIcon(Glyph.Check, colors.onAccent, size = boxSize - if (touch) 6.dp else 2.dp)
                }
            }
        }
    }
}

/**
 * A small set of mutually exclusive options. On the desktop, words side by side with a
 * short sage rule under the chosen one. On a phone, equal segments on a soft track, the
 * chosen one on a paper thumb that slides to it; [fill] stretches it across its row.
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    if (LocalTouch.current) {
        TouchSegmentedControl(options, selected, onSelect, label, modifier, fill)
        return
    }
    val colors = Mizan.colors
    Row(
        modifier
            .height(Dimension.controlHeight)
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

@Composable
private fun <T> TouchSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier,
    fill: Boolean,
) {
    val colors = Mizan.colors
    val haptics = rememberHaptics()
    val index = options.indexOf(selected).coerceAtLeast(0)
    var segment by remember { mutableStateOf(0.dp) }
    val thumbX by animateDpAsState(segment * index, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
    val density = androidx.compose.ui.platform.LocalDensity.current
    val track = RoundedCornerShape(Radius.pill)
    Box(
        modifier
            .height(40.dp)
            .clip(track)
            .background(colors.track)
            .padding(3.dp),
    ) {
        if (segment > 0.dp) {
            Box(
                Modifier
                    .offset(x = thumbX)
                    .width(segment)
                    .fillMaxHeight()
                    .background(colors.dock, track)
                    .border(Stroke.hairline, colors.separator, track),
            )
        }
        // Equal segments, as wide as the widest label (or the row, when filling it).
        Layout(
            content = {
                options.forEach { option ->
                    val isSelected = option == selected
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .selectable(selected = isSelected, role = Role.RadioButton, interactionSource = null, indication = null) {
                                if (!isSelected) haptics.select()
                                onSelect(option)
                            }
                            .padding(horizontal = Spacing.m),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option),
                            style = if (isSelected) Mizan.type.control else Mizan.type.control.copy(fontWeight = FontWeight.Normal),
                            color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        )
                    }
                }
            },
            modifier = Modifier.selectableGroup(),
        ) { measurables, constraints ->
            val widest = measurables.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }
            val each = if (fill && constraints.hasBoundedWidth) constraints.maxWidth / measurables.size
            else minOf(widest, if (constraints.hasBoundedWidth) constraints.maxWidth / measurables.size else widest)
            val placeables = measurables.map { it.measure(Constraints.fixed(each, constraints.maxHeight)) }
            segment = with(density) { each.toDp() }
            layout(each * measurables.size, constraints.maxHeight) {
                placeables.forEachIndexed { i, p -> p.place(i * each, 0) }
            }
        }
    }
}

/**
 * A capsule of choice on a phone: a filter, a view, a kind. Selected, it fills with sage;
 * otherwise it is a soft paper chip.
 */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    val colors = Mizan.colors
    val shape = RoundedCornerShape(Radius.pill)
    val haptics = rememberHaptics()
    val fill by animateColorAsState(if (selected) colors.accent else colors.card, tween(Motion.standard))
    val ink by animateColorAsState(if (selected) colors.onAccent else colors.textPrimary, tween(Motion.standard))
    Row(
        modifier
            .height(38.dp)
            .clip(shape)
            .background(fill)
            .border(Stroke.hairline, if (selected) Color.Transparent else colors.separator, shape)
            .selectable(selected, role = Role.RadioButton) {
                haptics.select()
                onClick()
            }
            .padding(horizontal = Spacing.m + Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) Box(Modifier.padding(end = Spacing.s)) { leading() }
        Text(text, style = Mizan.type.control, color = ink)
    }
}
