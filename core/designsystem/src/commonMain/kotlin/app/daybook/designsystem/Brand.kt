package app.daybook.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The MIZAN mark: the letter Meem (م), first letter of ميزان, as Amiri Bold draws it
 * (a classical Naskh hand; SIL OFL, see licenses/Amiri-OFL.txt). It is the glyph's own
 * outline, so it renders the same everywhere and needs no font.
 */

/** The outline in font units, its box moved to the origin and y pointing down. */
private const val MeemPath = "M44.2 212.8Q46.2 176.8 53.2 145.3Q60.2 113.8 73.2 86.8Q167.2 -103.2 333.2 122.8Q345.2 141.8 343.2 155.8Q336.2 198.8 331.7 223.3Q327.2 247.8 324.2 253.8Q315.2 278.8 290.2 273.8Q140.2 237.8 53.2 333.8Q70.2 400.8 85.2 462.3Q100.2 523.8 112.2 581.8Q134.2 688.8 141.2 754.3Q148.2 819.8 141.2 844.8Q134.2 867.8 119.2 870.8Q97.2 873.8 93.2 831.8Q89.2 786.8 79.2 732.8Q69.2 678.8 52.2 615.8Q-7.8 387.8 1.2 316.8Q10.2 246.8 44.2 212.8ZM101.2 182.8Q119.2 174.8 141.2 169.3Q163.2 163.8 188.2 160.8Q151.2 129.8 133.2 135.8Q106.2 143.8 101.2 182.8Z"
private const val MeemWidth = 343.45962732919253f
private const val MeemHeight = 870.9788461538462f

/** The Meem alone, in [color], fitted to the height of its box and centred. */
@Composable
fun Meem(modifier: Modifier = Modifier, color: Color = Mizan.colors.onBrand) {
    val path = remember { PathParser().parsePathString(MeemPath).toPath() }
    Canvas(modifier.semantics { contentDescription = "MIZAN" }) {
        val k = minOf(size.height / MeemHeight, size.width / MeemWidth)
        translate((size.width - MeemWidth * k) / 2f, (size.height - MeemHeight * k) / 2f) {
            scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawPath(path, color) }
        }
    }
}

/**
 * The mark as the app icon has it: an ivory Meem centred on dark sage. The letter takes
 * 68% of the tile's height, the proportion of the icon, so the two read as one.
 */
@Composable
fun MizanMark(size: Dp, modifier: Modifier = Modifier) {
    val colors = Mizan.colors
    Box(
        modifier.size(size).background(colors.brand, RoundedCornerShape(if (size >= 48.dp) Radius.medium else Radius.small)),
        contentAlignment = Alignment.Center,
    ) {
        Meem(Modifier.fillMaxHeight(0.68f).size(size), colors.onBrand)
    }
}

/** The Latin name: Cormorant capitals, widely spaced, the way a title page sets a name. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, size: Float = 15f, color: Color = Color.Unspecified) {
    Text(
        "MIZAN",
        modifier,
        style = Mizan.type.heading.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp, letterSpacing = (size * 0.32f).sp),
        color = color,
    )
}

/** The Arabic name, ميزان, in Amiri: used where the name is introduced, not as decoration. */
@Composable
fun ArabicName(modifier: Modifier = Modifier, style: TextStyle = Mizan.type.arabic, color: Color = Mizan.colors.textSecondary) {
    Text("ميزان", modifier, style = style, color = color)
}

/**
 * The mark as a [Painter], for places that take an image rather than a composable: the
 * desktop window's icon. Drawn from the same outline, in the same proportion.
 */
class MizanIconPainter : Painter() {
    private val path = PathParser().parsePathString(MeemPath).toPath()
    override val intrinsicSize: Size = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        drawRect(LightColors.brand)
        val k = size.height * 0.68f / MeemHeight
        translate((size.width - MeemWidth * k) / 2f, (size.height - MeemHeight * k) / 2f) {
            scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawPath(path, LightColors.onBrand) }
        }
    }
}
