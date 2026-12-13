package app.daybook.prototypes.academic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm

enum class Dest(val label: String) { Today("Today"), Week("Week"), Tasks("Tasks"), Courses("Courses"), Plan("Plan"), Settings("Settings") }

/**
 * The whole window: a green cloth spine carrying the contents, and the page. Navigation
 * inside the prototype works (Plan and Settings are listed but not drawn).
 */
@Composable
fun AcademicApp(data: SampleData, initial: Dest, initialCourse: String? = null) {
    var dest by remember(initial) { mutableStateOf(initial) }
    var course by remember(initial, initialCourse) { mutableStateOf(initialCourse ?: data.courses.firstOrNull()?.id) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Ac.Paper)) {
        val compact = maxWidth < 1300.dp || maxHeight < 820.dp
        CompositionLocalProvider(LocalCompact provides compact) {
            Row(Modifier.fillMaxSize()) {
                Spine(data, dest, if (dest == Dest.Courses) course else null,
                    onGo = { if (it != Dest.Plan && it != Dest.Settings) dest = it },
                    onCourse = { course = it; dest = Dest.Courses })
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    RunningHead(data, dest, course)
                    val h = if (compact) 36.dp else 52.dp
                    Box(Modifier.weight(1f).fillMaxWidth().padding(start = h, end = if (compact) 30.dp else 44.dp, top = if (compact) 18.dp else 26.dp, bottom = if (compact) 16.dp else 24.dp)) {
                        when (dest) {
                            Dest.Today -> if (data.isEmpty) EmptyTodayPage(data, onGo = { dest = it }) else TodayPage(data, onGo = { dest = it })
                            Dest.Week -> WeekPage(data)
                            Dest.Tasks -> TasksPage(data)
                            Dest.Courses -> CoursePage(data, course ?: "", onCourse = { course = it })
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Spine(data: SampleData, active: Dest, activeCourse: String?, onGo: (Dest) -> Unit, onCourse: (String) -> Unit) {
    val compact = LocalCompact.current
    val pad = if (compact) 18.dp else 24.dp
    Column(Modifier.width(if (compact) 184.dp else 216.dp).fillMaxHeight().background(Ac.Green).zIndex(1f)) {
        Column(Modifier.padding(start = pad, end = pad, top = if (compact) 22.dp else 30.dp)) {
            Txt("Daybook", T.display(compact).copy(fontSize = if (compact) 27.sp else 30.sp, lineHeight = 32.sp, fontStyle = FontStyle.Italic, color = Ac.Vellum))
            VSpace(2.dp)
            Txt("A record of ${data.termName.lowercase().replaceFirstChar { it.uppercase() }}", T.meta(compact).c(Ac.VellumDim))
            VSpace(if (compact) 26.dp else 40.dp)
            Txt("Contents", T.caps(11.sp, Ac.VellumDim))
            VSpace(8.dp)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ac.SpineRule))
        }
        VSpace(6.dp)
        val open = data.openTasks.size
        Dest.entries.forEachIndexed { i, d ->
            val count = when (d) {
                Dest.Tasks -> if (open > 0) open.toString() else null
                else -> null
            }
            SpineEntry(roman(i + 1), d.label, count, active == d && (d != Dest.Courses || activeCourse == null), pad) { onGo(d) }
            if (d == Dest.Courses) {
                if (data.courses.isEmpty()) {
                    Txt("none yet", T.meta(compact).c(Ac.VellumDim), Modifier.padding(start = pad + 30.dp, bottom = 6.dp))
                }
                data.courses.forEach { c ->
                    SpineCourse(c.code, Ac.cloth(c.colorIndex), active == Dest.Courses && activeCourse == c.id, pad) { onCourse(c.id) }
                }
                VSpace(4.dp)
            }
        }
        Spacer(Modifier.weight(1f))
        Column(Modifier.padding(start = pad, end = pad, bottom = if (compact) 16.dp else 22.dp)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ac.SpineRule))
            VSpace(8.dp)
            Txt("Prototype", T.caps(10.5.sp, Ac.VellumDim))
            Txt("set with sample data", T.meta(compact).c(Ac.VellumDim).copy(fontSize = 13.sp))
        }
    }
}

/** The active entry carries a burgundy ribbon that crosses the spine edge onto the page. */
@Composable
private fun SpineEntry(numeral: String, label: String, count: String?, active: Boolean, pad: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val compact = LocalCompact.current
    val (src, hovered) = rememberHover()
    Box(Modifier.fillMaxWidth().height(if (compact) 32.dp else 36.dp).press(src, onClick)) {
        Row(Modifier.fillMaxSize().padding(start = pad, end = pad), verticalAlignment = Alignment.CenterVertically) {
            Txt(numeral, T.meta(compact).c(if (active) Ac.Vellum else Ac.VellumDim).copy(fontSize = 14.sp), Modifier.width(30.dp))
            Txt(label, T.body(compact).copy(
                fontSize = if (compact) 17.sp else 18.sp,
                color = if (active || hovered) Ac.Vellum else Ac.Vellum.copy(alpha = 0.78f),
                fontStyle = if (active) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (hovered && !active) TextDecoration.Underline else null,
            ), Modifier.weight(1f))
            if (count != null) Txt(count, T.figure(compact).c(Ac.VellumDim), Modifier.width(32.dp), )
        }
        if (active) Ribbon()
    }
}

@Composable
private fun SpineCourse(code: String, cloth: androidx.compose.ui.graphics.Color, active: Boolean, pad: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val compact = LocalCompact.current
    val (src, hovered) = rememberHover()
    Box(Modifier.fillMaxWidth().height(if (compact) 25.dp else 27.dp).press(src, onClick)) {
        Row(Modifier.fillMaxSize().padding(start = pad + 30.dp, end = pad), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(7.dp).height(12.dp).background(cloth))
            HSpace(9.dp)
            Txt(code, T.figure(compact).copy(
                fontSize = if (compact) 14.5.sp else 15.sp,
                color = if (active || hovered) Ac.Vellum else Ac.VellumDim,
                fontStyle = if (active) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (hovered && !active) TextDecoration.Underline else null,
            ))
        }
        if (active) Ribbon()
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Ribbon() {
    Box(Modifier.align(Alignment.CenterEnd).offset(x = 5.dp).width(5.dp).fillMaxHeight().padding(vertical = 3.dp).background(Ac.Burgundy))
}

@Composable
private fun RunningHead(data: SampleData, dest: Dest, courseId: String?) {
    val compact = LocalCompact.current
    val h = if (compact) 36.dp else 52.dp
    val chapter = when (dest) {
        Dest.Today -> "The day"
        Dest.Week -> "The week"
        Dest.Tasks -> "Tasks in hand"
        Dest.Courses -> data.course(courseId)?.name ?: "Courses"
        else -> dest.label
    }
    Column(Modifier.fillMaxWidth().padding(start = h, end = if (compact) 30.dp else 44.dp)) {
        Row(Modifier.fillMaxWidth().height(if (compact) 38.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Txt(data.termName, T.caps(11.5.sp, Ac.Ink2))
                HSpace(10.dp)
                Txt("week ${data.termWeek} of ${data.termWeeks}", T.meta(compact).tnum())
            }
            Txt(chapter, T.meta(compact).c(Ac.Ink).copy(textAlign = TextAlign.Center), Modifier.weight(1f))
            Txt("${data.today.mediumName()} ${data.today.year}, ${data.now.time.hhmm()}", T.figure(compact).copy(textAlign = TextAlign.End), Modifier.weight(1f))
        }
        HRule(Ac.RuleStrong)
    }
}

