---
id: 002
title: "Networking has one boundary and DTOs follow the server OpenAPI contract"
status: accepted
area: core
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-002.sh
---

# ADR-002: Networking has one boundary and DTOs follow the server OpenAPI contract

## Rule

1. `core:api` owns the only networking boundary: Retrofit, OkHttp, JSON,
   authentication headers, typed errors and server address normalization.
   Views, stores and other modules never build API URLs or call OkHttp directly.
2. The server contract lives in `mariner-hq/mariner` (`openapi/spec.json`).
   The Android client adapts to it and never invents an endpoint, DTO field,
   error code or behavior.
3. DTOs mirror the server OpenAPI shapes additively. Unknown fields are
   ignored and omitted fields use safe defaults where the server contract
   allows them. Adding an endpoint or DTO requires contract tests/fixtures.
4. Native requests use `Authorization: Bearer <token>` and `X-Mariner-Device`
   only against the configured server origin. Credentials are never attached
   to third-party artwork hosts or cross-origin redirects.
5. Transport, decoding and HTTP failures map to typed `MarinerError` values;
   raw protocol errors and tokens never reach UI text or logs.
6. DTO generation from the checked-in OpenAPI contract is the preferred way to
   keep models in sync as endpoints land; the hand-written boundary owns
   headers, retries, cancellation, streaming, downloads and error mapping.

## Enforcement

- `scripts/adr/guards/adr-002.sh` checks that Retrofit, OkHttp and networking
  primitives stay in `core:api` and that the boundary files exist.

## Consequences

- Server changes are reconciled in one module with focused tests, while UI
  code remains free of transport and credential concerns.
