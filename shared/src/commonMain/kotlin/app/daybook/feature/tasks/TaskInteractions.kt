package app.daybook.feature.tasks

import app.daybook.domain.model.Priority
import app.daybook.domain.formatRelativeDateInSentence
import app.daybook.domain.model.Task
import app.daybook.domain.ValidationException
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.model.Subtask
import app.daybook.domain.normalizeTitle
import app.daybook.domain.parseDue
import app.daybook.domain.repository.TaskRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/** A transient message; [undo] makes it offer Undo. */
class ActionNotice(val message: String, val isError: Boolean = false, val undo: (suspend () -> Unit)? = null) {
    val undoable: Boolean get() = undo != null
}

enum class DuePreset(val label: String) { Today("Due today"), Tomorrow("Due tomorrow"), NextWeek("Due next week"), None("Remove due date") }

/** Selection, inline-edit and notice state shared by every list of tasks. */
data class ListInteractionState(
    val selectedId: String? = null,
    val editingId: String? = null,
    val notice: ActionNotice? = null,
    /**
     * Tasks just ticked, shown as done for a moment before the completion is saved and
     * they leave the list: the tick is seen to land.
     */
    val completing: Set<String> = emptySet(),
)

/**
 * Everything a screen can do to tasks: select, edit, complete, skip, delete,
 * re-prioritise, re-date, repeat, and manage subtasks, with undo. One instance is owned by each
 * ViewModel that shows tasks, so Tasks and Today behave identically.
 *
 * @param rowIds ids of the selectable rows, in display order (may include non-task rows)
 * @param findTask looks up a visible task by id
 */
class TaskInteractions(
    private val repository: TaskRepository,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate,
    private val rowIds: () -> List<String>,
    private val findTask: (String) -> Task?,
) {
    private val _state = MutableStateFlow(ListInteractionState())
    val state: StateFlow<ListInteractionState> = _state
    private var noticeTimeout: Job? = null

    fun select(id: String?) = _state.update { it.copy(selectedId = id) }

    /** Moves the selection by [delta] rows, starting at the first or last row if nothing is selected. */
    fun moveSelection(delta: Int) {
        val ids = rowIds()
        if (ids.isEmpty()) return
        val current = ids.indexOf(_state.value.selectedId)
        val next = if (current < 0) (if (delta > 0) 0 else ids.lastIndex) else (current + delta).coerceIn(0, ids.lastIndex)
        select(ids[next])
    }

    /** Completing an occurrence of a repeating task says when the next one is due. */
    fun toggleCompleted(id: String) {
        val task = findTask(id) ?: return
        val completing = !task.isCompleted
        if (completing && id in _state.value.completing) return
        launchReporting("Couldn't update the task.") {
            if (completing) {
                _state.update { it.copy(completing = it.completing + id) }
                delay(COMPLETION_SETTLE_MS)
            }
            val next = try {
                repository.setCompleted(id, completing)
            } finally {
                // Released once the saved state has reached the list, so the row never flickers back.
                if (completing) scope.launch {
                    delay(COMPLETION_SETTLE_MS)
                    _state.update { it.copy(completing = it.completing - id) }
                }
            }
            if (completing) {
                showNotice(ActionNotice("Completed “${task.title}”" + nextSuffix(next)) { repository.setCompleted(id, false) })
            }
        }
    }

    /** Moves a repeating task on to its next occurrence without completing this one. */
    fun skipOccurrence(id: String) {
        val task = findTask(id)?.takeIf { it.recurrence != null && !it.isCompleted } ?: return
        launchReporting("Couldn't skip the task.") {
            val next = repository.skipOccurrence(id)
            next?.let { select(it.id) }
            showNotice(ActionNotice("Skipped “${task.title}”" + nextSuffix(next)) {
                next?.let { repository.delete(it.id) }
                repository.restore(task)
                select(task.id)
            })
        }
    }

    fun setRecurrence(id: String, rule: RecurrenceRule?) {
        val task = findTask(id) ?: return
        if (task.recurrence?.rule == rule) return
        launchReporting("Couldn't change how the task repeats.") { repository.setRecurrence(id, rule) }
    }

    /** Saves edited content (title, notes, date, time, priority, course, estimate). */
    fun update(task: Task) {
        val current = findTask(task.id) ?: return
        if (current == task) return
        launchReporting("Couldn't save the task.") { repository.update(task) }
    }

    private fun nextSuffix(next: Task?): String =
        next?.dueDate?.let { date ->
            " · next ${formatRelativeDateInSentence(date, today())}"
        }.orEmpty()

    // Subtasks

    fun addSubtask(taskId: String, title: String) {
        if (normalizeTitle(title) == null) return
        launchReporting("Couldn't add the subtask.") { repository.addSubtask(taskId, title) }
    }

    fun setSubtaskDone(subtask: Subtask, done: Boolean) {
        launchReporting("Couldn't update the subtask.") { repository.setSubtaskDone(subtask.id, done) }
    }

    fun renameSubtask(subtask: Subtask, title: String) {
        if (normalizeTitle(title) == null) return deleteSubtask(subtask)
        if (title.trim() == subtask.title) return
        launchReporting("Couldn't rename the subtask.") { repository.renameSubtask(subtask.id, title) }
    }

    fun deleteSubtask(subtask: Subtask) {
        launchReporting("Couldn't delete the subtask.") {
            val deleted = repository.deleteSubtask(subtask.id) ?: return@launchReporting
            showNotice(ActionNotice("Deleted “${deleted.title}”") { repository.restoreSubtask(deleted) })
        }
    }

    fun delete(id: String) {
        if (findTask(id) == null) return
        val ids = rowIds()
        val index = ids.indexOf(id)
        val neighbour = ids.getOrNull(index + 1) ?: ids.getOrNull(index - 1)
        launchReporting("Couldn't delete the task.") {
            val deleted = repository.delete(id) ?: return@launchReporting
            _state.update { if (it.selectedId == id) it.copy(selectedId = neighbour) else it }
            showNotice(ActionNotice("Deleted “${deleted.title}”") {
                repository.restore(deleted)
                select(deleted.id)
            })
        }
    }

    fun setPriority(id: String, priority: Priority) {
        if (findTask(id)?.priority == priority) return
        launchReporting("Couldn't change the priority.") { repository.setPriority(id, priority) }
    }

    fun setDue(id: String, preset: DuePreset) {
        val day = today()
        val date = when (preset) {
            DuePreset.Today -> day
            DuePreset.Tomorrow -> day.plus(1, DateTimeUnit.DAY)
            DuePreset.NextWeek -> day.plus(8 - day.dayOfWeek.isoDayNumber, DateTimeUnit.DAY) // next Monday
            DuePreset.None -> null
        }
        launchReporting("Couldn't change the due date.") { repository.setDueDate(id, date) }
    }

    fun startEdit(id: String) {
        if (findTask(id) != null) _state.update { it.copy(selectedId = id, editingId = id) }
    }

    fun cancelEdit() = _state.update { it.copy(editingId = null) }

    /**
     * Saves an inline edit of the title and due date (with optional time, "fri 14:00").
     * Blank date text clears both. Invalid input keeps the row in edit mode and
     * explains why.
     */
    fun commitEdit(id: String, title: String, dueText: String) {
        val task = findTask(id) ?: return cancelEdit()
        if (normalizeTitle(title) == null) return showNotice(ActionNotice("A task needs a title.", isError = true))
        val due = if (dueText.isBlank()) null else parseDue(dueText, today())
            ?: return showNotice(ActionNotice("“${dueText.trim()}” isn't a date Daybook understands.", isError = true))
        _state.update { it.copy(editingId = null) }
        update(task.copy(title = title, dueDate = due?.date, dueTime = due?.time))
    }

    fun undo() {
        val undo = _state.value.notice?.undo ?: return
        dismissNotice()
        launchReporting("Couldn't undo.") { undo() }
    }

    fun dismissNotice() {
        noticeTimeout?.cancel()
        _state.update { it.copy(notice = null) }
    }

    /** Shows [notice] and clears it after [NOTICE_DURATION_MS] unless replaced first. */
    fun showNotice(notice: ActionNotice) {
        noticeTimeout?.cancel()
        _state.update { it.copy(notice = notice) }
        noticeTimeout = scope.launch {
            delay(NOTICE_DURATION_MS)
            _state.update { if (it.notice === notice) it.copy(notice = null) else it }
        }
    }

    /**
     * Runs a write; a failure becomes an error notice instead of a crash. Broken
     * rules (ValidationException) explain themselves; anything else shows [failure].
     */
    fun launchReporting(failure: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val message = if (e is ValidationException) e.message ?: failure else failure
                showNotice(ActionNotice(message, isError = true))
            }
        }
    }

    companion object {
        const val NOTICE_DURATION_MS = 6_000L
        const val COMPLETION_SETTLE_MS = 420L
    }
}
