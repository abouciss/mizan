package app.daybook.prototypes.swiss

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.Direction
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.shortName

/** Swiss Information System: a timetable for a student's term. */
object SwissDirection : Direction {
    override val id = "swiss"
    override val name = "Swiss Information System"

    @Composable override fun Today(data: SampleData) = SwissApp(data, Section.Today)
    @Composable override fun Week(data: SampleData) = SwissApp(data, Section.Week)
    @Composable override fun Tasks(data: SampleData) = SwissApp(data, Section.Tasks)
    @Composable override fun Course(data: SampleData, courseId: String) = SwissApp(data, Section.Courses, courseId)
}

enum class Section(val label: String, val built: Boolean = true) {
    Today("Today"), Week("Week"), Tasks("Tasks"), Courses("Courses"), Plan("Plan", false), Settings("Settings", false)
}

/** Root: owns the grid and the section register, so navigation works inside the interactive viewer. */
@Composable
fun SwissApp(data: SampleData, initial: Section, initialCourse: String = "hist") {
    var section by remember { mutableStateOf(initial) }
    var courseId by remember { mutableStateOf(data.courses.firstOrNull { it.id == initialCourse }?.id ?: data.courses.firstOrNull()?.id) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Sw.Paper)) {
        val g = remember(maxWidth, maxHeight) { Grid(maxWidth, maxHeight) }
        CompositionLocalProvider(LocalGrid provides g) {
            Column(Modifier.fillMaxSize().drawBehind {
                // The column guides: the grid is part of the image, faintly.
                for (c in 0 until 12) drawRect(Sw.Guide, Offset(g.x(c).toPx(), 0f), Size(g.col.toPx(), size.height))
            }) {
                Register(data, section) { section = it }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (section) {
                        Section.Today -> if (data.isEmpty) EmptyTodayScreen(data) else TodayScreen(data)
                        Section.Week -> WeekScreen(data)
                        Section.Tasks -> TasksScreen(data)
                        Section.Courses -> if (courseId != null) CourseScreen(data, courseId!!) { courseId = it } else EmptyTodayScreen(data)
                        else -> {}
                    }
                }
            }
        }
    }
}

/**
 * The section register: a timetable header band. Wordmark on columns 1–2, six numbered
 * sections on one column each (3–8), then the clock and term on 9–12. The active section
 * is a black field. A 4px rule closes the band.
 */
@Composable
private fun Register(data: SampleData, active: Section, onSelect: (Section) -> Unit) {
    val g = LocalGrid.current
    val h = if (g.wide) 64.dp else 56.dp
    Column(Modifier.fillMaxWidth().background(Sw.Paper)) {
        Box(Modifier.fillMaxWidth().height(h)) {
            Column(Modifier.cols(g, 0, 2).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                T("Daybook", Ty.s(if (g.wide) 24 else 21, Heavy, track = -0.6f))
                T(data.termName, Ty.Label, color = Sw.Grey1)
            }
            Section.entries.forEachIndexed { i, s ->
                val on = s == active
                Column(
                    Modifier.cols(g, 2 + i, 1).fillMaxHeight()
                        .then(if (on) Modifier.background(Sw.Ink) else Modifier.hoverFill(onClick = if (s.built) ({ onSelect(s) }) else null))
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    T((i + 1).toString().padStart(2, '0'), Ty.s(11, androidx.compose.ui.text.font.FontWeight.Medium, tnum = true), color = if (on) Sw.Paper else Sw.Grey1)
                    T(s.label, Ty.s(if (g.wide) 16 else 14, androidx.compose.ui.text.font.FontWeight.SemiBold, track = -0.2f), color = if (on) Sw.Paper else Sw.Ink)
                }
            }
            // Clock: the present moment as the band's largest figure.
            Row(
                Modifier.cols(g, 8, 4).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(g.span(2)).padding(start = 8.dp)) {
                    T("${data.today.dayOfWeek.shortName} ${data.today.day} ${data.today.month.shortName} ${data.today.year}", Ty.SmallM)
                    ProtoLabel(Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.width(g.gutter))
                Row(Modifier.width(g.span(2)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    T("Week ${data.termWeek}/${data.termWeeks}", Ty.s(12, androidx.compose.ui.text.font.FontWeight.Medium, tnum = true), color = Sw.Grey1)
                    Spacer(Modifier.width(12.dp))
                    T(data.now.time.hhmm(), Ty.fig(if (g.wide) 34 else 28))
                }
            }
        }
        Rule(4.dp, modifier = Modifier.padding(horizontal = g.margin))
    }
}
