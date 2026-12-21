---
id: 012
title: "Accessible typography and touch targets use shared semantic tokens"
status: accepted
area: ui
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-012.sh
  - core/design/src/test/kotlin/blue/mariner/mariner/core/design/MarinerTypographyTest.kt
---

# ADR-012: Accessible typography and touch targets use shared semantic tokens

## Rule

1. **Semantic type ramp.** `MarinerTypography` in `core:design` owns the
   Material 3 text styles. Production code outside `core:design` never sets
   raw `fontSize`, `lineHeight`, `TextStyle(...)` or `sp` literals; it uses
   `MaterialTheme.typography` or `MarinerTypography` tokens so font scaling
   applies everywhere.
2. **Shared spacing and radius scales.** `MarinerSpacing` and
   `MarinerRadius` in `core:design` own layout rhythm and corners. Interactive
   controls use at least `MarinerSpacing.minTouchTarget` (48dp).
3. **Tokens are tested.** `MarinerTypographyTest` locks the semantic scale and
   the minimum touch target; palette parity stays in `MarinerPaletteTest`.
4. **Shared components own motion and focus.** Reusable buttons, fields and
   cards live in `core:design` or a shared feature module, honour the system
   motion duration scale, and expose focus and disabled states.
5. **No per-screen colour forks.** Tokens come from `MarinerPalette` and
   `MarinerTheme`; components never introduce raw colour literals.

## Enforcement

- `scripts/adr/guards/adr-012.sh` -- requires the token files, forbids raw
  `sp`/`TextStyle`/`fontSize` outside `core:design`, and checks the minimum
  touch target token and typography tests.
- `core/design/src/test/kotlin/blue/mariner/mariner/core/design/MarinerTypographyTest.kt`
  -- locks semantic type, spacing and touch target tokens.

## Consequences

- New screens inherit accessible typography and focusable targets without
  re-declaring sizes; design changes happen once in `core:design`.
- Motion handling for shared components is reviewed and added to the guard as
  those components land.
