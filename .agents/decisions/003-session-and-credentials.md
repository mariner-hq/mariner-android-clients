---
id: 003
title: "Session state has one owner and secrets live only in encrypted storage"
status: accepted
area: core
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-003.sh
  - core/session/src/test/kotlin/blue/mariner/mariner/core/session/AesGcmSessionCipherTest.kt
  - core/session/src/test/kotlin/blue/mariner/mariner/core/session/EncryptedSessionPersistenceTest.kt
  - core/session/src/test/kotlin/blue/mariner/mariner/core/session/SessionStoreSignOutFenceTest.kt
---

# ADR-003: Session state has one owner and secrets live only in encrypted storage

## Rule

1. `core:session` owns the active session and supplies credentials through
   `AuthCredentialsProvider`. Other modules read session state, never token
   storage.
2. Session and device tokens are persisted only through encrypted persistence
   (Android Keystore-backed). Passwords are never persisted, logged or placed in
   saved instance state.
3. Sign-out clears local credentials before the best-effort server logout call.
   Session expiry clears local state and surfaces one contextual unauthorized
   state.
4. Preferences and other non-secret UI state use DataStore; secrets never use
   `SharedPreferences`, plain files or `UserDefaults`-style storage.

## Enforcement

- `scripts/adr/guards/adr-003.sh` checks `core:session` ownership files and
  bans `SharedPreferences` usage in production source.

## Amendments

- 2026-12-21 -- `EncryptedSessionPersistence` stores a serialized session as
  AES-GCM ciphertext in DataStore using an AndroidKeyStore key; corrupt
  ciphertext is cleared fail-closed; `Session` carries the normalized server
  address and never a password.
- 2026-12-21 -- `SessionStore.signIn` persists through encrypted storage and
  remembers the last successful server address in DataStore (non-secret);
  `restore` validates once with `auth/me`, keeps cached sessions usable
  offline, clears on 401 with a typed `SessionNotice.SessionExpired`, and
  fences late callbacks by lifecycle generation. `signOut` is local-first and
  best-effort server logout. `SessionModule` binds the production
  implementations in `app-mobile`.
- 2026-12-21 -- typed notices distinguish session expiry, unsaved sign-in,
  restore failure and sign-out clear failure. Clears write a non-secret
  pending-clear marker so a failed clear cannot restore the old account offline.
  Retained API clients consult live session identity and send no credentials
  after sign-out, expiry or account switch.
- 2026-12-22 -- sign-out confirmations carry a non-secret server, account and
  session-generation fence through the operation. `SessionStore` verifies the
  fence under its mutation lock before clearing or server logout, and the
  lifecycle coordinator verifies it under its mutex before releasing playback
  or purging offline data, so stale or same-user re-login actions are skipped
  while per-session duplicate protection keeps remote logout from blocking a
  later session.

## Consequences

- Credential handling is testable with in-memory persistence and has one place
  to audit before release.
