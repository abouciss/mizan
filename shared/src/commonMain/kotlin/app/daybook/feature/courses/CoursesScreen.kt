package app.daybook.feature.courses

import app.daybook.feature.importing.ImportSheet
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
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.courseColor
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.formatDueRelative
import app.daybook.domain.isOverdueAt
import kotlinx.datetime.LocalDateTime
import app.daybook.domain.formatDuration
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.feature.tasks.ActionNoticeHost
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.daybook.designsystem.ActionSheet
import app.daybook.designsystem.Card
import app.daybook.designsystem.DockSpacer
import app.daybook.designsystem.Icon
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Radius
import app.daybook.designsystem.RoundButton
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.SheetEnd
import app.daybook.designsystem.SheetLabel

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
        // Importing a schedule or school calendar, over the screen.
        var importing by rememberSaveable { mutableStateOf(false) }
        val startImport = { importing = true }
        if (phone) {
            val detail = state.detail
            when {
                state.courses.valueOrNull?.isEmpty() == true -> FirstCourseCard(viewModel, startImport)
                pageOpen && detail != null -> AsyncContent(detail, onRetry = viewModel::retry, modifier = Modifier.fillMaxSize()) {
                    CoursePage(it, state.now, compact = true, viewModel, onBack = { pageOpen = false })
                }
                else -> PhoneCourseList(state, viewModel, onOpen = open, onAdded = { pageOpen = true }, onImport = startImport)
            }
            ActionNoticeHost(state.notice, viewModel.interactions)
            if (importing) ImportSheet(onDismiss = { importing = false })
            return@BoxWithConstraints
        }
        Row(Modifier.fillMaxSize()) {
            CourseList(state, viewModel, Modifier.width(if (compact) CompactListWidth else ListWidth).fillMaxHeight(), onOpen = viewModel::select, onImport = startImport)
            VerticalHairline()
            // The course page stands on the central axis of what is left of the window.
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                when (val detail = state.detail) {
                    null -> if (state.courses.valueOrNull?.isEmpty() == true) FirstCourseCard(viewModel, startImport)
                    else -> AsyncContent(detail, onRetry = viewModel::retry, modifier = Modifier.fillMaxSize()) { CoursePage(it, state.now, compact, viewModel) }
                }
            }
        }
        ActionNoticeHost(state.notice, viewModel.interactions)
        if (importing) ImportSheet(onDismiss = { importing = false })
    }
}

@Composable
private fun CourseList(
    state: CoursesUiState,
    viewModel: CoursesViewModel,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    onAdded: () -> Unit = {},
    onImport: () -> Unit,
) {
    var adding by remember { mutableStateOf(TextFieldValue("")) }
    Column(modifier.padding(horizontal = Spacing.s)) {
        Box(Modifier.padding(start = Spacing.s, end = Spacing.s)) {
            ScreenHeader("Courses", subtitle = countLabel(state), trailing = { Button("Import…", onClick = onImport) })
        }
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
    val colors = Mizan.colors
    ListRow(
        selected = selected,
        onClick = onClick,
        leading = { CourseMark(course.id) },
        trailing = { course.code?.let { Text(it, style = Mizan.type.caption, color = colors.textTertiary) } },
    ) {
        Column(Modifier.padding(vertical = Spacing.xxs)) {
            Text(course.name, color = if (course.archived) colors.textSecondary else colors.textPrimary)
            // The next thing due, so the list doubles as a look at what's coming.
            nextDue?.let {
                Text(it, style = Mizan.type.caption, color = if ("overdue" in it) colors.danger else colors.textTertiary)
            }
        }
    }
}

@Composable
private fun CoursePage(
    detail: CourseDetail,
    now: LocalDateTime,
    compact: Boolean,
    viewModel: CoursesViewModel,
    /** On a phone: back to the list of courses. */
    onBack: (() -> Unit)? = null,
) {
    val today = now.date
    val course = detail.course
    val colors = Mizan.colors
    val touch = LocalTouch.current
    var actionsOpen by remember { mutableStateOf(false) }
    Column(
        Modifier
            .widthIn(max = Dimension.contentMaxWidth)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = if (compact) Spacing.l else Spacing.xl, end = if (compact) Spacing.l else Spacing.xl, bottom = if (touch) 0.dp else Spacing.xxl),
    ) {
        ScreenHeader(
            course.name,
            subtitle = listOfNotNull(course.code, course.instructor, "Archived".takeIf { course.archived }).joinToString(" · ").ifEmpty { null },
            navigation = onBack?.let { back -> { RoundButton(MizanIcon.Back, "Courses", back) } },
            trailing = {
                if (touch) {
                    RoundButton(MizanIcon.More, "Course actions", onClick = { actionsOpen = true })
                } else {
                    Button(if (course.archived) "Restore" else "Archive", onClick = { viewModel.setArchived(course, !course.archived) }, color = colors.textSecondary)
                }
            },
        )
        if (touch) CourseBand(course.id)

        SectionHeader("Schedule", inset = false, modifier = Modifier.padding(top = Spacing.s))
        if (detail.meetings.isEmpty()) {
            Quiet("No classes yet. Add them on the Calendar and choose this course.")
        } else if (touch) {
            Card {
                detail.meetings.forEachIndexed { i, m ->
                    ListRow(ruled = i < detail.meetings.lastIndex || detail.next != null) {
                        Column(Modifier.padding(vertical = Spacing.s)) {
                            Text(m.days)
                            Text(
                                listOfNotNull(m.time, m.kind.label.takeIf { m.kind != EventKind.Class }, m.location).joinToString(" · "),
                                style = Mizan.type.caption,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
                detail.next?.let {
                    ListRow(ruled = false) { Text("Next: $it", style = Mizan.type.caption, color = colors.accent, maxLines = 2) }
                }
            }
        } else {
            detail.meetings.forEach { m ->
                InfoRow(m.days) {
                    Text(m.time, Modifier.width(96.dp), style = Mizan.type.numeric, color = colors.textPrimary)
                    Text(listOfNotNull(m.kind.label.takeIf { m.kind != EventKind.Class }, m.location).joinToString(" · "), color = colors.textSecondary)
                }
            }
            detail.next?.let { InfoRow("Next") { Text(it, color = colors.textSecondary) } }
        }

        SectionHeader("Upcoming", detail = detail.upcoming.size.takeIf { it > 0 }?.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
        if (detail.upcoming.isEmpty()) {
            Quiet(if (detail.coursework.isEmpty()) "No assignments or exams. Add them on the Calendar." else "Nothing due. Everything submitted.")
        } else {
            Grouped { detail.upcoming.forEachIndexed { i, w -> CourseworkRow(w, compact, viewModel, ruled = i < detail.upcoming.lastIndex) } }
        }

        SectionHeader("Grades", detail = detail.grades.size.takeIf { it > 0 }?.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
        GradesBlock(detail, today, compact, viewModel)

        SectionHeader("Study logged", inset = false, modifier = Modifier.padding(top = Spacing.l))
        if (detail.study.isEmpty) {
            Quiet("Nothing logged in the last $StudyWeeksShown weeks. Log study from the Plan.")
        } else {
            Grouped { StudyChart(detail.study, course.id, compact) }
        }

        if (detail.tasks.isNotEmpty()) {
            SectionHeader("Open tasks", detail = detail.tasks.size.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
            Grouped { detail.tasks.forEachIndexed { i, task ->
                if (touch) {
                    ListRow(ruled = i < detail.tasks.lastIndex) {
                        Column(Modifier.padding(vertical = Spacing.s)) {
                            Text(task.title, maxLines = 2)
                            Text(
                                listOfNotNull(task.dueDate?.let { formatDueRelative(it, task.dueTime, now) }, task.estimateMinutes?.let(::formatDuration)).joinToString(" · ").ifEmpty { "No date" },
                                style = Mizan.type.caption,
                                color = if (task.isOverdueAt(now)) colors.danger else colors.textSecondary,
                            )
                        }
                    }
                } else ListRow(
                    ruled = i < detail.tasks.lastIndex,
                    trailing = {
                        task.estimateMinutes?.let { Text(formatDuration(it), style = Mizan.type.numeric, color = colors.textTertiary) }
                        task.dueDate?.let { Text(formatDueRelative(it, task.dueTime, now).orEmpty(), style = Mizan.type.numeric, color = if (task.isOverdueAt(now)) colors.danger else colors.textSecondary) }
                    },
                ) { Text(task.title) }
            } }
        }

        if (detail.finished.isNotEmpty()) {
            SectionHeader("Submitted", detail = detail.finished.size.toString(), inset = false, modifier = Modifier.padding(top = Spacing.l))
            Grouped { detail.finished.forEachIndexed { i, w -> CourseworkRow(w, compact, viewModel, ruled = i < detail.finished.lastIndex) } }
        }

        SectionHeader("Details", inset = false, modifier = Modifier.padding(top = Spacing.l))
        Grouped { CourseFields(course, viewModel) }
        if (touch) DockSpacer()
    }
    if (actionsOpen) {
        ActionSheet(
            listOf(
                MenuEntry.Item(if (course.archived) "Restore course" else "Archive course") { viewModel.setArchived(course, !course.archived) },
            ),
            onDismiss = { actionsOpen = false },
            title = course.name,
        )
    }
}

/** On a phone, a group of rows sits on a card; on a desktop it stays on the page. */
@Composable
private fun Grouped(content: @Composable () -> Unit) {
    if (LocalTouch.current) Card { content() } else content()
}

/** The course's colour as a band under its title, so the page reads as that course's. */
@Composable
private fun CourseBand(courseId: String) {
    val tone = courseColor(courseId) ?: return
    Box(Modifier.padding(top = Spacing.xs, bottom = Spacing.s).width(48.dp).height(4.dp).background(tone, RoundedCornerShape(Radius.pill)))
}

/**
 * The courses on a phone: each active course a card of its own, its colour down the
 * edge, its code and what is next due; archived ones quieter below. New courses are
 * named in a sheet, from + in the header.
 */
@Composable
private fun PhoneCourseList(state: CoursesUiState, viewModel: CoursesViewModel, onOpen: (String) -> Unit, onAdded: () -> Unit, onImport: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.l)) {
        ScreenHeader(
            "Courses",
            subtitle = countLabel(state),
            compact = true,
            trailing = {
                RoundButton(MizanIcon.Import, "Import a schedule or school calendar", onClick = onImport)
                RoundButton(MizanIcon.Add, "Add course", onClick = { adding = true })
            },
        )
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            state.active.forEach { CourseCard(it, state.nextDue[it.id]) { onOpen(it.id) } }
        }
        if (state.archived.isNotEmpty()) {
            SectionHeader("Archived")
            Card {
                state.archived.forEachIndexed { i, course ->
                    ListRow(onClick = { onOpen(course.id) }, ruled = i < state.archived.lastIndex, leading = { CourseMark(course.id) }) {
                        Text(course.name, color = Mizan.colors.textSecondary)
                    }
                }
            }
        }
        DockSpacer()
    }
    if (adding) {
        AddCourseSheet(viewModel, onDismiss = { adding = false }, onAdded = { adding = false; onAdded() })
    }
}

@Composable
private fun CourseCard(course: Course, nextDue: String?, onClick: () -> Unit) {
    val colors = Mizan.colors
    val tone = courseColor(course.id) ?: colors.textTertiary
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(Radius.large))
            .background(colors.card)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(tone))
        Column(Modifier.weight(1f).padding(horizontal = Spacing.l, vertical = Spacing.l)) {
            Text(course.name, style = Mizan.type.heading, maxLines = 2)
            val about = listOfNotNull(course.code, course.instructor).joinToString(" · ")
            if (about.isNotEmpty()) Text(about, Modifier.padding(top = Spacing.xxs), style = Mizan.type.caption, color = colors.textSecondary)
            Text(
                nextDue ?: "Nothing due",
                Modifier.padding(top = Spacing.s),
                style = Mizan.type.caption,
                color = when {
                    nextDue == null -> colors.textTertiary
                    "overdue" in nextDue -> colors.danger
                    else -> colors.accent
                },
            )
        }
        Box(Modifier.fillMaxHeight().padding(end = Spacing.l), contentAlignment = Alignment.Center) {
            Icon(MizanIcon.Forward, colors.textTertiary, size = 18.dp)
        }
    }
}

/** A new course: its name, and its code and instructor if you have them. */
@Composable
private fun AddCourseSheet(viewModel: CoursesViewModel, onDismiss: () -> Unit, onAdded: () -> Unit) {
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var code by remember { mutableStateOf(TextFieldValue("")) }
    var instructor by remember { mutableStateOf(TextFieldValue("")) }
    val submit = { if (name.text.isNotBlank() && viewModel.add(name.text, code.text, instructor.text)) onAdded() }
    Sheet(onDismiss = onDismiss, title = "New course") {
        SheetLabel("Name")
        TextField(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "e.g. Linear Algebra", style = Mizan.type.entry, capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next, keepKeyboard = true)
        SheetLabel("Code")
        TextField(code, { code = it }, Modifier.fillMaxWidth(), placeholder = "e.g. MATH 221 (optional)", capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next, keepKeyboard = true)
        SheetLabel("Instructor")
        TextField(instructor, { instructor = it }, Modifier.fillMaxWidth(), placeholder = "Optional", capitalization = KeyboardCapitalization.Words, onSubmit = submit)
        Button("Add course", onClick = submit, style = ButtonStyle.Primary, enabled = name.text.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl))
        SheetEnd()
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xs), style = Mizan.type.caption, color = Mizan.colors.textTertiary, maxLines = 2)
}

@Composable
private fun InfoRow(label: String, content: @Composable RowScope.() -> Unit) {
    val touch = LocalTouch.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (touch) Dimension.touchRowHeight + Spacing.s else Dimension.rowHeight).padding(horizontal = if (touch) Spacing.l else Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(LabelColumn), color = Mizan.colors.textSecondary)
        content()
    }
}

/**
 * Study logged per week as bars in the course's colour, this week's at full strength,
 * with the figures that matter beside them. Weeks are labelled by ISO number.
 */
@Composable
private fun StudyChart(study: StudyWeeks, courseId: String, compact: Boolean) {
    val colors = Mizan.colors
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
                        style = Mizan.type.numeric,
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
        Text(label, Modifier.width(112.dp), style = Mizan.type.caption, color = Mizan.colors.textTertiary)
        Text(value, style = Mizan.type.numeric, color = Mizan.colors.textPrimary)
    }
}

/**
 * An assignment (with a checkbox to submit it) or an exam, with how much of its
 * estimate has been studied so far and when it's due.
 */
@Composable
private fun CourseworkRow(work: Coursework, compact: Boolean, viewModel: CoursesViewModel, ruled: Boolean = true) {
    val colors = Mizan.colors
    ListRow(
        ruled = ruled,
        leading = { work.assignment?.let { a -> Checkbox(a.isSubmitted, onCheckedChange = { viewModel.toggleSubmitted(a) }) } },
        trailing = {
            if (work.isExam) Text("Exam", style = Mizan.type.label, color = colors.textSecondary)
            if (!compact) Effort(work)
            Text(
                work.due,
                style = Mizan.type.numeric,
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
            style = if (work.done) Mizan.type.body.copy(textDecoration = TextDecoration.LineThrough) else Mizan.type.body,
            color = if (work.done) colors.textTertiary else colors.textPrimary,
        )
    }
}

/** "1h 50m of 3h" over a short bar, when there's an estimate; just the logged time otherwise. */
@Composable
private fun Effort(work: Coursework) {
    val colors = Mizan.colors
    val estimate = work.estimateMinutes
    if (estimate == null) {
        if (work.loggedMinutes > 0) Text("${formatDuration(work.loggedMinutes)} logged", style = Mizan.type.numeric, color = colors.textTertiary)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            if (work.loggedMinutes == 0) "${formatDuration(estimate)} estimated" else "${formatDuration(work.loggedMinutes)} of ${formatDuration(estimate)}",
            style = Mizan.type.numeric,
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
private fun FirstCourseCard(viewModel: CoursesViewModel, onImport: () -> Unit) {
    val colors = Mizan.colors
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var code by remember { mutableStateOf(TextFieldValue("")) }
    var instructor by remember { mutableStateOf(TextFieldValue("")) }
    val submit = { viewModel.add(name.text, code.text, instructor.text); Unit }
    Column(Modifier.padding(Spacing.xl).widthIn(max = 520.dp)) {
        ScreenHeader("First course", subtitle = "Tasks, assignments and classes can be filed under a course once it exists.")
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
        Text(
            "Or bring in your whole week at once: a screenshot or PDF of your schedule, and your school's calendar.",
            Modifier.padding(top = Spacing.xl),
            style = Mizan.type.body,
            color = colors.textSecondary,
            maxLines = 4,
        )
        Button(
            "Import a schedule",
            onClick = onImport,
            style = ButtonStyle.Secondary,
            icon = MizanIcon.Import,
            modifier = Modifier.padding(top = Spacing.m),
        )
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
                bare = LocalTouch.current,
                capitalization = if (label == "Code") KeyboardCapitalization.Characters else KeyboardCapitalization.Words,
                modifier = (if (LocalTouch.current) Modifier.weight(1f) else Modifier.width(320.dp)).onFocusChanged {
                    if (focused && !it.isFocused) save()
                    focused = it.isFocused
                },
            )
        }
    }
}
