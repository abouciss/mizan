package app.daybook.prototypes.archive

import androidx.compose.runtime.Composable
import app.daybook.prototypes.Direction
import app.daybook.prototypes.SampleData

/**
 * Japanese Archive: the planner as an archival catalogue. Numbered folios, ruled ledgers,
 * Mincho for entries, a quiet gothic for keys, warm paper, sumi ink, one vermilion for the present.
 */
object ArchiveDirection : Direction {
    override val id = "archive"
    override val name = "Japanese Archive"

    @Composable override fun Today(data: SampleData) = TodayScreen(data)
    @Composable override fun Week(data: SampleData) = WeekScreen(data)
    @Composable override fun Tasks(data: SampleData) = TasksScreen(data)
    @Composable override fun Course(data: SampleData, courseId: String) = CourseScreen(data, courseId)
}
