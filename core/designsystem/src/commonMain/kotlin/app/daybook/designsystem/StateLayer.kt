package app.daybook.designsystem

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/**
 * The one interaction feedback used across the app, installed as LocalIndication so
 * every `clickable` gets it: a flat tint on hover, a stronger tint while pressed, and
 * an accent ring while keyboard-focused. No ripples.
 */
internal class StateLayerIndication(
    private val hover: Color,
    private val pressed: Color,
    private val focusRing: Color,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        StateLayerNode(interactionSource, hover, pressed, focusRing)

    override fun equals(other: Any?) = other is StateLayerIndication &&
        other.hover == hover && other.pressed == pressed && other.focusRing == focusRing

    override fun hashCode() = (hover.hashCode() * 31 + pressed.hashCode()) * 31 + focusRing.hashCode()
}

private class StateLayerNode(
    private val source: InteractionSource,
    private val hoverColor: Color,
    private val pressedColor: Color,
    private val focusColor: Color,
) : Modifier.Node(), DrawModifierNode {
    private var hovered = 0
    private var pressed = 0
    private var focused = 0
    /** Focus that came with a click: the pointer already shows where you are, so no ring. */
    private var focusFromPointer = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is HoverInteraction.Enter -> hovered++
                    is HoverInteraction.Exit -> hovered--
                    is PressInteraction.Press -> {
                        pressed++
                        if (focused > 0) focusFromPointer = true
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed--
                    is FocusInteraction.Focus -> {
                        focused++
                        focusFromPointer = pressed > 0
                    }
                    is FocusInteraction.Unfocus -> {
                        focused--
                        focusFromPointer = false
                    }
                }
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val radius = CornerRadius(0f)
        when {
            pressed > 0 -> drawRoundRect(pressedColor, cornerRadius = radius)
            hovered > 0 -> drawRoundRect(hoverColor, cornerRadius = radius)
        }
        drawContent()
        if (focused > 0 && !focusFromPointer) {
            val width = Stroke.focus.toPx()
            drawRoundRect(
                color = focusColor,
                topLeft = androidx.compose.ui.geometry.Offset(width / 2, width / 2),
                size = androidx.compose.ui.geometry.Size(size.width - width, size.height - width),
                cornerRadius = radius,
                style = DrawStroke(width),
            )
        }
    }
}
