import tempfile
import unittest
from pathlib import Path

from android import ROOT, check_apks, check_package, version


class AndroidReleaseTest(unittest.TestCase):
    def test_tag_matches_exact_version_and_valid_code(self):
        for name in ("1.0.0", "1.0.0-rc.1", "12.4.10-rc.30"):
            props = f"mariner.versionName={name}\nmariner.versionCode=2\n"
            self.assertEqual((name, 2), version("v" + name, props))
            for tag in ("v2.0.0", name, "v" + name + "\n", "v" + name + "/bad"):
                with self.assertRaises(ValueError):
                    version(tag, props)
        for name, code in (("01.0.0", 2), ("1.0.0-rc.0", 2), ("1.0.0", 0), ("1.0.0", 2100000001)):
            with self.assertRaises(ValueError):
                version("v" + name, f"mariner.versionName={name}\nmariner.versionCode={code}")

    def test_apk_identity(self):
        info = "package: name='demo' versionCode='2' versionName='1.0.0' platformBuildVersionCode='37'"
        check_package(info, "demo", "1.0.0", 2)
        for bad in (info + "\napplication-debuggable", info.replace("demo", "other"),
                    info.replace("'2'", "'1'"), info.replace("1.0.0", "0.1.0")):
            with self.assertRaises(ValueError):
                check_package(bad, "demo", "1.0.0", 2)

    def test_incomplete_artifacts_fail(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(ValueError):
                check_apks(Path(tmp), "1.0.0", 2)

    def test_publication_is_deliberate(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text()
        triggers = workflow.split("\npermissions:", 1)[0]
        self.assertIn("workflow_dispatch:", triggers)
        self.assertIn("default: false", triggers)
        self.assertIn("tags: ['v*']", triggers)
        self.assertNotIn("branches:", triggers)
        self.assertIn("needs: [candidate, sign]", workflow)
        self.assertEqual(1, workflow.count("contents: write"))
        self.assertIn("environment: android-release", workflow)
        self.assertIn("sha256sum --strict -c SHA256SUMS", workflow)
        self.assertIn("--prerelease --latest=false", workflow)
        self.assertIn("production_rehearsal:", triggers)
        self.assertIn('test "$CONFLICT" != true', workflow)
        sign, publish = workflow.split("\n  publish:\n")
        for upload in sign.split("uses: actions/upload-artifact@")[1:]:
            self.assertIn("if: github.event_name == 'push' || inputs.publish", upload.split("with:")[0])
        self.assertIn("if: github.event_name == 'push' || inputs.publish", publish)
        self.assertNotIn("secrets.", publish)
        self.assertNotIn(".aab", publish)
        self.assertIn("uses: actions/attest@", publish)
        self.assertIn("SBOM.cdx.json SIGNING-CERTIFICATE.txt", publish)
        self.assertIn("store_archive.py seal", sign)
        self.assertNotIn("path: store", sign)


if __name__ == "__main__":
    unittest.main()
