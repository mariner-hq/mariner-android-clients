---
id: premise
title: "Mariner for Android is pre-1.0: quality, architecture and no breaking changes"
status: accepted
area: process
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/premise.sh
---

# ADR-premise: Mariner for Android is pre-1.0: quality, architecture and no breaking changes

## Rule

Governing premise, read before every other ADR. The Android clients are
**pre-1.0**: real installs will exist, the server contract is shared, and the
project has not reached v1 yet.

Consequences:

- **No breaking changes between releases.** Existing sign-in flows, server
  addresses, saved sessions, supported server versions and public behavior stay
  compatible. Extend additively; a breaking change needs a versioned migration
  path. The server API is owned by another repository: this client adapts to it,
  never the reverse.
- **Existing data is preserved.** Saved sessions and cached server addresses
  restore forward; no password is ever stored, and a client update never signs
  a viewer out needlessly.
- **Every line of code is judged on code quality and architecture above all.**
  Compatibility is a requirement, not a hack: when a clean design and a
  compatibility constraint disagree, design an additive, versioned path instead
  of breaking users.
- **Pre-1.0 is not permission to cut corners.** It is the stage of the product,
  not a license to break the public surface or the honest UX bar.

## Enforcement

- `scripts/adr/guards/premise.sh` asserts this decision states the pre-1.0 and
  no-breaking-changes posture and remains registered.
