---
id: 002
title: "Networking has one boundary and DTOs follow the server OpenAPI contract"
status: accepted
area: core
date: 2026-12-21
enforced_by:
  - scripts/adr/guards/adr-002.sh
  - core/api/src/test/kotlin/blue/mariner/mariner/core/api/AuthInterceptorTest.kt
  - core/api/src/test/kotlin/blue/mariner/mariner/core/api/ServerScopeTest.kt
---

# ADR-002: Networking has one boundary and DTOs follow the server OpenAPI contract

## Rule

1. `core:api` owns the only networking boundary: Retrofit, OkHttp, JSON,
   authentication headers, typed errors and server address normalization.
   Views, stores and other modules never build API URLs or call OkHttp directly.
   Sole exception: `core:playback` Media3 transport files may use OkHttp only
   to send through a caller-supplied scoped client; they never add credentials,
   scope headers or build API URLs.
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

- `scripts/adr/guards/adr-002.sh` checks that Retrofit stays in `core:api`,
  OkHttp stays in `core:api` or the named `core:playback` Media3 transport
  files, and that the boundary files exist.

## Amendments

- 2026-12-21 -- credential scope covers scheme, host, effective port and base
  mount path; safe path validation rejects traversal and nested encoding;
  cross-origin and out-of-mount redirects strip auth headers; HTTP cache and
  cookies stay disabled; `RetryPolicy` defines bodyless GET retries capped at
  eight attempts and 30 seconds (request-execution wiring lands with the
  streaming/mutation transport work; mutations are not retried); 401 handling
  distinguishes credential failures from session expiry; the scoped
  `Accept-Language` header follows the current locale and is stripped outside
  the configured server; self-hosted cleartext HTTP is explicitly allowed and
  warned for remote hosts.
- 2026-12-21 -- `core:playback` Media3 transport may import `okhttp3` only in
  `PlaybackOkHttpDataSource.kt`, `PlaybackOkHttpDataSourceFactory.kt` and
  `PlaybackMediaRequest.kt` so Media3 sends through the caller-supplied scoped
  `OkHttpClient`; `core/api` keeps credential scoping and redirect stripping.

## Consequences

- Server changes are reconciled in one module with focused tests, while UI
  code remains free of transport and credential concerns.
