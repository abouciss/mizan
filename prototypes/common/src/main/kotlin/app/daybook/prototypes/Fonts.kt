package app.daybook.prototypes

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

/**
 * Typefaces for the four directions: Latin subsets of open-licence (OFL) Google Fonts,
 * bundled under resources/fonts.
 */
object PrototypeFonts {
    private fun f(file: String, weight: FontWeight, style: FontStyle = FontStyle.Normal) =
        Font("fonts/$file.ttf", weight, style)

    /** Japanese Archive: Mincho serif for text and titles. */
    val ShipporiMincho = FontFamily(f("shippori_regular", FontWeight.Normal), f("shippori_semibold", FontWeight.SemiBold))
    /** Japanese Archive: quiet gothic for labels and metadata. */
    val ZenKakuGothic = FontFamily(f("zenkaku_regular", FontWeight.Normal), f("zenkaku_medium", FontWeight.Medium))

    /** Swiss: grotesk for everything, from captions to large figures. */
    val Archivo = FontFamily(
        f("archivo_regular", FontWeight.Normal),
        f("archivo_medium", FontWeight.Medium),
        f("archivo_semibold", FontWeight.SemiBold),
        f("archivo_extrabold", FontWeight.ExtraBold),
    )

    /** Quiet Academic: book serif with a true italic. */
    val EBGaramond = FontFamily(
        f("garamond_regular", FontWeight.Normal),
        f("garamond_italic", FontWeight.Normal, FontStyle.Italic),
        f("garamond_medium", FontWeight.Medium),
        f("garamond_semibold", FontWeight.SemiBold),
    )

    /** Modern Observatory: geometric sans. */
    val Jost = FontFamily(f("jost_light", FontWeight.Light), f("jost_regular", FontWeight.Normal), f("jost_medium", FontWeight.Medium))
    /** Modern Observatory: technical annotation. */
    val PlexMono = FontFamily(f("plexmono_regular", FontWeight.Normal), f("plexmono_medium", FontWeight.Medium))
}
