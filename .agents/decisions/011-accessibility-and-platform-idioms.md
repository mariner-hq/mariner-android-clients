---
id: 011
title: "Accessibility and native platform idioms"
status: policy
area: ui
date: 2026-12-21
enforced_by: []
---

# ADR-011: Accessibility and native platform idioms

## Rule

1. **Navigate natively per platform.** Phones and tablets use touch and
   Compose navigation; Android TV, Google TV and Fire TV use Compose for TV
   focus and remote navigation. Never force a touch layout onto TV or a TV grid
   onto a phone.
2. **Accessible by default.** Every interactive control has an accessible label
   that names its item when ambiguous; touch and remote targets are at least
   48dp; text scales with system font size and wraps instead of truncating
   essential information; colour is never the only status cue (progress,
   active, error also carry text, icon or shape).
3. **Motion is calm and optional.** Respect the system animation scale
   (`MotionDurationScale`) and avoid autoplaying carousels, springs or
   attention-seeking loops. Hover and pointer affordances never gate essential
   actions.
4. **Honest states.** Loading uses stable progress or skeletons; errors are
   plain sentences with one next step; empty states explain what to do next;
   never show a control that only pretends to work. No fabricated content or
   placeholder identities.
5. **Dark-first, art-forward.** The default visual system is dark; artwork
   fills cards; text over imagery sits on a scrim. Missing artwork shows Port
   Light on a maritime treatment, never a broken icon or bare box.
6. **Self-hosted HTTP is explicit.** Cleartext HTTP is supported for LAN
   servers, and the sign-in surface warns when the address is a non-local plain
   HTTP host. HTTPS is preferred everywhere else.
7. **Privacy by default.** Never log tokens, passwords or full private URLs;
   never request an Android permission without an in-context explanation; keep
   app data out of system backup (`allowBackup="false"`).

## Enforcement

Policy -- reviewed in code review and manual smoke checks. Mechanically
checkable parts are covered by ADR-005 (tokens), ADR-006 (safety), ADR-002
(cleartext manifests and credential scope), ADR-012 (typography and touch
tokens), ADR-013 (release/privacy gates) and the RTL/locale checks in ADR-005.

## Consequences

- Every screen is usable with TalkBack, large font scale, reduced motion,
  RTL and remote focus without a separate accessibility mode.
- Phone/tablet and TV shells share components and tokens while keeping native
  navigation and focus idioms.
