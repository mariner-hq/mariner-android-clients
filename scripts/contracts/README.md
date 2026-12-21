# OpenAPI contract fixtures

The Mariner server owns the OpenAPI contract:
<https://github.com/mariner-hq/mariner/blob/main/openapi/spec.json>.

The Android client uses a hybrid boundary:

- DTOs mirror or are generated from the checked-in server contract.
- `core:api` hand-writes the transport boundary for headers, retries,
  cancellation, streaming, downloads and typed errors.
- Every endpoint or DTO added to the client gets contract fixtures/tests
  against a pinned spec revision.

The pinned manifest and generator workflow are added with the first API
feature; no endpoint is invented before then.
