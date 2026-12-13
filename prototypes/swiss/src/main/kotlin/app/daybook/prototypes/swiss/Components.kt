package app.daybook.prototypes.swiss

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.Priority

/* ---------------- placement ---------------- */

/** Place a block on columns [c] (0-based) to [c]+[n]-1 inside a full-width Box. */
fun Modifier.cols(g: Grid, c: Int, n: Int): Modifier = this.offset(x = g.x(c)).width(g.span(n))

/* ---------------- rules ---------------- */

@Composable
fun Rule(thick: Dp = 1.dp, color: Color = Sw.Ink, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(thick).background(color))

/** Section head: a thick rule, then the label flush left and an optional figure flush right. */
@Composable
fun SectionHead(label: String, modifier: Modifier = Modifier, right: String? = null, thick: Dp = 3.dp) {
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth()) {
        Rule(thick)
        Row(Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            T(label, Ty.BodyB, Modifier.weight(1f))
            if (right != null) T(right, Ty.Num, color = Sw.Grey1)
        }
    }
}

/* ---------------- interaction ---------------- */

/** Hover fill for rows and fields; selection (inversion) is drawn by the caller. */
@Composable
fun Modifier.hoverFill(enabled: Boolean = true, color: Color = Sw.Hover, onClick: (() -> Unit)? = null): Modifier {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    var m = this.hoverable(src)
    if (onClick != null) m = m.clickable(src, indication = null, onClick = onClick)
    return if (enabled && hovered) m.background(color) else m
}

/** A bordered control; [on] inverts it. */
@Composable
fun Control(text: String, on: Boolean = false, modifier: Modifier = Modifier, height: Dp = 30.dp, onClick: () -> Unit = {}) {
    Box(
        modifier.height(height)
            .then(if (on) Modifier.background(Sw.Ink) else Modifier.hoverFill(onClick = onClick))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) { T(text, Ty.SmallM, color = if (on) Sw.Paper else Sw.Ink) }
}

/** Segmented control: cells share hairline borders; the active one is a black field. */
@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, height: Dp = 30.dp, onSelect: (Int) -> Unit = {}) {
    Row(modifier.height(height).border(1.dp, Sw.Ink)) {
        options.forEachIndexed { i, o ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Sw.Ink))
            Control(o, i == selected, height = height) { onSelect(i) }
        }
    }
}

/** Primary action: black field, white type, arrow. Secondary: outline. */
@Composable
fun Action(text: String, primary: Boolean = true, modifier: Modifier = Modifier, height: Dp = 36.dp, onClick: () -> Unit = {}) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val bg = when {
        primary && hovered -> Sw.Signal
        primary -> Sw.Ink
        hovered -> Sw.Fill
        else -> Sw.Paper
    }
    val fg = if (primary && !hovered) Sw.Paper else Sw.Ink
    Row(
        modifier.height(height).background(bg)
            .then(if (primary) Modifier else Modifier.border(1.dp, Sw.Ink))
            .hoverable(src).clickable(src, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        T(text, Ty.BodyB, color = fg)
        Glyph(GlyphKind.ArrowRight, fg, 12.dp)
    }
}

/** Signal field: black type on yellow. For "now", "next" and "overdue" only. */
@Composable
fun SignalTag(text: String, modifier: Modifier = Modifier) =
    Box(modifier.background(Sw.Signal).padding(horizontal = 6.dp, vertical = 2.dp)) { T(text, Ty.LabelB) }

/** Inverted tag: white type on black (exam, selection). */
@Composable
fun InkTag(text: String, modifier: Modifier = Modifier) =
    Box(modifier.background(Sw.Ink).padding(horizontal = 6.dp, vertical = 2.dp)) { T(text, Ty.LabelB, color = Sw.Paper) }

/** The unobtrusive prototype marker. */
@Composable
fun ProtoLabel(modifier: Modifier = Modifier, color: Color = Sw.Grey1) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(7.dp).border(1.dp, color))
    Spacer(Modifier.width(6.dp))
    T("Prototype · sample data", Ty.Label, color = color)
}

/* ---------------- figures ---------------- */

/** A meter: hairline track, black fill to value/target; over-target shows a short black overrun past a tick. */
@Composable
fun Meter(value: Int, target: Int, modifier: Modifier = Modifier, thick: Dp = 6.dp, done: Boolean = false) {
    Canvas(modifier.height(thick)) {
        val w = size.width
        val h = size.height
        drawRect(Sw.Rule, Offset(0f, h / 2 - 0.5f), Size(w, 1f))
        val frac = if (target <= 0) 0f else (value.toFloat() / target).coerceIn(0f, 1f)
        drawRect(if (done) Sw.Grey2 else Sw.Ink, Offset.Zero, Size(w * frac, h))
        if (value > target) drawRect(Sw.Paper, Offset(w - 2f, 0f), Size(2f, h)) // tick at target
    }
}

/** Priority as up to three stacked bars; none = nothing. */
@Composable
fun PriorityBars(p: Priority, modifier: Modifier = Modifier, color: Color = Sw.Ink) {
    val n = when (p) { Priority.High -> 3; Priority.Medium -> 2; Priority.Low -> 1; Priority.None -> 0 }
    Canvas(modifier.size(14.dp, 12.dp)) {
        for (i in 0 until 3) {
            val x = i * 5f
            val bh = 6f + i * 3f
            if (i < n) drawRect(color, Offset(x, size.height - bh), Size(3f, bh))
        }
    }
}

/** Subtask squares: one per subtask, filled when done. Counts only; no invented names. */
@Composable
fun SubtaskSquares(done: Int, total: Int, modifier: Modifier = Modifier, cell: Dp = 7.dp, color: Color = Sw.Ink) {
    Canvas(modifier.size(cell * total + 3.dp * (total - 1).coerceAtLeast(0), cell)) {
        val c = cell.toPx()
        for (i in 0 until total) {
            val x = i * (c + 3.dp.toPx())
            if (i < done) drawRect(color, Offset(x, 0f), Size(c, c))
            else drawRect(color, Offset(x + 0.5f, 0.5f), Size(c - 1f, c - 1f), style = Stroke(1f))
        }
    }
}

/* ---------------- glyphs (Canvas only) ---------------- */

enum class GlyphKind { ArrowLeft, ArrowRight, ArrowDown, SquareFill, SquareLine, SquareDash, Triangle, Circle, Check, Repeat, Plus }

@Composable
fun Glyph(kind: GlyphKind, color: Color = Sw.Ink, size: Dp = 10.dp, modifier: Modifier = Modifier) =
    Canvas(modifier.size(size)) { drawGlyph(kind, color) }

fun DrawScope.drawGlyph(kind: GlyphKind, color: Color) {
    val w = size.width
    val h = size.height
    val sw = (w / 8f).coerceAtLeast(1.4f)
    when (kind) {
        GlyphKind.ArrowRight, GlyphKind.ArrowLeft -> {
            val r = kind == GlyphKind.ArrowRight
            val tip = if (r) w else 0f
            val back = if (r) w * 0.45f else w * 0.55f
            drawLine(color, Offset(0f, h / 2), Offset(w, h / 2), sw)
            drawLine(color, Offset(tip, h / 2), Offset(back, h * 0.1f), sw, StrokeCap.Square)
            drawLine(color, Offset(tip, h / 2), Offset(back, h * 0.9f), sw, StrokeCap.Square)
        }
        GlyphKind.ArrowDown -> {
            drawLine(color, Offset(w / 2, 0f), Offset(w / 2, h), sw)
            drawLine(color, Offset(w / 2, h), Offset(w * 0.1f, h * 0.55f), sw, StrokeCap.Square)
            drawLine(color, Offset(w / 2, h), Offset(w * 0.9f, h * 0.55f), sw, StrokeCap.Square)
        }
        GlyphKind.SquareFill -> drawRect(color)
        GlyphKind.SquareLine -> drawRect(color, Offset(sw / 2, sw / 2), Size(w - sw, h - sw), style = Stroke(sw))
        GlyphKind.SquareDash -> drawRect(
            color, Offset(sw / 2, sw / 2), Size(w - sw, h - sw),
            style = Stroke(sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w / 5, w / 7))),
        )
        GlyphKind.Triangle -> drawPath(Path().apply { moveTo(0f, 0f); lineTo(w, h / 2); lineTo(0f, h); close() }, color)
        GlyphKind.Circle -> drawCircle(color, w / 2 - sw / 2, style = Stroke(sw))
        GlyphKind.Check -> {
            drawLine(color, Offset(w * 0.12f, h * 0.55f), Offset(w * 0.4f, h * 0.82f), sw * 1.3f, StrokeCap.Square)
            drawLine(color, Offset(w * 0.4f, h * 0.82f), Offset(w * 0.9f, h * 0.18f), sw * 1.3f, StrokeCap.Square)
        }
        GlyphKind.Repeat -> {
            // two opposed arrows: "returns"
            drawLine(color, Offset(0f, h * 0.3f), Offset(w * 0.85f, h * 0.3f), sw)
            drawLine(color, Offset(w * 0.85f, h * 0.3f), Offset(w * 0.6f, h * 0.08f), sw, StrokeCap.Square)
            drawLine(color, Offset(w, h * 0.72f), Offset(w * 0.15f, h * 0.72f), sw)
            drawLine(color, Offset(w * 0.15f, h * 0.72f), Offset(w * 0.4f, h * 0.94f), sw, StrokeCap.Square)
        }
        GlyphKind.Plus -> {
            drawLine(color, Offset(w / 2, 0f), Offset(w / 2, h), sw)
            drawLine(color, Offset(0f, h / 2), Offset(w, h / 2), sw)
        }
    }
}

/** What kind of row this is: filled square = course meeting, dashed = planned study, triangle = deadline, line square = task, circle = other appointment. */
enum class RowKind { Meeting, Study, Deadline, Exam, Task, Appointment }

fun EventKind.rowKind(courseId: String?) = when (this) {
    EventKind.Exam -> RowKind.Exam
    EventKind.Appointment, EventKind.OfficeHours -> RowKind.Appointment
    else -> if (courseId != null) RowKind.Meeting else RowKind.Appointment
}

fun RowKind.glyph() = when (this) {
    RowKind.Meeting -> GlyphKind.SquareFill
    RowKind.Study -> GlyphKind.SquareDash
    RowKind.Deadline -> GlyphKind.Triangle
    RowKind.Exam -> GlyphKind.SquareFill
    RowKind.Task -> GlyphKind.SquareLine
    RowKind.Appointment -> GlyphKind.Circle
}

/** Task checkbox: an outline square, or a filled square with a white tick when done. */
@Composable
fun CheckSquare(done: Boolean, color: Color = Sw.Ink, modifier: Modifier = Modifier, size: Dp = 14.dp) =
    Canvas(modifier.size(size)) {
        if (done) {
            drawRect(color)
            val inv = if (color == Sw.Ink) Sw.Paper else Sw.Ink
            drawLine(inv, Offset(this.size.width * 0.22f, this.size.height * 0.52f), Offset(this.size.width * 0.42f, this.size.height * 0.72f), 1.6f)
            drawLine(inv, Offset(this.size.width * 0.42f, this.size.height * 0.72f), Offset(this.size.width * 0.8f, this.size.height * 0.28f), 1.6f)
        } else drawRect(color, Offset(0.75f, 0.75f), Size(this.size.width - 1.5f, this.size.height - 1.5f), style = Stroke(1.5f))
    }

/** Bold weight helper for large labels. */
val Heavy = FontWeight.ExtraBold
