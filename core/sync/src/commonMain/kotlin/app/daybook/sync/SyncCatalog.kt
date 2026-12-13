package app.daybook.sync

/*
 * What is synced: one entity per local table. Device-specific state (the theme, sync's
 * own bookkeeping) is not.
 */

/**
 * @param keyColumns the primary key; a record's id is their values joined by [KeySeparator]
 * @param groups columns that only make sense together (a date and its time, a repeat
 *   rule's parts). A merge takes a group from one side whole, never mixes it
 * @param createdColumn / [updatedColumn] bookkeeping timestamps from device clocks. They
 *   never decide anything: a merge keeps the earliest creation and the latest update
 * @param syncedKeys for key/value tables, the only keys that sync; null means every row
 */
data class EntitySpec(
    val name: String,
    val keyColumns: List<String> = listOf("id"),
    val groups: List<Set<String>> = emptyList(),
    val createdColumn: String? = "created_at",
    val updatedColumn: String? = "updated_at",
    val syncedKeys: Set<String>? = null,
)

const val KeySeparator = "|"

object SyncCatalog {
    val entities: List<EntitySpec> = listOf(
        EntitySpec("course"),
        EntitySpec("grade"),
        EntitySpec(
            "task_series",
            groups = listOf(setOf("frequency", "repeat_interval", "weekdays", "start_date", "until_date")),
            updatedColumn = null,
        ),
        EntitySpec("task", groups = listOf(setOf("due_date", "due_time"), setOf("series_id", "occurrence_date"))),
        EntitySpec("subtask", createdColumn = null, updatedColumn = null),
        EntitySpec("assignment", groups = listOf(setOf("due_date", "due_time"))),
        EntitySpec(
            "calendar_event",
            groups = listOf(
                setOf("date", "start_minute", "end_minute", "time_zone"),
                setOf("frequency", "repeat_interval", "weekdays", "until_date"),
            ),
        ),
        EntitySpec(
            "event_exception",
            keyColumns = listOf("event_id", "occurrence_date"),
            groups = listOf(setOf("cancelled", "date", "start_minute", "end_minute")),
            createdColumn = null,
            updatedColumn = null,
        ),
        EntitySpec(
            "study_session",
            groups = listOf(setOf("date", "start_minute"), setOf("assignment_id", "task_id", "exam_event_id", "exam_date")),
        ),
        EntitySpec("setting", keyColumns = listOf("key"), createdColumn = null, updatedColumn = null, syncedKeys = setOf("study_preferences", "display_name")),
    )

    private val byName = entities.associateBy { it.name }

    operator fun get(name: String): EntitySpec? = byName[name]
}
