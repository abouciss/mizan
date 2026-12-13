package app.daybook.prototypes.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm

/* The page: a masthead register with the numbered index, an index column, the content, a colophon. */

enum class Section(val no: String, val label: String) {
    Today("01", "Today"), Week("02", "Week"), Tasks("03", "Tasks"),
    Courses("04", "Courses"), Plan("05", "Plan"), Settings("06", "Settings"),
}

@Composable
fun ArchivePage(
    data: SampleData,
    section: Section,
    index: @Composable ColumnScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.Paper)) {
        val compact = maxWidth < 1300.dp
        CompositionLocalProvider(LocalCompact provides compact) {
            val margin = if (compact) 28.dp else 40.dp
            Column(Modifier.fillMaxSize().padding(horizontal = margin)) {
                Masthead(data, section)
                DoubleRule()
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier.width(if (compact) 184.dp else 228.dp).fillMaxHeight()
                            .padding(top = if (compact) 18.dp else 26.dp, end = if (compact) 18.dp else 24.dp, bottom = 14.dp),
                        content = index,
                    )
                    VRule(Ink.Rule)
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .padding(start = if (compact) 22.dp else 30.dp, top = if (compact) 18.dp else 26.dp, bottom = 14.dp),
                        content = content,
                    )
                }
                Colophon(data, section)
            }
        }
    }
}

@Composable
private fun Masthead(data: SampleData, active: Section) {
    val compact = LocalCompact.current
    Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt("Daybook", Type.title(19.sp))
        Spacer(Modifier.width(10.dp))
        Txt(data.termName, Type.meta(Ink.Ink3, 10.5.sp), Modifier.padding(top = 4.dp))
        Spacer(Modifier.width(if (compact) 32.dp else 56.dp))
        Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(if (compact) 20.dp else 30.dp)) {
            Section.entries.forEach { NavItem(it, it == active) }
        }
        Spacer(Modifier.weight(1f))
        // the register: date, term week, and the time in vermilion (the present)
        Txt(
            buildAnnotatedString {
                append(if (compact) data.today.shortDate() else data.today.longDate())
                withStyle(Type.meta(Ink.Ink4).toSpanStyle()) { append("   ·   ") }
                append("Week ${data.termWeek} of ${data.termWeeks}")
                withStyle(Type.meta(Ink.Ink4).toSpanStyle()) { append("   ·   ") }
            },
            Type.meta(Ink.Ink2, 11.sp),
            Modifier.padding(top = 3.dp),
        )
        Txt(data.now.time.hhmm(), Type.metaMedium(Ink.Vermilion, 12.sp), Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun NavItem(section: Section, active: Boolean) {
    val i = interaction {}
    val labelColor = when {
        active -> Ink.Sumi
        i.hovered -> Ink.Sumi
        else -> Ink.Ink2
    }
    Row(
        Modifier.fillMaxHeight().then(i.modifier).drawBehind {
            if (active) drawRect(Ink.Vermilion, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx()))
            else if (i.hovered) drawRect(Ink.Ink2, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(section.no, Type.ref(if (active) Ink.Vermilion else Ink.Ink3, 9.5.sp), Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(6.dp))
        Txt(section.label, if (active) Type.bodyStrong(labelColor, 13.5.sp) else Type.body(labelColor, 13.5.sp))
    }
}

@Composable
private fun Colophon(data: SampleData, section: Section) {
    Row(
        Modifier.fillMaxWidth().height(30.dp).topRule(Ink.RuleStrong),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt("PROTOTYPE", Type.label(Ink.Ink2, 8.5.sp))
        Txt("  ·  sample record, not real data", Type.meta(Ink.Ink3, 10.sp))
        Spacer(Modifier.weight(1f))
        Txt("Daybook  ·  ${data.termName}  ·  folio ${section.no}  ${section.label}", Type.meta(Ink.Ink3, 10.sp))
    }
}

/** The head of every index column: folio numeral, section title, and a short line beneath. */
@Composable
fun FolioHead(section: Section, subtitle: String? = null) {
    val compact = LocalCompact.current
    Txt(section.no, Type.numeral(if (compact) 34.sp else 42.sp))
    Spacer(Modifier.height(4.dp))
    Txt(section.label, Type.title(if (compact) 22.sp else 26.sp))
    if (subtitle != null) {
        Spacer(Modifier.height(2.dp))
        Txt(subtitle, Type.meta(Ink.Ink3, 11.sp))
    }
    Spacer(Modifier.height(if (compact) 14.dp else 20.dp))
    Box(Modifier.width(28.dp).height(1.dp).background(Ink.RuleStrong))
    Spacer(Modifier.height(if (compact) 14.dp else 18.dp))
}
