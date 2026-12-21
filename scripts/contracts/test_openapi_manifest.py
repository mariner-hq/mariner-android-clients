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

    def test_cli_detects_spec_version_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            spec_path = root / "spec.json"
            manifest_path = root / "openapi-used.json"
            fixtures_path = root / "fixtures.json"
            spec_path.write_text(json.dumps(sample_spec()), encoding="utf-8")
            manifest_path.write_text(
                json.dumps(
                    {
                        "manifest_version": 1,
                        "openapi": "3.1.0",
                        "spec_version": "0.4.2",
                        "source": "mariner/openapi/spec.json",
                        "endpoints": [],
                        "dtos": {},
                        "schemas": {},
                    }
                ),
                encoding="utf-8",
            )
            fixtures_path.write_text("{}", encoding="utf-8")
            result = subprocess.run(
                [
                    sys.executable,
                    contract.__file__,
                    "--spec",
                    str(spec_path),
                    "--manifest",
                    str(manifest_path),
                    "--fixtures",
                    str(fixtures_path),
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


if __name__ == "__main__":
    unittest.main()
