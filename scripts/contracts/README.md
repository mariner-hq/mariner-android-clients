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
`DELETE /api/v1/hls/{session_id}`, `GET /api/v1/hls/{session_id}/{path}`,
`GET /api/v1/downloads`, `GET /api/v1/items/{id}/download/options`,
`GET /api/v1/items/{id}/download/original`,
`POST /api/v1/items/{id}/download`, `POST /api/v1/downloads/{id}/cancel`,
`POST /api/v1/downloads/{id}/retry`, `DELETE /api/v1/downloads/{id}`,
`GET /api/v1/downloads/{id}/file`, `GET /api/v1/items/{id}/subtitles`,
`GET /api/v1/items/{id}/subtitles/search`,
`POST /api/v1/items/{id}/subtitles/preview`,
`POST /api/v1/items/{id}/subtitles/download`,
`GET /api/v1/items/{id}/subtitles/{track_id}`,
`DELETE /api/v1/items/{id}/subtitles/{track_id}`,
`GET /api/v1/items/{item_id}/markers`,
`GET /api/v1/items/{item_id}/trickplay`,
`GET /api/v1/items/{item_id}/trickplay/sprite.jpg`,
`GET /api/v1/items/{id}/next-up`, `GET /api/v1/parties`,
`POST /api/v1/parties`, `GET /api/v1/parties/{id}`,
`POST /api/v1/parties/{id}/join`, `POST /api/v1/parties/{id}/leave`,
`POST /api/v1/parties/{id}/ready`, `POST /api/v1/parties/{id}/start`,
`POST /api/v1/parties/{id}/chat`, `POST /api/v1/parties/{id}/control`,
`GET /api/v1/parties/{id}/events`, `GET /api/v1/events`,
`GET /api/v1/favorites`, `PUT /api/v1/favorites/{itemId}`,
`DELETE /api/v1/favorites/{itemId}`, `POST /api/v1/browse/favorites`,
`GET /api/v1/collections`, `POST /api/v1/collections`,
`GET /api/v1/collections/{id}`, `PUT /api/v1/collections/{id}`,
`DELETE /api/v1/collections/{id}`, `GET /api/v1/collections/{id}/items`,
`POST /api/v1/collections/{id}/items`,
`DELETE /api/v1/collections/{id}/items/{itemId}`,
`GET /api/v1/smart-playlists`, `POST /api/v1/smart-playlists`,
`GET /api/v1/smart-playlists/{id}`, `PUT /api/v1/smart-playlists/{id}`,
`DELETE /api/v1/smart-playlists/{id}`,
`GET /api/v1/smart-playlists/{id}/items`, `GET /api/v1/genres`,
`GET /api/v1/genres/{id}`, `GET /api/v1/genres/{id}/items`,
`GET /api/v1/people`, `GET /api/v1/people/{id}` and
`GET /api/v1/people/{id}/credits`, `PUT /api/v1/me/profile`,
`PUT /api/v1/me/password`, `GET /api/v1/me/preferences`,
`PUT /api/v1/me/preferences/{key}`, `DELETE /api/v1/me/preferences/{key}`,
`GET /api/v1/me/devices`, `PATCH /api/v1/me/devices/{id}`,
`POST /api/v1/me/devices/{id}/merge`, `POST /api/v1/me/devices/{id}/revoke`,
`GET /api/v1/me/sessions`, `DELETE /api/v1/me/sessions/{id}`,
`GET /api/v1/me/stats`, the public/optional-auth
`GET /api/v1/locale/boot.js` boot script (an untyped JavaScript payload with
no DTO fixture), the authenticated `GET /api/v1/themes` catalog,
`PUT /api/v1/me/theme` profile theme selection, the public/optional-auth
`GET /api/v1/theme/boot.js` boot script (an untyped JavaScript payload whose
embedded `ResolvedTheme`, `ThemeLayout` and `ThemeCapabilities` DTOs are
pinned from the server theme sources) and the four typed image-serving routes
`GET /api/v1/items/{id}/images/{kind}`,
`GET /api/v1/shows/{id}/images/{kind}`,
`GET /api/v1/seasons/{id}/images/{kind}` and
`GET /api/v1/people/{id}/images/{kind}` (binary image responses documented as
200 bytes, 302 origin redirect, 401 and 404 rather than a JSON body DTO),
including the
`LibraryItemResponse` `oneOf` movie/music/tv variants, discovery detail and
pagination DTOs, cast/crew/company/genre/trailer summaries, person results,
technical info probe/summary/track DTOs, playback state/update DTOs, HLS
session responses, download record/progress/options/tier/codec/original/request
DTOs, subtitle track/candidate/download-request DTOs, marker/markers-response
DTOs, trickplay manifest/frame DTOs (frames are untyped in the OpenAPI document
and pinned from the server `TrickplayFrame` serializer), party summary/detail,
member/seat/session/transport/chat DTOs, party request/control DTOs and the
party room/viewer SSE payload DTOs (SSE payloads are untyped in the OpenAPI
document and pinned from the server party service serializers), plus
collection request/response and add-member DTOs, smart playlist request and
response DTOs (raw filter trees pass through as untyped JSON, response sorts
are the server's comma-separated string), genre and person response DTOs,
paginated people and structured entry DTOs, M8 profile/password/preferences/
device/session/stats request and response DTOs (preference values pass through
as untyped JSON), and all transitive schemas.
`PUT /api/v1/items/{item_id}/markers` is admin-only on the server and is
intentionally not exposed by the viewer client. The static `/avatars/{key}.webp`
built-in avatar assets are served outside the API catalog as bundled remote
artwork paths; only the four image-serving API routes are pinned here. When a new API
feature lands, add its endpoints to
`USED_ENDPOINTS` and its DTO mappings/fixtures to `DTO_SCHEMAS` in the
generator, refresh the manifest, and commit the manifest plus fixtures
together. No endpoint or DTO field is invented without reading the server spec
and source.
