package app.daybook.prototypes.academic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

@Composable
fun Txt(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) = BasicText(text, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = maxLines, softWrap = maxLines > 1)

@Composable
fun Txt(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) = BasicText(text, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = maxLines, softWrap = maxLines > 1)

@Composable
fun HRule(color: Color = Ac.Rule, thickness: Dp = 1.dp, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(thickness).background(color))

/** Hover state for any element; the click is optional. */
@Composable
fun rememberHover(): Pair<MutableInteractionSource, Boolean> {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    return src to hovered
}

fun Modifier.press(src: MutableInteractionSource, onClick: () -> Unit): Modifier =
    this.hoverable(src).clickable(src, indication = null, onClick = onClick).pointerHoverIcon(PointerIcon.Hand)

/**
 * A section head in the manner of a book: a section mark and number in green, the title
 * in italic, and a rule beneath. [aside] sits flush right on the same line.
 */
@Composable
fun SectionHead(number: Int?, title: String, modifier: Modifier = Modifier, aside: (@Composable () -> Unit)? = null) {
    val compact = LocalCompact.current
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth().padding(bottom = 5.dp)) {
            if (number != null) {
                Txt("§ $number", T.figure(compact).c(Ac.GreenText), Modifier.width(if (compact) 30.dp else 34.dp).padding(bottom = 2.dp))
            }
            Txt(title, T.section(compact), Modifier.weight(1f))
            if (aside != null) aside()
        }
        HRule(Ac.RuleStrong)
    }
}

/** A text action: underlined in a quiet rule, ink and italic on hover. */
@Composable
fun TextAction(label: String, modifier: Modifier = Modifier, style: TextStyle? = null, active: Boolean = false, onClick: () -> Unit = {}) {
    val compact = LocalCompact.current
    val (src, hovered) = rememberHover()
    val base = style ?: T.body(compact)
    val s = base.copy(
        color = if (active || hovered) Ac.Ink else base.color,
        fontStyle = if (hovered && !active) androidx.compose.ui.text.font.FontStyle.Italic else base.fontStyle,
    )
    Column(modifier.width(IntrinsicSize.Max).press(src, onClick)) {
        Txt(label, s)
        Box(Modifier.padding(top = 1.dp).fillMaxWidth().height(if (active) 1.5.dp else 1.dp)
            .background(if (active) Ac.Ink else if (hovered) Ac.Ink2 else Ac.RuleStrong))
    }
}

/** A ledger tick box, drawn: empty, ticked when done, burgundy when overdue. */
@Composable
fun TickBox(done: Boolean, overdue: Boolean = false, modifier: Modifier = Modifier, size: Dp = 13.dp) {
    Canvas(modifier.size(size)) {
        val c = if (overdue) Ac.Burgundy else if (done) Ac.Ink3 else Ac.Ink2
        drawRect(c, style = Stroke(1.dp.toPx()))
        if (done) {
            val w = this.size.width
            drawLine(Ac.GreenText, Offset(w * 0.2f, w * 0.52f), Offset(w * 0.42f, w * 0.75f), 1.6.dp.toPx(), StrokeCap.Round)
            drawLine(Ac.GreenText, Offset(w * 0.42f, w * 0.75f), Offset(w * 0.86f, w * 0.18f), 1.6.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** The colour of a course as a bookcloth strip; hollow for planned study. */
@Composable
fun ClothMark(color: Color, modifier: Modifier = Modifier, hollow: Boolean = false, width: Dp = 3.dp) {
    Canvas(modifier.width(width)) {
        if (hollow) {
            drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), size.width,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
        } else drawRect(color)
    }
}

/** Logged against estimate as a ruled measure: a hairline for the whole, ink for the part. */
@Composable
fun Measure(fraction: Float, color: Color, modifier: Modifier = Modifier, over: Boolean = false) {
    Canvas(modifier.height(7.dp)) {
        val y = size.height / 2
        drawLine(Ac.Rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        // quarter ticks, as on a rule
        for (i in 0..4) {
            val x = size.width * i / 4f
            drawLine(Ac.RuleStrong, Offset(x.coerceIn(0.5f, size.width - 0.5f), y - 3.dp.toPx()), Offset(x.coerceIn(0.5f, size.width - 0.5f), y), 1.dp.toPx())
        }
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) drawLine(color, Offset(0f, y), Offset(size.width * f, y), 3.dp.toPx())
        if (over) drawLine(Ac.GreenText, Offset(size.width - 1.dp.toPx(), 0f), Offset(size.width - 1.dp.toPx(), size.height), 1.5.dp.toPx())
    }
}

/** Title with footnote references set as superscript numerals. */
fun withNote(title: String, note: Int?, noteColor: Color = Ac.GreenText): AnnotatedString = buildAnnotatedString {
    append(title)
    if (note != null) {
        withStyle(SpanStyle(baselineShift = BaselineShift(0.38f), fontSize = 0.72.em, color = noteColor, fontStyle = androidx.compose.ui.text.font.FontStyle.Normal)) {
            append("$note")
        }
    }
}

fun struck(text: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(text) }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))
