package app.daybook.prototypes

import androidx.compose.runtime.Composable

/** The screens every direction prototypes. [EmptyToday] is Today on a first launch. */
enum class Screen(val id: String, val label: String) {
    Today("today", "Today"),
    Week("week", "Week"),
    Tasks("tasks", "Tasks"),
    Course("course", "Course"),
    EmptyToday("empty", "Empty"),
}

/**
 * One art direction. Each screen draws the whole window, its own navigation included,
 * so directions can differ in structure and not only in colour.
 */
interface Direction {
    val id: String
    val name: String

    @Composable fun Today(data: SampleData)
    @Composable fun Week(data: SampleData)
    @Composable fun Tasks(data: SampleData)
    /** The course detail page; the sample shows [courseId] (History has the richest record). */
    @Composable fun Course(data: SampleData, courseId: String)
}

const val SampleCourseId = "hist"

@Composable
fun Direction.Show(screen: Screen) = when (screen) {
    Screen.Today -> Today(SampleData.Sample)
    Screen.Week -> Week(SampleData.Sample)
    Screen.Tasks -> Tasks(SampleData.Sample)
    Screen.Course -> Course(SampleData.Sample, SampleCourseId)
    Screen.EmptyToday -> Today(SampleData.Empty)
}
