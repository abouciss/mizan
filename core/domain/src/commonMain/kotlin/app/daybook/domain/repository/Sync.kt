package app.daybook.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Instant

/*
 * Cloud sync, as the UI sees it. Daybook works the same with or without it: every
 * change is saved locally first, and sync carries it to the account's other devices
 * whenever a connection allows.
 */

sealed interface SyncStatus {
    /** No account: everything stays on this device. */
    data object SignedOut : SyncStatus

    /** The session ended (expired or revoked); local changes wait until signing in again. */
    data class NeedsSignIn(val pending: Int) : SyncStatus

    data class Syncing(val pending: Int) : SyncStatus

    /** Up to date as of [at] (this device's clock), apart from [pending] changes made since. */
    data class Synced(val at: Instant, val pending: Int) : SyncStatus

    /** The last attempt failed; it is retried automatically at [retryAt]. */
    data class Offline(val reason: String, val retryAt: Instant, val pending: Int) : SyncStatus
}

data class SyncAccountInfo(val server: String, val email: String, val signedIn: Boolean)

/** A change that conflict resolution overruled, kept so nothing is lost silently. */
data class SyncConflictInfo(
    val what: String,
    val fields: String,
    val localValue: String?,
    val remoteValue: String?,
    val resolution: String,
    val at: Instant,
)

/** Thrown by sign-in for problems the person can fix: wrong password, taken email, bad address. */
class SyncSignInException(message: String) : Exception(message)

interface SyncAccount {
    val status: StateFlow<SyncStatus>
    val account: Flow<SyncAccountInfo?>
    val conflicts: Flow<List<SyncConflictInfo>>

    /**
     * Signs in, or creates the account. Signing in to a different account than before
     * uploads this device's data to it; signing back in to the same one carries on.
     */
    suspend fun signIn(server: String, email: String, password: String, createAccount: Boolean)

    /** Ends the session. Local data stays; changes made meanwhile sync after signing in again. */
    suspend fun signOut()

    fun syncNow()

    suspend fun clearConflicts()
}
