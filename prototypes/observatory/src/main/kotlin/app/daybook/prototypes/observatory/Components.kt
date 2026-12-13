package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Hover tracking for one element: returns the modifier to attach and the hover state. */
class Hover(val source: MutableInteractionSource, val state: State<Boolean>) {
    val on: Boolean get() = state.value
    val modifier: Modifier get() = Modifier.hoverable(source)
}

@Composable
fun rememberHover(): Hover {
    val source = remember { MutableInteractionSource() }
    val state = source.collectIsHoveredAsState()
    return remember(source) { Hover(source, state) }
}

/** Corner-bracket reticle drawn over the content when [show]. */
fun Modifier.reticle(show: Boolean, color: Color = Obs.Ink2, arm: Dp = 7.dp, inset: Dp = 0.dp): Modifier =
    if (!show) this else drawWithContent {
        drawContent()
        drawReticle(color, inset.toPx(), arm.toPx(), 1f)
    }

fun Modifier.ruleBottom(color: Color = Obs.Rule): Modifier = drawBehind {
    drawLine(color, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
}

fun Modifier.ruleTop(color: Color = Obs.Rule): Modifier = drawBehind {
    drawLine(color, Offset(0f, 0.5f), Offset(size.width, 0.5f), 1f)
}

fun Modifier.ruleLeft(color: Color = Obs.Rule): Modifier = drawBehind {
    drawLine(color, Offset(0.5f, 0f), Offset(0.5f, size.height), 1f)
}

/** A section legend followed by a hairline that runs to an optional figure on the right. */
@Composable
fun SectionRule(label: String, modifier: Modifier = Modifier, figure: String? = null, color: Color = Obs.Ink3) {
    Row(modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Legend(label, color = color)
        Spacer(Modifier.width(10.dp))
        Canvas(Modifier.weight(1f).height(1.dp)) { drawLine(Obs.Rule, Offset(0f, 0.5f), Offset(size.width, 0.5f), 1f) }
        if (figure != null) {
            Spacer(Modifier.width(10.dp))
            Txt(figure, Type.mono(10.sp, Obs.Ink3))
        }
    }
}

/**
 * Logged against estimated time, as a measured scale: a hairline axis with an hour tick
 * every 60 minutes, the logged run in the course ink, the estimate marked by a taller tick.
 * Over-estimate time continues past that tick.
 */
@Composable
fun EffortScale(logged: Int, estimate: Int, ink: Color, modifier: Modifier = Modifier, done: Boolean = false) {
    Canvas(modifier.height(9.dp)) {
        val range = maxOf(logged, estimate, 1).toFloat()
        val w = size.width
        val y = size.height / 2f
        fun x(min: Int) = (min / range) * w
        drawLine(Obs.Rule, Offset(0f, y), Offset(x(estimate), y), 1f)
        var h = 60
        while (h < range) { drawLine(Obs.Ink4, Offset(x(h), y - 2f), Offset(x(h), y + 2f), 1f); h += 60 }
        drawLine(if (done) ink.copy(alpha = 0.55f) else ink, Offset(0f, y), Offset(x(logged), y), 3f)
        drawLine(Obs.Ink2, Offset(x(estimate) - 0.5f, 0f), Offset(x(estimate) - 0.5f, size.height), 1f)
        drawLine(Obs.Ink2, Offset(0.5f, 1f), Offset(0.5f, size.height - 1f), 1f)
    }
}

/** An outlined control; brackets close in on hover. */
@Composable
fun InstrumentButton(
    label: String,
    modifier: Modifier = Modifier,
    mark: (@Composable () -> Unit)? = null,
    emphasised: Boolean = false,
    onClick: () -> Unit = {},
) {
    val hover = rememberHover()
    Row(
        modifier
            .then(hover.modifier)
            .clickable(onClick = onClick)
            .border(1.dp, if (emphasised || hover.on) Obs.RuleStrong else Obs.Rule)
            .reticle(hover.on || emphasised, if (emphasised) Obs.Ink2 else Obs.Ink3, 5.dp, (-3).dp)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark != null) { mark(); Spacer(Modifier.width(8.dp)) }
        Txt(label, Type.Small, color = if (hover.on || emphasised) Obs.Ink else Obs.Ink2)
    }
}

/** A row of options separated by hairlines; the active one is bracketed. */
@Composable
fun Selector(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.border(1.dp, Obs.Rule), verticalAlignment = Alignment.CenterVertically) {
        options.forEachIndexed { i, o ->
            if (i > 0) Box(Modifier.width(1.dp).height(26.dp).drawBehind { drawRect(Obs.Rule) })
            val hover = rememberHover()
            val active = i == selected
            Box(
                Modifier.then(hover.modifier).clickable { onSelect(i) }
                    .drawBehind { if (active) drawRect(Obs.NavyLift) }
                    .reticle(active, Obs.Ink2, 5.dp, 3.dp)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            ) {
                Txt(o.uppercase(), Type.legend(if (active) Obs.Ink else if (hover.on) Obs.Ink2 else Obs.Ink3))
            }
        }
    }
}

/** A dashed hairline, used for planned and not-yet-real things. */
val Dashed = PathEffect.dashPathEffect(floatArrayOf(3f, 3f))
