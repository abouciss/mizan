package app.daybook.data.sync

import app.daybook.domain.repository.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Wait before retry number [failures] (1-based): doubling from 2s up to 5 minutes, with
 * random jitter (50–100%) so many devices coming back online don't all retry together.
 */
fun retryDelay(failures: Int, random: Random): Duration {
    val exponent = (failures - 1).coerceIn(0, 20)
    val ceiling = minOf(MaxRetryDelay.inWholeMilliseconds, 2_000L shl exponent)
    return (ceiling * (0.5 + random.nextDouble() * 0.5)).toLong().milliseconds
}

val MaxRetryDelay: Duration = 5.minutes

/**
 * Runs sync in the background: shortly after local changes (debounced, so a burst of
 * edits goes in one request), every [interval] to pick up other devices' changes, at
 * once on request, and after failures with backoff. Never blocks the app; it only
 * publishes [status].
 */
class SyncScheduler(
    private val runner: SyncRunner,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val random: Random = Random.Default,
    private val debounce: Duration = 1.5.seconds,
    private val interval: Duration = 1.minutes,
) {
    private enum class Signal { LocalChange, Now }

    private val signals = Channel<Signal>(Channel.CONFLATED)
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.SignedOut)
    val status: StateFlow<SyncStatus> = _status
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { loop() }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** A local change was saved: sync soon. */
    fun localChange() {
        signals.trySend(Signal.LocalChange)
    }

    /** Sync now (also after signing in). */
    fun requestSync() {
        signals.trySend(Signal.Now)
    }

    private suspend fun loop() {
        var failures = 0
        var retryAt = clock.now()
        var wait: Duration? = Duration.ZERO
        while (true) {
            val signal = when (wait) {
                Duration.ZERO -> Signal.Now
                null -> signals.receive()
                else -> withTimeoutOrNull(wait) { signals.receive() }
            }
            // Everything below can fail (the network, but also the local database); any
            // failure is reported and retried with backoff. An exception escaping here would
            // end background sync for the session, and on iOS take the app down with it.
            try {
                if (signal == Signal.LocalChange && failures > 0) {
                    // Offline: local edits don't cut the backoff short; they go at the next retry.
                    val left = retryAt - clock.now()
                    if (left > Duration.ZERO) {
                        wait = left
                        continue
                    }
                }
                if (signal == Signal.LocalChange) {
                    // Let a burst of edits settle, then go only if there is something to send.
                    delay(debounce)
                    // A request to sync now that came in meanwhile still gets its sync.
                    val requested = signals.tryReceive().getOrNull() == Signal.Now
                    if (!requested && runner.pendingCount() == 0 && failures == 0) {
                        wait = interval
                        continue
                    }
                }
                // Checked after the debounce: signing in or out may have happened during it.
                if (!runner.isSignedIn()) {
                    _status.value = if (runner.sessionExpired()) SyncStatus.NeedsSignIn(runner.pendingCount()) else SyncStatus.SignedOut
                    wait = null // until something happens (sign-in sends Now)
                    continue
                }
                _status.value = SyncStatus.Syncing(runner.pendingCount())
                runner.sync()
                failures = 0
                _status.value = SyncStatus.Synced(clock.now(), runner.pendingCount())
                wait = interval
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncException.Unauthorized) {
                wait = null
                _status.value = runCatching {
                    // Still holding a token means the server refused it. Otherwise the person
                    // signed out while this run was starting, which is not an ended session.
                    if (runner.isSignedIn()) {
                        runner.endSession()
                        SyncStatus.NeedsSignIn(runner.pendingCount())
                    } else {
                        SyncStatus.SignedOut
                    }
                }.getOrElse { SyncStatus.NeedsSignIn(0) }
            } catch (e: Exception) {
                failures++
                val delayFor = retryDelay(failures, random)
                retryAt = clock.now() + delayFor
                val reason = (e as? SyncException)?.message ?: "Sync failed."
                val pending = runCatching { runner.pendingCount() }.getOrDefault(0)
                _status.value = SyncStatus.Offline(reason, retryAt, pending)
                wait = delayFor
            }
        }
    }
}
