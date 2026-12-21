---
id: 006
title: "Code organisation and Kotlin safety rules"
status: accepted
area: process
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-006.sh
---

# ADR-006: Code organisation and Kotlin safety rules

## Rule

1. Package by capability, never by `utils`, `helpers` or `common`. File names
   are PascalCase matching the primary type.
2. Composables render and send intents; ViewModels and state holders own async
   state and expose immutable UI state. Data access goes through repositories.
3. No `!!`, `lateinit` in production code, `TODO(` placeholders, raw `println`,
   or swallowed exceptions. Use typed errors and explicit null handling.
4. Production Kotlin files stay focused; split along responsibilities before a
   file becomes hard to navigate.
5. No em dashes anywhere in the repository. Use commas, colons, parentheses or
   `--`.

## Enforcement

- `scripts/adr/guards/adr-006.sh` scans production Kotlin for banned constructs
  and checks the no-em-dash rule together with ADR-009.

## Consequences

- Null-safety and error handling stay explicit and reviewable across modules.
