import base64
import hashlib
import io
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
import unittest
import zipfile

from store_archive import encrypt


TAG = "v1.0.0-rc.2"
SCRIPT = Path(__file__).with_name("store_archive.py")


class StoreArchiveTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(temp.cleanup)
        cls.cert = Path(temp.name) / "recipient.pem"
        cls.key = Path(temp.name) / "key.pem"
        cls.password = secrets.token_hex(24).encode() + b"\n"
        subprocess.run([
            "openssl", "req", "-newkey", "rsa:2048", "-x509", "-days", "1",
            "-subj", "/CN=Disposable", "-passout", "stdin",
            "-keyout", cls.key, "-out", cls.cert,
        ], input=cls.password, capture_output=True, check=True)
        cls.encoded = base64.b64encode(cls.cert.read_bytes()).decode()

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.store = self.root / "store"
        self.store.mkdir()
        self.files = {
            f"mariner-mobile-{TAG}.aab": secrets.token_bytes(70000),
            f"mariner-tv-playstore-{TAG}.aab": b"\x00TV\r\n",
        }
        for name, data in self.files.items():
            (self.store / name).write_bytes(data)
        self.message = self.root / "store.cms"
        self.target = self.root / "opened"

    def cli(self, *args, encoded="", password=b"", success=True):
        result = subprocess.run(
            [sys.executable, "-B", SCRIPT, *args], input=password,
            env={**os.environ, "STORE_RECIPIENT_CERT_BASE64": encoded},
            capture_output=True, start_new_session=True, timeout=15,
        )
        self.assertEqual(success, result.returncode == 0, result.stderr)
        self.assertNotIn(b"Traceback", result.stderr)

    def seal(self):
        self.cli("seal", TAG, self.store, self.message, encoded=self.encoded)

    def reject(self, tag=TAG, password=None):
        self.cli("open", tag, self.message, self.cert, self.key, self.target,
                 password=self.password if password is None else password, success=False)
        self.assertFalse(self.target.exists())

    def test_round_trip_and_no_overwrite(self):
        self.seal()
        original = self.message.read_bytes()
        self.assertNotIn(next(iter(self.files)).encode(), original)
        self.cli("seal", TAG, self.store, self.message, encoded=self.encoded, success=False)
        self.assertEqual(original, self.message.read_bytes())
        self.cli("open", TAG, self.message, self.cert, self.key, self.target, password=self.password)
        sums = "".join(f"{hashlib.sha256(data).hexdigest()}  {name}\n"
                       for name, data in self.files.items())
        self.assertEqual({**self.files, "SHA256SUMS": sums.encode()},
                         {p.name: p.read_bytes() for p in self.target.iterdir()})
        self.cli("open", TAG, self.message, self.cert, self.key, self.target, success=False)

    def test_envelope_algorithms(self):
        self.seal()
        description = subprocess.check_output([
            "openssl", "cms", "-cmsout", "-print", "-inform", "DER", "-in", self.message,
        ]).split(b"encryptedContent:")[0]
        for expected in (b"authEnvelopedData", b"rsaesOaep", b"mgf1", b"aes-256-gcm"):
            self.assertIn(expected, description)
        self.assertEqual(2, description.count(b":sha256"))

    def test_reject_invalid_inputs(self):
        for encoded in ("", "!", base64.b64encode(self.cert.read_bytes() * 2).decode()):
            self.cli("seal", TAG, self.store, self.message, encoded=encoded, success=False)
        self.cli("seal", "../bad", self.store, self.message, encoded=self.encoded, success=False)
        extra = self.store / "extra"
        extra.touch()
        self.cli("seal", TAG, self.store, self.message, encoded=self.encoded, success=False)
        extra.unlink()
        bundle = self.store / next(iter(self.files))
        bundle.unlink()
        self.cli("seal", TAG, self.store, self.message, encoded=self.encoded, success=False)
        bundle.symlink_to(self.cert)
        self.cli("seal", TAG, self.store, self.message, encoded=self.encoded, success=False)
        self.assertFalse(self.message.exists())

    def test_wrong_password_tag_and_tampering_leave_no_output(self):
        self.seal()
        self.reject(password=b"wrong\n")
        self.reject(tag="v1.0.0")
        message = self.message.read_bytes()
        for index in (-1, -32):
            modified = bytearray(message)
            modified[index] ^= 1
            self.message.write_bytes(modified)
            self.reject()
        for invalid in (message[:-1], message + b"extra"):
            self.message.write_bytes(invalid)
            self.reject()

    def test_reject_authenticated_bad_manifest_and_path(self):
        for name in ("SHA256SUMS", "../escape"):
            buffer = io.BytesIO()
            with zipfile.ZipFile(buffer, "w") as package:
                for bundle, data in self.files.items():
                    package.writestr(zipfile.ZipInfo(bundle), data)
                package.writestr(zipfile.ZipInfo(name), b"wrong")
            self.message.write_bytes(encrypt(buffer.getvalue(), self.cert))
            self.reject()
            self.assertFalse((self.root / "escape").exists())

    def test_reject_other_cms_algorithms_even_with_valid_payload(self):
        self.seal()
        payload = subprocess.run([
            "openssl", "cms", "-decrypt", "-inform", "DER", "-in", self.message,
            "-recip", self.cert, "-inkey", self.key, "-passin", "stdin",
        ], input=self.password, capture_output=True, check=True).stdout
        for cipher in ("-aes-256-cbc", "-aes-256-gcm"):
            subprocess.run([
                "openssl", "cms", "-encrypt", "-binary", "-outform", "DER",
                "-out", self.message, cipher, "-recip", self.cert,
            ], input=payload, check=True)
            self.reject()


if __name__ == "__main__":
    unittest.main()
