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
 * Colour roles, not colour names. The palette is paper and sumi ink with one vermilion
 * accent. Vermilion marks only what matters now: the present time, today, overdue items,
 * focus and the active item. Done, checked and primary states are ink, not accent.
 */
@Immutable
data class DaybookColors(
    val isDark: Boolean,
    /** The paper: main surface everywhere. */
    val background: Color,
    /** Secondary regions beside the main content (index columns, Today's schedule): half a step from [background]. */
    val panel: Color,
    /** Menus, quick-add, notices: anything floating above content. */
    val elevated: Color,
    /** Hairline rules between rows. */
    val separator: Color,
    /** Structural rules: the masthead, section heads, column dividers. */
    val rule: Color,
    /** Outlines of interactive controls (fields, secondary buttons, open checkboxes). */
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** Faint ink for keys and metadata; still readable as text (about 4.5:1 on paper). */
    val textTertiary: Color,
    /** Vermilion. */
    val accent: Color,
    val onAccent: Color,
    /** The deeper sheet a selected row sits on. */
    val accentSubtle: Color,
    /** Overdue and destructive. The same vermilion: in this palette lateness is what "now" is about. */
    val danger: Color,
    /** State layers, drawn over the element's own background. */
    val hover: Color,
    val pressed: Color,
    /** Selected row when its list does not have focus. */
    val selected: Color,
    val scrim: Color,
    /**
     * Course inks: muted, evenly weighted, none of them red, so vermilion stays the
     * only red. Used as small marks, thin rules and flat washes, never for body text.
     */
    val courses: List<Color>,
)

/** Night: the same ledger in pale ink on charcoal paper. */
val DarkColors = DaybookColors(
    isDark = true,
    background = Color(0xFF191816),
    panel = Color(0xFF1D1C19),
    elevated = Color(0xFF25231F),
    separator = Color(0xFF2F2C27),
    rule = Color(0xFF8C8475),
    border = Color(0xFF4A463E),
    textPrimary = Color(0xFFEAE4D7),
    textSecondary = Color(0xFFB5AD9E),
    textTertiary = Color(0xFF8F887A),
    accent = Color(0xFFE2654A),
    onAccent = Color(0xFF191816),
    accentSubtle = Color(0xFF26241F),
    danger = Color(0xFFE2654A),
    hover = Color(0x0AFFF8E8),
    pressed = Color(0x14FFF8E8),
    selected = Color(0xFF23211D),
    scrim = Color(0x80000000),
    courses = listOf(
        Color(0xFF8FA6C6), // indigo
        Color(0xFFC9A06F), // umber
        Color(0xFF93B08B), // pine
        Color(0xFFBB93B1), // plum
        Color(0xFF86B1B3), // slate teal
        Color(0xFFB0AE76), // olive
        Color(0xFFA39FC4), // grey violet
        Color(0xFFABA597), // stone
    ),
)

/** Day: warm paper, sumi ink. */
val LightColors = DaybookColors(
    isDark = false,
    background = Color(0xFFF3EEE3),
    panel = Color(0xFFEFE9DD),
    elevated = Color(0xFFF8F5EE),
    separator = Color(0xFFDDD5C5),
    rule = Color(0xFF2E2B27),
    border = Color(0xFFB9B09F),
    textPrimary = Color(0xFF1E1C19),
    textSecondary = Color(0xFF4A463F),
    textTertiary = Color(0xFF6F685B),
    accent = Color(0xFFC23E26),
    onAccent = Color(0xFFF8F5EE),
    accentSubtle = Color(0xFFE7E0D0),
    danger = Color(0xFFC23E26),
    hover = Color(0x0A2E2410),
    pressed = Color(0x142E2410),
    selected = Color(0xFFEAE3D4),
    scrim = Color(0x40000000),
    courses = listOf(
        Color(0xFF3E5776), // indigo
        Color(0xFF8E6436), // umber
        Color(0xFF4F6A4A), // pine
        Color(0xFF7C5370), // plum
        Color(0xFF3F6B6E), // slate teal
        Color(0xFF6B6A35), // olive
        Color(0xFF5E5A7A), // grey violet
        Color(0xFF6B665C), // stone
    ),
)

/**
 * Two voices. Mincho (serif) carries content: titles, entries, anything you read.
 * Gothic (sans) carries keys and metadata: dates, counts, labels. Mono appears only
 * for section numbers. Sizes are a step larger than the prototype's so the small
 * Gothic stays readable for long sessions.
 */
@Immutable
data class DaybookTypography(
    /** Screen title in the folio header. One per screen. */
    val title: TextStyle,
    /** Titles inside a screen: section heads, dialogs, detail headings. */
    val heading: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    /** Spaced capitals for keys and small headers. Rendered upper-case by its users. */
    val label: TextStyle,
    /** Metadata, hints, secondary lines. */
    val caption: TextStyle,
    /** Dates, times, counts and shortcuts: tabular figures so columns align. */
    val numeric: TextStyle,
    /** Large Mincho figures: the date on Today, a course's name on its page. */
    val display: TextStyle,
    /** Section numbers ("01", "03.2"). */
    val index: TextStyle,
)

fun daybookTypography(serif: FontFamily, sans: FontFamily, mono: FontFamily): DaybookTypography {
    val mincho = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal)
    val gothic = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal)
    return DaybookTypography(
        title = mincho.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
        heading = mincho.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        body = mincho.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodyStrong = mincho.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        label = gothic.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp),
        caption = gothic.copy(fontSize = 12.sp, lineHeight = 16.sp),
        numeric = gothic.copy(fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
        display = mincho.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
        index = TextStyle(fontFamily = mono, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp),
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

/** Square corners: rules and paper, not cards. The small radius only softens floating surfaces. */
object Radius {
    val small = 0.dp // controls, rows
    val medium = 2.dp // floating surfaces
}

object Stroke {
    val hairline = 1.dp
    /** Active item underline, selection rule. */
    val mark = 2.dp
    val focus = 2.dp
}

/** Component dimensions. Desktop density; touch targets get their own values later. */
object Dimension {
    val rowHeight = 32.dp
    val controlHeight = 28.dp
    val checkbox = 14.dp
    /** Height of the masthead register across the top. */
    val mastheadHeight = 52.dp
    /** Below this window width the app takes its phone layout: index at the bottom, one pane at a time. */
    val phoneMaxWidth = 600.dp
    /** The phone's index bar along the bottom. */
    val indexBarHeight = 54.dp
    val contentMaxWidth = 760.dp
    val floatingWidth = 520.dp
    val menuMinWidth = 200.dp
}

/** Durations in ms. Motion is only used to show where something went or came from. */
object Motion {
    const val fast = 100
    const val standard = 160
    /** A completion landing: the tick drawn, the title struck through. */
    const val settle = 260
}

/** Opacity for disabled controls. */
const val DisabledAlpha = 0.38f
