package app.daybook.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Which colour each course has: course id to a slot in [DaybookColors.courses].
 * Provided once at the root, so any row can mark its course without every screen
 * passing colours around.
 */
val LocalCourseColors = staticCompositionLocalOf<Map<String, Int>> { emptyMap() }

/** The course's colour, or null for work without a course. */
@Composable
@ReadOnlyComposable
fun courseColor(courseId: String?): Color? {
    val slot = courseId?.let { LocalCourseColors.current[it] } ?: return null
    val palette = Daybook.colors.courses
    return palette[slot % palette.size]
}

/** A course colour faded for use as a fill behind text. */
fun Color.asFill(dark: Boolean): Color = copy(alpha = if (dark) 0.16f else 0.13f)

/** A small square in the course's colour, placed before a course label. Nothing for no course. */
@Composable
fun CourseMark(courseId: String?, modifier: Modifier = Modifier) {
    val color = courseColor(courseId) ?: return
    Box(modifier.size(7.dp).background(color, RoundedCornerShape(2.dp)))
}

/** A course's short name in a row's metadata, after its colour mark. */
@Composable
fun CourseLabel(courseId: String?, text: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        CourseMark(courseId)
        Text(text, style = Daybook.type.caption, color = Daybook.colors.textTertiary, maxLines = 1)
    }
}
