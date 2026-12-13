package app.daybook.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * The sync protocol, version 1. JSON over HTTPS; every call but register and login
 * carries "Authorization: Bearer <token>".
 *
 *   POST /v1/auth/register   Credentials -> Session
 *   POST /v1/auth/login      Credentials -> Session
 *   POST /v1/auth/logout     -> 204 (ends this session)
 *   POST /v1/sync/push       PushRequest -> PushResponse
 *   GET  /v1/sync/pull?since=<cursor>&limit=<n> -> PullResponse
 *
 * A record is one row of one synced table ([SyncCatalog]), identified by entity name and
 * a stable id chosen by the client that created it. Its data is the row as a JSON object
 * of column -> value. The server never looks inside the data: it orders writes, detects
 * conflicts and keeps history; merging is the client's job (see [mergeRecords]).
 *
 * Versions and order come from the server alone. Each accepted write gives the record
 * version + 1 and the account a new sequence number (seq); pulling "everything after
 * seq N" therefore never depends on any device's clock.
 */

/** Wire format shared by client and server. Unknown fields are ignored for forward compatibility. */
val SyncJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class Credentials(val email: String, val password: String, val deviceName: String? = null)

@Serializable
data class Session(val token: String, val userId: String, val email: String)

/**
 * One change to one record.
 *
 * @param mutationId chosen by the client and reused on every retry of this exact change,
 *   so a request repeated after a lost response is applied once
 * @param baseVersion the server version this change was made on top of; 0 for a record
 *   the client believes is new
 * @param data the whole row; null for a deletion
 */
@Serializable
data class Mutation(
    val mutationId: String,
    val entity: String,
    val id: String,
    val baseVersion: Long,
    val deleted: Boolean,
    val data: JsonObject? = null,
)

@Serializable
data class PushRequest(val deviceId: String, val mutations: List<Mutation>)

@Serializable
enum class MutationStatus {
    /** Accepted now; [MutationResult.version] is the record's new version. */
    Applied,

    /** Accepted by an earlier request with the same mutation id; nothing was changed again. */
    Duplicate,

    /** The record moved on since baseVersion; [MutationResult.current] is what the server has. */
    Conflict,

    /** Never acceptable (unknown entity, malformed data); retrying won't help. */
    Rejected,
}

@Serializable
data class MutationResult(
    val mutationId: String,
    val status: MutationStatus,
    val version: Long? = null,
    val current: RemoteRecord? = null,
    val message: String? = null,
)

@Serializable
data class PushResponse(val results: List<MutationResult>)

/** A record as the server has it. A deletion is kept as a tombstone: deleted, no data. */
@Serializable
data class RemoteRecord(
    val entity: String,
    val id: String,
    val version: Long,
    val seq: Long,
    val deleted: Boolean,
    val data: JsonObject? = null,
)

/**
 * @param cursor pass as `since` next time; every change up to it has been returned
 * @param hasMore more changes are waiting: pull again straight away
 */
@Serializable
data class PullResponse(val changes: List<RemoteRecord>, val cursor: Long, val hasMore: Boolean)

@Serializable
data class ErrorBody(val error: String)

object SyncLimits {
    const val MaxMutationsPerPush = 500
    const val MaxPullPage = 1000
    const val DefaultPullPage = 500
    const val MinPasswordLength = 8
    const val MaxPasswordLength = 1024

    /** Largest record, as JSON. Bounds a full push to MaxMutationsPerPush × this. */
    const val MaxRecordBytes = 64 * 1024
}
