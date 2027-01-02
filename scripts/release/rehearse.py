"""Exercise APK and Play upload signing with separate disposable identities."""

import base64
import hashlib
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile

import bundles
import store_archive
from android import PACKAGES, ROOT, check_apks, sign, version


def identity(work, prefix):
    store = work / f"{prefix}.p12"
    password = secrets.token_hex(24)
    os.environ[f"{prefix}_STORE_PASSWORD"] = password
    os.environ[f"{prefix}_KEY_PASSWORD"] = password
    os.environ[f"{prefix}_KEY_ALIAS"] = "rehearsal"
    key = ["-alias", "rehearsal", "-keystore", store, "-storepass:env", f"{prefix}_STORE_PASSWORD"]
    subprocess.run(["keytool", "-genkeypair", *key, "-keyalg", "RSA", "-keysize", "2048",
                    "-dname", f"CN=Disposable {prefix} rehearsal", "-validity", "2"], check=True)
    cert = subprocess.check_output(["keytool", "-exportcert", *key])
    os.environ[f"{prefix}_CERT_SHA256"] = hashlib.sha256(cert).hexdigest()
    return base64.b64encode(store.read_bytes()).decode()


def require_rejection(bundle, certificate, reason):
    try:
        bundles.verify([bundle], certificate)
    except ValueError as error:
        if reason not in str(error):
            raise
        print(f"Correctly rejected: {reason}")
    else:
        raise RuntimeError(f"Missing rejection: {reason}")


def rehearse_delivery(work, output, tag):
    key = work / "recipient.key"
    cert = work / "recipient.pem"
    message = work / "delivery.cms"
    target = work / "opened"
    password = (secrets.token_hex(32) + "\n").encode()
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:4096", "-days", "1",
                    "-subj", "/CN=Disposable archive", "-keyout", key, "-out", cert,
                    "-passout", "stdin"], input=password, capture_output=True, check=True)
    os.environ["STORE_RECIPIENT_CERT_BASE64"] = base64.b64encode(cert.read_bytes()).decode()
    store_archive.seal(tag, output, message)
    subprocess.run([sys.executable, "-B", store_archive.__file__, "open", tag, message,
                    cert, key, target], input=password, check=True)
    subprocess.run(["sha256sum", "--strict", "-c", "SHA256SUMS"], cwd=target, check=True)
    bundles.verify(sorted(target.glob("*.aab")), os.environ["PLAY_CERT_SHA256"])


def rehearse_play(work, unsigned, tag):
    for variant, path in bundles.BUILDS.items():
        folder = unsigned / variant
        folder.mkdir()
        shutil.copyfile(path, folder / path.name)
    os.environ["PLAY_KEYSTORE_BASE64"] = identity(work, "PLAY")
    output = work / "store"
    subprocess.run([sys.executable, "-B", bundles.__file__, "sign", tag, unsigned, output], check=True)
    expected = {output / f"mariner-{variant}-{tag}.aab" for variant in bundles.BUILDS}
    if set(output.iterdir()) != expected:
        raise RuntimeError("Unexpected Play outputs")
    rehearse_delivery(work, output, tag)
    bundle = output / f"mariner-mobile-{tag}.aab"
    require_rejection(bundle, os.environ["ANDROID_CERT_SHA256"], "Unexpected Play upload certificate")
    with ZipFile(bundle, "a") as archive:
        archive.writestr("base/assets/unsigned", b"unexpected")
    require_rejection(bundle, os.environ["PLAY_CERT_SHA256"], "Expected one signer per bundle entry")


def rehearse():
    properties = (ROOT / "gradle.properties").read_text()
    tag = bundles.current_tag()
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        encoded = identity(work, "ANDROID")
        fingerprint = os.environ["ANDROID_CERT_SHA256"]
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
        os.environ.update(ANDROID_KEYSTORE_BASE64=encoded, ANDROID_CERT_SHA256=fingerprint)
        sign(inputs, tag, signed)
        subprocess.run(["sha256sum", "--strict", "-c", "SHA256SUMS"], cwd=signed, check=True)
        rehearse_play(work, unsigned, tag)


if __name__ == "__main__":
    rehearse()
