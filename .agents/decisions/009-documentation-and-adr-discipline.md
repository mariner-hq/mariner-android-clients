---
id: 009
title: "Documentation and ADR discipline"
status: accepted
area: docs
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-009.sh
---

# ADR-009: Documentation and ADR discipline

## Rule

1. Architecture decisions live in `.agents/decisions/NNN-kebab-title.md` with
   YAML front-matter and `## Rule` / `## Enforcement` sections, under 90 lines.
   The generated index is never hand-edited.
2. `docs/architecture.md` owns stable shape; `docs/testing.md` owns gates and
   test strategy; `docs/release.md` owns signing and distribution. Update the
   owning doc in the same change as behavior or tooling.
3. `README.md` is user-facing and stays honest about what works today.
4. Every ADR has a real enforcement gate or is explicitly `status: policy`.
   Policy ADRs explain why the rule is judgment-based.
5. No em dashes anywhere in code, comments, docs or templates.

## Enforcement

- `scripts/adr/guards/adr-009.sh` verifies required docs, generated ADR index,
  ADR format and the no-em-dash rule.

## Consequences

- Architecture and verification docs stay true to the code without duplicating
  user-facing documentation.
