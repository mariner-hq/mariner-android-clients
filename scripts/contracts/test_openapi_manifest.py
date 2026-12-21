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
