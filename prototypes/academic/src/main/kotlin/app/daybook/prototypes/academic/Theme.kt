package app.daybook.prototypes.academic

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.PrototypeFonts

/** Quiet Academic tokens: an ivory page, ink, library green for structure, burgundy for attention. */
object Ac {
    // Ground and ink
    val Paper = Color(0xFFF4F2EA)        // page: cool ivory, not yellowed
    val PaperDeep = Color(0xFFECE8DC)    // weekend columns, selected row
    val Ink = Color(0xFF1F211C)          // text
    val Ink2 = Color(0xFF55584F)         // secondary text
    val Ink3 = Color(0xFF8B8B7F)         // tertiary: past, meta, folios
    val Rule = Color(0xFFD5D1C3)         // hairlines
    val RuleStrong = Color(0xFFADA894)   // section rules

    // Structure and attention
    val Green = Color(0xFF1E3B2F)        // library green: the spine, section marks
    val GreenText = Color(0xFF2D5443)    // green used as text on paper
    val Burgundy = Color(0xFF7B2230)     // the one accent: now, overdue, selection ribbon

    // On the green spine
    val Vellum = Color(0xFFEDE8DA)
    val VellumDim = Color(0xFFA7B3A6)
    val SpineRule = Color(0xFF34503F)

    /** Bookcloth tones, one per course colorIndex. */
    val Cloth = listOf(
        Color(0xFF44597A), // navy buckram
        Color(0xFF9B7438), // ochre buckram
        Color(0xFF4F7470), // slate teal
        Color(0xFF7A5C7E), // heather
    )
    val NoCourse = Color(0xFF8A8F84)

    fun cloth(index: Int?): Color = if (index == null) NoCourse else Cloth[index % Cloth.size]
}

val LocalCompact = compositionLocalOf { false }

private val G = PrototypeFonts.EBGaramond
private const val TNUM = "tnum"

/** Type roles. Garamond is set a size up throughout because it runs small on screen. */
object T {
    fun display(compact: Boolean) = TextStyle(fontFamily = G, fontSize = if (compact) 38.sp else 46.sp, lineHeight = if (compact) 42.sp else 50.sp, color = Ac.Ink, letterSpacing = (-0.01).em)
    fun lede(compact: Boolean) = TextStyle(fontFamily = G, fontStyle = FontStyle.Italic, fontSize = if (compact) 17.sp else 19.sp, lineHeight = if (compact) 23.sp else 26.sp, color = Ac.Ink2)
    fun section(compact: Boolean) = TextStyle(fontFamily = G, fontStyle = FontStyle.Italic, fontSize = if (compact) 19.sp else 21.sp, lineHeight = 26.sp, color = Ac.Ink)
    fun body(compact: Boolean) = TextStyle(fontFamily = G, fontSize = if (compact) 16.sp else 17.sp, lineHeight = if (compact) 21.sp else 23.sp, color = Ac.Ink)
    fun meta(compact: Boolean) = TextStyle(fontFamily = G, fontStyle = FontStyle.Italic, fontSize = if (compact) 14.sp else 15.sp, lineHeight = if (compact) 18.sp else 20.sp, color = Ac.Ink2)
    fun figure(compact: Boolean) = TextStyle(fontFamily = G, fontSize = if (compact) 15.sp else 16.sp, lineHeight = 20.sp, color = Ac.Ink2, fontFeatureSettings = TNUM)
    fun small(compact: Boolean) = TextStyle(fontFamily = G, fontSize = if (compact) 13.5.sp else 14.sp, lineHeight = 18.sp, color = Ac.Ink3, fontFeatureSettings = TNUM)
    /** Letter-spaced capitals: the subset has no smcp, so caps are set smaller and tracked. */
    fun caps(size: TextUnit = 12.sp, color: Color = Ac.Ink2) =
        TextStyle(fontFamily = G, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = 16.sp, letterSpacing = 0.12.em, color = color, fontFeatureSettings = TNUM)
}

fun TextStyle.tnum() = copy(fontFeatureSettings = TNUM)
fun TextStyle.italic() = copy(fontStyle = FontStyle.Italic)
fun TextStyle.medium() = copy(fontWeight = FontWeight.Medium)
fun TextStyle.c(color: Color) = copy(color = color)
