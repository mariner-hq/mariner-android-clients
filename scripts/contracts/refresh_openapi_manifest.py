#!/usr/bin/env python3
"""Refresh or check the checked-in Android OpenAPI contract manifest.

The manifest pins the server endpoints and DTO fields the Android client uses
so contract tests stay self-contained without a sibling server checkout at
build time. Use --pinned for offline checks, or --spec PATH to compare
(--check) or explicitly refresh the pin.

When adding a client endpoint or DTO, add it to USED_ENDPOINTS or
DTO_SCHEMAS below, add its decoding fixture, then run this script against the
server openapi/spec.json.
"""

from __future__ import annotations

import argparse
import difflib
import hashlib
import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONTRACT_DIR = ROOT / "core/api/src/test/resources/contracts"
MANIFEST_PATH = CONTRACT_DIR / "openapi-used.json"
FIXTURE_PATH = CONTRACT_DIR / "openapi-dto-fixtures.json"
DTO_ROOT = ROOT / "core/api/src/main/kotlin"

# Every (method, server OpenAPI path template, client caller) pair used today.
USED_ENDPOINTS: list[tuple[str, str, str]] = [
    ("POST", "/api/v1/auth/login", "login"),
    ("POST", "/api/v1/auth/device/start", "startDeviceSignIn"),
    ("POST", "/api/v1/auth/device/poll", "pollDeviceSignIn"),
    ("POST", "/api/v1/auth/device/approve", "decideDevice"),
    ("DELETE", "/api/v1/me/sessions", "logoutEverywhere"),
    ("GET", "/api/v1/items/{id}/previous-episode", "previousEpisode"),
    ("GET", "/api/v1/auth/me", "me"),
    ("POST", "/api/v1/auth/logout", "logout"),
    ("GET", "/api/v1/home", "home"),
    ("POST", "/api/v1/browse", "browse"),
    ("GET", "/api/v1/items/{id}", "item"),
    ("GET", "/api/v1/shows/{id}", "show"),
    ("GET", "/api/v1/seasons/{id}", "season"),
    ("GET", "/api/v1/seasons/{id}/items", "seasonItems"),
    ("GET", "/api/v1/search", "search"),
    ("GET", "/api/v1/items/{id}/technical-info", "technicalInfo"),
    ("GET", "/api/v1/items/{id}/playback-state", "playbackState"),
    ("PUT", "/api/v1/items/{id}/playback-state", "updatePlaybackState"),
    ("GET", "/api/v1/items/{id}/playback-sync", "playbackSync"),
    ("POST", "/api/v1/playback-sync/snapshots", "playbackSnapshots"),
    ("POST", "/api/v1/items/{id}/playback-sync", "launchPlaybackSync"),
    ("PUT", "/api/v1/items/{id}/playback-sync", "updatePlaybackSync"),
    ("GET", "/api/v1/items/{id}/stream", "streamRequest"),
    ("GET", "/api/v1/items/{id}/hls", "startHlsSession"),
    ("DELETE", "/api/v1/hls/{session_id}", "endHlsSession"),
    ("GET", "/api/v1/hls/{session_id}/{path}", "hlsPlaylistStatus"),
    ("GET", "/api/v1/downloads", "downloads"),
    ("GET", "/api/v1/items/{id}/download/options", "downloadOptions"),
    ("GET", "/api/v1/items/{id}/download/original", "downloadOriginalRequest"),
    ("POST", "/api/v1/items/{id}/download", "requestDownload"),
    ("POST", "/api/v1/downloads/{id}/cancel", "cancelDownload"),
    ("POST", "/api/v1/downloads/{id}/retry", "retryDownload"),
    ("DELETE", "/api/v1/downloads/{id}", "deleteDownload"),
    ("GET", "/api/v1/downloads/{id}/file", "downloadFileRequest"),
    ("GET", "/api/v1/items/{id}/subtitles", "subtitles"),
    ("GET", "/api/v1/items/{id}/subtitles/search", "searchSubtitles"),
    ("POST", "/api/v1/items/{id}/subtitles/preview", "previewSubtitle"),
    ("POST", "/api/v1/items/{id}/subtitles/download", "downloadSubtitle"),
    ("GET", "/api/v1/items/{id}/subtitles/{track_id}", "subtitleRequest"),
    ("DELETE", "/api/v1/items/{id}/subtitles/{track_id}", "deleteSubtitle"),
    ("GET", "/api/v1/items/{item_id}/markers", "markers"),
    ("GET", "/api/v1/items/{item_id}/trickplay", "trickplay"),
    ("GET", "/api/v1/items/{item_id}/trickplay/sprite.jpg", "trickplaySpriteRequest"),
    ("GET", "/api/v1/items/{id}/next-up", "nextUp"),
    ("GET", "/api/v1/parties", "listParties"),
    ("POST", "/api/v1/parties", "createParty"),
    ("GET", "/api/v1/parties/{id}", "party"),
    ("POST", "/api/v1/parties/{id}/join", "joinParty"),
    ("POST", "/api/v1/parties/{id}/leave", "leaveParty"),
    ("POST", "/api/v1/parties/{id}/ready", "setPartyReady"),
    ("POST", "/api/v1/parties/{id}/start", "startParty"),
    ("POST", "/api/v1/parties/{id}/chat", "sendPartyChat"),
    ("POST", "/api/v1/parties/{id}/control", "controlParty"),
    ("GET", "/api/v1/parties/{id}/events", "partyEvents"),
    ("GET", "/api/v1/events", "events"),
    ("GET", "/api/v1/favorites", "favorites"),
    ("PUT", "/api/v1/favorites/{itemId}", "addFavorite"),
    ("DELETE", "/api/v1/favorites/{itemId}", "removeFavorite"),
    ("POST", "/api/v1/browse/favorites", "browseFavorites"),
    ("GET", "/api/v1/collections", "collections"),
    ("POST", "/api/v1/collections", "createCollection"),
    ("GET", "/api/v1/collections/{id}", "collection"),
    ("PUT", "/api/v1/collections/{id}", "updateCollection"),
    ("DELETE", "/api/v1/collections/{id}", "deleteCollection"),
    ("GET", "/api/v1/collections/{id}/items", "collectionItems"),
    ("POST", "/api/v1/collections/{id}/items", "addCollectionItem"),
    ("DELETE", "/api/v1/collections/{id}/items/{itemId}", "removeCollectionItem"),
    ("GET", "/api/v1/smart-playlists", "smartPlaylists"),
    ("POST", "/api/v1/smart-playlists", "createSmartPlaylist"),
    ("GET", "/api/v1/smart-playlists/{id}", "smartPlaylist"),
    ("PUT", "/api/v1/smart-playlists/{id}", "updateSmartPlaylist"),
    ("DELETE", "/api/v1/smart-playlists/{id}", "deleteSmartPlaylist"),
    ("GET", "/api/v1/smart-playlists/{id}/items", "smartPlaylistItems"),
    ("GET", "/api/v1/genres", "genres"),
    ("GET", "/api/v1/genres/{id}", "genre"),
    ("GET", "/api/v1/genres/{id}/items", "genreItems"),
    ("GET", "/api/v1/people", "people"),
    ("GET", "/api/v1/people/{id}", "person"),
    ("GET", "/api/v1/people/{id}/credits", "personCredits"),
    ("PUT", "/api/v1/me/profile", "updateProfile"),
    ("PUT", "/api/v1/me/password", "changePassword"),
    ("GET", "/api/v1/me/preferences", "preferences"),
    ("PUT", "/api/v1/me/preferences/{key}", "setPreference"),
    ("DELETE", "/api/v1/me/preferences/{key}", "resetPreference"),
    ("GET", "/api/v1/me/devices", "ownDevices"),
    ("PATCH", "/api/v1/me/devices/{id}", "renameOwnDevice"),
    ("POST", "/api/v1/me/devices/{id}/merge", "mergeOwnDevice"),
    ("POST", "/api/v1/me/devices/{id}/revoke", "revokeOwnDevice"),
    ("GET", "/api/v1/me/sessions", "ownSessions"),
    ("DELETE", "/api/v1/me/sessions/{id}", "revokeOwnSession"),
    ("GET", "/api/v1/me/stats", "ownStats"),
    ("GET", "/api/v1/activity-feed", "activityFeed"),
    ("GET", "/api/v1/locale/boot.js", "localeBoot"),
    ("GET", "/api/v1/themes", "themes"),
    ("PUT", "/api/v1/me/theme", "setTheme"),
    ("GET", "/api/v1/theme/boot.js", "themeBoot"),
    ("GET", "/api/v1/items/{id}/images/{kind}", "itemImage"),
    ("GET", "/api/v1/shows/{id}/images/{kind}", "showImage"),
    ("GET", "/api/v1/seasons/{id}/images/{kind}", "seasonImage"),
    ("GET", "/api/v1/people/{id}/images/{kind}", "personImage"),
]

# Kotlin DTO -> server schema name. Add None for payloads without a standalone
# schema and document the source in DTO_SOURCES.
DTO_SCHEMAS: dict[str, str | None] = {
    "AddCollectionItemRequest": "AddCollectionItemRequest",
    "AudioTrackResponse": "AudioTrackResponse",
    "AuthResponse": "AuthResponse",
    "BrowseRequest": "BrowseRequest",
    "BrowseScope": "BrowseScopeRequest",
    "CastMember": "CastSummary",
    "ChangePasswordRequest": "ChangePasswordRequest",
    "ChangePasswordResponse": "ChangePasswordResponse",
    "CollectionRequest": "CollectionRequest",
    "CollectionResponse": "CollectionResponse",
    "ChatRequest": "ChatRequest",
    "Company": "CompanySummary",
    "ControlAction": "ControlAction",
    "CreatePartyRequest": "CreatePartyRequest",
    "CrewMember": "CrewSummary",
    "DeviceDecision": "DeviceDecision",
    "DevicePoll": "DevicePoll",
    "DeviceResponse": "DeviceResponse",
    "DeviceStartResponse": "DeviceStartResponse",
    "DownloadCodecResponse": "DownloadCodecResponse",
    "DownloadOptionsResponse": "DownloadOptionsResponse",
    "DownloadOriginalResponse": "DownloadOriginalResponse",
    "DownloadProgressResponse": "DownloadProgressResponse",
    "DownloadRequest": "DownloadRequest",
    "DownloadPage": "PageResponse_DownloadResponse",
    "DownloadResponse": "DownloadResponse",
    "DownloadTierResponse": "DownloadTierResponse",
    "ErrorBody": "ErrorBody",
    "Genre": "GenreSummary",
    "GenreResponse": "GenreResponse",
    "HlsSessionResponse": "HlsSessionResponse",
    "HomeLibraryRow": "HomeLibraryRowResponse",
    "HomeResponse": "HomeResponse",
    "ItemDetail": "ItemResponse",
    "LibraryEntry": "LibraryItemResponse",
    "LoginRequest": "LoginRequest",
    "MarkerDto": "MarkerDto",
    "MarkersResponse": "MarkersResponse",
    "MediaItem": "ItemSummaryResponse",
    "MediaLibrary": "LibraryResponse",
    "MergeDeviceRequest": "MergeDeviceRequest",
    "MonthlyStatResponse": "MonthlyStatResponse",
    "PaginatedLibraryEntries": "PaginatedLibraryItemsResponse",
    "PaginatedMediaItems": "PaginatedItemsResponse",
    "PaginatedPeopleResponse": "PaginatedPeopleResponse",
    "PartyChatEvent": None,
    "PartyChatMessageDto": "PartyChatMessageDto",
    "PartyDetailResponse": "PartyDetailResponse",
    "PartyEndedEvent": None,
    "PartyLiveEvent": None,
    "PartyMemberDto": "PartyMemberDto",
    "PartyPresenceEvent": None,
    "PartySeatDto": "PartySeatDto",
    "PartySessionDto": "PartySessionDto",
    "PartySummaryResponse": "PartySummaryResponse",
    "PartyTransportDto": "PartyTransportDto",
    "PartyTransportEvent": None,
    "PartyUpdatedEvent": None,
    "PersonResponse": "PersonResponse",
    "PlaybackStateResponse": "PlaybackStateResponse",
    "PlaybackSyncRequest": "PlaybackSyncRequest",
    "PlaybackSnapshotsRequest": "PlaybackSnapshotsRequest",
    "PlaybackSnapshotItem": "PlaybackSnapshotItem",
    "PlaybackSnapshotsResponse": "PlaybackSnapshotsResponse",
    "PlaybackSyncResponse": "PlaybackSyncResponse",
    "PlaybackUpdateRequest": "PlaybackUpdateRequest",
    "PreferenceAppliedResponse": "PreferenceAppliedResponse",
    "PreferencesResponse": "PreferencesResponse",
    "PreferenceValueResponse": "PreferenceValueResponse",
    "ReadyRequest": "ReadyRequest",
    "RenameDeviceRequest": "RenameDeviceRequest",
    "SearchResponse": "SearchResponse",
    "Season": "SeasonResponse",
    "SeasonDetail": "SeasonDetailResponse",
    "SessionPage": "PageResponse_SessionResponse",
    "SessionResponse": "SessionResponse",
    "Show": "ShowSummaryResponse",
    "ShowDetail": "ShowDetailResponse",
    "ShowMetadata": "ShowResponse",
    "ShowReference": "ShowSummary",
    "SmartPlaylistRequest": "SmartPlaylistRequest",
    "SmartPlaylistResponse": "SmartPlaylistResponse",
    "SubtitleCandidateResponse": "SubtitleCandidateResponse",
    "SubtitleDownloadRequest": "SubtitleDownloadRequest",
    "SubtitleResponse": "SubtitleResponse",
    "SubtitleTrackResponse": "SubtitleTrackResponse",
    "TechnicalInfoResponse": "TechnicalInfoResponse",
    "TechnicalSummaryResponse": "TechnicalSummaryResponse",
    "ThemeCapabilities": None,
    "ThemeLayout": None,
    "ThemeSummaryResponse": "ThemeSummaryResponse",
    "Trailer": "TrailerSummary",
    "TrickplayFrame": None,
    "TrickplayManifestResponse": "TrickplayManifestResponse",
    "UpdatePreferenceRequest": "UpdatePreferenceRequest",
    "UpdateProfileRequest": "UpdateProfileRequest",
    "UpdateThemeRequest": "UpdateThemeRequest",
    "ResolvedTheme": None,
    "User": "UserResponse",
    "UserProfile": "ProfileResponse",
    "UserStatsResponse": "UserStatsResponse",
    "ActivityFeedEntryDto": "ActivityFeedEntryDto",
    "ActivityFeedResponse": "ActivityFeedResponse",
    "WatchedDetailResponse": "WatchedDetailResponse",
}
DTO_SOURCES: dict[str, str] = {
    "PartyChatEvent": (
        "mariner-server/crates/core/src/services/social/party/service.rs chat_payload "
        "(SSE payloads are untyped in the OpenAPI document)"
    ),
    "PartyEndedEvent": (
        "mariner-server/crates/core/src/services/social/party/service.rs ended_payload "
        "(SSE payloads are untyped in the OpenAPI document)"
    ),
    "PartyLiveEvent": (
        "mariner-server/crates/core/src/services/social/party/service.rs start "
        "(SSE payloads are untyped in the OpenAPI document)"
    ),
    "PartyPresenceEvent": (
        "mariner-server/crates/core/src/services/social/party/service.rs presence_payload "
        "(SSE payloads are untyped in the OpenAPI document)"
    ),
    "PartyTransportEvent": (
        "mariner-server/crates/core/src/services/social/party/service.rs transport_payload "
        "(SSE payloads are untyped in the OpenAPI document)"
    ),
    "PartyUpdatedEvent": (
        "mariner-server/crates/core/src/services/social/party/service.rs updated_payload "
        "(SSE payloads are untyped in the OpenAPI document)"
    ),
    "TrickplayFrame": (
        "mariner-server/crates/media/src/trickplay.rs TrickplayFrame "
        "(frames are untyped in the OpenAPI document)"
    ),
    "ResolvedTheme": (
        "mariner-server/crates/core/src/services/theme/boot.rs render_boot_script "
        "and crates/types/src/theme.rs ResolvedTheme (boot payload is untyped in the OpenAPI document)"
    ),
    "ThemeLayout": (
        "mariner-server/crates/types/src/theme.rs ThemeLayout "
        "(embedded in the untyped theme boot script)"
    ),
    "ThemeCapabilities": (
        "mariner-server/crates/types/src/theme.rs ThemeCapabilities "
        "(embedded in the untyped theme boot script)"
    ),
}
SKIP_DTOS = {"PersistedSession"}


def camel_to_snake(name: str) -> str:
    return re.sub(r"(?<!^)(?=[A-Z])", "_", name).lower()


def wire_shape(value, *, named: bool = False):
    if isinstance(value, list):
        return [wire_shape(item) for item in value]
    if not isinstance(value, dict):
        return value
    annotations = {"description", "summary", "title", "example", "examples", "externalDocs"}
    return {
        key: wire_shape(item, named=not named and key in {"properties", "headers"})
        for key, item in sorted(value.items())
        if named or key not in annotations
    }


def referenced_schemas(value):
    if isinstance(value, list):
        for item in value:
            yield from referenced_schemas(item)
    elif isinstance(value, dict):
        for key, item in value.items():
            if key == "$ref":
                if not item.startswith("#/components/schemas/"):
                    raise ValueError(f"unsupported contract reference: {item}")
                yield item.rsplit("/", 1)[1]
            else:
                yield from referenced_schemas(item)


def resolve_schema(schemas: dict, schema):
    while isinstance(schema, dict) and "$ref" in schema:
        target = schema["$ref"].rsplit("/", 1)[-1]
        schema = schemas.get(target)
        if not isinstance(schema, dict):
            raise KeyError(f"referenced schema not found: {target}")
    return schema


def object_properties_and_required(schemas: dict, schema) -> tuple[dict, set[str]]:
    schema = resolve_schema(schemas, schema)
    if not isinstance(schema, dict):
        return {}, set()
    if "oneOf" in schema:
        properties: dict = {}
        required_sets = []
        for variant in schema["oneOf"]:
            variant_props, variant_required = object_properties_and_required(schemas, variant)
            for key, value in variant_props.items():
                properties.setdefault(key, value)
            required_sets.append(variant_required)
        required = set.intersection(*required_sets) if required_sets else set()
        return properties, required
    if "allOf" in schema:
        properties = {}
        required: set[str] = set()
        for variant in schema["allOf"]:
            variant_props, variant_required = object_properties_and_required(schemas, variant)
            properties.update(variant_props)
            required.update(variant_required)
        return properties, required
    properties = schema.get("properties", {})
    return (properties if isinstance(properties, dict) else {}), set(schema.get("required", []))


def schema_fields_and_required(spec: dict, schema_name: str) -> tuple[set[str], set[str]]:
    schemas = spec.get("components", {}).get("schemas", {})
    schema = schemas.get(schema_name)
    if not isinstance(schema, dict):
        raise KeyError(f"server schema not found: {schema_name}")
    properties, required = object_properties_and_required(schemas, schema)
    return set(properties), required


def check_swift_type(schemas, path, kotlin, schema, required):
    """Reject incompatible Kotlin decoders, including optional and array elements."""
    optional = kotlin.endswith("?")
    base = kotlin.rstrip("?")
    if "oneOf" in schema:
        for variant in schema["oneOf"]:
            check_swift_type(schemas, path, kotlin, variant, required)
        return
    if "$ref" in schema:
        target = schema["$ref"].rsplit("/", 1)[-1]
        if target == DTO_SCHEMAS.get(base):
            if required or optional:
                return
            raise ValueError(f"{path}: optional server property needs an optional Kotlin decoder")
        schema = schemas[target]
    types = schema.get("type", [])
    types = {types} if isinstance(types, str) else set(types)
    if not optional and (not required or "null" in types or schema.get("nullable")):
        raise ValueError(f"{path}: {kotlin} cannot decode missing/null values")
    if not types or types == {"null"}:
        return
    expected = {
        "String": "string",
        "Boolean": "boolean",
        "Double": "number",
        "Float": "number",
        "Long": "integer",
        "Int": "integer",
    }.get(base)
    list_item = None
    if base.startswith("List<") and base.endswith(">"):
        expected = "array"
        list_item = base[len("List<"):-1].strip()
    elif base.startswith("["):
        expected = "array"
    if expected and types - {"null"} != {expected}:
        raise ValueError(f"{path}: Kotlin {kotlin} incompatible with {schema}")
    if list_item is not None and "items" in schema:
        check_swift_type(schemas, path + "[]", list_item, schema["items"], True)


def validate_dto_fields(spec: dict, name: str, schema_name: str, fields: dict) -> set[str]:
    """Reject Kotlin fields unknown to the schema or incompatible with its types."""
    props, required = schema_fields_and_required(spec, schema_name)
    unknown = sorted(set(fields) - props)
    if unknown:
        raise ValueError(
            f"{name} fields not found in server schema {schema_name}: " + ", ".join(unknown)
        )
    schemas = spec["components"]["schemas"]
    dto_schema = resolve_schema(schemas, schemas[schema_name])
    if isinstance(dto_schema, dict) and "oneOf" in dto_schema:
        variants = [
            object_properties_and_required(schemas, variant)
            for variant in dto_schema["oneOf"]
        ]
        for field, (kotlin_type, optional) in fields.items():
            kotlin_decl = kotlin_type if not optional else f"{kotlin_type}?"
            present = [
                (variant_props[field], field in variant_required)
                for variant_props, variant_required in variants
                if field in variant_props
            ]
            present_in_all = len(present) == len(variants)
            for variant_schema, variant_required in present:
                check_swift_type(
                    schemas,
                    f"{schema_name}.{field}",
                    kotlin_decl,
                    variant_schema,
                    variant_required and present_in_all,
                )
    else:
        properties, _ = object_properties_and_required(schemas, dto_schema)
        for field, (kotlin_type, optional) in fields.items():
            check_swift_type(
                schemas,
                f"{schema_name}.{field}",
                kotlin_type if not optional else f"{kotlin_type}?",
                properties[field],
                field in required,
            )
    return required


def check_fixture(value, schema, schemas, used, path, projection=None):
    if "$ref" in schema:
        name = schema["$ref"].rsplit("/", 1)[-1]
        check_fixture(value, schemas[name], schemas, used, path + ":" + name, used.get(name))
        return
    if "oneOf" in schema:
        matches = 0
        errors = []
        for variant in schema["oneOf"]:
            try:
                check_fixture(value, variant, schemas, used, path, projection)
                matches += 1
            except ValueError as error:
                errors.append(str(error))
        if matches != 1:
            raise ValueError(f"{path}: expected exactly one matching variant: {errors}")
        return
    types = schema.get("type", [])
    types = [types] if isinstance(types, str) else types
    actual = {
        type(None): "null",
        str: "string",
        bool: "boolean",
        int: "integer",
        float: "number",
        dict: "object",
        list: "array",
    }[type(value)]
    if types and actual not in types and not (actual == "integer" and "number" in types):
        raise ValueError(f"{path}: expected {types}, got {actual}")
    if "enum" in schema and value not in schema["enum"]:
        raise ValueError(f"{path}: {value!r} outside {schema['enum']}")
    if isinstance(value, list) and "items" in schema:
        for index, item in enumerate(value):
            check_fixture(item, schema["items"], schemas, used, f"{path}[{index}]")
    if isinstance(value, dict) and "properties" in schema:
        fields = projection or schema["properties"]
        missing = set(schema.get("required", [])).intersection(fields) - value.keys()
        if missing:
            raise ValueError(f"{path}: missing required fields {sorted(missing)}")
        for key in value.keys() & schema["properties"].keys():
            check_fixture(value[key], schema["properties"][key], schemas, used, f"{path}.{key}")


def _find_balanced_end(text: str, start: int, opening: str, closing: str) -> int:
    """Returns the index just after the balanced group starting at start."""
    depth = 0
    index = start
    length = len(text)
    while index < length:
        char = text[index]
        if char == '"':
            index += 1
            while index < length:
                if text[index] == "\\":
                    index += 2
                    continue
                if text[index] == '"':
                    index += 1
                    break
                index += 1
            continue
        if char == opening:
            depth += 1
        elif char == closing:
            depth -= 1
            if depth == 0:
                return index + 1
        index += 1
    raise ValueError("unbalanced Kotlin declaration while parsing DTOs")


def _split_top_level(text: str) -> list[str]:
    parts: list[str] = []
    start = 0
    index = 0
    length = len(text)
    depth = {"(": 0, "<": 0, "[": 0, "{": 0}
    pairs = {")": "(", ">": "<", "]": "[", "}": "{"}
    while index < length:
        char = text[index]
        if char == '"':
            index += 1
            while index < length:
                if text[index] == "\\":
                    index += 2
                    continue
                if text[index] == '"':
                    index += 1
                    break
                index += 1
            continue
        if char in depth:
            depth[char] += 1
        elif char in pairs:
            depth[pairs[char]] -= 1
        elif char == "," and all(level == 0 for level in depth.values()):
            parts.append(text[start:index])
            start = index + 1
        index += 1
    tail = text[start:]
    if tail.strip():
        parts.append(tail)
    return parts


def _parse_kotlin_parameter(parameter: str):
    serial_name_match = re.search(r'@SerialName\("\s*([^"]+?)\s*"\)', parameter)
    property_match = re.search(r"\b(?:val|var)\s+(\w+)\s*:\s*", parameter)
    if not property_match:
        return None
    property_name = property_match.group(1)
    remainder = parameter[property_match.end():]
    equals_index = -1
    depth = {"(": 0, "<": 0, "[": 0, "{": 0}
    pairs = {")": "(", ">": "<", "]": "[", "}": "{"}
    index = 0
    while index < len(remainder):
        char = remainder[index]
        if char == '"':
            index += 1
            while index < len(remainder):
                if remainder[index] == "\\":
                    index += 2
                    continue
                if remainder[index] == '"':
                    index += 1
                    break
                index += 1
            continue
        if char in depth:
            depth[char] += 1
        elif char in pairs:
            depth[pairs[char]] -= 1
        elif char == "=" and all(level == 0 for level in depth.values()):
            equals_index = index
            break
        index += 1
    type_text = remainder if equals_index < 0 else remainder[:equals_index]
    type_clean = " ".join(type_text.split())
    optional = type_clean.endswith("?") or equals_index >= 0
    base = type_clean.rstrip("?").strip()
    serial_name = serial_name_match.group(1) if serial_name_match else camel_to_snake(property_name)
    return serial_name, (base, optional)


def collect_kotlin_dtos(root: Path = DTO_ROOT) -> dict[str, dict[str, tuple[str, bool]]]:
    """Extracts wire field names and optionality from @Serializable data classes."""
    collected: dict[str, dict[str, tuple[str, bool]]] = {}
    class_re = re.compile(
        r"@Serializable\b(?:\s*\([^)]*\))?\s+"
        r"(?:(?:public|internal|private)\s+)?data\s+class\s+([A-Za-z0-9_]+)\s*\(",
        re.DOTALL,
    )
    for path in sorted(root.rglob("*.kt")):
        text = path.read_text(encoding="utf-8")
        for match in class_re.finditer(text):
            name = match.group(1)
            if name in SKIP_DTOS:
                continue
            open_index = match.end() - 1
            close_index = _find_balanced_end(text, open_index, "(", ")")
            body = text[open_index + 1:close_index - 1]
            fields: dict[str, tuple[str, bool]] = {}
            for parameter in _split_top_level(body):
                parsed = _parse_kotlin_parameter(parameter)
                if parsed is None:
                    continue
                serial_name, shape = parsed
                fields[serial_name] = shape
            if fields:
                collected.setdefault(name, fields)
    return collected


def schema_closure(spec, endpoints, dtos):
    pending = {dto["schema"] for dto in dtos.values() if dto["schema"]}
    pending.update(referenced_schemas(endpoints))
    result = {}
    while pending:
        name = pending.pop()
        schema = spec["components"]["schemas"].get(name)
        if not isinstance(schema, dict):
            raise KeyError(f"referenced schema not found: {name}")
        shape = wire_shape(schema)
        result[name] = shape
        pending.update(set(referenced_schemas(shape)) - result.keys())
    return dict(sorted(result.items()))


def build_manifest(
    spec: dict,
    used_endpoints: list[tuple[str, str, str]] | None = None,
    dto_schemas: dict[str, str | None] | None = None,
    dto_root: Path = DTO_ROOT,
) -> dict:
    used_endpoints = USED_ENDPOINTS if used_endpoints is None else used_endpoints
    dto_schemas = DTO_SCHEMAS if dto_schemas is None else dto_schemas
    paths = spec.get("paths", {})
    grouped: dict[tuple[str, str], list[str]] = {}
    for method, path, used_by in used_endpoints:
        grouped.setdefault((method, path), []).append(used_by)
    endpoints = []
    for (method, path), used_by_list in grouped.items():
        operations = paths.get(path)
        if not isinstance(operations, dict) or method.lower() not in operations:
            raise ValueError(f"server spec missing endpoint {method} {path}")
        operation = operations[method.lower()]
        statuses = sorted(
            status for status in operation.get("responses", {}) if status.startswith("2")
        )
        if not statuses:
            raise ValueError(f"server spec endpoint has no success response: {method} {path}")
        endpoints.append(
            {
                "method": method,
                "path": path,
                "operation_id": operation.get("operationId"),
                "used_by": used_by_list,
                "parameters": wire_shape(
                    operations.get("parameters", []) + operation.get("parameters", [])
                ),
                "request": wire_shape(operation.get("requestBody")),
                "responses": wire_shape(operation["responses"]),
                "success_statuses": statuses,
            }
        )

    swift_fields = collect_kotlin_dtos(dto_root)
    missing_mappings = sorted(
        set(swift_fields) - set(dto_schemas) - set(SKIP_DTOS)
    )
    if missing_mappings:
        raise ValueError(
            "DTO_SCHEMAS needs entries for Kotlin DTOs: " + ", ".join(missing_mappings)
        )

    dtos = {}
    for name in sorted(swift_fields):
        fields = swift_fields[name]
        schema_name = dto_schemas.get(name)
        field_names = sorted(fields)
        if schema_name is None:
            dtos[name] = {
                "schema": None,
                "source": DTO_SOURCES.get(name, "unspecified"),
                "fields": field_names,
                "server_required": [],
                "optional_fields": sorted(key for key, (_, optional) in fields.items() if optional),
            }
            continue
        required = validate_dto_fields(spec, name, schema_name, fields)
        dtos[name] = {
            "schema": schema_name,
            "fields": field_names,
            "server_required": sorted(set(field_names) & required),
            "optional_fields": sorted(key for key, (_, optional) in fields.items() if optional),
        }

    return {
        "manifest_version": 1,
        "openapi": spec.get("openapi"),
        "spec_version": spec.get("info", {}).get("version"),
        "source": "mariner/openapi/spec.json",
        "endpoints": endpoints,
        "dtos": dtos,
        "schemas": schema_closure(spec, endpoints, dtos),
    }


def check_fixtures(manifest: dict, fixture_data: dict) -> None:
    dtos = manifest["dtos"]
    if dtos.keys() != fixture_data.keys():
        raise ValueError("fixture and manifest DTO names differ")
    used = {dto["schema"]: set(dto["fields"]) for dto in dtos.values() if dto["schema"]}
    for name, dto in dtos.items():
        sample = fixture_data[name]
        if not isinstance(sample, dict):
            raise ValueError(f"{name}: fixture must be an object")
        missing = set(dto["fields"]).difference(sample)
        if missing:
            raise ValueError(f"{name}: fixture missing {sorted(missing)}")
        if dto["schema"]:
            schema = {"$ref": "#/components/schemas/" + dto["schema"]}
            check_fixture(sample, schema, manifest["schemas"], used, name)


def pinned_spec(manifest: dict) -> dict:
    paths: dict[str, dict] = {}
    for entry in manifest["endpoints"]:
        paths.setdefault(entry["path"], {})[entry["method"].lower()] = {
            "operationId": entry["operation_id"],
            "parameters": entry["parameters"],
            "requestBody": entry["request"],
            "responses": entry["responses"],
        }
    return {
        "openapi": manifest["openapi"],
        "info": {"version": manifest["spec_version"]},
        "paths": paths,
        "components": {"schemas": manifest["schemas"]},
    }


def check_pinned_manifest(
    manifest: dict,
    fixtures: dict,
    *,
    dto_root: Path = DTO_ROOT,
    dto_schemas: dict[str, str | None] | None = None,
) -> None:
    """Verify the offline pin against its fixtures and current Kotlin DTO sources."""
    schemas_map = DTO_SCHEMAS if dto_schemas is None else dto_schemas
    spec = pinned_spec(manifest)
    expected_schemas = schema_closure(spec, manifest["endpoints"], manifest["dtos"])
    if expected_schemas != manifest.get("schemas"):
        raise ValueError("pinned contract schema slice is inconsistent")
    manifest_dtos = manifest.get("dtos", {})
    kotlin_dtos = collect_kotlin_dtos(dto_root)
    missing_from_sources = sorted(set(manifest_dtos) - set(kotlin_dtos))
    if missing_from_sources:
        raise ValueError(
            "manifest DTOs missing from Kotlin sources: " + ", ".join(missing_from_sources)
        )
    unexpected_sources = sorted(set(kotlin_dtos) - set(manifest_dtos))
    if unexpected_sources:
        raise ValueError(
            "Kotlin DTOs missing from pinned manifest: " + ", ".join(unexpected_sources)
        )
    for name in sorted(manifest_dtos):
        dto = manifest_dtos[name]
        fields = kotlin_dtos[name]
        manifest_fields = sorted(dto.get("fields", []))
        kotlin_fields = sorted(fields)
        if manifest_fields != kotlin_fields:
            raise ValueError(
                f"{name}: manifest fields differ from Kotlin DTO: "
                f"{manifest_fields} != {kotlin_fields}"
            )
        manifest_optional = sorted(dto.get("optional_fields", []))
        kotlin_optional = sorted(key for key, (_, optional) in fields.items() if optional)
        if manifest_optional != kotlin_optional:
            raise ValueError(
                f"{name}: optional fields differ from Kotlin DTO: "
                f"{manifest_optional} != {kotlin_optional}"
            )
        if name not in schemas_map:
            raise ValueError(f"{name}: DTO_SCHEMAS mapping missing")
        expected_schema = schemas_map[name]
        if dto.get("schema") != expected_schema:
            raise ValueError(
                f"{name}: schema mapping drift: {dto.get('schema')!r} != {expected_schema!r}"
            )
        if expected_schema:
            try:
                required = validate_dto_fields(spec, name, expected_schema, fields)
            except KeyError as error:
                raise ValueError(
                    f"{name}: schema missing from pin: {expected_schema}"
                ) from error
            expected_server_required = sorted(set(kotlin_fields) & required)
            manifest_server_required = sorted(dto.get("server_required", []))
            if manifest_server_required != expected_server_required:
                raise ValueError(
                    f"{name}: server_required metadata drift: "
                    f"{manifest_server_required} != {expected_server_required}"
                )
        else:
            if not dto.get("source"):
                raise ValueError(f"{name}: schema-less DTO needs a source")
            if dto.get("server_required"):
                raise ValueError(f"{name}: schema-less DTO cannot have server_required fields")
    check_fixtures(manifest, fixtures)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    source_group = parser.add_mutually_exclusive_group()
    source_group.add_argument("--spec", type=Path, help="path to server openapi/spec.json")
    parser.add_argument("--manifest", type=Path, default=MANIFEST_PATH)
    parser.add_argument("--fixtures", type=Path, default=FIXTURE_PATH)
    parser.add_argument("--check", action="store_true")
    source_group.add_argument("--pinned", action="store_true")
    args = parser.parse_args(argv)

    if args.pinned:
        if not args.manifest.is_file():
            print(f"ERROR: manifest missing: {args.manifest}", file=sys.stderr)
            return 1
        manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
        fixtures = (
            json.loads(args.fixtures.read_text(encoding="utf-8"))
            if args.fixtures.is_file()
            else {}
        )
        try:
            check_pinned_manifest(manifest, fixtures)
        except (KeyError, ValueError) as error:
            print(f"ERROR: {error}", file=sys.stderr)
            return 1
        print(
            f"OK - pinned contract manifest {manifest['spec_version']} "
            f"({len(manifest['endpoints'])} endpoints, {len(manifest['dtos'])} DTOs)"
        )
        return 0

    if args.spec is None and "MARINER_OPENAPI_SPEC" in os.environ:
        args.spec = Path(os.environ["MARINER_OPENAPI_SPEC"])
    if args.spec is None or not args.spec.is_file():
        parser.error(
            f"server spec not found: {args.spec}; pass --spec PATH or set MARINER_OPENAPI_SPEC"
        )
    raw = args.spec.read_bytes()
    source = f"{args.spec} sha256={hashlib.sha256(raw).hexdigest()}"
    spec = json.loads(raw)
    manifest = build_manifest(spec)
    fixtures = (
        json.loads(args.fixtures.read_text(encoding="utf-8"))
        if args.fixtures.is_file()
        else {}
    )
    check_fixtures(manifest, fixtures)
    rendered = json.dumps(manifest, indent=2, ensure_ascii=False) + "\n"
    if args.check:
        existing = (
            args.manifest.read_text(encoding="utf-8") if args.manifest.is_file() else ""
        )
        if existing != rendered:
            for line in difflib.unified_diff(
                existing.splitlines(),
                rendered.splitlines(),
                fromfile="pin",
                tofile=source,
                n=6,
            ):
                print(line, file=sys.stderr)
            print(
                "ERROR: contract drift; review before refreshing with "
                "python3 scripts/contracts/refresh_openapi_manifest.py --spec PATH",
                file=sys.stderr,
            )
            return 1
        print(
            f"OK - contract manifest matches {source} "
            f"{manifest['spec_version']} ({len(manifest['endpoints'])} endpoints, "
            f"{len(manifest['dtos'])} DTOs)"
        )
        return 0
    args.manifest.parent.mkdir(parents=True, exist_ok=True)
    args.manifest.write_text(rendered, encoding="utf-8")
    if not args.fixtures.is_file() or fixtures == {} and manifest["dtos"] == {}:
        args.fixtures.write_text("{}" + "\n", encoding="utf-8")
    print(
        f"Wrote {args.manifest.relative_to(ROOT) if args.manifest.is_relative_to(ROOT) else args.manifest} "
        f"({len(manifest['endpoints'])} endpoints, {len(manifest['dtos'])} DTOs)"
    )
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
        sys.exit(f"ERROR: invalid OpenAPI contract: {error}")
