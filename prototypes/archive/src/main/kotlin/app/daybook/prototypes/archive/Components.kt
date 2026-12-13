package app.daybook.prototypes.archive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Priority

/* Shared pieces: text, rules, marks, fields, text actions. */

@Composable
fun Txt(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    align: TextAlign? = null,
) = BasicText(
    text = text,
    modifier = modifier,
    style = if (align != null) style.copy(textAlign = align) else style,
    overflow = TextOverflow.Ellipsis,
    maxLines = maxLines,
    softWrap = maxLines > 1,
)

@Composable
fun Txt(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 1) = BasicText(
    text = text, modifier = modifier, style = style, overflow = TextOverflow.Ellipsis, maxLines = maxLines, softWrap = maxLines > 1,
)

/** Spaced small-capital key. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Ink.Ink3) =
    Txt(text.uppercase(), Type.label(color), modifier)

fun Modifier.bottomRule(color: Color = Ink.Rule, width: Dp = 1.dp) = drawBehind {
    val w = width.toPx()
    drawRect(color, Offset(0f, size.height - w), Size(size.width, w))
}

fun Modifier.topRule(color: Color = Ink.Rule, width: Dp = 1.dp) = drawBehind {
    drawRect(color, Offset.Zero, Size(size.width, width.toPx()))
}

fun Modifier.leftRule(color: Color, width: Dp = 2.dp) = drawBehind {
    drawRect(color, Offset.Zero, Size(width.toPx(), size.height))
}

@Composable
fun HRule(color: Color = Ink.Rule, modifier: Modifier = Modifier, thickness: Dp = 1.dp) =
    Box(modifier.fillMaxWidth().height(thickness).background(color))

@Composable
fun VRule(color: Color = Ink.RuleStrong, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxHeight().width(1.dp).background(color))

/** The editorial double rule: a strong line over a hairline. */
@Composable
fun DoubleRule(modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    HRule(Ink.RuleStrong)
    Spacer(Modifier.height(2.dp))
    HRule(Ink.RuleStrong.copy(alpha = 0.55f))
}

/** Hover and click wiring shared by every interactive row. */
class Interaction(val modifier: Modifier, val hovered: Boolean)

@Composable
fun interaction(onClick: (() -> Unit)? = null): Interaction {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var m: Modifier = Modifier.hoverable(source)
    if (onClick != null) m = m.clickable(source, indication = null, onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
    return Interaction(m, hovered)
}

/**
 * Section heading: catalogue number, title, an optional aside on the right, then a hairline.
 */
@Composable
fun SectionHead(no: String, title: String, modifier: Modifier = Modifier, aside: String? = null) {
    Row(
        modifier.fillMaxWidth().bottomRule(Ink.RuleStrong).padding(bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Txt(no, Type.ref(Ink.Ink3, 10.sp), Modifier.padding(bottom = 2.dp))
        Spacer(Modifier.width(10.dp))
        Txt(title, Type.bodyStrong(size = 14.5.sp), Modifier.weight(1f))
        if (aside != null) Txt(aside, Type.meta(Ink.Ink3, 10.5.sp), Modifier.padding(bottom = 1.dp, start = 8.dp))
    }
}

/** One catalogue field: a small-capital key and its value on a hairline. */
@Composable
fun Field(
    key: String,
    value: String,
    modifier: Modifier = Modifier,
    keyWidth: Dp = 92.dp,
    valueStyle: TextStyle = Type.body(size = 13.sp),
    note: String? = null,
    noteColor: Color = Ink.Ink3,
) {
    Row(modifier.fillMaxWidth().bottomRule().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Label(key, Modifier.width(keyWidth).padding(top = 3.dp))
        Column(Modifier.weight(1f)) {
            Txt(value, valueStyle)
            if (note != null) Txt(note, Type.meta(noteColor, 10.5.sp), Modifier.padding(top = 1.dp))
        }
    }
}

/** Text action: ink only; a hairline underline on hover, vermilion rule when active. */
@Composable
fun TextAction(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    style: TextStyle = Type.metaMedium(size = 11.5.sp),
    onClick: () -> Unit = {},
) {
    val i = interaction(onClick)
    val color = when {
        active -> Ink.Sumi
        i.hovered -> Ink.Sumi
        else -> style.color
    }
    Txt(
        text, style.copy(color = color),
        modifier.then(i.modifier).drawBehind {
            if (active || i.hovered) {
                val h = if (active) 2.dp.toPx() else 1.dp.toPx()
                drawRect(if (active) Ink.Vermilion else Ink.Ink2, Offset(0f, size.height + 2.dp.toPx()), Size(size.width, h))
            }
        },
    )
}

/* ---- Marks: the whole icon vocabulary, drawn. ---- */

enum class MarkKind {
    /** Open task. */ Open,
    /** Completed task. */ Done,
    /** Overdue task (vermilion). */ Overdue,
    /** Assignment deadline. */ Deadline,
    /** Submitted assignment. */ Submitted,
    /** Examination. */ Exam,
    /** Planned study (short dashed rule). */ Study,
    /** Course swatch. */ Swatch,
}

@Composable
fun Mark(kind: MarkKind, modifier: Modifier = Modifier, color: Color = Ink.Sumi, size: Dp = 9.dp) {
    Canvas(modifier.size(size)) { drawMark(kind, color) }
}

fun DrawScope.drawMark(kind: MarkKind, color: Color) {
    val s = size.minDimension
    val c = center
    val stroke = 1.dp.toPx()
    when (kind) {
        MarkKind.Open -> drawCircle(color, s / 2 - stroke / 2, c, style = Stroke(stroke))
        MarkKind.Done -> drawCircle(color, s / 2, c)
        MarkKind.Overdue -> drawCircle(Ink.Vermilion, s / 2, c)
        MarkKind.Deadline -> drawRect(color, Offset(c.x - s * 0.36f, c.y - s * 0.36f), Size(s * 0.72f, s * 0.72f))
        MarkKind.Submitted -> {
            drawRect(color, Offset(c.x - s * 0.36f, c.y - s * 0.36f), Size(s * 0.72f, s * 0.72f), style = Stroke(stroke))
            drawLine(color, Offset(c.x - s * 0.36f, c.y + s * 0.36f), Offset(c.x + s * 0.36f, c.y - s * 0.36f), stroke)
        }
        MarkKind.Exam -> rotate(45f, c) {
            drawRect(color, Offset(c.x - s * 0.32f, c.y - s * 0.32f), Size(s * 0.64f, s * 0.64f))
        }
        MarkKind.Study -> drawLine(
            color, Offset(0f, c.y), Offset(s, c.y), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.dp.toPx())),
        )
        MarkKind.Swatch -> drawRect(color, Offset(c.x - s * 0.4f, c.y - s * 0.4f), Size(s * 0.8f, s * 0.8f))
    }
}

/** Priority as one to three short vertical ticks; nothing for none. */
@Composable
fun PriorityTicks(priority: Priority, modifier: Modifier = Modifier, color: Color = Ink.Ink2) {
    val n = when (priority) { Priority.High -> 3; Priority.Medium -> 2; Priority.Low -> 1; Priority.None -> 0 }
    if (n == 0) { Txt("—", Type.meta(Ink.Ink4, 10.5.sp), modifier); return }
    Canvas(modifier.size(14.dp, 10.dp)) {
        val gap = 4.dp.toPx()
        for (k in 0 until 3) {
            val x = k * gap + 1.dp.toPx()
            drawLine(if (k < n) color else Ink.Rule, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
        }
    }
}

fun priorityName(p: Priority) = when (p) { Priority.High -> "High"; Priority.Medium -> "Medium"; Priority.Low -> "Low"; Priority.None -> "None" }

/** Logged against estimate as a thin ruled bar; past the estimate the bar is full and an overrun tick shows. */
@Composable
fun ProgressRule(logged: Int, estimate: Int, modifier: Modifier = Modifier, color: Color = Ink.Ink2) {
    Canvas(modifier.height(5.dp)) {
        val y = size.height / 2
        drawLine(Ink.Rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        val f = if (estimate <= 0) 0f else (logged.toFloat() / estimate).coerceIn(0f, 1f)
        if (f > 0f) drawLine(color, Offset(0f, y), Offset(size.width * f, y), 3.dp.toPx())
        // the estimate itself: a short end tick
        drawLine(Ink.Ink3, Offset(size.width - 0.5.dp.toPx(), 0f), Offset(size.width - 0.5.dp.toPx(), size.height), 1.dp.toPx())
    }
}

/** The term as a register of squares: elapsed filled, the current week vermilion, the rest open. */
@Composable
fun TermRegister(week: Int, weeks: Int, modifier: Modifier = Modifier, cell: Dp = 9.dp, gap: Dp = 3.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (w in 1..weeks) {
            Canvas(Modifier.size(cell)) {
                when {
                    w < week -> drawRect(Ink.Ink2)
                    w == week -> drawRect(Ink.Vermilion)
                    else -> drawRect(Ink.Ink4, style = Stroke(1.dp.toPx()))
                }
            }
        }
    }
}

/** A small left-pointing or right-pointing chevron, drawn. */
@Composable
fun Chevron(left: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(6.dp, 9.dp)) {
        val w = size.width; val h = size.height; val st = 1.2.dp.toPx()
        if (left) {
            drawLine(color, Offset(w, 0f), Offset(0f, h / 2), st); drawLine(color, Offset(0f, h / 2), Offset(w, h), st)
        } else {
            drawLine(color, Offset(0f, 0f), Offset(w, h / 2), st); drawLine(color, Offset(w, h / 2), Offset(0f, h), st)
        }
    }
}
