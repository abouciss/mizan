package app.daybook.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * MIZAN design tokens.
 *
 * Every visual decision in the app traces back to this file. Screens never use raw
 * colours, sizes or font sizes: if a value is missing here, add it here first.
 */

/**
 * Colour roles, not colour names. The palette is paper, ink and one dark sage. The
 * central page ([surface]) sits on a slightly deeper desk ([background]) that also
 * carries the navigation and the margins beside the page, so the page is what the eye
 * settles on. Sage marks what is active: the open section, the selection, focus,
 * progress, the present time. Everything else stays in ink.
 */
@Immutable
data class MizanColors(
    val isDark: Boolean,
    /** The desk: the window, the navigation column, and the margins beside the page. */
    val background: Color,
    /** The page: the main content of every screen. */
    val surface: Color,
    /** Secondary regions beside the main content (Today's schedule, index columns): the desk again. */
    val panel: Color,
    /** Menus, quick-add, notices: anything floating above content. */
    val elevated: Color,
    /** Fine rules between rows. */
    val separator: Color,
    /** Structural rules: under headers and section heads, between columns. */
    val rule: Color,
    /** Outlines of interactive controls (fields, secondary buttons). */
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** Hints, placeholders and the least important metadata. */
    val textTertiary: Color,
    /** Sage. */
    val accent: Color,
    val onAccent: Color,
    /** A faint wash of sage: the sheet a selected row or the open section sits on. */
    val accentSubtle: Color,
    /** Overdue and destructive: a muted clay, never loud. */
    val danger: Color,
    /** State layers, drawn over the element's own background. */
    val hover: Color,
    val pressed: Color,
    /** Selected row when its list does not have focus. */
    val selected: Color,
    val scrim: Color,
    /** The mark's ground: the same dark sage in both themes, so the Meem never changes. */
    val brand: Color,
    /** The Meem itself: warm ivory. */
    val onBrand: Color,
    /**
     * Course inks: earth and mineral tones, evenly weighted and set apart from the sage
     * and from [danger]. Used as small marks, thin rules and flat washes, never for body text.
     */
    val courses: List<Color>,
)

/** A quiet, warm room at night. */
val DarkColors = MizanColors(
    isDark = true,
    background = Color(0xFF20231F),
    surface = Color(0xFF262A24),
    panel = Color(0xFF20231F),
    elevated = Color(0xFF32372F),
    separator = Color(0xFF353A32),
    rule = Color(0xFF4A5045),
    border = Color(0xFF50564A),
    textPrimary = Color(0xFFE9E6DC),
    textSecondary = Color(0xFFA5A69A),
    textTertiary = Color(0xFF85877C),
    accent = Color(0xFF89977D),
    onAccent = Color(0xFF20231F),
    accentSubtle = Color(0xFF30362D),
    danger = Color(0xFFCB8A70),
    hover = Color(0x0AE9E6DC),
    pressed = Color(0x14E9E6DC),
    selected = Color(0xFF2E332B),
    scrim = Color(0x99000000),
    brand = Color(0xFF53634D),
    onBrand = Color(0xFFF1EFE6),
    courses = listOf(
        Color(0xFF8AA8B0), // river
        Color(0xFFC9A46B), // ochre
        Color(0xFFB08FA6), // fig
        Color(0xFF93A2C2), // slate
        Color(0xFFC29A86), // clay rose
        Color(0xFFA9AE74), // olive
        Color(0xFF7FB0A0), // verdigris
        Color(0xFFB1A994), // stone
    ),
)

/** A paper workspace by day. */
val LightColors = MizanColors(
    isDark = false,
    background = Color(0xFFEAE7DE),
    surface = Color(0xFFF3F0E8),
    panel = Color(0xFFEAE7DE),
    elevated = Color(0xFFF6F4EE),
    separator = Color(0xFFDDD9CE),
    rule = Color(0xFFC9C4B7),
    border = Color(0xFFC2BDB0),
    textPrimary = Color(0xFF292B25),
    textSecondary = Color(0xFF6B6C62),
    textTertiary = Color(0xFF8A8A7F),
    accent = Color(0xFF53634D),
    onAccent = Color(0xFFF1EFE6),
    accentSubtle = Color(0xFFE2E2D6),
    danger = Color(0xFF9E4F37),
    hover = Color(0x0A292B25),
    pressed = Color(0x14292B25),
    selected = Color(0xFFE6E3D9),
    scrim = Color(0x47292B25),
    brand = Color(0xFF53634D),
    onBrand = Color(0xFFF1EFE6),
    courses = listOf(
        Color(0xFF3E6570), // river
        Color(0xFF946C2F), // ochre
        Color(0xFF74506A), // fig
        Color(0xFF4A5D80), // slate
        Color(0xFF94604D), // clay rose
        Color(0xFF6A6F33), // olive
        Color(0xFF2F6E5E), // verdigris
        Color(0xFF6E6858), // stone
    ),
)

/**
 * Three voices. Cormorant Garamond (serif) sets what you read as a heading: page titles,
 * the date, section heads, the greeting. IBM Plex Sans sets everything you work with:
 * entries, fields, buttons, labels. IBM Plex Mono sets times, dates, counts and
 * shortcuts, so figures align in columns. Amiri sets the Arabic name, nowhere else.
 */
@Immutable
data class MizanTypography(
    /** Page title. One per screen. */
    val title: TextStyle,
    /** Titles inside a screen: section heads, dialogs, detail headings. */
    val heading: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    /** Spaced capitals for keys and small headers. Rendered upper-case by its users. */
    val label: TextStyle,
    /** Metadata, hints, secondary lines. */
    val caption: TextStyle,
    /** Dates, times, counts and shortcuts in mono, so columns align. */
    val numeric: TextStyle,
    /** Large serif: the day in the journal, a course's name on its page, key figures. */
    val display: TextStyle,
    /** Small mono figures set in a margin ("01", "W51"). */
    val index: TextStyle,
    /** Italic serif for asides: the greeting, notes in a margin, the motto. */
    val annotation: TextStyle,
    /** Arabic, for the name ميزان. */
    val arabic: TextStyle,
)

fun mizanTypography(serif: FontFamily, sans: FontFamily, mono: FontFamily, arabic: FontFamily): MizanTypography {
    val garamond = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium)
    val plex = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal)
    val plexMono = TextStyle(fontFamily = mono, fontWeight = FontWeight.Normal)
    return MizanTypography(
        title = garamond.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        heading = garamond.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        body = plex.copy(fontSize = 13.5.sp, lineHeight = 20.sp),
        bodyStrong = plex.copy(fontSize = 13.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        label = plex.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.1.sp),
        caption = plex.copy(fontSize = 12.sp, lineHeight = 16.sp),
        numeric = plexMono.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
        display = garamond.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp),
        index = plexMono.copy(fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp),
        annotation = TextStyle(fontFamily = serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp),
        arabic = TextStyle(fontFamily = arabic, fontSize = 18.sp, lineHeight = 28.sp),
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

/** One small radius for everything you touch, a slightly larger one for what floats. Never pills. */
object Radius {
    val small = 3.dp // controls, selected rows, marks
    val medium = 6.dp // floating surfaces
}

object Stroke {
    val hairline = 1.dp
    /** Active item underline, selection rule. */
    val mark = 2.dp
    val focus = 2.dp
}

/** Component dimensions at desktop density; [LocalTouch] gives rows and checkboxes their touch sizes. */
object Dimension {
    val rowHeight = 32.dp
    /** A row on a touch screen: Apple's 44pt minimum target. */
    val touchRowHeight = 44.dp
    val controlHeight = 28.dp
    val checkbox = 14.dp
    val touchCheckbox = 18.dp
    /** The navigation column on the desktop. */
    val sidebarWidth = 220.dp
    val compactSidebarWidth = 168.dp
    /** Below this window width the app takes its phone layout: the journal, one pane at a time, the bar at the bottom. */
    val phoneMaxWidth = 600.dp
    /** The phone's navigation bar along the bottom. */
    val tabBarHeight = 56.dp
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

/**
 * True on a touch screen (the phone layout): rows grow to [Dimension.touchRowHeight] and
 * checkboxes to [Dimension.touchCheckbox].
 */
val LocalTouch = staticCompositionLocalOf { false }

/** Opacity for disabled controls. */
const val DisabledAlpha = 0.38f
