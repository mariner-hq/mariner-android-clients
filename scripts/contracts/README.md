# OpenAPI contract fixtures

The Mariner server owns the OpenAPI contract:
<https://github.com/mariner-hq/mariner/blob/main/openapi/spec.json>.

The Android client keeps a reviewed slice of that contract:

- `MarinerEndpoint` / `MarinerEndpointCatalog` in `core:api` are the single
  typed endpoint catalog.
- `core/api/src/test/resources/contracts/openapi-used.json` pins the used
  endpoints, DTO fields, required/optional relationships and transitive schemas.
- `core/api/src/test/resources/contracts/openapi-dto-fixtures.json` holds a
  decoding fixture per manifest DTO.
- `ContractManifestTest`, `ContractDtoDecodingTest` and
  `scripts/contracts/test_openapi_manifest.py` fail when the manifest, endpoint
  catalog, fixtures or generator behavior drift.
- `scripts/contracts/refresh_openapi_manifest.py --pinned` verifies offline,
  including the current Kotlin DTO field names and optional/required metadata
  against the manifest; pass `--spec PATH --check` to compare against a server
  spec and `--spec PATH` to refresh after reconciling changes.
  `MARINER_OPENAPI_SPEC` is honoured for explicit checks.
- `.github/workflows/upstream-contract.yml` compares the pin with server
  `main` weekly/manually and logs the upstream commit.

The current pin covers `POST /api/v1/auth/login`, `GET /api/v1/auth/me`,
`POST /api/v1/auth/logout`, `GET /api/v1/home`, `POST /api/v1/browse`,
`GET /api/v1/items/{id}`, `GET /api/v1/shows/{id}`, `GET /api/v1/seasons/{id}`,
`GET /api/v1/seasons/{id}/items`, `GET /api/v1/search`,
`GET /api/v1/items/{id}/technical-info`,
`GET /api/v1/items/{id}/playback-state`, `PUT /api/v1/items/{id}/playback-state`,
`GET /api/v1/items/{id}/stream`, `GET /api/v1/items/{id}/hls`,
`DELETE /api/v1/hls/{session_id}` and `GET /api/v1/hls/{session_id}/{path}`,
including the `LibraryItemResponse` `oneOf`
movie/music/tv variants, discovery detail and pagination DTOs,
cast/crew/company/genre/trailer summaries, person results, technical info
probe/summary/track DTOs, playback state/update DTOs, HLS session responses and
all transitive schemas. When a new API feature lands, add its endpoints to
`USED_ENDPOINTS` and its DTO mappings/fixtures to `DTO_SCHEMAS` in the
generator, refresh the manifest, and commit the manifest plus fixtures
together. No endpoint or DTO field is invented without reading the server spec
and source.
