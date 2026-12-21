---
id: 015
title: "Localization resources are generated from one typed JSON source"
status: accepted
area: android
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-015.sh
---

# ADR-015: Localization resources are generated from one typed JSON source

## Rule

1. **One source of truth.** `localization/catalog.json` stores every localized
   string for the six shipped locales (`en`, `ar`, `de`, `es`, `fr`, `pt`).
   Nested sections flatten to Android resource names (`app.name` -> `app_name`).
2. **Generated Android resources.** `scripts/localization/generate.py` writes
   `values/strings.xml` and `values-<locale>/strings.xml` for both
   `app-mobile` and `app-tv`. Edits are made in `catalog.json` and regenerated;
   generated XML files are never hand-edited.
3. **Parity and escaping.** Every locale must contain the same keys, non-empty
   strings and identical format placeholder counts; XML and Android string
   escapes are applied by the generator.
4. **Check gate.** `scripts/adr/guards/adr-015.sh` runs the generator with
   `--check` and its unit tests, failing when generated files drift.

## Enforcement

- `scripts/adr/guards/adr-015.sh` -- checks the catalogue and generator exist,
  runs `generate.py --check`, and runs `scripts/localization/test_generate.py`.
- `scripts/localization/test_generate.py` -- proves stale output, missing keys,
  empty strings, placeholder mismatches and escaping behavior.

## Amendments

- 2026-12-21 -- top-level `app_sections` scopes catalogue sections per app
  shell so `app-tv` only generates its consumed strings; generated resources
  are not wrapped in an unused-resource lint suppression.

## Consequences

- Adding or correcting a string is one JSON edit plus regeneration rather than
  eight hand-edited XML files; missing translations or placeholder drift fail
  the guards gate instead of reviewing silently.
