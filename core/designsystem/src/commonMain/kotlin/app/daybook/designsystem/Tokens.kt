package app.daybook.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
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
 * Colour roles, not colour names. The palette is paper, ink and one dark sage. Sage marks
 * what is active: the open section, the selection, focus, progress, the present time.
 * Everything else stays in ink.
 *
 * Surfaces come in four levels, each a clear step from the one below it, so content comes
 * forward and the canvas recedes. In the dark theme the canvas is the darkest thing on
 * screen and every step up is lighter:
 *
 * - Level 0, [background]: the canvas. The phone's screens and its sheets, the desktop's desk.
 *   ([surface] is the desktop's page, a half step up, where its main content sits.)
 * - Level 1, [card]: content lifted off the canvas. Grouped rows, the capture line, a course.
 * - Level 2, [accentSubtle] and [selected]: inside or beside level 1. Secondary buttons, a selected row.
 * - Level 3, [dock] and [elevated]: what floats or is being worked. The dock, menus, notices,
 *   the chosen segment of a control, which sits in a [track].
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
    /**
     * On a phone, a soft sheet of paper lifted off the page: grouped rows, the capture
     * line, a course's entry. Never nested, never shadowed.
     */
    val card: Color,
    /** The floating navigation dock and the sheets that rise from the bottom of a phone. */
    val dock: Color,
    /** The groove a segmented control's options sit in; its chosen option is [dock]. */
    val track: Color,
    /** The Meem itself: warm ivory. */
    val onBrand: Color,
    /**
     * Course inks: earth and mineral tones, evenly weighted and set apart from the sage
     * and from [danger]. Used as small marks, thin rules and flat washes, never for body text.
     */
    val courses: List<Color>,
)

/**
 * A quiet, warm room at night. The canvas is a deep, slightly cool sage-black, never pure
 * black; each surface above it is a visible step lighter and a touch warmer.
 */
val DarkColors = MizanColors(
    isDark = true,
    background = Color(0xFF161A16),
    surface = Color(0xFF1D221C),
    panel = Color(0xFF161A16),
    elevated = Color(0xFF353D32),
    separator = Color(0xFF333A31),
    rule = Color(0xFF41493D),
    border = Color(0xFF4C5546),
    textPrimary = Color(0xFFE9E6DC),
    textSecondary = Color(0xFFA5A69A),
    textTertiary = Color(0xFF888B7F),
    accent = Color(0xFF89977D),
    onAccent = Color(0xFF161A16),
    accentSubtle = Color(0xFF2D342B),
    danger = Color(0xFFCB8A70),
    hover = Color(0x0AE9E6DC),
    pressed = Color(0x14E9E6DC),
    selected = Color(0xFF2A3128),
    scrim = Color(0xA6000000),
    brand = Color(0xFF53634D),
    onBrand = Color(0xFFF1EFE6),
    card = Color(0xFF242A23),
    dock = Color(0xFF353D32),
    track = Color(0xFF242A23),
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
    card = Color(0xFFF8F6F0),
    dock = Color(0xFFFBFAF6),
    track = Color(0xFFE2DFD5),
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
 * The type system: every text style in MIZAN, by role. Screens name a role and never set
 * a family, size, weight or spacing of their own; to change how something reads, change
 * its role here, and it changes everywhere. [mizanTypography] is the desktop's scale and
 * [mizanTouchTypography] the phone's: the same roles and voices, sized for the distance.
 *
 * Three voices, each with one job:
 *
 * - **Cormorant Garamond** (serif) is MIZAN's personality: page titles, section heads, the
 *   greeting, short asides. Medium and SemiBold, and always upright: it has no italic here,
 *   and nothing asks for one.
 * - **IBM Plex Sans** is for work: what you read in a list, what you type, buttons, labels,
 *   navigation. Regular and Medium.
 * - **IBM Plex Mono** gives structure to figures: times, dates, counts, durations, so they
 *   line up. Regular only, used sparingly; emphasis is colour, never weight.
 *
 * **Amiri**, a Naskh, sets Arabic (the name ميزان), shaped as Arabic, nowhere else.
 *
 * No style may be synthesised: each turns [FontSynthesis] off, so a weight or slant the
 * font doesn't have falls back to a real one instead of being faked.
 */
@Immutable
data class MizanTypography(
    /** Screen title: Today's day, Tasks, Calendar, Courses, Plan, a course's name. One per screen. */
    val title: TextStyle,
    /** Section title: section heads, a day in a list, sheet and dialog titles. */
    val heading: TextStyle,
    /** The greeting at the head of the day: upright serif, between a title and a heading. */
    val greeting: TextStyle,
    /** A short aside in the serif: empty states, the motto. Upright, quieter than a heading. */
    val annotation: TextStyle,
    /** Reading text: task titles in lists, descriptions, rows, settings. */
    val body: TextStyle,
    val bodyStrong: TextStyle,
    /** Writing: a title being entered or edited (a task, an event, a course), a note. */
    val entry: TextStyle,
    /** Controls: button, chip, segment, tab and dock labels. */
    val control: TextStyle,
    /** Spaced capitals for keys and small headers. Rendered upper-case by its users. */
    val label: TextStyle,
    /** Metadata, hints, secondary lines. */
    val caption: TextStyle,
    /** A caption that leads its line: an event's title in the calendar grid. */
    val captionStrong: TextStyle,
    /** Timestamps and figures in mono (dates, times, counts, durations), so columns align. */
    val numeric: TextStyle,
    /** Small mono figures set in a margin ("01", "W51"). */
    val index: TextStyle,
    /** Arabic, for the name ميزان. */
    val arabic: TextStyle,
)

/** The faces, and the rule that none of them is ever faked. */
private class Voices(serif: FontFamily, sans: FontFamily, mono: FontFamily, arabic: FontFamily) {
    val garamond = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium, fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None)
    val plex = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None)
    val plexMono = TextStyle(fontFamily = mono, fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None)
    val amiri = TextStyle(fontFamily = arabic, fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None)
}

fun mizanTypography(serif: FontFamily, sans: FontFamily, mono: FontFamily, arabic: FontFamily): MizanTypography = with(Voices(serif, sans, mono, arabic)) {
    MizanTypography(
        title = garamond.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        heading = garamond.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        greeting = garamond.copy(fontSize = 21.sp, lineHeight = 26.sp),
        annotation = garamond.copy(fontSize = 16.sp, lineHeight = 21.sp),
        body = plex.copy(fontSize = 13.5.sp, lineHeight = 20.sp),
        bodyStrong = plex.copy(fontSize = 13.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        entry = plex.copy(fontSize = 15.sp, lineHeight = 22.sp),
        control = plex.copy(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
        label = plex.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.1.sp),
        caption = plex.copy(fontSize = 12.sp, lineHeight = 16.sp),
        captionStrong = plex.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
        numeric = plexMono.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
        index = plexMono.copy(fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp),
        arabic = amiri.copy(fontSize = 18.sp, lineHeight = 28.sp),
    )
}

/**
 * The same roles at a phone's reading distance: body at iOS's 16, a title that carries a
 * page without filling it, figures large enough to read at a glance. Not the desktop scale
 * enlarged evenly: the serif grows most, so the phone reads as a journal rather than a form.
 */
fun mizanTouchTypography(serif: FontFamily, sans: FontFamily, mono: FontFamily, arabic: FontFamily): MizanTypography = with(Voices(serif, sans, mono, arabic)) {
    MizanTypography(
        title = garamond.copy(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        heading = garamond.copy(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
        greeting = garamond.copy(fontSize = 26.sp, lineHeight = 31.sp),
        annotation = garamond.copy(fontSize = 19.sp, lineHeight = 24.sp),
        body = plex.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodyStrong = plex.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        entry = plex.copy(fontSize = 17.sp, lineHeight = 24.sp),
        control = plex.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
        label = plex.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp),
        caption = plex.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
        captionStrong = plex.copy(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
        numeric = plexMono.copy(fontSize = 13.sp, lineHeight = 18.sp),
        index = plexMono.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
        arabic = amiri.copy(fontSize = 20.sp, lineHeight = 30.sp),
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

/**
 * The desktop keeps one small radius for what you click and a slightly larger one for
 * what floats. A phone is held, so its shapes soften: cards and fields round at [large],
 * sheets at [sheet], and the dock and its buttons are whole capsules ([pill]).
 */
object Radius {
    val small = 3.dp // controls, selected rows, marks (desktop)
    val medium = 6.dp // floating surfaces (desktop)
    /** Cards, fields and buttons on a phone. */
    val large = 16.dp
    /** The top corners of a sheet rising from the bottom of a phone. */
    val sheet = 28.dp
    /** Capsules: the dock, its selection, chips and round buttons. */
    val pill = 999.dp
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
    val touchCheckbox = 24.dp
    /** The navigation column on the desktop. */
    val sidebarWidth = 220.dp
    val compactSidebarWidth = 168.dp
    /** Below this window width the app takes its phone layout: the journal, one pane at a time, the bar at the bottom. */
    val phoneMaxWidth = 600.dp
    /** The phone's floating dock: its height, and its distance in from the screen's sides. */
    val dockHeight = 64.dp
    val dockInset = 16.dp
    /** A phone's comfortable target for a primary action (a button, a field). */
    val touchControlHeight = 50.dp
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
    /** A sheet rising, a page sliding in on a phone. */
    const val sheet = 320
}

/**
 * True on a touch screen (the phone layout). Components take their phone form: rows grow
 * to [Dimension.touchRowHeight], controls round into capsules, menus become sheets, and
 * keyboard shortcuts are never shown. Set with [ProvideTouch], which also swaps in the
 * phone's type scale.
 */
val LocalTouch = staticCompositionLocalOf { false }

/** Opacity for disabled controls. */
const val DisabledAlpha = 0.38f
