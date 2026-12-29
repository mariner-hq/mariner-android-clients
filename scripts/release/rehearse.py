"""Exercise signing against assembled APKs with a disposable identity."""

import base64
import hashlib
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import tempfile

from android import PACKAGES, ROOT, check_apks, sign, version


def rehearse():
    properties = (ROOT / "gradle.properties").read_text()
    tag = "v" + next(line.split("=", 1)[1] for line in properties.splitlines()
                     if line.startswith("mariner.versionName="))
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        store = work / "test.p12"
        password = secrets.token_hex(24)
        os.environ.update(ANDROID_STORE_PASSWORD=password, ANDROID_KEY_PASSWORD=password,
                          ANDROID_KEY_ALIAS="rehearsal")
        key = ["-alias", "rehearsal", "-keystore", store, "-storepass:env", "ANDROID_STORE_PASSWORD"]
        subprocess.run(["keytool", "-genkeypair", *key, "-keyalg", "RSA", "-keysize", "2048",
                        "-dname", "CN=Disposable rehearsal", "-validity", "2"], check=True)
        cert = subprocess.check_output(["keytool", "-exportcert", *key])
        encoded = base64.b64encode(store.read_bytes()).decode()
        unsigned = work / "unsigned"
        unsigned.mkdir()
        for variant, (filename, _) in PACKAGES.items():
            path = "app-mobile/build/outputs/apk" if variant == "mobile" else (
                "app-tv/build/outputs/apk/" + variant.removeprefix("tv-")
            )
            shutil.copyfile(ROOT / path / "release" / filename, unsigned / filename)
        inputs = check_apks(unsigned, *version(tag, properties))
        signed = work / "signed"
        os.environ.update(ANDROID_KEYSTORE_BASE64=encoded, ANDROID_CERT_SHA256="0" * 64)
        try:
            sign(inputs, tag, signed)
        except ValueError as error:
            if "Unexpected signing certificate" not in str(error) or signed.exists():
                raise
        else:
            raise RuntimeError("Wrong signing certificate accepted")
        os.environ.update(ANDROID_KEYSTORE_BASE64=encoded,
                          ANDROID_CERT_SHA256=hashlib.sha256(cert).hexdigest())
        sign(inputs, tag, signed)
        subprocess.run(["sha256sum", "--strict", "-c", "SHA256SUMS"], cwd=signed, check=True)


if __name__ == "__main__":
    rehearse()
