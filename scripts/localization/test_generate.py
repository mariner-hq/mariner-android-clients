"""Offline regression probes for the localization catalogue generator."""

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import generate


class LocalizationGeneratorTests(unittest.TestCase):
    def test_rejects_placeholder_mismatch(self):
        catalog = {
            "locales": [
                {"code": code, "values": {"app": {"name": "Mariner"}}}
                for code in generate.LOCALES
            ]
        }
        catalog["locales"][0]["values"]["common"] = {"count": "%d items"}
        catalog["locales"][1]["values"]["common"] = {"count": "%s items"}
        with self.assertRaisesRegex(ValueError, "placeholder mismatch"):
            generate.validate_catalog(catalog)

    def test_rejects_missing_keys_and_empty_strings(self):
        catalog = {
            "locales": [
                {"code": code, "values": {"app": {"name": "Mariner"}}}
                for code in generate.LOCALES
            ]
        }
        catalog["locales"][1]["values"]["app"]["extra"] = "x"
        with self.assertRaisesRegex(ValueError, "key mismatch"):
            generate.validate_catalog(catalog)
        catalog["locales"][1]["values"]["app"].pop("extra")
        catalog["locales"][0]["values"]["app"]["name"] = "   "
        with self.assertRaisesRegex(ValueError, "is empty"):
            generate.validate_catalog(catalog)

    def test_flattens_sections_and_escapes_android_xml(self):
        entries = generate.flatten({"app": {"name": "Mariner's"}, "common": {"count": "%d <items>"}})
        self.assertEqual({"app_name": "Mariner's", "common_count": "%d <items>"}, entries)
        rendered = generate.render_strings(entries)
        self.assertIn(
            '<string name="app_name">Mariner\\\'s</string>',
            rendered,
        )
        self.assertIn(
            '<string name="common_count">%d &lt;items&gt;</string>',
            rendered,
        )

    def test_preserves_edge_whitespace_with_android_quotes(self):
        self.assertEqual('", "', generate.android_escape(", "))
        self.assertEqual('"  hello  "', generate.android_escape("  hello  "))
        self.assertEqual("hello", generate.android_escape("hello"))

    def test_render_emits_plain_resources_without_unused_suppression(self):
        rendered = generate.render_strings({"app_name": "Mariner"})
        self.assertIn(
            '<resources>\n    <string name="app_name">Mariner</string>\n</resources>',
            rendered,
        )
        self.assertNotIn("UnusedResources", rendered)
        self.assertNotIn("xmlns:tools", rendered)

    def test_generated_files_scope_catalogue_sections_per_app(self):
        catalog = {
            "app_sections": {
                "app-mobile": ["app", "common"],
                "app-tv": ["app"],
            },
            "locales": [
                {
                    "code": code,
                    "values": {
                        "app": {"name": "Mariner"},
                        "common": {"loading": "Loading"},
                    },
                }
                for code in generate.LOCALES
            ],
        }
        root = Path("/virtual")
        outputs = generate.generated_files(catalog, root)
        mobile = outputs[
            root / "app-mobile" / "src" / "main" / "res" / "values" / "strings.xml"
        ]
        tv = outputs[
            root / "app-tv" / "src" / "main" / "res" / "values" / "strings.xml"
        ]
        self.assertIn('<string name="app_name">Mariner</string>', mobile)
        self.assertIn('<string name="common_loading">Loading</string>', mobile)
        self.assertIn('<string name="app_name">Mariner</string>', tv)
        self.assertNotIn("common_loading", tv)

    def test_app_sections_reject_unknown_or_unassigned_sections(self):
        base_values = {"app": {"name": "Mariner"}, "common": {"loading": "Loading"}}
        locales = [
            {"code": code, "values": base_values} for code in generate.LOCALES
        ]
        unmapped = {
            "app_sections": {
                "app-mobile": ["app"],
                "app-tv": ["app"],
            },
            "locales": locales,
        }
        with self.assertRaisesRegex(ValueError, "not assigned"):
            generate.validate_app_sections(unmapped)
        unknown = {
            "app_sections": {
                "app-mobile": ["app", "missing"],
                "app-tv": ["app"],
            },
            "locales": locales,
        }
        with self.assertRaisesRegex(ValueError, "unknown sections"):
            generate.validate_app_sections(unknown)

    def test_check_detects_stale_output(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            catalog = root / "catalog.json"
            payload = {
                "app_sections": {
                    "app-mobile": ["app"],
                    "app-tv": ["app"],
                },
                "locales": [
                    {"code": code, "values": {"app": {"name": "Mariner"}}}
                    for code in generate.LOCALES
                ],
            }
            catalog.write_text(json.dumps(payload), encoding="utf-8")
            command = [
                sys.executable,
                str(Path(generate.__file__)),
                "--catalog",
                str(catalog),
                "--root",
                str(root),
            ]
            subprocess.run(command, check=True, stdout=subprocess.DEVNULL)
            subprocess.run([*command, "--check"], check=True, stdout=subprocess.DEVNULL)

            stale = (
                root
                / "app-mobile"
                / "src"
                / "main"
                / "res"
                / "values-de"
                / "strings.xml"
            )
            stale.write_text("<resources />", encoding="utf-8")
            result = subprocess.run(
                [*command, "--check"], capture_output=True, text=True
            )
            self.assertEqual(result.returncode, 1, result.stdout)
            self.assertIn("stale localization file", result.stderr)


if __name__ == "__main__":
    unittest.main()
