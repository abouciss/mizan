package app.daybook.prototypes.observatory

import androidx.compose.runtime.Composable
import app.daybook.prototypes.Direction
import app.daybook.prototypes.SampleData

/** Modern Observatory: the student's term read as an almanac and a set of instruments. */
object ObservatoryDirection : Direction {
    override val id = "observatory"
    override val name = "Modern Observatory"

    @Composable override fun Today(data: SampleData) = TodayScreen(data)
    @Composable override fun Week(data: SampleData) = WeekScreen(data)
    @Composable override fun Tasks(data: SampleData) = TasksScreen(data)
    @Composable override fun Course(data: SampleData, courseId: String) = CourseScreen(data, courseId)
}
