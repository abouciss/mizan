package app.daybook.designsystem

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.daybook.designsystem.resources.Res
import androidx.compose.ui.text.font.FontStyle
import app.daybook.designsystem.resources.arabic_regular
import app.daybook.designsystem.resources.mono_regular
import app.daybook.designsystem.resources.sans_medium
import app.daybook.designsystem.resources.sans_regular
import app.daybook.designsystem.resources.serif_italic
import app.daybook.designsystem.resources.serif_medium
import app.daybook.designsystem.resources.serif_semibold
import org.jetbrains.compose.resources.Font

private val LocalColors = staticCompositionLocalOf { DarkColors }
private val LocalTypography = staticCompositionLocalOf<MizanTypography> { error("MizanTheme missing") }

/** Colour for text and glyphs when a component doesn't set one explicitly. */
val LocalContentColor = compositionLocalOf { Color.Unspecified }

/** Access point for tokens that depend on the theme: `Mizan.colors.accent`. */
object Mizan {
    val colors: MizanColors
        @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: MizanTypography
        @Composable @ReadOnlyComposable get() = LocalTypography.current
}

@Composable
fun MizanTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    // Cormorant Garamond, IBM Plex Sans and Mono, Amiri (SIL OFL; see licenses/), subset
    // to the characters the app uses. The Plex subsets are renamed as the licence asks.
    val serif = FontFamily(
        Font(Res.font.serif_medium, FontWeight.Medium),
        Font(Res.font.serif_semibold, FontWeight.SemiBold),
        Font(Res.font.serif_italic, FontWeight.Medium, FontStyle.Italic),
    )
    val sans = FontFamily(
        Font(Res.font.sans_regular, FontWeight.Normal),
        Font(Res.font.sans_medium, FontWeight.Medium),
    )
    val mono = FontFamily(Font(Res.font.mono_regular, FontWeight.Normal))
    val arabic = FontFamily(Font(Res.font.arabic_regular, FontWeight.Normal))
    val typography = remember(serif, sans, mono, arabic) { mizanTypography(serif, sans, mono, arabic) }
    val indication = remember(colors) { StateLayerIndication(colors.hover, colors.pressed, colors.accent) }
    val selection = remember(colors) { TextSelectionColors(handleColor = colors.accent, backgroundColor = colors.accent.copy(alpha = 0.32f)) }

    CompositionLocalProvider(
        LocalColors provides colors,
        LocalTypography provides typography,
        LocalContentColor provides colors.textPrimary,
        LocalIndication provides indication,
        LocalTextSelectionColors provides selection,
        content = content,
    )
}
