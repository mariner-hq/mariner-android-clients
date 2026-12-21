---
id: 010
title: "Offline storage is account-scoped and disposable"
status: accepted
area: android
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-010.sh
  - core/offline/src/test/kotlin/blue/mariner/mariner/core/offline/OfflineStoragePathsTest.kt
  - core/offline/src/test/kotlin/blue/mariner/mariner/core/offline/OfflineDatabaseTest.kt
---

# ADR-010: Offline storage is account-scoped and disposable

## Rule

1. Offline index data lives in Room under `core:offline`; background sync uses
   WorkManager. Both are scoped to the normalized server key and signed-in
   account, with exported schemas.
2. Downloaded media files are cache-like: clearing sign-out, revoking a device
   or expiring a download removes local rows and files without affecting
   server data.
3. `OfflineStoragePaths` partitions directories by hashed server and account
   keys, sanitizes path components, and rejects any path escaping its owning
   root; expired or missing files are removed from the index on reconciliation.
4. Server calls triggered by sync use the shared API boundary and session
   expiry handling; offline state never bypasses authorization.

## Enforcement

- `scripts/adr/guards/adr-010.sh` checks the Room database, exported schema,
  server-and-account scoping, safe storage paths, WorkManager dependency and
  that no other core module imports `androidx.room`.

## Amendments

- 2026-12-21 -- M4 formalizes one local copy per item per server/account
  (download-scoped identity remains additive work); sync must never delete a
  committed ready local copy when another server rendition appears. Sign-out
  and expiry purge is local-only and never deletes server download records;
  pending local deletion/purge markers block metadata resurrection until
  cleanup completes. Explicit user download deletion remains the only remote
  cleanup path. Local playback resume/completion is stored account-scoped
  alongside the copy and cleared on delete/purge/expiry.

## Consequences

- Offline behavior is isolated to one module and can be wiped safely on logout.
