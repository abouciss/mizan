package app.daybook.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The phone's floating dock, after the rounded bar of Kimono: a capsule of paper lifted
 * off the bottom of the screen, inset from its sides, opaque (no glass) with a hairline
 * edge and a soft shadow. Each destination is an icon; the open one swells into a sage
 * capsule holding its filled icon and its name, so the dock says where you are in a
 * word as well as a shape. Changing destination springs the icon and ticks the phone.
 */

/** A destination in the dock. */
data class DockItem(val label: String, val icon: MizanIcon)

/**
 * How much of the bottom of the screen the dock covers (its height, its distance off
 * the edge, and some air), for content that scrolls behind it to end clear of it. Zero
 * where there is no dock (the desktop) or while the keyboard has put it away.
 */
val LocalDockClearance = staticCompositionLocalOf { 0.dp }

/** Room at the end of a scrolling page, so its last entry can be scrolled clear of the dock. */
@Composable
fun DockSpacer() = Spacer(Modifier.height(LocalDockClearance.current))

/** Weight of the open destination against the others: room for its name beside its icon. */
private const val OpenWeight = 3f

@Composable
fun Dock(items: List<DockItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = Mizan.colors
    val shape = RoundedCornerShape(Radius.pill)
    val haptics = rememberHaptics()
    BoxWithConstraints(
        modifier
            .height(Dimension.dockHeight)
            .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
            .background(colors.dock, shape)
            .border(Stroke.hairline, colors.separator, shape)
            .padding(6.dp),
    ) {
        // On the narrowest phones the open destination keeps its capsule but not its name.
        val named = maxWidth >= 240.dp
        Row(Modifier.fillMaxWidth().fillMaxHeight().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, item ->
                val open = i == selected
                val weight by animateFloatAsState(if (open) OpenWeight else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                DockButton(
                    item,
                    open = open,
                    named = named,
                    onClick = {
                        if (!open) haptics.select()
                        onSelect(i)
                    },
                    modifier = Modifier.weight(weight).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun DockButton(item: DockItem, open: Boolean, named: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animateColorAsState(if (open) colors.accent else Color.Transparent, tween(Motion.standard))
    val ink by animateColorAsState(if (open) colors.onAccent else colors.textSecondary, tween(Motion.standard))
    val press by animateFloatAsState(if (pressed) 0.92f else 1f, spring(stiffness = Spring.StiffnessMedium))
    // A small spring of the icon as its destination opens.
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(open) {
        if (open) {
            bounce.snapTo(0.8f)
            bounce.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    Box(
        modifier
            .semantics { contentDescription = item.label }
            .selectable(open, interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .graphicsLayer { scaleX = press; scaleY = press }
                .clip(RoundedCornerShape(Radius.pill))
                .background(fill)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(item.icon, ink, Modifier.graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }, size = 23.dp, filled = open)
            AnimatedVisibility(
                open && named,
                enter = fadeIn(tween(Motion.standard, delayMillis = 60)) + expandHorizontally(tween(Motion.standard)),
                exit = fadeOut(tween(Motion.fast)) + shrinkHorizontally(tween(Motion.standard)),
            ) {
                Text(
                    item.label,
                    Modifier.padding(start = 7.dp),
                    style = Mizan.type.bodyStrong.copy(fontSize = Mizan.type.caption.fontSize),
                    color = ink,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * A round action standing beside the dock (a new task, from anywhere): sage, the size
 * of the dock's height, its one icon in ivory.
 */
@Composable
fun DockAction(icon: MizanIcon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = Dimension.dockHeight) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.9f else 1f, spring(stiffness = Spring.StiffnessMedium))
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = press; scaleY = press }
            .shadow(18.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.2f))
            .background(colors.accent, CircleShape)
            .semantics { contentDescription = label }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, colors.onAccent, size = 26.dp)
    }
}
