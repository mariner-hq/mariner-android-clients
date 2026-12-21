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

    def test_render_marks_generated_resources_as_intentionally_kept(self):
        rendered = generate.render_strings({"app_name": "Mariner"})
        self.assertIn(
            '<resources xmlns:tools="http://schemas.android.com/tools" '
            'tools:ignore="UnusedResources">',
            rendered,
        )

    def test_check_detects_stale_output(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            catalog = root / "catalog.json"
            payload = {
                "locales": [
                    {"code": code, "values": {"app": {"name": "Mariner"}}}
                    for code in generate.LOCALES
                ]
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
