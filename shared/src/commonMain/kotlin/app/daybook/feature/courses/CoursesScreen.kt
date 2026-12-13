package app.daybook.feature.courses

import app.daybook.designsystem.ButtonStyle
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Button
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.LocalFolio
import androidx.compose.runtime.CompositionLocalProvider
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.courseColor
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.formatDue
import app.daybook.domain.formatDueRelative
import app.daybook.domain.isOverdueAt
import kotlinx.datetime.LocalDateTime
import app.daybook.domain.formatDuration
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.feature.tasks.ActionNoticeHost
import kotlinx.datetime.LocalDate
import org.koin.compose.viewmodel.koinViewModel

private val ListWidth = 240.dp
private val CompactListWidth = 180.dp
private val CompactWidth = 760.dp
private val LabelColumn = 120.dp

/**
 * Courses: the list on the left, the selected course's page on the right. A course
 * page gathers what the rest of the app files under the course: when it meets, its
 * coursework with the study logged against each piece, its open tasks, and the study
 * logged week by week.
 */
@Composable
fun CoursesScreen(viewModel: CoursesViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A narrow window gives the course page most of the room.
        val compact = maxWidth < CompactWidth
        // A phone shows one at a time: the list, then the course you open, with a way back.
        val phone = maxWidth < Dimension.phoneMaxWidth
        var pageOpen by rememberSaveable { mutableStateOf(false) }
        val open = { id: String -> viewModel.select(id); pageOpen = true }
        if (phone) {
            val detail = state.detail
            when {
                state.courses.valueOrNull?.isEmpty() == true -> FirstCourseCard(viewModel)
                pageOpen && detail != null -> Column(Modifier.fillMaxSize()) {
                    Button("‹ Courses", onClick = { pageOpen = false }, modifier = Modifier.padding(start = Spacing.s, top = Spacing.xs))
                    AsyncContent(detail, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { CoursePage(it, state.now, compact = true, viewModel) }
                }
                else -> CourseList(state, viewModel, Modifier.fillMaxSize(), onOpen = open, onAdded = { pageOpen = true })
            }
            ActionNoticeHost(state.notice, viewModel.interactions)
            return@BoxWithConstraints
        }
        Row(Modifier.fillMaxSize()) {
            CourseList(state, viewModel, Modifier.width(if (compact) CompactListWidth else ListWidth).fillMaxHeight(), onOpen = viewModel::select)
            VerticalHairline()
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (val detail = state.detail) {
                    null -> if (state.courses.valueOrNull?.isEmpty() == true) FirstCourseCard(viewModel)
                    else -> AsyncContent(detail, onRetry = viewModel::retry, modifier = Modifier.fillMaxSize()) { CoursePage(it, state.now, compact, viewModel) }
                }
            }
        }
        ActionNoticeHost(state.notice, viewModel.interactions)
    }
}

@Composable
private fun CourseList(
    state: CoursesUiState,
    viewModel: CoursesViewModel,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    onAdded: () -> Unit = {},
) {
    var adding by remember { mutableStateOf(TextFieldValue("")) }
    Column(modifier.padding(horizontal = Spacing.s)) {
        Box(Modifier.padding(start = Spacing.s, end = Spacing.s)) { ScreenHeader("Courses", subtitle = countLabel(state)) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            state.active.forEach { CourseItem(it, state.selectedId == it.id, state.nextDue[it.id]) { onOpen(it.id) } }
            if (state.archived.isNotEmpty()) {
                SectionHeader("Archived", inset = false, modifier = Modifier.padding(top = Spacing.m))
                state.archived.forEach { CourseItem(it, state.selectedId == it.id, null) { onOpen(it.id) } }
            }
        }
        Hairline()
        ListRow {
            TextField(
                value = adding,
                onValueChange = { adding = it },
                placeholder = "Add a course…",
                bare = true,
                onSubmit = { if (viewModel.add(adding.text)) { adding = TextFieldValue(""); onAdded() } },
                onCancel = { adding = TextFieldValue("") },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(Spacing.s))
    }
}

private fun countLabel(state: CoursesUiState): String? {
    val active = state.active.size
    if (active == 0 && state.archived.isEmpty()) return null
    return if (active == 1) "1 active" else "$active active"
}

@Composable
private fun CourseItem(course: Course, selected: Boolean, nextDue: String?, onClick: () -> Unit) {
    val colors = Daybook.colors
    ListRow(
        selected = selected,
        onClick = onClick,
        leading = { CourseMark(course.id) },
        trailing = { course.code?.let { Text(it, style = Daybook.type.caption, color = colors.textTertiary) } },
    ) {
        Column(Modifier.padding(vertical = Spacing.xxs)) {
            Text(course.name, color = if (course.archived) colors.textSecondary else colors.textPrimary)
            // The next thing due, so the list doubles as a look at what's coming.
            nextDue?.let {
                Text(it, style = Daybook.type.caption, color = if ("overdue" in it) colors.danger else colors.textTertiary)
            }
        }
    }
}

@Composable
private fun CoursePage(detail: CourseDetail, now: LocalDateTime, compact: Boolean, viewModel: CoursesViewModel) {
    val today = now.date
    val course = detail.course
    val colors = Daybook.colors
    Column(
        Modifier
            .widthIn(max = Dimension.contentMaxWidth)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = if (compact) Spacing.l else Spacing.xl, end = if (compact) Spacing.l else Spacing.xl, bottom = Spacing.xxl),
    ) {
        // The page belongs to the Courses folio, whose number the list's header already shows.
        CompositionLocalProvider(LocalFolio provides null) { ScreenHeader(
            course.name,
            subtitle = listOfNotNull(course.code, course.instructor, "Archived".takeIf { course.archived }).joinToString(" · ").ifEmpty { null },
            trailing = {
                Button(if (course.archived) "Restore" else "Archive", onClick = { viewModel.setArchived(course, !course.archived) }, color = colors.textSecondary)
            },
        ) }
        Hairline()

        SectionHeader("Schedule", inset = false, modifier = Modifier.padding(top = Spacing.s))
        if (detail.meetings.isEmpty()) {
            Quiet("No classes yet. Add them on the Calendar and choose this course.")
        } else {
            detail.meetings.forEach { m ->
                InfoRow(m.days) {
                    Text(m.time, Modifier.width(96.dp), style = Daybook.type.numeric, color = colors.textPrimary)
                    Text(listOfNotNull(m.kind.label.takeIf { m.kind != EventKind.Class }, m.location).joinToString(" · "), color = colors.textSecondary)
                }
            }
            detail.next?.let { InfoRow("Next") { Text(it, color = colors.textSecondary) } }
        }

        SectionHeader("Upcoming", detail = detail.upcoming.size.takeIf { it > 0 }?.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
        if (detail.upcoming.isEmpty()) {
            Quiet(if (detail.coursework.isEmpty()) "No assignments or exams. Add them on the Calendar." else "Nothing due. Everything submitted.")
        } else {
            detail.upcoming.forEach { CourseworkRow(it, compact, viewModel) }
        }

        SectionHeader("Grades", detail = detail.grades.size.takeIf { it > 0 }?.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
        GradesBlock(detail, today, compact, viewModel)

        SectionHeader("Study logged", inset = false, modifier = Modifier.padding(top = Spacing.l))
        if (detail.study.isEmpty) {
            Quiet("Nothing logged in the last $StudyWeeksShown weeks. Log study from the Plan.")
        } else {
            StudyChart(detail.study, course.id, compact)
        }

        if (detail.tasks.isNotEmpty()) {
            SectionHeader("Open tasks", detail = detail.tasks.size.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
            detail.tasks.forEach { task ->
                ListRow(
                    trailing = {
                        task.estimateMinutes?.let { Text(formatDuration(it), style = Daybook.type.numeric, color = colors.textTertiary) }
                        task.dueDate?.let { Text(formatDueRelative(it, task.dueTime, now).orEmpty(), style = Daybook.type.numeric, color = if (task.isOverdueAt(now)) colors.danger else colors.textSecondary) }
                    },
                ) { Text(task.title) }
            }
        }

        if (detail.finished.isNotEmpty()) {
            SectionHeader("Submitted", detail = detail.finished.size.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
            detail.finished.forEach { CourseworkRow(it, compact, viewModel) }
        }

        SectionHeader("Details", inset = false, modifier = Modifier.padding(top = Spacing.l))
        CourseFields(course, viewModel)
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xs), style = Daybook.type.caption, color = Daybook.colors.textTertiary, maxLines = 2)
}

@Composable
private fun InfoRow(label: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Dimension.rowHeight).padding(horizontal = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(LabelColumn), color = Daybook.colors.textSecondary)
        content()
    }
}

/**
 * Study logged per week as bars in the course's colour, this week's at full strength,
 * with the figures that matter beside them. Weeks are labelled by ISO number.
 */
@Composable
private fun StudyChart(study: StudyWeeks, courseId: String, compact: Boolean) {
    val colors = Daybook.colors
    val tone = courseColor(courseId) ?: colors.textSecondary
    val max = study.weeks.maxOf { it.second }.coerceAtLeast(1)
    val chartHeight = 56.dp
    val bars = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            study.weeks.forEachIndexed { i, (weekStart, minutes) ->
                val current = i == study.weeks.lastIndex
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(22.dp).height(chartHeight), contentAlignment = Alignment.BottomCenter) {
                        if (minutes > 0) {
                            Box(
                                Modifier
                                    .width(22.dp)
                                    .height((chartHeight * (minutes.toFloat() / max)).coerceAtLeast(2.dp))
                                    .background(tone.copy(alpha = if (current) 1f else 0.55f), RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)),
                            )
                        } else {
                            Box(Modifier.width(22.dp).height(1.dp).background(colors.border))
                        }
                    }
                    Text(
                        "W${isoWeekNumber(weekStart)}",
                        Modifier.padding(top = Spacing.xxs),
                        style = Daybook.type.numeric,
                        color = if (current) colors.textSecondary else colors.textTertiary,
                    )
                }
            }
        }
    }
    val figures = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Figure("This week", formatDuration(study.thisWeek))
            Figure("Weekly average", if (study.weeklyAverage > 0) formatDuration(study.weeklyAverage) else "—")
            Figure("$StudyWeeksShown weeks", formatDuration(study.total))
        }
    }
    // Figures beside the bars, or under them when there isn't room.
    if (compact) {
        Column(Modifier.padding(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m)) { bars(); figures() }
    } else {
        Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.Bottom) {
            bars()
            Spacer(Modifier.width(Spacing.xl))
            Box(Modifier.padding(bottom = 18.dp)) { figures() }
        }
    }
}

@Composable
private fun Figure(label: String, value: String) {
    Row {
        Text(label, Modifier.width(112.dp), style = Daybook.type.caption, color = Daybook.colors.textTertiary)
        Text(value, style = Daybook.type.numeric, color = Daybook.colors.textPrimary)
    }
}

/**
 * An assignment (with a checkbox to submit it) or an exam, with how much of its
 * estimate has been studied so far and when it's due.
 */
@Composable
private fun CourseworkRow(work: Coursework, compact: Boolean, viewModel: CoursesViewModel) {
    val colors = Daybook.colors
    ListRow(
        leading = { work.assignment?.let { a -> Checkbox(a.isSubmitted, onCheckedChange = { viewModel.toggleSubmitted(a) }) } },
        trailing = {
            if (work.isExam) Text("Exam", style = Daybook.type.label, color = colors.textSecondary)
            if (!compact) Effort(work)
            Text(
                work.due,
                style = Daybook.type.numeric,
                color = when {
                    work.done -> colors.textTertiary
                    work.overdue -> colors.danger
                    else -> colors.textSecondary
                },
            )
        },
    ) {
        Text(
            work.title,
            style = if (work.done) Daybook.type.body.copy(textDecoration = TextDecoration.LineThrough) else Daybook.type.body,
            color = if (work.done) colors.textTertiary else colors.textPrimary,
        )
    }
}

/** "1h 50m of 3h" over a short bar, when there's an estimate; just the logged time otherwise. */
@Composable
private fun Effort(work: Coursework) {
    val colors = Daybook.colors
    val estimate = work.estimateMinutes
    if (estimate == null) {
        if (work.loggedMinutes > 0) Text("${formatDuration(work.loggedMinutes)} logged", style = Daybook.type.numeric, color = colors.textTertiary)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            if (work.loggedMinutes == 0) "${formatDuration(estimate)} estimated" else "${formatDuration(work.loggedMinutes)} of ${formatDuration(estimate)}",
            style = Daybook.type.numeric,
            color = colors.textTertiary,
        )
        if (!work.done) {
            Box(Modifier.width(36.dp).height(3.dp).background(colors.border, RoundedCornerShape(1.dp))) {
                Box(
                    Modifier
                        .fillMaxWidth((work.loggedMinutes.toFloat() / estimate).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(colors.accent, RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}

/**
 * With no courses yet: a blank catalogue card to fill in, rather than a sentence pointing
 * elsewhere. Enter in any field files the course and opens its page.
 */
@Composable
private fun FirstCourseCard(viewModel: CoursesViewModel) {
    val colors = Daybook.colors
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var code by remember { mutableStateOf(TextFieldValue("")) }
    var instructor by remember { mutableStateOf(TextFieldValue("")) }
    val submit = { viewModel.add(name.text, code.text, instructor.text); Unit }
    Column(Modifier.padding(Spacing.xl).widthIn(max = 520.dp)) {
        CompositionLocalProvider(LocalFolio provides null) {
            ScreenHeader("First course", subtitle = "Tasks, assignments and classes can be filed under a course once it exists.")
        }
        Column(Modifier.background(colors.panel).padding(Spacing.l).fillMaxWidth()) {
            for ((label, value, set) in listOf(
                Triple("Name", name) { v: TextFieldValue -> name = v },
                Triple("Code", code) { v: TextFieldValue -> code = v },
                Triple("Instructor", instructor) { v: TextFieldValue -> instructor = v },
            )) {
                InfoRow(label) {
                    TextField(
                        value = value,
                        onValueChange = set,
                        onSubmit = submit,
                        placeholder = when (label) {
                            "Name" -> "e.g. Linear Algebra"
                            "Code" -> "e.g. MATH 221"
                            else -> "Optional"
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(Modifier.padding(top = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button("Add course", onClick = submit, style = ButtonStyle.Primary, enabled = name.text.isNotBlank())
            }
        }
    }
}

/** Name, code and instructor, saved when you press Enter or leave the field. */
@Composable
private fun CourseFields(course: Course, viewModel: CoursesViewModel) {
    var name by remember(course.id, course.name) { mutableStateOf(TextFieldValue(course.name, TextRange(course.name.length))) }
    var code by remember(course.id, course.code) { mutableStateOf(TextFieldValue(course.code.orEmpty())) }
    var instructor by remember(course.id, course.instructor) { mutableStateOf(TextFieldValue(course.instructor.orEmpty())) }
    val save = { viewModel.update(course, name.text, code.text, instructor.text) }
    for ((label, value, set) in listOf(
        Triple("Name", name) { v: TextFieldValue -> name = v },
        Triple("Code", code) { v: TextFieldValue -> code = v },
        Triple("Instructor", instructor) { v: TextFieldValue -> instructor = v },
    )) {
        InfoRow(label) {
            var focused by remember { mutableStateOf(false) }
            TextField(
                value = value,
                onValueChange = set,
                onSubmit = save,
                modifier = Modifier.width(320.dp).onFocusChanged {
                    if (focused && !it.isFocused) save()
                    focused = it.isFocused
                },
            )
        }
    }
}
