---
id: 010
title: "Offline storage is account-scoped and disposable"
status: accepted
area: android
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-010.sh
---

# ADR-010: Offline storage is account-scoped and disposable

## Rule

1. Offline index data lives in Room under `core:offline`; background sync uses
   WorkManager. Both are scoped to the signed-in account.
2. Downloaded media files are cache-like: clearing sign-out, revoking a device
   or expiring a download removes local rows and files without affecting
   server data.
3. File paths never escape the app's account-scoped download root; expired or
   missing files are removed from the index on reconciliation.
4. Server calls triggered by sync use the shared API boundary and session
   expiry handling; offline state never bypasses authorization.

## Enforcement

- `scripts/adr/guards/adr-010.sh` checks the Room database and WorkManager
  scaffolding exist under `core:offline` and no other core module imports
  `androidx.room`.

## Consequences

- Offline behavior is isolated to one module and can be wiped safely on logout.
