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
import app.daybook.resources.Res
import app.daybook.resources.inter_medium
import app.daybook.resources.inter_regular
import app.daybook.resources.inter_semibold
import org.jetbrains.compose.resources.Font

private val LocalColors = staticCompositionLocalOf { DarkColors }
private val LocalTypography = staticCompositionLocalOf<DaybookTypography> { error("DaybookTheme missing") }

/** Colour for text and glyphs when a component doesn't set one explicitly. */
val LocalContentColor = compositionLocalOf { Color.Unspecified }

/** Access point for tokens that depend on the theme: `Daybook.colors.accent`. */
object Daybook {
    val colors: DaybookColors
        @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: DaybookTypography
        @Composable @ReadOnlyComposable get() = LocalTypography.current
}

@Composable
fun DaybookTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    val family = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semibold, FontWeight.SemiBold),
    )
    val typography = remember(family) { daybookTypography(family) }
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
