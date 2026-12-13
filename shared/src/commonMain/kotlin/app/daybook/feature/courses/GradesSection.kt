package app.daybook.feature.courses

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.ContextMenu
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.domain.GradePoint
import app.daybook.domain.GradeSummary
import app.daybook.domain.GradeTarget
import app.daybook.domain.formatDate
import app.daybook.domain.formatEditableDate
import app.daybook.domain.formatNumber
import app.daybook.domain.formatPercent
import app.daybook.domain.formatScore
import app.daybook.domain.gradeNeeded
import app.daybook.domain.parseNumber
import app.daybook.domain.model.Grade
import kotlinx.datetime.LocalDate
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.daybook.designsystem.Card
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.RoundButton
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.SheetEnd
import app.daybook.designsystem.SheetLabel

/*
 * A course's grades: where you stand against the class, how both have moved, every
 * mark as a ruled row you can correct, and what the rest of the course takes to reach
 * the final grade you want.
 */

private val DateColumn = 64.dp
private val ScoreColumn = 76.dp
private val PercentColumn = 56.dp
private val WeightColumn = 56.dp
private val ClassColumn = 60.dp

@Composable
internal fun GradesBlock(detail: CourseDetail, today: LocalDate, compact: Boolean, viewModel: CoursesViewModel) {
    val grades = detail.grades
    val summary = detail.gradeSummary
    var editing by remember(detail.course.id) { mutableStateOf<String?>(null) }
    if (LocalTouch.current) {
        TouchGrades(detail, today, viewModel)
        return
    }

    if (grades.isNotEmpty()) {
        Standing(summary)
        if (detail.gradeHistory.size >= 2) GradeChart(detail.gradeHistory, compact)
        GradeColumnsHeader(compact)
        grades.forEach { grade ->
            if (editing == grade.id) {
                GradeFormRow(
                    initial = grade.toForm(),
                    submitLabel = "Save",
                    compact = compact,
                    onSubmit = { form -> viewModel.updateGrade(grade, form).also { if (it) editing = null } },
                    onCancel = { editing = null },
                    onDelete = { editing = null; viewModel.deleteGrade(grade) },
                )
            } else {
                GradeRow(grade, today, compact, onEdit = { editing = grade.id }, onDelete = { viewModel.deleteGrade(grade) })
            }
        }
    } else {
        Text(
            "Add each mark as you get it back: the score, what it counts for, and the class average if you know it.",
            Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xs),
            style = Mizan.type.caption,
            color = Mizan.colors.textTertiary,
            maxLines = 2,
        )
    }
    GradeFormRow(
        initial = GradeForm(),
        submitLabel = "Add grade",
        compact = compact,
        onSubmit = { form -> viewModel.addGrade(detail.course.id, form) },
        onCancel = null,
        onDelete = null,
        clearOnSubmit = true,
    )
    if (grades.isNotEmpty()) FinalGradeCalculator(detail.course.id, summary, viewModel)
}

/** Your average and the class's, side by side, and how much of the course is graded. Wraps when narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Standing(summary: GradeSummary) {
    val colors = Mizan.colors
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.s, vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        BigFigure("Your average", summary.average?.let(::formatPercent) ?: "—", colors.textPrimary)
        BigFigure("Class average", summary.classAverage?.let(::formatPercent) ?: "—", colors.textSecondary)
        val diff = summary.average?.let { a -> summary.classAverage?.let { a - it } }
        if (diff != null) {
            BigFigure(
                "Against the class",
                (if (diff >= 0) "+" else "−") + formatPercent(kotlin.math.abs(diff)).removeSuffix("%") + " pts",
                if (diff >= 0) colors.textPrimary else colors.danger,
            )
        }
        BigFigure("Graded so far", formatPercent(summary.gradedWeight.coerceAtMost(100.0)) + " of the course", colors.textSecondary)
    }
}

@Composable
private fun BigFigure(label: String, value: String, color: Color) {
    Column {
        Text(label.uppercase(), style = Mizan.type.label, color = Mizan.colors.textTertiary)
        Text(value, Modifier.padding(top = Spacing.xxs), style = Mizan.type.heading, color = color)
    }
}

/**
 * Your running average and the class's after each grade, as two lines over a ruled
 * percentage scale: yours in ink with solid points, the class dashed and quieter.
 */
@Composable
private fun GradeChart(points: List<GradePoint>, compact: Boolean) {
    val colors = Mizan.colors
    val values = points.flatMap { listOfNotNull(it.average, it.classAverage) }
    // A scale in tens that holds every value, at least 30 points tall so small moves don't look dramatic.
    var low = (kotlin.math.floor((values.min() - 5) / 10) * 10).coerceAtLeast(0.0)
    val high = (kotlin.math.ceil((values.max() + 5) / 10) * 10).coerceAtMost(100.0).coerceAtLeast(low + 30)
    if (high - low < 30) low = (high - 30).coerceAtLeast(0.0)
    val gridSteps = ((high - low) / 10).toInt()
    val chartHeight = 132.dp
    val labelWidth = 40.dp

    Column(Modifier.padding(horizontal = Spacing.s, vertical = Spacing.s).widthIn(max = if (compact) 520.dp else 600.dp)) {
        Row {
            // The scale, in tens.
            Box(Modifier.width(labelWidth).height(chartHeight)) {
                for (i in 0..gridSteps) {
                    val value = high - i * 10
                    if (gridSteps > 6 && i % 2 == 1) continue
                    Text(
                        "${value.toInt()}%",
                        Modifier.offset(y = chartHeight * (i.toFloat() / gridSteps) - 7.dp).width(labelWidth - Spacing.xs),
                        style = Mizan.type.numeric.copy(textAlign = TextAlign.End),
                        color = colors.textTertiary,
                    )
                }
            }
            Canvas(Modifier.weight(1f).height(chartHeight).padding(start = Spacing.xs)) {
                fun y(v: Double) = (size.height * (1 - (v - low) / (high - low))).toFloat()
                fun x(i: Int) = if (points.size == 1) size.width / 2 else size.width * i / (points.size - 1)
                for (i in 0..gridSteps) {
                    val gy = size.height * i / gridSteps
                    drawLine(colors.separator, Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
                }
                val classPoints = points.mapIndexedNotNull { i, p -> p.classAverage?.let { Offset(x(i), y(it)) } }
                line(classPoints, colors.textTertiary, dashed = true)
                classPoints.forEach { drawCircle(colors.background, 3.dp.toPx(), it); drawCircle(colors.textTertiary, 3.dp.toPx(), it, style = DrawStroke(1.dp.toPx())) }
                val yours = points.mapIndexed { i, p -> Offset(x(i), y(p.average)) }
                line(yours, colors.accent, dashed = false)
                yours.forEachIndexed { i, o -> drawCircle(colors.accent, if (i == yours.lastIndex) 4.dp.toPx() else 3.dp.toPx(), o) }
            }
        }
        // First and last dates, and the key.
        Row(Modifier.padding(start = labelWidth + Spacing.xs, top = Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            Text(points.first().title, style = Mizan.type.caption, color = colors.textTertiary)
            Spacer(Modifier.weight(1f))
            Text(points.last().title, style = Mizan.type.caption, color = colors.textTertiary)
        }
        Row(Modifier.padding(start = labelWidth + Spacing.xs, top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            LegendMark(colors.accent, dashed = false)
            Text("You", Modifier.padding(start = Spacing.xs, end = Spacing.l), style = Mizan.type.caption, color = colors.textSecondary)
            LegendMark(colors.textTertiary, dashed = true)
            Text("Class average", Modifier.padding(start = Spacing.xs), style = Mizan.type.caption, color = colors.textSecondary)
        }
    }
}

private fun DrawScope.line(points: List<Offset>, color: Color, dashed: Boolean) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(
        path,
        color,
        style = DrawStroke(
            width = (if (dashed) 1f else 1.5f) * density,
            cap = StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4 * density, 3 * density)) else null,
        ),
    )
}

@Composable
private fun LegendMark(color: Color, dashed: Boolean) {
    Canvas(Modifier.width(18.dp).height(8.dp)) {
        line(listOf(Offset(0f, size.height / 2), Offset(size.width, size.height / 2)), color, dashed)
    }
}

@Composable
private fun GradeColumnsHeader(compact: Boolean) {
    val style = Mizan.type.label
    val color = Mizan.colors.textTertiary
    Row(Modifier.fillMaxWidth().padding(start = Spacing.s, end = Spacing.s, top = Spacing.m, bottom = Spacing.xxs)) {
        Text("GRADE", Modifier.weight(1f), style = style, color = color)
        if (!compact) Text("DATE", Modifier.width(DateColumn), style = style, color = color)
        Cell(ScoreColumn, "SCORE", style, color)
        Cell(PercentColumn, "%", style, color)
        Cell(WeightColumn, "WEIGHT", style, color)
        Cell(ClassColumn, "CLASS", style, color)
    }
}

@Composable
private fun Cell(width: Dp, text: String, style: androidx.compose.ui.text.TextStyle, color: Color) {
    Text(text, Modifier.width(width), style = style.copy(textAlign = TextAlign.End), color = color)
}

/** One mark. Click to correct it; right-click to delete. */
@Composable
private fun GradeRow(grade: Grade, today: LocalDate, compact: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = Mizan.colors
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    val numeric = Mizan.type.numeric
    ListRow(onClick = onEdit, onContextMenu = { menuAt = it }) {
        Text(grade.title, Modifier.weight(1f))
        if (!compact) Text(formatDate(grade.date, today).substringAfter(' '), Modifier.width(DateColumn), style = numeric, color = colors.textTertiary)
        Cell(ScoreColumn, formatScore(grade.score, grade.outOf), numeric, colors.textSecondary)
        Cell(PercentColumn, formatPercent(grade.percent), numeric.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), colors.textPrimary)
        Cell(WeightColumn, formatNumber(grade.weight) + "%", numeric, colors.textTertiary)
        Cell(
            ClassColumn,
            grade.classPercent?.let(::formatPercent) ?: "—",
            numeric,
            when {
                grade.classPercent == null -> colors.textTertiary
                grade.percent < grade.classPercent!! -> colors.danger
                else -> colors.textSecondary
            },
        )
    }
    menuAt?.let { at ->
        ContextMenu(
            at,
            listOf(MenuEntry.Item("Edit", onClick = onEdit), MenuEntry.Separator, MenuEntry.Item("Delete", destructive = true, onClick = onDelete)),
            onDismiss = { menuAt = null },
        )
    }
}

private fun Grade.toForm() = GradeForm(
    title = title,
    score = formatScore(score, outOf),
    weight = formatNumber(weight),
    classAverage = classAverage?.let(::formatNumber).orEmpty(),
    date = formatEditableDate(date),
)

/**
 * A grade's fields in one ruled line, Enter to save: name, score ("17/20" or "85%"),
 * weight in percent of the final grade, class average and date (blank for today).
 */
@Composable
private fun GradeFormRow(
    initial: GradeForm,
    submitLabel: String,
    compact: Boolean,
    onSubmit: (GradeForm) -> Boolean,
    onCancel: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    clearOnSubmit: Boolean = false,
) {
    var title by remember(initial) { mutableStateOf(TextFieldValue(initial.title)) }
    var score by remember(initial) { mutableStateOf(TextFieldValue(initial.score)) }
    var weight by remember(initial) { mutableStateOf(TextFieldValue(initial.weight)) }
    var classAverage by remember(initial) { mutableStateOf(TextFieldValue(initial.classAverage)) }
    var date by remember(initial) { mutableStateOf(TextFieldValue(initial.date)) }
    val submit = {
        val form = GradeForm(title.text, score.text, weight.text, classAverage.text, date.text)
        if (onSubmit(form) && clearOnSubmit) {
            title = TextFieldValue(""); score = TextFieldValue(""); weight = TextFieldValue(""); classAverage = TextFieldValue(""); date = TextFieldValue("")
        }
    }
    val numeric = Mizan.type.numeric.copy(textAlign = TextAlign.End)
    ListRow(selected = onCancel != null) {
        TextField(title, { title = it }, Modifier.weight(1f), placeholder = if (clearOnSubmit) "New grade, e.g. Midterm" else "Name", bare = true, onSubmit = submit, onCancel = onCancel)
        if (!compact) TextField(date, { date = it }, Modifier.width(DateColumn), placeholder = "Today", bare = true, style = Mizan.type.numeric, onSubmit = submit, onCancel = onCancel)
        TextField(score, { score = it }, Modifier.width(ScoreColumn), placeholder = "17/20", bare = true, style = numeric, onSubmit = submit, onCancel = onCancel)
        Spacer(Modifier.width(PercentColumn))
        TextField(weight, { weight = it }, Modifier.width(WeightColumn), placeholder = "Wt %", bare = true, style = numeric, onSubmit = submit, onCancel = onCancel)
        TextField(classAverage, { classAverage = it }, Modifier.width(ClassColumn), placeholder = "Class", bare = true, style = numeric, onSubmit = submit, onCancel = onCancel)
    }
    if (onCancel != null || title.text.isNotBlank() || score.text.isNotBlank()) {
        Row(Modifier.padding(start = Spacing.s, top = Spacing.xxs, bottom = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Button(submitLabel, onClick = submit, style = ButtonStyle.Primary)
            onCancel?.let { Button("Cancel", onClick = it) }
            onDelete?.let { Button("Delete", onClick = it, color = Mizan.colors.danger) }
        }
    }
}

/**
 * "To finish with 85%, you need 88% on the remaining 55%." The target is a what-if typed
 * here, remembered per course while the app is open.
 */
@Composable
private fun FinalGradeCalculator(courseId: String, summary: GradeSummary, viewModel: CoursesViewModel) {
    val colors = Mizan.colors
    var target by remember(courseId) { mutableStateOf(TextFieldValue(viewModel.gradeTarget(courseId))) }
    val wanted = parseNumber(target.text.removeSuffix("%"))?.takeIf { it in 0.0..100.0 }
    Column(Modifier.padding(horizontal = if (LocalTouch.current) Spacing.xs else Spacing.s).padding(top = if (LocalTouch.current) Spacing.xl else Spacing.m)) {
        Text("FINAL GRADE CALCULATOR", style = Mizan.type.label, color = colors.textTertiary)
        val result = when (val t = wanted?.let { gradeNeeded(summary, it) }) {
            null -> "%, type a target from 0 to 100." to colors.textTertiary
            is GradeTarget.Needs -> "%, you need ${formatPercent(t.percent)} on the remaining ${formatPercent(summary.remainingWeight)}." to colors.textPrimary
            GradeTarget.Secured -> "%, you're already there, whatever happens next." to colors.textPrimary
            is GradeTarget.OutOfReach -> "%, it's out of reach: the best possible now is ${formatPercent(t.best)}." to colors.danger
            is GradeTarget.Complete -> "%: everything is graded: the final is ${formatPercent(t.final)}." to colors.textSecondary
        }
        Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text("To finish with", color = colors.textSecondary)
            TextField(
                target,
                { target = it; viewModel.setGradeTarget(courseId, it.text) },
                Modifier.padding(horizontal = Spacing.xs).width(if (LocalTouch.current) 72.dp else 40.dp),
                keyboardType = KeyboardType.Decimal,
                placeholder = "—",
                style = Mizan.type.body.copy(textAlign = TextAlign.Center),
            )
            if (LocalTouch.current) {
                Text("%", color = colors.textSecondary)
            } else {
                Text(result.first, Modifier.weight(1f), color = result.second, maxLines = 2)
            }
        }
        // A phone has no room beside the field: the answer goes under it, as a sentence.
        if (LocalTouch.current) {
            Text(
                result.first.removePrefix("%, ").removePrefix("%: ").replaceFirstChar { it.uppercase() },
                Modifier.padding(top = Spacing.s),
                color = result.second,
                maxLines = 4,
            )
        }
        val projected = summary.projectedFinal
        if (summary.remainingWeight > 0 && projected != null) {
            Text(
                "Keeping your current average, you'd finish with ${formatPercent(projected)}.",
                Modifier.padding(top = Spacing.xxs),
                style = Mizan.type.caption,
                color = colors.textTertiary,
            )
        }
    }
}

/**
 * Grades on a phone: where you stand, the chart, then the marks as a card of two-line
 * rows (the name, then score, weight and class average; the percentage at the end). A
 * mark opens in a sheet to correct it; a new one is written in the same sheet.
 */
@Composable
private fun TouchGrades(detail: CourseDetail, today: LocalDate, viewModel: CoursesViewModel) {
    val grades = detail.grades
    val summary = detail.gradeSummary
    // The grade being edited, or "" for a new one; null while the sheet is closed.
    var editing by remember(detail.course.id) { mutableStateOf<String?>(null) }
    if (grades.isNotEmpty()) {
        Standing(summary)
        if (detail.gradeHistory.size >= 2) GradeChart(detail.gradeHistory, compact = true)
        Card(Modifier.padding(top = Spacing.m)) {
            grades.forEachIndexed { i, grade ->
                TouchGradeRow(grade, today, ruled = i < grades.lastIndex, onEdit = { editing = grade.id }, onDelete = { viewModel.deleteGrade(grade) })
            }
        }
    } else {
        Text(
            "Add each mark as you get it back: the score, what it counts for, and the class average if you know it.",
            Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            style = Mizan.type.caption,
            color = Mizan.colors.textTertiary,
            maxLines = 3,
        )
    }
    Button("Add grade", onClick = { editing = "" }, style = ButtonStyle.Secondary, icon = MizanIcon.Add, modifier = Modifier.padding(top = Spacing.m))
    if (grades.isNotEmpty()) FinalGradeCalculator(detail.course.id, summary, viewModel)

    editing?.let { id ->
        val grade = grades.firstOrNull { it.id == id }
        GradeSheet(
            initial = grade?.toForm() ?: GradeForm(),
            title = if (grade == null) "New grade" else "Grade",
            onSubmit = { form ->
                (if (grade == null) viewModel.addGrade(detail.course.id, form) else viewModel.updateGrade(grade, form)).also { if (it) editing = null }
            },
            onDelete = grade?.let { g -> { editing = null; viewModel.deleteGrade(g) } },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun TouchGradeRow(grade: Grade, today: LocalDate, ruled: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = Mizan.colors
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    ListRow(
        onClick = onEdit,
        onContextMenu = { menuAt = it },
        ruled = ruled,
        trailing = { Text(formatPercent(grade.percent), style = Mizan.type.bodyStrong, color = colors.textPrimary) },
    ) {
        Column(Modifier.padding(vertical = Spacing.s)) {
            Text(grade.title, maxLines = 2)
            Text(
                listOfNotNull(
                    formatScore(grade.score, grade.outOf),
                    "counts " + formatNumber(grade.weight) + "%",
                    grade.classPercent?.let { "class " + formatPercent(it) },
                    formatDate(grade.date, today),
                ).joinToString(" · "),
                style = Mizan.type.caption,
                color = if (grade.classPercent != null && grade.percent < grade.classPercent!!) colors.danger else colors.textSecondary,
                maxLines = 2,
            )
        }
    }
    menuAt?.let { at ->
        ContextMenu(
            at,
            listOf(MenuEntry.Item("Edit", onClick = onEdit), MenuEntry.Separator, MenuEntry.Item("Delete", destructive = true, onClick = onDelete)),
            onDismiss = { menuAt = null },
            title = grade.title,
        )
    }
}

/** A grade's fields one under the other, each the width of the sheet, with the keyboard it needs. */
@Composable
private fun GradeSheet(
    initial: GradeForm,
    title: String,
    onSubmit: (GradeForm) -> Boolean,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember(initial) { mutableStateOf(TextFieldValue(initial.title)) }
    var score by remember(initial) { mutableStateOf(TextFieldValue(initial.score)) }
    var weight by remember(initial) { mutableStateOf(TextFieldValue(initial.weight)) }
    var classAverage by remember(initial) { mutableStateOf(TextFieldValue(initial.classAverage)) }
    var date by remember(initial) { mutableStateOf(TextFieldValue(initial.date)) }
    val submit = { onSubmit(GradeForm(name.text, score.text, weight.text, classAverage.text, date.text)); Unit }
    Sheet(
        onDismiss = onDismiss,
        title = title,
        actions = { onDelete?.let { RoundButton(MizanIcon.Trash, "Delete grade", it, tint = Mizan.colors.danger) } },
    ) {
        SheetLabel("Name")
        TextField(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "e.g. Midterm", imeAction = ImeAction.Next, keepKeyboard = true)
        SheetLabel("Score")
        TextField(score, { score = it }, Modifier.fillMaxWidth(), placeholder = "17/20 or 85%", keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, keepKeyboard = true)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Column(Modifier.weight(1f)) {
                SheetLabel("Counts for")
                TextField(weight, { weight = it }, Modifier.fillMaxWidth(), placeholder = "Weight %", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, keepKeyboard = true)
            }
            Column(Modifier.weight(1f)) {
                SheetLabel("Class average")
                TextField(classAverage, { classAverage = it }, Modifier.fillMaxWidth(), placeholder = "Optional", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next, keepKeyboard = true)
            }
        }
        SheetLabel("Date")
        TextField(date, { date = it }, Modifier.fillMaxWidth(), placeholder = "Today", onSubmit = submit)
        Button(
            if (onDelete == null) "Add grade" else "Save",
            onClick = submit,
            style = ButtonStyle.Primary,
            enabled = name.text.isNotBlank() && score.text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
        )
        SheetEnd()
    }
}
