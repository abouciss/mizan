package app.daybook.feature.courses

import app.daybook.domain.model.Course

/**
 * Course id to colour slot. Slots follow the order courses were added, archived ones
 * included, so a course keeps its colour from term to term and adding one never
 * recolours the others.
 */
fun courseColorSlots(courses: List<Course>): Map<String, Int> =
    courses.sortedWith(compareBy<Course>({ it.createdAt }, { it.id })).withIndex().associate { (i, c) -> c.id to i }
