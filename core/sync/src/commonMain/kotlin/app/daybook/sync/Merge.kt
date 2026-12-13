package app.daybook.sync

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/*
 * Resolving concurrent changes to one record: a three-way merge of what this device
 * last saw from the server (base), what it has now (local) and what the server has now
 * (remote). Deterministic and clock-free, so every device reaches the same result.
 *
 * Rules, in order:
 * 1. Both sides agree: nothing to resolve.
 * 2. An edit beats a deletion. A record deleted on one side and changed on the other is
 *    kept, with the change. A deletion of something nobody else changed stands.
 * 3. Otherwise field by field (or group by group, see [EntitySpec.groups]): a field
 *    changed on one side only takes that change, so edits to different fields combine.
 * 4. A field changed differently on both sides takes the server's value, which was
 *    accepted first. The local value is reported as a [Conflict] so it can be shown and
 *    recovered; nothing is silently lost.
 * 5. Bookkeeping timestamps never conflict: the earliest creation and latest update win.
 * 6. A column missing from one side (written by an older app version) is unchanged there,
 *    so old clients never erase fields they don't know about.
 */

/** A value that lost a conflict, or a deletion that was overruled. */
data class Conflict(
    /** The field or group of fields, comma-separated; "record" for a deletion. */
    val fields: String,
    val localValue: String?,
    val remoteValue: String?,
    val resolution: String,
)

/** @param merged the record to keep; null means it stays deleted */
data class MergeResult(val merged: JsonObject?, val conflicts: List<Conflict>)

fun mergeRecords(spec: EntitySpec, base: JsonObject?, local: JsonObject?, remote: JsonObject?): MergeResult {
    if (local == remote) return MergeResult(remote, emptyList())
    if (local == null) {
        // Deleted here.
        return if (base != null && sameContent(spec, remote!!, base)) MergeResult(null, emptyList())
        else MergeResult(remote, listOf(Conflict("record", "deleted", "edited", "Deleted here but changed on another device; kept the change.")))
    }
    if (remote == null) {
        // Deleted on the server.
        return if (base != null && sameContent(spec, local, base)) MergeResult(null, emptyList())
        else MergeResult(local, listOf(Conflict("record", "edited", "deleted", "Deleted on another device but changed here; kept the change.")))
    }

    val bookkeeping = setOfNotNull(spec.createdColumn, spec.updatedColumn)
    val skip = bookkeeping + spec.keyColumns
    val columns = (local.keys + remote.keys + base.orEmpty().keys).filterNot { it in skip }.distinct().sorted()
    val grouped = spec.groups.map { g -> g.filter { it in columns }.sorted() }.filter { it.isNotEmpty() }
    val inGroups = grouped.flatten().toSet()
    val units: List<List<String>> = grouped + columns.filterNot { it in inGroups }.map { listOf(it) }

    val result = LinkedHashMap<String, JsonElement>()
    spec.keyColumns.forEach { k -> (remote[k] ?: local[k])?.let { result[k] = it } }
    val conflicts = mutableListOf<Conflict>()
    for (unit in units) {
        // A column one side doesn't have at all (an older app version) counts as unchanged there.
        val l = unit.associateWith { local[it] ?: base?.get(it) ?: remote[it] ?: JsonNull }
        val r = unit.associateWith { remote[it] ?: base?.get(it) ?: local[it] ?: JsonNull }
        val b = base?.let { bo -> unit.associateWith { bo[it] ?: JsonNull } }
        val chosen = when {
            l == r -> l
            b != null && l == b -> r
            b != null && r == b -> l
            else -> {
                conflicts += Conflict(unit.joinToString(","), describe(l), describe(r), "Changed on both devices; kept the other device's value.")
                r
            }
        }
        result.putAll(chosen)
    }
    spec.createdColumn?.let { c -> pick(local[c], remote[c], earliest = true)?.let { result[c] = it } }
    spec.updatedColumn?.let { c -> pick(local[c], remote[c], earliest = false)?.let { result[c] = it } }
    return MergeResult(JsonObject(result), conflicts)
}

/** Equal apart from bookkeeping timestamps. */
fun sameContent(spec: EntitySpec, a: JsonObject, b: JsonObject): Boolean {
    val skip = setOfNotNull(spec.createdColumn, spec.updatedColumn)
    val keys = (a.keys + b.keys) - skip
    return keys.all { (a[it] ?: JsonNull) == (b[it] ?: JsonNull) }
}

private fun pick(a: JsonElement?, b: JsonElement?, earliest: Boolean): JsonElement? {
    val x = (a as? JsonPrimitive)?.longOrNull
    val y = (b as? JsonPrimitive)?.longOrNull
    return when {
        x == null -> b ?: a
        y == null -> a
        earliest -> if (x <= y) a else b
        else -> if (x >= y) a else b
    }
}

private fun describe(values: Map<String, JsonElement>): String? =
    if (values.size == 1) values.values.single().let { if (it is JsonNull) null else (it as? JsonPrimitive)?.content ?: it.toString() }
    else values.entries.joinToString(", ") { (k, v) -> "$k=" + if (v is JsonNull) "∅" else (v as? JsonPrimitive)?.content ?: v.toString() }
