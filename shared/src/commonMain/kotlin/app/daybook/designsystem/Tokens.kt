package app.daybook.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Daybook design tokens.
 *
 * Every visual decision in the app traces back to this file. Screens never use raw
 * colours, sizes or font sizes: if a value is missing here, add it here first.
 */

/**
 * Colour roles, not colour names. One accent, used only for: today, selection in a
 * focused list, focus rings, checked state and the primary action. Danger is used only
 * for overdue dates and destructive actions.
 */
@Immutable
data class DaybookColors(
    val isDark: Boolean,
    /** Main content surface. */
    val background: Color,
    /** Navigation sidebar; one step away from [background]. */
    val sidebar: Color,
    /** Menus, quick-add, notices: anything floating above content. */
    val elevated: Color,
    /** Hairlines between rows and regions. */
    val separator: Color,
    /** Outlines of interactive controls (text fields, secondary buttons, checkboxes). */
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    /** Selected row in the list that currently has keyboard focus. */
    val accentSubtle: Color,
    val danger: Color,
    /** State layers, drawn over the element's own background. */
    val hover: Color,
    val pressed: Color,
    /** Selected row when its list does not have focus. */
    val selected: Color,
    val scrim: Color,
)

val DarkColors = DaybookColors(
    isDark = true,
    background = Color(0xFF19191A),
    sidebar = Color(0xFF141415),
    elevated = Color(0xFF232325),
    separator = Color(0xFF29292B),
    border = Color(0xFF3A3A3D),
    textPrimary = Color(0xFFE8E8E6),
    textSecondary = Color(0xFF9E9E9B),
    textTertiary = Color(0xFF6B6B69),
    accent = Color(0xFF7E9FE8),
    onAccent = Color(0xFF0F1422),
    accentSubtle = Color(0x2E7E9FE8),
    danger = Color(0xFFE27C69),
    hover = Color(0x0BFFFFFF),
    pressed = Color(0x14FFFFFF),
    selected = Color(0x12FFFFFF),
    scrim = Color(0x66000000),
)

val LightColors = DaybookColors(
    isDark = false,
    background = Color(0xFFFCFCFB),
    sidebar = Color(0xFFF3F3F1),
    elevated = Color(0xFFFFFFFF),
    separator = Color(0xFFEAEAE7),
    border = Color(0xFFD6D6D2),
    textPrimary = Color(0xFF1A1A19),
    textSecondary = Color(0xFF5C5C59),
    textTertiary = Color(0xFF8E8E8A),
    accent = Color(0xFF2F5FC8),
    onAccent = Color(0xFFFFFFFF),
    accentSubtle = Color(0x1F2F5FC8),
    danger = Color(0xFFC2412D),
    hover = Color(0x0A000000),
    pressed = Color(0x12000000),
    selected = Color(0x0F000000),
    scrim = Color(0x33000000),
)

/**
 * A deliberately short type scale. There are no display sizes: the largest text in
 * the app is a screen title at 20sp. Hierarchy comes from weight and colour first.
 */
@Immutable
data class DaybookTypography(
    /** Screen title. One per screen. */
    val title: TextStyle,
    /** Titles inside a screen: dialogs, quick-add, detail headings. */
    val heading: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    /** Section headers. Rendered upper-case by [SectionHeader]. */
    val label: TextStyle,
    /** Metadata, hints, secondary lines. */
    val caption: TextStyle,
    /** Dates, times, counts and shortcuts: tabular figures so columns align. */
    val numeric: TextStyle,
)

fun daybookTypography(family: FontFamily): DaybookTypography {
    val base = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal)
    return DaybookTypography(
        title = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        heading = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        body = base.copy(fontSize = 13.sp, lineHeight = 18.sp),
        bodyStrong = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
        label = base.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
        caption = base.copy(fontSize = 12.sp, lineHeight = 16.sp),
        numeric = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
    )
}

/** 4dp grid with a 2dp half-step for optical adjustments only. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Small radii only. No pills. */
object Radius {
    val small = 4.dp // controls, rows
    val medium = 6.dp // floating surfaces
}

object Stroke {
    val hairline = 1.dp
    val focus = 2.dp
}

/** Component dimensions. Desktop density; touch targets get their own values later. */
object Dimension {
    val rowHeight = 32.dp
    val controlHeight = 28.dp
    val checkbox = 15.dp
    val sidebarWidth = 208.dp
    val contentMaxWidth = 760.dp
    val floatingWidth = 520.dp
    val menuMinWidth = 200.dp
}

/** Durations in ms. Motion is only used to show where something went or came from. */
object Motion {
    const val fast = 100
    const val standard = 160
}

/** Opacity for disabled controls. */
const val DisabledAlpha = 0.38f
