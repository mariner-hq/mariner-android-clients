---
id: 005
title: "Design tokens are the only source of colour and UI strings are localizable"
status: accepted
area: ui
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-005.sh
---

# ADR-005: Design tokens are the only source of colour and UI strings are localizable

## Rule

1. `core:design` owns Mariner palette tokens, typography and shared chrome from
   the server design system. App and feature code uses `MarinerTheme` and
   semantic tokens, never raw colour literals.
2. Port Light is the shared brand mark and missing-art placeholder. App icons
   and TV banner derive from the same mark.
3. User-facing strings live in Android string resources, never hardcoded in
   composables or shared models. The resource layout supports English, Arabic,
   German, Spanish, French and Portuguese, including RTL.
4. Controls carry accessible labels when ambiguous, preserve readable touch
   targets and respect reduced motion and text scaling as screens land.

## Enforcement

- `scripts/adr/guards/adr-005.sh` checks palette/theme files and bans raw
  `Color(0x...)` literals outside `core:design`.

## Consequences

- Server palette updates and the six shipped UI locales have one obvious
  implementation seam.
