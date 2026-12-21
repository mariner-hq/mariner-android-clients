---
id: 014
title: "Client endpoints and DTO fixtures are verified against a checked-in OpenAPI manifest"
status: accepted
area: core
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-014.sh
  - core/api/src/test/kotlin/blue/mariner/mariner/core/api/ContractManifestTest.kt
---

# ADR-014: Client endpoints and DTO fixtures are verified against a checked-in OpenAPI manifest

## Rule

1. **Single endpoint catalog.** `MarinerEndpoint` and
   `MarinerEndpointCatalog` in `core:api` are the single typed source of used
   endpoint paths, templates and methods.
2. **Checked-in contract manifest.** `core/api/src/test/resources/contracts/
   openapi-used.json` is generated from the server OpenAPI spec by
   `scripts/contracts/refresh_openapi_manifest.py` and pins every used
   endpoint's parameters, request, responses and transitive schemas plus DTO
   fields and required/optional relationships. `openapi-dto-fixtures.json`
   provides projected decoding fixtures.
3. **Contract tests.** `ContractManifestTest` fails when the endpoint catalog
   or DTO fixture set drifts from the manifest. `test_openapi_manifest.py`
   runs wire-mutation probes against the generator.
4. **Offline verification.** `--pinned` checks the committed schema slice and
   fixtures offline; builds never fetch a spec or another checkout. An explicit
   `MARINER_OPENAPI_SPEC` must point to a valid matching file. Run the generator
   with `--spec PATH --check` to review drift and `--spec PATH` to refresh
   after reconciling changes.
5. **No invented shapes.** DTOs mirror the server spec additively; every new
   endpoint or DTO lands with manifest mapping and a decoding fixture.
6. **Upstream evidence.** The upstream-contract workflow compares server
   `main` independently and logs its revision; offline verification does not
   imply upstream parity.

## Enforcement

- `scripts/adr/guards/adr-014.sh` -- checks the endpoint catalog, manifest,
  fixtures, refresh script and contract test exist and stay aligned; runs
  `--pinned` and the generator mutation tests.
- `core/api/src/test/kotlin/blue/mariner/mariner/core/api/ContractManifestTest.kt`
  -- asserts metadata, endpoint alignment and fixture coverage.

## Consequences

- Server changes are reconciled through one manifest refresh and fail locally
  before review if client shapes drift; contract fixtures grow with each API
  feature.
