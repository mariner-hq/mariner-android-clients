"""Focused release graph tests, runnable without an Android SDK."""

from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import sbom


class SbomTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.directory = Path(tmp.name)
        for configuration, project, selected in (
            ("releaseRuntimeClasspath", ":app-mobile", "1.0"),
            ("playstoreReleaseRuntimeClasspath", ":app-tv", "2.0"),
            ("amazonReleaseRuntimeClasspath", ":app-tv", "3.0+build"),
        ):
            (self.directory / configuration).write_text(
                f"{project}\t1.2.3\n"
                f"{project}\t:core:api\n"
                ":core:api\torg.example:shared:1\torg.example:shared:1\n"
                f"org.example:shared:1\torg.example:leaf:{selected}\n"
                f"org.example:leaf:{selected}\n", encoding="utf-8")
        self.mobile = self.directory / "releaseRuntimeClasspath"

    def test_graphs_preserve_variant_specific_transitive_versions(self):
        bom = sbom.cyclonedx(self.directory)
        self.assertEqual(("CycloneDX", "1.6"), (bom["bomFormat"], bom["specVersion"]))
        product = bom["metadata"]["component"]
        self.assertEqual("1.2.3", product["version"])
        nodes = {item["bom-ref"]: item for item in bom["components"]}
        edges = {item["ref"]: item["dependsOn"] for item in bom["dependencies"]}
        self.assertEqual(len(nodes), len(bom["components"]))
        self.assertEqual(set(nodes) | {product["bom-ref"]}, set(edges))
        leaves = {}
        for app in edges[product["bom-ref"]]:
            self.assertEqual("application", nodes[app]["type"])
            core, = edges[app]
            shared, = edges[core]
            leaf, = edges[shared]
            self.assertEqual([], edges[leaf])
            self.assertEqual("pkg:maven/org.example/shared@1", nodes[shared]["purl"])
            leaves[nodes[app]["name"]] = nodes[leaf]["purl"]
        self.assertEqual({
            ":app-mobile:releaseRuntimeClasspath": "pkg:maven/org.example/leaf@1.0",
            ":app-tv:playstoreReleaseRuntimeClasspath": "pkg:maven/org.example/leaf@2.0",
            ":app-tv:amazonReleaseRuntimeClasspath": "pkg:maven/org.example/leaf@3.0%2Bbuild",
        }, leaves)

    def test_reproducible_across_traversal_orders(self):
        expected = sbom.cyclonedx(self.directory)
        header, *rows = self.mobile.read_text().splitlines()
        self.mobile.write_text("\n".join([header, *reversed(rows)]))
        self.assertEqual(expected, sbom.cyclonedx(self.directory))

    def test_rejects_missing_empty_malformed_or_disconnected_graph(self):
        original = self.mobile.read_text()
        self.mobile.unlink()
        with self.assertRaises(FileNotFoundError):
            sbom.cyclonedx(self.directory)
        for invalid in (
            ":app-mobile\t1.2.3\n:app-mobile\n",
            original.replace(":app-mobile", ":app-tv"),
            original.replace("1.2.3", "1.2.4"),
            original.replace("org.example:leaf:1.0", "org.example:leaf:"),
            original.rsplit("\n", 2)[0],
            original + "org.example:extra:1\n",
            original + ":core:api\n",
        ):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                self.mobile.write_text(invalid)
                sbom.cyclonedx(self.directory)

    def test_gradle_failure_does_not_publish_partial_bom(self):
        output = self.directory / "release" / "SBOM.cdx.json"
        with patch("sbom.subprocess.run", side_effect=subprocess.CalledProcessError(1, "gradlew")):
            with self.assertRaises(subprocess.CalledProcessError):
                sbom.generate(output)
        self.assertFalse(output.exists())


if __name__ == "__main__":
    unittest.main()
