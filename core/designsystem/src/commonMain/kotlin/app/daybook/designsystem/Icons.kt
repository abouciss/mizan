package app.daybook.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke

/*
 * MIZAN's icons: one family of line drawings on a 24-unit grid, a 1.7-unit pen with
 * round ends, the way the Meem's strokes end. Each destination has a filled form for
 * when it is open, so a glance at the dock says where you are without reading.
 *
 * Drawn from path data here rather than taken from an icon library: the set is small,
 * and one hand draws all of it.
 */

/** A rounded rectangle as path data, for the bar-shaped icons. */
private fun box(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h${-(w - 2 * r)}a$r $r 0 0 1 -$r -${r}v${-(h - 2 * r)}a$r $r 0 0 1 $r -${r}z"

/** A circle as path data. */
private fun ring(cx: Float, cy: Float, r: Float): String =
    "M${cx + r} ${cy}a$r $r 0 1 1 -${2 * r} 0a$r $r 0 1 1 ${2 * r} 0z"

/**
 * @param line the outline form, stroked
 * @param solid the filled form's body, filled
 * @param solidLines strokes drawn in ink over [solid] (rays, pins, pages)
 * @param knock strokes cut back out of [solid] in the ground's colour (a check, a spine)
 */
enum class MizanIcon(
    internal val line: String,
    internal val solid: String? = null,
    internal val solidLines: String? = null,
    internal val knock: String? = null,
) {
    Today(
        line = ring(12f, 12f, 4f) + RAYS,
        solid = ring(12f, 12f, 4.9f),
        solidLines = RAYS,
    ),
    Tasks(
        line = ring(12f, 12f, 9f) + "M8.25 12.25l2.5 2.5 5-5.25",
        solid = ring(12f, 12f, 9.6f),
        knock = "M8.25 12.25l2.5 2.5 5-5.25",
    ),
    Calendar(
        line = CALENDAR,
        solid = "M6.5 4.75h11a3 3 0 0 1 3 3v2.25H3.5V7.75a3 3 0 0 1 3-3z",
        solidLines = CALENDAR + ring(8f, 14.5f, 0.35f) + ring(12f, 14.5f, 0.35f) + ring(16f, 14.5f, 0.35f),
    ),
    Courses(
        line = BOOK_PAGES + BOOK_COVER + "M9.5 7.5h5",
        solid = BOOK_COVER + "H7.5a2 2 0 0 0-2 2z",
        solidLines = BOOK_PAGES,
        knock = "M9.5 7.5h5",
    ),
    Plan(
        line = PLAN_BARS,
        solid = PLAN_BARS,
    ),
    Settings(
        line = "M4 7.5h8.5M17.5 7.5H20M4 16.5h2.5M11.5 16.5H20" + ring(15f, 7.5f, 2.5f) + ring(9f, 16.5f, 2.5f),
        solid = ring(15f, 7.5f, 2.9f) + ring(9f, 16.5f, 2.9f),
        solidLines = "M4 7.5h8.5M17.5 7.5H20M4 16.5h2.5M11.5 16.5H20",
    ),
    Add(line = "M12 5v14M5 12h14"),
    Close(line = "M6.5 6.5l11 11M17.5 6.5l-11 11"),
    Back(line = "M14.5 5.5L8 12l6.5 6.5"),
    Forward(line = "M9.5 5.5L16 12l-6.5 6.5"),
    Down(line = "M6 9.5l6 6 6-6"),
    Check(line = "M5.5 12.5l4.25 4.25L18.5 7.5"),
    More(line = "", solid = ring(5.5f, 12f, 1.7f) + ring(12f, 12f, 1.7f) + ring(18.5f, 12f, 1.7f)),
    Note(line = "M4.5 19.5l1-4.25L15.75 5a2.1 2.1 0 0 1 3 0l.25.25a2.1 2.1 0 0 1 0 3L8.75 18.5zM13.5 7.25l3.25 3.25"),
    Trash(line = "M4.5 7h15M9.5 7V4.75h5V7M6.5 7l.9 12.2a1.5 1.5 0 0 0 1.5 1.3h6.2a1.5 1.5 0 0 0 1.5-1.3L17.5 7"),
    Clock(line = ring(12f, 12f, 9f) + "M12 7.25V12l3.25 2"),
    Replan(line = "M4.5 11.5a7.5 7.5 0 0 1 13-4.5M17.5 3.5V7h-3.5M19.5 12.5a7.5 7.5 0 0 1-13 4.5M6.5 20.5V17H10"),
    Archive(line = "M4 5.5h16v4H4zM5.5 9.5v9a1.5 1.5 0 0 0 1.5 1.5h10a1.5 1.5 0 0 0 1.5-1.5v-9M10 13.5h4"),
    Flag(line = "M6 20.5V4M6 4.5h10.5l-2 3.75 2 3.75H6"),
    Keyboard(line = box(2.75f, 6f, 18.5f, 12f, 2.5f) + "M8 14.5h8M6.5 9.75h.01M9.5 9.75h.01M12.5 9.75h.01M15.5 9.75h.01M18 9.75h.01"),
    /** A study timer: a stopwatch, its crown on top. */
    Timer(line = ring(12f, 13.5f, 7.75f) + "M12 13.5V9.5M10 2.75h4M12 2.75v3M18.25 6.5l1.25-1.25"),
    Play(line = "M8 5.5v13l10.5-6.5z", solid = "M8 5.5v13l10.5-6.5z"),
    Pause(line = "M9 5.5v13M15 5.5v13"),
    Stop(line = box(6.25f, 6.25f, 11.5f, 11.5f, 2f)),
    /** Bringing something in: an arrow down into a tray. */
    Import(line = "M12 3.75v10.5M7.75 10l4.25 4.25L16.25 10M4.5 15v3.25a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2V15"),
    ;

    internal val linePath: Path by lazy { parse(line) }
    internal val solidPath: Path? by lazy { solid?.let(::parse) }
    internal val solidLinesPath: Path? by lazy { solidLines?.let(::parse) }
    internal val knockPath: Path? by lazy { knock?.let(::parse) }
}

private const val RAYS =
    "M12 2.75v2M12 19.25v2M5.46 5.46l1.41 1.41M17.13 17.13l1.41 1.41M2.75 12h2M19.25 12h2M5.46 18.54l1.41-1.41M17.13 6.87l1.41-1.41"
private const val CALENDAR =
    "M6.5 4.75h11a3 3 0 0 1 3 3v10.5a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3V7.75a3 3 0 0 1 3-3zM3.5 10h17M8 2.75v3.5M16 2.75v3.5"
private const val BOOK_PAGES = "M18.5 17.75H7.5a2 2 0 0 0 0 4h11v-4z"
private const val BOOK_COVER = "M5.5 19.75V5.5a2 2 0 0 1 2-2h11v14.25"
private val PLAN_BARS = box(4f, 12.5f, 4f, 8f, 1.25f) + box(10f, 7.5f, 4f, 13f, 1.25f) + box(16f, 3.5f, 4f, 17f, 1.25f)

private fun parse(data: String): Path = PathParser().parsePathString(data).toPath()

/** The pen: 1.7 units of the 24-unit grid. */
private const val Pen = 1.7f

/**
 * Draws [icon] in [tint]. [filled] draws its filled form where it has one (an open
 * destination); its cut-outs (a check, a spine) are holes, so whatever is behind shows.
 */
@Composable
fun Icon(
    icon: MizanIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    filled: Boolean = false,
) {
    Canvas(modifier.size(size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val unit = this.size.minDimension / 24f
        val stroke = DrawStroke(width = Pen, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(unit, pivot = Offset.Zero) {
            val solid = icon.solidPath
            // Icons drawn only as shapes (the dots of More) are always solid.
            if (solid != null && (filled || icon.line.isEmpty())) {
                drawPath(solid, tint, style = Fill)
                icon.solidLinesPath?.let { drawPath(it, tint, style = stroke) }
                icon.knockPath?.let {
                    drawPath(it, Color.Black, style = DrawStroke(width = Pen + 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Clear)
                }
            } else {
                drawPath(icon.linePath, tint, style = stroke)
            }
        }
    }
}
