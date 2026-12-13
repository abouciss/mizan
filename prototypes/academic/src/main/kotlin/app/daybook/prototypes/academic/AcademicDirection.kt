package app.daybook.prototypes.academic

import androidx.compose.runtime.Composable
import app.daybook.prototypes.Direction
import app.daybook.prototypes.SampleData

/**
 * Quiet Academic: Daybook as a well-set university-press book. A green cloth spine holds
 * the contents; each screen is a page with a running head, a text block and a margin.
 */
object AcademicDirection : Direction {
    override val id = "academic"
    override val name = "Quiet Academic"

    @Composable override fun Today(data: SampleData) = AcademicApp(data, Dest.Today)
    @Composable override fun Week(data: SampleData) = AcademicApp(data, Dest.Week)
    @Composable override fun Tasks(data: SampleData) = AcademicApp(data, Dest.Tasks)
    @Composable override fun Course(data: SampleData, courseId: String) = AcademicApp(data, Dest.Courses, courseId)
}
