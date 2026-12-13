# Cloud sync

Daybook is local-first. Every change is written to the device's SQLite database and the
app never waits for the network. Sync is an optional layer that carries changes between
an account's devices whenever a connection allows. With no account, or offline for
months, the app behaves the same.

```
 device                                        server (Ktor + PostgreSQL)
 ──────                                        ──────
 repositories ──write──▶ SQLite tables
                           │ triggers (same transaction)
                           ▼
                       sync_outbox ──push──▶  records (version, seq, tombstones)
                       sync_record ◀──pull──  mutations (idempotency log)
                       sync_state             users, sessions
```

## Modules

| Where | What |
|---|---|
| `core/sync` | Wire protocol (`Protocol.kt`), the table catalog (`SyncCatalog.kt`) and the merge rules (`Merge.kt`). Shared by the app and the server. |
| `core/data/.../sync` | The client: change capture (`SyncSchema.kt`), `SyncEngine`, `SyncScheduler`, `KtorSyncApi`, `SyncController`. |
| `core/domain/.../Sync.kt` | `SyncAccount` and `SyncStatus`: what the UI sees. |
| `server` | Ktor server: accounts and sessions (`Accounts.kt`), sync store (`SyncStore.kt`), schema (`Database.kt`). |
| `shared/.../settings/SyncSection.kt` | Settings → Sync: sign in, status, conflicts. |

## Data model

**Stable ids.** Every record has a client-generated id (UUID), so a record is the same
record on every device from the moment it is created, and creating it twice (a retry) is
the same as creating it once. Two derived ids: event exceptions are keyed
`event_id|occurrence_date`, and a recurring task's next occurrence is
`series_id~date` (subtasks `…~i`), so two devices completing the same occurrence offline
produce the *same* next occurrence instead of two.

**Records, not operations.** The server stores the latest state of each record as an
opaque JSON object of column values, per `(user, entity, id)`, with:

- `version`: bumped on every accepted write to that record; the unit of conflict detection.
- `seq`: a per-account counter, taken on every accepted write; the order of the change feed.
- `deleted`: a deletion leaves a **tombstone** (no data, `deleted = true`) so other
  devices learn about it. Tombstones are kept forever: the cost is a few bytes per deleted
  record, and it means a device offline for any length of time still converges.

Neither versions nor seqs involve time. **No clock is trusted anywhere in sync:** device
clocks only fill the records' own `created_at`/`updated_at`, which merging treats as
ordinary data (earliest creation, latest update).

**What syncs.** Courses, task series, tasks, subtasks, assignments, calendar events and
their exceptions, study sessions, and the `study_preferences` setting. The theme is
per-device. The catalog in `SyncCatalog.kt` is the single list; the server rejects
anything not in it.

## Client

**Change capture.** Triggers on every synced table (installed when the database opens)
record each insert, update and delete in `sync_outbox`, in the same transaction as the
change itself: a change is either saved *and* queued, or neither. One outbox row per
record (the latest state is what gets sent) with a `generation` counter bumped on every
change. Cascaded deletes fire the triggers too. Repositories know nothing about sync.

**Pushing.** The engine reads the record's current row and sends it as a mutation:
`{mutationId, entity, id, baseVersion, deleted, data}`, where `baseVersion` is the server
version this device last saw (from `sync_record`). Before sending, the exact mutation is
stored on the outbox row (`mutation_id`, `sent_*`). Until the server answers, every retry
re-sends **that same mutation**, even if the record changed meanwhile, so the server can
recognise it. When the answer comes:

| Answer | Meaning | Client does |
|---|---|---|
| Applied | written as `version` | `sync_record` = version + sent data; outbox row removed unless the record changed since (`generation` moved), in which case the newer state goes next |
| Duplicate | this mutation id was applied before (its answer was lost) | same as Applied |
| Conflict | `baseVersion` is stale; the answer carries the current record | three-way merge (below); the merged result is written locally and stays queued only if it differs from the server's |
| Rejected | invalid (unknown table, malformed) | dropped and noted in the conflict log; retrying can't help |

**Pulling.** `GET /v1/sync/pull?since=cursor` returns changes in `seq` order, a page at a
time. Each page is applied in one transaction together with the cursor update, so a pull
interrupted at any point resumes at the first page not yet applied. For each change:
skip it if `sync_record` already has that version (our own write coming back); if the
record has no local changes, write it; if it does, merge. Writes from the server are made
with the `sync_applying` marker set, which the triggers check, so they aren't sent back.
Rows are written with `INSERT … ON CONFLICT DO UPDATE`, never `REPLACE` (which would
delete the row and cascade to its children).

**Order of a sync run.** (1) re-send any mutation whose answer was lost, (2) pull,
(3) push everything queued, (4) pull. Step 1 matters: until the server says whether it
applied a lost write, local edits made since can't be told apart from other devices'
changes (see `anotherDeviceCanSeeAWriteBeforeItsAuthorHearsBack`).

**Orphans.** A child can arrive for a parent deleted here (an assignment added on one
device to a course deleted on another). Foreign keys are deferred while a page is
applied; afterwards `PRAGMA foreign_key_check` finds orphans and each gets what its
foreign key declares: CASCADE removes it, SET NULL unlinks it. These fixes are made as
ordinary local changes, so they sync to the other devices. Net rule: **deleting a parent
wins over children added concurrently elsewhere**, consistent with what deleting it
locally would have done.

**Background.** `SyncScheduler` runs a sync shortly after local changes (debounced 1.5 s,
so a burst of edits is one request), every minute to pick up other devices' changes, at
once from "Sync now", and after failures with exponential backoff: 2 s doubling to a
5 min ceiling, with 50–100 % random jitter so devices coming back online together don't
retry in lockstep. Edits made while offline don't cut the backoff short. A 401 ends the
session (local data and queued changes stay) and sync waits for a new sign-in.

## Conflict resolution

Conflicts are detected by version, on the server, atomically: a write applies only if its
`baseVersion` equals the record's current version. They are resolved on the client by a
deterministic three-way merge of *base* (the server version last seen), *local* and
*remote* (`mergeRecords` in `Merge.kt`):

1. Equal states: nothing to resolve.
2. Fields (or field groups such as date + time, or a recurrence rule) changed on only one
   side take that side's value, so edits to different fields of a record both survive.
3. A field changed on both sides takes the **server's** value, i.e. the edit that reached
   the server first. The local value is recorded in `sync_conflict` and shown under
   Settings → Sync, so nothing is lost silently.
4. **An edit beats a deletion**, in either direction: a record edited on one device and
   deleted on another comes back with the edit. A deletion of a record that wasn't edited
   elsewhere stands.
5. A column absent on one side (an older app version) counts as unchanged there, so old
   clients never erase data they don't know about.

"First to reach the server" is the only ordering used. It is the same for every device,
and it needs no clocks.

## Server

**Endpoints.** `POST /v1/auth/register`, `/v1/auth/login`, `/v1/auth/logout`,
`POST /v1/sync/push`, `GET /v1/sync/pull?since=&limit=`, `GET /health`.

**Accounts and sessions.** Passwords are hashed with PBKDF2-HMAC-SHA256 (210,000
iterations, random salt). A session token is 32 random bytes, sent as a bearer token; the
server stores only its SHA-256 hash. Sessions last 90 days from last use. Login takes as
long for an unknown email as for a wrong password.

**Limits.** A record is at most 64 KiB of JSON and a push at most 500 records, so a valid
push always fits the 40 MiB request limit; sign-in requests are limited to 16 KiB and
passwords to 1,024 characters. Bodies are read with these bounds rather than buffered
whole, so an oversized request is refused before it can exhaust memory.

**Push** runs in one transaction that first locks the account row (`FOR UPDATE`), so an
account's pushes are serialized and `seq` numbers become visible strictly in order: a
puller can never skip a change committed late with a lower seq. Per mutation: validate;
if the mutation id is in the `mutations` log, answer Duplicate with the original version;
if the record already equals the mutation, answer Applied without writing; if
`baseVersion` matches, write and log the mutation id; otherwise answer Conflict with the
current record. Conflicts aren't logged, so a re-sent mutation is evaluated afresh.

**Pull** returns `seq > since` in order, `limit + 1` rows to know whether there is more. A
cursor beyond the account's last seq (the server was restored from a backup) answers
`409 resync_required`; the client then forgets its sync state and re-uploads everything,
which merges cleanly.

**Running it.**

```
DAYBOOK_DB_URL=jdbc:postgresql://localhost:5432/daybook \
DAYBOOK_DB_USER=daybook DAYBOOK_DB_PASSWORD=… PORT=8080 \
./gradlew :server:run
```

Migrations run at start (under an advisory lock, so several instances can start at once).
Serve it behind TLS; the app accepts `http://` only so it can be tried locally.

## Accounts on the device

- **First sign-in** (or signing in to a different account): everything on the device is
  queued for upload. Data already in the account comes down and merges. Records created
  separately on two devices before they were linked are different records, so both are
  kept.
- **Signing back in** to the same account carries on where it stopped.
- **Signing out** ends the session (here and on the server); local data stays.
- The session token is stored in the app's SQLite database. The iOS Keychain would be
  safer and is the next step there.

## Failure scenarios and their tests

Server tests run against PostgreSQL 17 in Testcontainers (Docker or Podman required).
End-to-end tests run several real client databases through the real engine and server,
with a transport that drops requests and responses; each ends by syncing every device and
comparing every synced row.

| Scenario | Test |
|---|---|
| Same request sent twice | `SyncProtocolTest.aRepeatedRequestIsAppliedOnce` |
| Same request sent 20 times at once | `SyncProtocolTest.concurrentDuplicatesAreAppliedExactlyOnce` |
| Ten devices write the same version at once | `SyncProtocolTest.concurrentEditsOnTheSameBaseLetExactlyOneWin` |
| Concurrent pushes never leave gaps in the feed | `SyncProtocolTest.concurrentPushesNeverLeaveGapsInTheHistory` |
| Stale write, then retried on the right base | `SyncProtocolTest.aStaleBaseIsAConflictCarryingTheCurrentRecord` |
| Tombstones, resurrection, double delete | `SyncProtocolTest.deletionsLeaveTombstonesThatCanBeOverruled` |
| Paging, account isolation, invalid input, oversized push | `SyncProtocolTest.*` |
| Sessions: login, logout, expiry, bad tokens | `AuthTest.*` |
| Edits to different fields of one record | `EndToEndTest.editsToDifferentFieldsOfOneRecordBothSurvive` |
| Same field edited on two devices | `EndToEndTest.theSameFieldEditedTwiceKeepsTheFirstToReachTheServerAndRecordsTheOther` |
| Edit vs deletion | `EndToEndTest.anEditBeatsAConcurrentDeletion` |
| Child added to a parent deleted elsewhere | `EndToEndTest.deletingAParentRemovesChildrenAddedElsewhereMeanwhile` |
| Recurring task completed on two devices | `EndToEndTest.aRecurringTaskCompletedOnTwoDevicesMovesOnOnce` |
| Four devices editing and syncing in parallel | `EndToEndTest.manyDevicesSyncingAtOnceConverge` |
| Push applied, response lost | `EndToEndTest.aPushWhoseResponseIsLostIsNotAppliedTwice` |
| Response lost, then more edits | `EndToEndTest.editsMadeWhileAResponseWasLostStillGoThrough` |
| Another device builds on a write whose answer was lost | `EndToEndTest.anotherDeviceCanSeeAWriteBeforeItsAuthorHearsBack` |
| Connection drops mid-pull | `EndToEndTest.anInterruptedPullResumesWhereItStopped` |
| Offline for a month while 700 changes pile up | `EndToEndTest.aDeviceOfflineForLongCatchesUpBothWays` |
| Server restored from an old backup | `EndToEndTest.aServerThatLostItsHistoryGetsEverythingBack` |
| Device clock years off | `EndToEndTest.wrongClocksDecideNothing` |
| Shared vs per-device settings | `EndToEndTest.studyPreferencesSyncButTheThemeStaysOnTheDevice` |
| Data created before signing in | `EndToEndTest.dataFromBeforeSigningInIsUploaded` |
| Session revoked with changes pending | `EndToEndTest.anEndedSessionKeepsChangesUntilSignedInAgain` |
| Oversized bodies, overlong passwords | `AuthTest.oversizedBodiesAreRefusedBeforeBeingRead` |
| UI write while sync writes (desktop, separate connections) | `ConcurrentWritesTest` |
| Records from a newer app version | `ForwardCompatibilityTest` |
| Local database error during background sync | `SyncSchedulerTest.aLocalDatabaseErrorDoesNotStopBackgroundSync` |
| Triggers: capture, cascades, no echo, theme excluded | `ChangeCaptureTest.*` |
| `INSERT OR REPLACE` doesn't wipe an unanswered send | `ChangeCaptureTest.aReplacingWriteDoesNotWipeAChangeAwaitingItsAnswer` |
| Backoff bounds, no overflow | `RetryDelayTest` |
| Debounce, periodic sync, backoff, ended session | `SyncSchedulerTest.*` |
| Merge rules | `MergeTest.*` (core/sync) |

## Known limits

- **No rate limiting.** Login costs ~0.1 s of CPU by design (PBKDF2), so an exposed
  server should sit behind a proxy that rate-limits `/v1/auth/*`.
- **Push batches are sized by count (200), not bytes.** With records at their 64 KiB
  maximum a batch is ~13 MB, which a very slow uplink may not send within the 60 s request
  timeout; such a batch would be retried indefinitely.

- **Restores and other devices.** After a server restore, a device whose cursor is still
  *within* the restored history isn't told to resync, and can miss changes made between
  the backup and the restore. A per-account epoch, changed on restore and checked with
  the cursor, would close this.
- **Tombstones are never collected.** Garbage-collecting them would need to know every
  device has seen them.
- **Conflict granularity** is a field. Two edits to the same description don't merge
  text; the one that reached the server first is kept and the other is in the conflict
  log.
- **Ordering edge.** A subtask restored on one device while its task was deleted on
  another follows rule 4 for itself, but its deleted parent then removes it as an orphan.
  Parent deletion wins.
