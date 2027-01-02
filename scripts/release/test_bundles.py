import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import bundles


class BundleTest(unittest.TestCase):
    def test_exact_recursive_inputs_among_apks(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "mobile.apk").touch()
            paths = {}
            for variant, build in bundles.BUILDS.items():
                with self.assertRaises(ValueError):
                    bundles.inputs(root)
                path = root / variant / build.name
                path.parent.mkdir()
                path.touch()
                paths[variant] = path
            self.assertEqual(paths, bundles.inputs(root))
            for extra in ("amazon.aab", "other.AAB", paths["mobile"].name):
                (root / extra).touch()
                with self.assertRaises(ValueError):
                    bundles.inputs(root)
                (root / extra).unlink()

    def test_upload_certificate_must_be_valid_and_distinct(self):
        with patch.dict(os.environ, {}, clear=True):
            for key, value in (("PLAY_CERT_SHA256", ""), ("PLAY_CERT_SHA256", "z" * 64),
                               ("PLAY_CERT_SHA256", "ab" * 32), ("ANDROID_CERT_SHA256", "ab"),
                               ("ANDROID_CERT_SHA256", ":".join(["AB"] * 32))):
                os.environ[key] = value
                with self.assertRaises(ValueError):
                    bundles.upload_certificate()
            os.environ["ANDROID_CERT_SHA256"] = "cd" * 32
            self.assertEqual("ab" * 32, bundles.upload_certificate())

    def test_signed_inputs_rejected_before_inspection(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "bundle.aab"
            for name in ("META-INF/OLD.RSA", "meta-inf/old.sf", "META-INF/MANIFEST.MF"):
                with ZipFile(path, "w") as archive:
                    archive.writestr(name, b"existing signature metadata")
                with self.assertRaisesRegex(ValueError, "unsigned"):
                    bundles.check_bundle(path, "mobile", "1.0.0", 1)

    def test_badging_must_match_variant_and_version(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "bundle.aab"
            with ZipFile(path, "w") as archive:
                archive.writestr("base/manifest/AndroidManifest.xml", b"manifest")
                archive.writestr("base/resources.pb", b"resources")
            info = "package: name='blue.mariner.mariner' versionCode='2' versionName='1.0.0' "
            with patch.object(bundles, "tool", return_value=info):
                bundles.check_bundle(path, "mobile", "1.0.0", 2)
                for args in (("tv-playstore", "1.0.0", 2), ("mobile", "1.0.0", 3),
                             ("mobile", "1.0.1", 2)):
                    with self.assertRaises(ValueError):
                        bundles.check_bundle(path, *args)


if __name__ == "__main__":
    unittest.main()
