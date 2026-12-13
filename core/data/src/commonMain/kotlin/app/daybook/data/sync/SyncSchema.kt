package app.daybook.data.sync

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.daybook.sync.EntitySpec
import app.daybook.sync.KeySeparator
import app.daybook.sync.SyncCatalog
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Change capture and generic row access for the synced tables.
 *
 * Every insert, update and delete on a synced table marks the record in sync_outbox from
 * a trigger, inside the same transaction as the change: a change is either saved and
 * queued, or neither. The repositories know nothing about sync.
 */

/** (Re)creates the change-capture triggers. Run whenever the database is opened. */
fun installSyncTriggers(driver: SqlDriver) {
    for (spec in SyncCatalog.entities) {
        val t = spec.name
        listOf("insert", "update", "delete").forEach { driver.execute(null, "DROP TRIGGER IF EXISTS sync_${t}_$it", 0) }
        val guard = "NOT EXISTS (SELECT 1 FROM sync_applying)"
        fun key(row: String) = spec.keyColumns.joinToString(" || '$KeySeparator' || ") { "$row.$it" }
        fun only(row: String) = spec.syncedKeys?.let { keys -> " AND $row.${spec.keyColumns.single()} IN (${keys.joinToString { "'$it'" }})" }.orEmpty()
        // Not INSERT OR IGNORE: inside a trigger, the outer statement's conflict policy
        // (say, INSERT OR REPLACE) overrides it, and a REPLACE would wipe an in-flight send.
        fun mark(row: String, onlyIf: String = "1") =
            "INSERT INTO sync_outbox(entity, entity_id, generation) SELECT '$t', ${key(row)}, 0 " +
                "WHERE $onlyIf AND NOT EXISTS (SELECT 1 FROM sync_outbox WHERE entity = '$t' AND entity_id = ${key(row)}); " +
                "UPDATE sync_outbox SET generation = generation + 1 WHERE $onlyIf AND entity = '$t' AND entity_id = ${key(row)};"
        driver.execute(null, "CREATE TRIGGER sync_${t}_insert AFTER INSERT ON $t WHEN $guard${only("NEW")} BEGIN ${mark("NEW")} END", 0)
        // A key change (rare) is a deletion of the old record and a new one.
        driver.execute(null, "CREATE TRIGGER sync_${t}_update AFTER UPDATE ON $t WHEN $guard${only("NEW")} BEGIN ${mark("OLD", onlyIf = "${key("OLD")} <> ${key("NEW")}")} ${mark("NEW")} END", 0)
        driver.execute(null, "CREATE TRIGGER sync_${t}_delete AFTER DELETE ON $t WHEN $guard${only("OLD")} BEGIN ${mark("OLD")} END", 0)
    }
}

/** Reads and writes any synced table's rows as JSON objects of column -> value. */
internal class RowCodec(private val driver: SqlDriver) {
    private data class Column(val name: String, val type: String)

    private val columns = HashMap<String, List<Column>>()

    private fun columnsOf(table: String): List<Column> = columns.getOrPut(table) {
        driver.executeQuery(
            null,
            "PRAGMA table_info($table)",
            { c -> QueryResult.Value(buildList { while (c.next().value) add(Column(c.getString(1)!!, c.getString(2).orEmpty().uppercase())) }) },
            0,
        ).value
    }

    fun idOf(spec: EntitySpec, data: JsonObject): String =
        spec.keyColumns.joinToString(KeySeparator) { (data[it] as? JsonPrimitive)?.content.orEmpty() }

    private fun keys(spec: EntitySpec, id: String): List<String> = id.split(KeySeparator, limit = spec.keyColumns.size)

    private fun where(spec: EntitySpec) = spec.keyColumns.joinToString(" AND ") { "$it = ?" }

    fun read(spec: EntitySpec, id: String): JsonObject? {
        val cols = columnsOf(spec.name)
        val keys = keys(spec, id)
        if (keys.size != spec.keyColumns.size) return null
        return driver.executeQuery(
            null,
            "SELECT ${cols.joinToString { it.name }} FROM ${spec.name} WHERE ${where(spec)}",
            { c -> QueryResult.Value(if (c.next().value) JsonObject(cols.withIndex().associate { (i, col) -> col.name to value(c, i, col) }) else null) },
            keys.size,
        ) { keys.forEachIndexed { i, k -> bindString(i, k) } }.value
    }

    /** Inserts or updates in place. Never REPLACE: that would delete the row and cascade to its children. */
    fun write(spec: EntitySpec, data: JsonObject) {
        val cols = columnsOf(spec.name).filter { it.name in data }
        val others = cols.filter { it.name !in spec.keyColumns }
        val update = if (others.isEmpty()) "DO NOTHING" else "DO UPDATE SET " + others.joinToString { "${it.name} = excluded.${it.name}" }
        driver.execute(
            null,
            "INSERT INTO ${spec.name}(${cols.joinToString { it.name }}) VALUES (${cols.joinToString { "?" }}) " +
                "ON CONFLICT(${spec.keyColumns.joinToString()}) $update",
            cols.size,
        ) {
            cols.forEachIndexed { i, col ->
                val v = data[col.name] as? JsonPrimitive
                when {
                    v == null || v is JsonNull -> bindString(i, null)
                    col.type.contains("INT") -> bindLong(i, v.longOrNull ?: v.booleanOrNull?.let { if (it) 1L else 0L } ?: v.content.toLongOrNull())
                    col.type.contains("REAL") -> bindDouble(i, v.doubleOrNull)
                    else -> bindString(i, v.content)
                }
            }
        }
    }

    fun delete(spec: EntitySpec, id: String) {
        val keys = keys(spec, id)
        if (keys.size != spec.keyColumns.size) return
        driver.execute(null, "DELETE FROM ${spec.name} WHERE ${where(spec)}", keys.size) { keys.forEachIndexed { i, k -> bindString(i, k) } }
    }

    /** Queues every row of every synced table for upload (first sign-in, or a resync). */
    fun enqueueAll() {
        for (spec in SyncCatalog.entities) {
            val key = spec.keyColumns.joinToString(" || '$KeySeparator' || ")
            val only = spec.syncedKeys?.let { keys -> " WHERE ${spec.keyColumns.single()} IN (${keys.joinToString { "'$it'" }})" }.orEmpty()
            driver.execute(null, "INSERT OR IGNORE INTO sync_outbox(entity, entity_id, generation) SELECT '${spec.name}', $key, 1 FROM ${spec.name}$only", 0)
        }
    }

    /**
     * Fixes rows whose parent is gone after remote changes were applied (say, an
     * assignment added here to a course deleted on another device). Each orphan gets what
     * its foreign key says happens on delete: removed (CASCADE) or unlinked (SET NULL).
     * Done with the triggers live, so the fix syncs back like any local change.
     */
    fun repairOrphans() {
        repeat(10) {
            val violations = driver.executeQuery(
                null,
                "PRAGMA foreign_key_check",
                { c -> QueryResult.Value(buildList { while (c.next().value) add(Triple(c.getString(0)!!, c.getLong(1)!!, c.getLong(3)!!)) }) },
                0,
            ).value
            if (violations.isEmpty()) return
            for ((table, rowid, fkid) in violations) {
                val fk = driver.executeQuery(
                    null,
                    "PRAGMA foreign_key_list($table)",
                    { c ->
                        var found: Pair<String, String>? = null
                        while (c.next().value) if (c.getLong(0) == fkid) found = c.getString(3)!! to c.getString(6).orEmpty()
                        QueryResult.Value(found)
                    },
                    0,
                ).value ?: continue
                val (column, onDelete) = fk
                if (onDelete.equals("SET NULL", ignoreCase = true)) {
                    driver.execute(null, "UPDATE $table SET $column = NULL WHERE rowid = ?", 1) { bindLong(0, rowid) }
                } else {
                    driver.execute(null, "DELETE FROM $table WHERE rowid = ?", 1) { bindLong(0, rowid) }
                }
            }
        }
    }

    private fun value(c: SqlCursor, i: Int, col: Column): JsonElement = when {
        col.type.contains("INT") -> c.getLong(i)?.let(::JsonPrimitive) ?: JsonNull
        col.type.contains("REAL") -> c.getDouble(i)?.let(::JsonPrimitive) ?: JsonNull
        else -> c.getString(i)?.let(::JsonPrimitive) ?: JsonNull
    }
}
