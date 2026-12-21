# core:offline

Server/account-scoped Room index, private local file store, local playback
resume state and WorkManager download boundary for offline media.

## Storage layout and privacy

- `OfflineStoragePaths` partitions directories by hashed normalized server and
  account keys under the app-private `OfflineStorageRoot.privateRoot(context)`
  (`noBackupFilesDir/offline-downloads`), which stays out of backup and device
  transfer.
- Local files live below the account root at hashed item directories. Staging
  files are temporary siblings; commit is an atomic rename inside the account
  root after containment and traversal checks.
- The Room database is exported at `schemas/`; schema versions 1, 2 and 3 are
  preserved additively. There is no destructive fallback.
- `OfflineMigrations.MIGRATION_1_2` extends the v1 scaffold table. Legacy v1
  `READY` rows have an empty `relativePath`; `restoreLocalCatalogue` explicitly
  removes them from the index without touching their legacy absolute
  `filePath`.
- `OfflineMigrations.MIGRATION_2_3` adds `hdr`, `deliveredMode`,
  `subtitleTrackId`, `remoteCleanupPending`, the
  `offline_playback_state` table and normalizes legacy purge markers to
  local-only.

## M4 single-copy-per-item invariant

- The primary key remains `(serverKey, accountId, itemId)`; `downloadId` is
  additive server metadata and is not part of the local identity in M4.
- Once a row is `READY` with a committed local copy, server sync with a
  different `downloadId` (for example a newly preparing rendition) never
  deletes or overwrites that copy. `upsertServerDownload` keeps and returns the
  existing row.
- A non-ready row (queued, downloading, failed or expired) may adopt a new
  server `downloadId` when it has no committed local copy. A pending deletion
  row is never resurrected.
- Local playback resume state is keyed by the same
  `(serverKey, accountId, itemId)` single-copy key.

## Purge and deletion semantics

- Sign-out and expiry purges are local-only per ADR-010:
  `OfflineDownloadCoordinator.signOutPurge` cancels queued work and calls
  `OfflineDownloadRepository.purgeAccount`; no remote cleaner is invoked and
  no server download record is deleted.
- Account purge markers are durable. While a marker exists, sync writes,
  server state updates and progress updates refuse to resurrect rows or files;
  `isPurgePending` and `observePurgePending` let sync detect the marker.
- Local cleanup failures retain the marker and deleting rows for local retry
  via `retryPendingDeletions` or `restoreLocalCatalogue`; no network is needed.
- `OfflineRemoteDownloadCleaner` is used only for explicit user-initiated
  `deleteDownload`. A failed remote cleanup sets the row's
  `remoteCleanupPending` marker and is retried only through
  `retryPendingDeletions(cleaner)`.

## Local playback resume

- `OfflinePlaybackStateEntity` stores `positionSeconds`, `durationSeconds`,
  `completed` and `updatedAt` per account/item.
- `OfflineDownloadRepository.saveLocalPlaybackState` validates finite,
  non-negative values, clamps position to a positive duration and marks
  `completed` at 95 percent of a known duration (or when explicitly completed).
- `readLocalPlaybackState` and `readLocalResume` return state only for a valid
  unexpired ready local copy; `lookupLocalCopy` also includes the resume state.
- `clearLocalPlaybackState` removes one item; delete, purge, expiry, missing
  file reconciliation and failure cleanup remove resume state automatically.

## WorkManager and app-mobile seam

- `WorkManagerDownloadQueue` schedules unique work per server/account/item/
  download with `NetworkType.CONNECTED` and exponential backoff, and cancels by
  unique name or account tag. WorkManager input contains only non-secret IDs.
- `OfflineDownloadWorker` reads `DownloadWorkRuntimeRegistry`. If the runtime
  is unavailable it returns `Result.retry()` so a backed-off retry can run once
  the app installs the runtime instead of terminally failing the work.
- app-mobile implements `DownloadWorkRuntime` with:
  - `OfflineDownloadRepository` built over `OfflineDatabase.open(context)` and
    `OfflineFileStore(OfflineStorageRoot.privateRoot(context))`.
  - `DownloadFileTransport` streaming the server download file through the
    scoped `core:api` transport into the supplied staging destination.
  - `DownloadSessionOwnership` checking the active session's normalized server
    key and account/user ID before start, commit and publish.
- app-mobile calls `DownloadWorkRuntimeRegistry.install(runtime)` at startup,
  builds `WorkManagerDownloadQueue` from `WorkManager`, and coordinates queue
  and repository through `OfflineDownloadCoordinator`.
