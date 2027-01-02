"""Offline regression probes for the Android OpenAPI contract manifest."""

import copy
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import refresh_openapi_manifest as contract


def sample_spec() -> dict:
    return {
        "openapi": "3.1.0",
        "info": {"version": "0.4.3"},
        "paths": {
            "/api/v1/items/{id}": {
                "get": {
                    "operationId": "getItem",
                    "parameters": [
                        {
                            "name": "id",
                            "in": "path",
                            "required": True,
                            "schema": {"type": "string"},
                        }
                    ],
                    "responses": {
                        "200": {
                            "description": "ok",
                            "content": {
                                "application/json": {
                                    "schema": {"$ref": "#/components/schemas/ItemResponse"}
                                }
                            },
                        }
                    },
                }
            }
        },
        "components": {
            "schemas": {
                "ItemResponse": {
                    "type": "object",
                    "required": ["title"],
                    "properties": {"title": {"type": "string"}},
                }
            }
        },
    }


def union_spec() -> dict:
    return {
        "openapi": "3.1.0",
        "info": {"version": "0.4.3"},
        "paths": {
            "/api/v1/entries": {
                "get": {
                    "operationId": "entries",
                    "responses": {
                        "200": {
                            "description": "ok",
                            "content": {
                                "application/json": {
                                    "schema": {
                                        "type": "array",
                                        "items": {
                                            "$ref": "#/components/schemas/EntryResponse"
                                        },
                                    }
                                }
                            },
                        }
                    },
                }
            }
        },
        "components": {
            "schemas": {
                "EntryResponse": {
                    "oneOf": [
                        {
                            "type": "object",
                            "title": "MovieEntry",
                            "required": ["kind", "item"],
                            "properties": {
                                "kind": {"type": "string", "enum": ["movie"]},
                                "item": {
                                    "$ref": "#/components/schemas/ItemSummary"
                                },
                            },
                        },
                        {
                            "type": "object",
                            "title": "TvEntry",
                            "required": ["kind", "show", "episode_count"],
                            "properties": {
                                "kind": {"type": "string", "enum": ["tv"]},
                                "show": {
                                    "$ref": "#/components/schemas/ShowSummary"
                                },
                                "episode_count": {"type": "integer"},
                            },
                        },
                    ]
                },
                "ItemSummary": {
                    "type": "object",
                    "required": ["id"],
                    "properties": {"id": {"type": "string"}},
                },
                "ShowSummary": {
                    "type": "object",
                    "required": ["id"],
                    "properties": {"id": {"type": "string"}},
                },
            }
        },
    }


class ContractManifestTests(unittest.TestCase):
    def test_builds_manifest_and_rejects_wire_type_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "Item.kt").write_text(
                "@Serializable\ndata class Item(val title: String)\n", encoding="utf-8"
            )
            spec = sample_spec()
            manifest = contract.build_manifest(
                spec,
                used_endpoints=[("GET", "/api/v1/items/{id}", "item")],
                dto_schemas={"Item": "ItemResponse"},
                dto_root=root,
            )
            self.assertEqual(manifest["spec_version"], "0.4.3")
            self.assertEqual(manifest["dtos"]["Item"]["fields"], ["title"])
            self.assertIn("ItemResponse", manifest["schemas"])
            contract.check_fixtures(manifest, {"Item": {"title": "Example"}})

            drifted = copy.deepcopy(spec)
            drifted["components"]["schemas"]["ItemResponse"]["properties"]["title"][
                "type"
            ] = "integer"
            with self.assertRaisesRegex(ValueError, "incompatible"):
                contract.build_manifest(
                    drifted,
                    used_endpoints=[("GET", "/api/v1/items/{id}", "item")],
                    dto_schemas={"Item": "ItemResponse"},
                    dto_root=root,
                )

    def test_rejects_missing_endpoint_and_missing_fixture_fields(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "Item.kt").write_text(
                "@Serializable\ndata class Item(val title: String)\n", encoding="utf-8"
            )
            with self.assertRaisesRegex(ValueError, "missing endpoint"):
                contract.build_manifest(
                    sample_spec(),
                    used_endpoints=[("POST", "/api/v1/missing", "missing")],
                    dto_schemas={},
                    dto_root=root,
                )
            manifest = contract.build_manifest(
                sample_spec(),
                used_endpoints=[],
                dto_schemas={"Item": "ItemResponse"},
                dto_root=root,
            )
            with self.assertRaisesRegex(ValueError, "expected .*string.* got integer"):
                contract.check_fixtures(manifest, {"Item": {"title": 1}})
            with self.assertRaisesRegex(ValueError, "fixture missing"):
                contract.check_fixtures(manifest, {"Item": {}})

    def test_supports_one_of_dtos_and_rejects_variant_type_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "Item.kt").write_text(
                "@Serializable\ndata class Item(val id: String)\n", encoding="utf-8"
            )
            (root / "Show.kt").write_text(
                "@Serializable\ndata class Show(val id: String)\n", encoding="utf-8"
            )
            entry = """@Serializable
data class Entry(
    val kind: String,
    val item: Item? = null,
    val show: Show? = null,
    @SerialName("episode_count")
    val episodeCount: Int? = null
)
"""
            (root / "Entry.kt").write_text(entry, encoding="utf-8")
            dto_schemas = {
                "Item": "ItemSummary",
                "Show": "ShowSummary",
                "Entry": "EntryResponse",
            }
            manifest = contract.build_manifest(
                union_spec(),
                used_endpoints=[("GET", "/api/v1/entries", "entries")],
                dto_schemas=dto_schemas,
                dto_root=root,
            )
            self.assertEqual(
                manifest["dtos"]["Entry"]["fields"],
                ["episode_count", "item", "kind", "show"],
            )
            self.assertEqual(manifest["dtos"]["Entry"]["server_required"], ["kind"])
            self.assertEqual(
                manifest["dtos"]["Entry"]["optional_fields"],
                ["episode_count", "item", "show"],
            )
            self.assertIn("ItemSummary", manifest["schemas"])
            self.assertIn("ShowSummary", manifest["schemas"])
            contract.check_fixtures(
                manifest,
                {
                    "Item": {"id": "item-1"},
                    "Show": {"id": "show-1"},
                    "Entry": {
                        "kind": "movie",
                        "item": {"id": "item-1"},
                        "show": {"id": "show-1"},
                        "episode_count": 12,
                    },
                },
            )

            drifted = copy.deepcopy(union_spec())
            variants = drifted["components"]["schemas"]["EntryResponse"]["oneOf"]
            variants[1]["properties"]["episode_count"]["type"] = "string"
            with self.assertRaisesRegex(ValueError, "incompatible"):
                contract.build_manifest(
                    drifted,
                    used_endpoints=[("GET", "/api/v1/entries", "entries")],
                    dto_schemas=dto_schemas,
                    dto_root=root,
                )

            (root / "Entry.kt").write_text(
                entry.replace("val show: Show? = null", "val show: Show"),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "cannot decode missing"):
                contract.build_manifest(
                    union_spec(),
                    used_endpoints=[("GET", "/api/v1/entries", "entries")],
                    dto_schemas=dto_schemas,
                    dto_root=root,
                )

    def test_browse_request_mutations_reject_wire_name_and_type_drift(self):
        spec = {
            "openapi": "3.1.0",
            "info": {"version": "0.4.3"},
            "paths": {
                "/api/v1/browse": {
                    "post": {
                        "operationId": "browse_entries",
                        "requestBody": {
                            "required": True,
                            "content": {
                                "application/json": {
                                    "schema": {"$ref": "#/components/schemas/BrowseRequest"}
                                }
                            },
                        },
                        "responses": {
                            "200": {
                                "description": "ok",
                                "content": {
                                    "application/json": {
                                        "schema": {
                                            "$ref": "#/components/schemas/BrowseResponse"
                                        }
                                    }
                                },
                            }
                        },
                    }
                }
            },
            "components": {
                "schemas": {
                    "BrowseRequest": {
                        "type": "object",
                        "required": ["scope"],
                        "properties": {
                            "scope": {"$ref": "#/components/schemas/BrowseScopeRequest"},
                            "limit": {"type": ["integer", "null"], "format": "int64"},
                        },
                    },
                    "BrowseScopeRequest": {
                        "type": "object",
                        "required": ["kind"],
                        "properties": {
                            "kind": {"type": "string"},
                            "id": {"type": ["string", "null"]},
                        },
                    },
                    "BrowseResponse": {
                        "type": "object",
                        "required": ["total"],
                        "properties": {"total": {"type": "integer", "format": "int64"}},
                    },
                }
            },
        }
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "Browse.kt"
            base = """@Serializable
data class BrowseScope(val kind: String, val id: String? = null)

@Serializable
data class BrowseRequest(
    val scope: BrowseScope,
    @SerialName("limit")
    val limit: Long? = null
)

@Serializable
data class BrowsePage(val total: Long)
"""
            source.write_text(base, encoding="utf-8")
            dto_schemas = {
                "BrowseScope": "BrowseScopeRequest",
                "BrowseRequest": "BrowseRequest",
                "BrowsePage": "BrowseResponse",
            }
            endpoints = [("POST", "/api/v1/browse", "browse")]
            manifest = contract.build_manifest(
                spec,
                used_endpoints=endpoints,
                dto_schemas=dto_schemas,
                dto_root=root,
            )
            fixtures = {
                "BrowseScope": {"kind": "all", "id": "library-1"},
                "BrowseRequest": {
                    "scope": {"kind": "all", "id": "library-1"},
                    "limit": 20,
                },
                "BrowsePage": {"total": 1},
            }
            contract.check_pinned_manifest(
                manifest,
                fixtures,
                dto_root=root,
                dto_schemas=dto_schemas,
            )

            source.write_text(
                base.replace('@SerialName("limit")', '@SerialName("max")'),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "fields not found"):
                contract.build_manifest(
                    spec,
                    used_endpoints=endpoints,
                    dto_schemas=dto_schemas,
                    dto_root=root,
                )

            source.write_text(
                base.replace("val limit: Long? = null", "val limit: String? = null"),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "incompatible"):
                contract.build_manifest(
                    spec,
                    used_endpoints=endpoints,
                    dto_schemas=dto_schemas,
                    dto_root=root,
                )

    def test_cli_detects_spec_version_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            spec_path = root / "spec.json"
            manifest_path = root / "openapi-used.json"
            pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
            spec = contract.pinned_spec(pinned)
            spec["info"]["version"] = "0.4.2"
            spec_path.write_text(json.dumps(spec), encoding="utf-8")
            manifest_path.write_text(json.dumps(pinned), encoding="utf-8")
            result = subprocess.run(
                [
                    sys.executable,
                    contract.__file__,
                    "--spec",
                    str(spec_path),
                    "--manifest",
                    str(manifest_path),
                    "--fixtures",
                    str(contract.FIXTURE_PATH),
                    "--check",
                ],
                capture_output=True,
                text=True,
            )
            self.assertEqual(result.returncode, 1, result.stdout)
            self.assertIn("contract drift", result.stderr)

    def test_pinned_manifest_and_fixtures_are_consistent(self):
        result = subprocess.run(
            [sys.executable, contract.__file__, "--pinned"],
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_device_pairing_requires_private_code_and_confirmed_account(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        for name, field in (
            ("DeviceStartResponse", "device_code"),
            ("DevicePoll", "device_code"),
            ("DeviceDecision", "expected_user_id"),
            ("DeviceDecision", "approve"),
        ):
            with self.subTest(schema=name, field=field):
                spec = copy.deepcopy(contract.pinned_spec(pinned))
                spec["components"]["schemas"][name]["required"].remove(field)
                with self.assertRaisesRegex(ValueError, "cannot decode missing"):
                    contract.build_manifest(spec)

    def test_playback_and_streaming_contract_rejects_wire_drift(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        spec = contract.pinned_spec(pinned)

        type_drift = copy.deepcopy(spec)
        type_drift["components"]["schemas"]["PlaybackUpdateRequest"]["properties"][
            "position_seconds"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(type_drift)

        verdict_drift = copy.deepcopy(spec)
        verdict_drift["components"]["schemas"]["TechnicalInfoResponse"]["properties"][
            "probe_state"
        ] = {"type": "integer"}
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(verdict_drift)

        required_drift = copy.deepcopy(spec)
        required_drift["components"]["schemas"]["PlaybackStateResponse"]["required"].remove(
            "updated_at"
        )
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(required_drift)

    def test_download_contract_rejects_wire_drift(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        spec = contract.pinned_spec(pinned)

        request_drift = copy.deepcopy(spec)
        request_drift["components"]["schemas"]["DownloadRequest"]["properties"]["hdr"][
            "type"
        ] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(request_drift)

        progress_drift = copy.deepcopy(spec)
        progress_drift["components"]["schemas"]["DownloadProgressResponse"]["properties"][
            "done"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(progress_drift)

        options_drift = copy.deepcopy(spec)
        options_drift["components"]["schemas"]["DownloadOptionsResponse"]["properties"][
            "hdr_available"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(options_drift)

        required_drift = copy.deepcopy(spec)
        required_drift["components"]["schemas"]["DownloadResponse"]["required"].remove("status")
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(required_drift)

    def test_personal_pages_require_continuation_metadata(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        for name in ("PageResponse_DownloadResponse", "PageResponse_SessionResponse"):
            with self.subTest(schema=name):
                spec = copy.deepcopy(contract.pinned_spec(pinned))
                spec["components"]["schemas"][name]["required"].remove("has_more")
                with self.assertRaisesRegex(ValueError, "cannot decode missing"):
                    contract.build_manifest(spec)

    def test_player_extras_contract_rejects_wire_drift(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        spec = contract.pinned_spec(pinned)
        contract.build_manifest(spec)

        subtitle_type_drift = copy.deepcopy(spec)
        subtitle_type_drift["components"]["schemas"]["SubtitleResponse"]["properties"]["burnable"][
            "type"
        ] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(subtitle_type_drift)

        subtitle_required_drift = copy.deepcopy(spec)
        subtitle_required_drift["components"]["schemas"]["SubtitleResponse"]["required"].remove(
            "id"
        )
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(subtitle_required_drift)

        candidate_type_drift = copy.deepcopy(spec)
        candidate_type_drift["components"]["schemas"]["SubtitleCandidateResponse"]["properties"][
            "year"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(candidate_type_drift)

        request_type_drift = copy.deepcopy(spec)
        request_type_drift["components"]["schemas"]["SubtitleDownloadRequest"]["properties"][
            "provider"
        ]["type"] = "integer"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(request_type_drift)

        marker_type_drift = copy.deepcopy(spec)
        marker_type_drift["components"]["schemas"]["MarkerDto"]["properties"]["confidence"]["type"] = (
            "string"
        )
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(marker_type_drift)

        markers_required_drift = copy.deepcopy(spec)
        markers_required_drift["components"]["schemas"]["MarkersResponse"]["required"].remove(
            "analysis_status"
        )
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(markers_required_drift)

        trickplay_type_drift = copy.deepcopy(spec)
        trickplay_type_drift["components"]["schemas"]["TrickplayManifestResponse"]["properties"][
            "frame_count"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(trickplay_type_drift)

        missing_since_drift = copy.deepcopy(spec)
        missing_since_drift["components"]["schemas"]["ItemResponse"]["properties"][
            "missing_since"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(missing_since_drift)

    def test_party_and_events_contract_rejects_wire_drift(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        spec = contract.pinned_spec(pinned)
        contract.build_manifest(spec)

        duration_drift = copy.deepcopy(spec)
        duration_drift["components"]["schemas"]["PartyDetailResponse"]["properties"][
            "duration_seconds"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(duration_drift)

        seat_required_drift = copy.deepcopy(spec)
        seat_required_drift["components"]["schemas"]["PartySeatDto"]["required"].remove(
            "connected"
        )
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(seat_required_drift)

        chat_id_drift = copy.deepcopy(spec)
        chat_id_drift["components"]["schemas"]["PartyChatMessageDto"]["properties"]["id"][
            "type"
        ] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(chat_id_drift)

        seek_drift = copy.deepcopy(spec)
        variants = seek_drift["components"]["schemas"]["ControlAction"]["oneOf"]
        seek = next(
            variant
            for variant in variants
            if variant["properties"]["action"]["enum"] == ["seek"]
        )
        seek["properties"]["position"]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(seek_drift)

        action_drift = copy.deepcopy(spec)
        for variant in action_drift["components"]["schemas"]["ControlAction"]["oneOf"]:
            variant["required"] = [field for field in variant["required"] if field != "action"]
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(action_drift)

        chat_request_drift = copy.deepcopy(spec)
        chat_request_drift["components"]["schemas"]["ChatRequest"]["required"].remove("kind")
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(chat_request_drift)

        missing_events = copy.deepcopy(spec)
        del missing_events["paths"]["/api/v1/events"]
        with self.assertRaisesRegex(ValueError, "missing endpoint"):
            contract.build_manifest(missing_events)

    def test_discovery_breadth_contract_rejects_wire_drift(self):
        pinned = json.loads(contract.MANIFEST_PATH.read_text(encoding="utf-8"))
        spec = contract.pinned_spec(pinned)
        contract.build_manifest(spec)

        collection_count_drift = copy.deepcopy(spec)
        collection_count_drift["components"]["schemas"]["CollectionResponse"]["properties"][
            "item_count"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(collection_count_drift)

        collection_required_drift = copy.deepcopy(spec)
        collection_required_drift["components"]["schemas"]["CollectionResponse"]["required"].remove(
            "name"
        )
        with self.assertRaisesRegex(ValueError, "cannot decode missing"):
            contract.build_manifest(collection_required_drift)

        playlist_sort_drift = copy.deepcopy(spec)
        playlist_sort_drift["components"]["schemas"]["SmartPlaylistResponse"]["properties"][
            "sorts"
        ]["type"] = "integer"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(playlist_sort_drift)

        playlist_request_drift = copy.deepcopy(spec)
        playlist_request_drift["components"]["schemas"]["SmartPlaylistRequest"]["properties"][
            "sorts"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(playlist_request_drift)

        person_count_drift = copy.deepcopy(spec)
        person_count_drift["components"]["schemas"]["PersonResponse"]["properties"][
            "credit_count"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(person_count_drift)

        genre_count_drift = copy.deepcopy(spec)
        genre_count_drift["components"]["schemas"]["GenreResponse"]["properties"]["item_count"][
            "type"
        ] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(genre_count_drift)

        people_page_drift = copy.deepcopy(spec)
        people_page_drift["components"]["schemas"]["PaginatedPeopleResponse"]["properties"][
            "limit"
        ]["type"] = "string"
        with self.assertRaisesRegex(ValueError, "incompatible"):
            contract.build_manifest(people_page_drift)

        missing_endpoint = copy.deepcopy(spec)
        del missing_endpoint["paths"]["/api/v1/people/{id}/credits"]
        with self.assertRaisesRegex(ValueError, "missing endpoint"):
            contract.build_manifest(missing_endpoint)

    def test_pinned_check_rejects_kotlin_dto_field_and_optionality_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            dto_file = root / "Item.kt"
            original = "@Serializable\ndata class Item(val title: String)\n"
            dto_file.write_text(original, encoding="utf-8")
            (root / "Unrelated.kt").write_text(
                "data class Unrelated(val ignored: String)\n", encoding="utf-8"
            )
            dto_schemas = {"Item": "ItemResponse"}
            manifest = contract.build_manifest(
                sample_spec(),
                used_endpoints=[("GET", "/api/v1/items/{id}", "item")],
                dto_schemas=dto_schemas,
                dto_root=root,
            )
            fixtures = {"Item": {"title": "Example"}}
            contract.check_pinned_manifest(
                manifest,
                fixtures,
                dto_root=root,
                dto_schemas=dto_schemas,
            )

            dto_file.write_text(
                "@Serializable\ndata class Item(val name: String)\n", encoding="utf-8"
            )
            with self.assertRaisesRegex(ValueError, "fields differ"):
                contract.check_pinned_manifest(
                    manifest,
                    fixtures,
                    dto_root=root,
                    dto_schemas=dto_schemas,
                )

            dto_file.write_text(
                "@Serializable\ndata class Item(val title: String? = null)\n",
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "optional fields differ"):
                contract.check_pinned_manifest(
                    manifest,
                    fixtures,
                    dto_root=root,
                    dto_schemas=dto_schemas,
                )

            dto_file.write_text(original, encoding="utf-8")
            (root / "Extra.kt").write_text(
                "@Serializable\ndata class Extra(val id: String)\n", encoding="utf-8"
            )
            with self.assertRaisesRegex(ValueError, "Kotlin DTOs missing from pinned manifest"):
                contract.check_pinned_manifest(
                    manifest,
                    fixtures,
                    dto_root=root,
                    dto_schemas=dto_schemas,
                )
            (root / "Extra.kt").unlink()

            dto_file.unlink()
            with self.assertRaisesRegex(ValueError, "manifest DTOs missing from Kotlin sources"):
                contract.check_pinned_manifest(
                    manifest,
                    fixtures,
                    dto_root=root,
                    dto_schemas=dto_schemas,
                )


if __name__ == "__main__":
    unittest.main()
