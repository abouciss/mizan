package app.daybook.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Checks the parts of a task that [requireTitle] doesn't; throws [ValidationException]. */
fun validateTaskFields(dueDate: LocalDate?, dueTime: LocalTime?, estimateMinutes: Int?) {
    if (dueTime != null && dueDate == null) throw ValidationException("A due time needs a due date.")
    validateEstimate(estimateMinutes)
}

/** An estimate is optional, but if given it is between a minute and [MaxEstimateMinutes]. */
fun validateEstimate(estimateMinutes: Int?, max: Int = MaxEstimateMinutes) {
    if (estimateMinutes != null && estimateMinutes !in 1..max) {
        throw ValidationException("An estimate must be between 1 minute and ${max / 60} hours.")
    }
}

/** Exam preparation can run longer than a task: up to [MaxPrepMinutes]. */
const val MaxPrepMinutes = 200 * 60
