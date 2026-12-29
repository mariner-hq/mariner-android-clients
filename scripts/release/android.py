"""Check release identity, then sign exactly the APKs built by Verify."""

import argparse
import base64
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[2]
PACKAGES = {
    "mobile": ("app-mobile-release-unsigned.apk", "blue.mariner.mariner"),
    "tv-playstore": ("app-tv-playstore-release-unsigned.apk", "blue.mariner.mariner.tv"),
    "tv-amazon": ("app-tv-amazon-release-unsigned.apk", "blue.mariner.mariner.tv"),
}
NUMBER = r"(?:0|[1-9][0-9]*)"
TAG = re.compile(rf"v{NUMBER}\.{NUMBER}\.{NUMBER}(?:-rc\.[1-9][0-9]*)?")


def version(tag, properties):
    settings = dict(line.split("=", 1) for line in properties.splitlines()
                    if line.startswith("mariner.version"))
    name = settings["mariner.versionName"]
    code = int(settings["mariner.versionCode"])
    if not TAG.fullmatch(tag) or tag != "v" + name or not 1 <= code <= 2100000000:
        raise ValueError("Expected vX.Y.Z or vX.Y.Z-rc.N matching gradle.properties")
    return name, code


def check_package(badging, package, name, code):
    expected = f"package: name='{package}' versionCode='{code}' versionName='{name}' "
    if not badging.startswith(expected) or "application-debuggable" in badging.splitlines():
        raise ValueError(f"Expected non-debuggable {package} {name} ({code})")


def tool(name, *args):
    binary = Path(os.environ["ANDROID_HOME"]) / "build-tools/37.0.0" / name
    return subprocess.check_output([binary, *args], text=True)


def check_apks(folder, name, code):
    files = list(folder.rglob("*.apk"))
    if sorted(p.name for p in files) != sorted(f for f, _ in PACKAGES.values()):
        raise ValueError("Expected one mobile, one Play TV and one Amazon TV APK")
    inputs = {path.name: path for path in files}
    for filename, package in PACKAGES.values():
        check_package(tool("aapt2", "dump", "badging", inputs[filename]), package, name, code)
    return inputs


def sign(inputs, tag, output):
    for key in ("ANDROID_KEYSTORE_BASE64", "ANDROID_KEY_ALIAS", "ANDROID_STORE_PASSWORD",
                "ANDROID_KEY_PASSWORD", "ANDROID_CERT_SHA256"):
        if not os.environ.get(key):
            raise ValueError(f"Missing {key}")
    expected = os.environ["ANDROID_CERT_SHA256"].replace(":", "").lower()
    if not re.fullmatch("[a-f0-9]{64}", expected):
        raise ValueError("Invalid signing certificate SHA-256")
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        store = Path(tmp) / "key"
        store.write_bytes(base64.b64decode(os.environ.pop("ANDROID_KEYSTORE_BASE64"), validate=True))
        stage = Path(tmp) / "signed"
        stage.mkdir()
        checksums = []
        for variant, (filename, _) in PACKAGES.items():
            apk = stage / f"mariner-{variant}-{tag}.apk"
            tool("apksigner", "sign", "--ks", store, "--ks-key-alias", os.environ["ANDROID_KEY_ALIAS"],
                 "--ks-pass", "env:ANDROID_STORE_PASSWORD", "--key-pass", "env:ANDROID_KEY_PASSWORD",
                 "--v4-signing-enabled", "false", "--out", apk, inputs[filename])
            result = tool("apksigner", "verify", "--print-certs", apk)
            signers = re.findall(
                r"^(?:V\d+(?:\.\d+)? Signer:|Signer #\d+) certificate SHA-256 digest: ([0-9a-f]{64})$",
                result.lower(), re.M | re.I)
            if set(signers) != {expected}:
                raise ValueError(f"Unexpected signing certificate for {variant}")
            checksums.append(f"{hashlib.sha256(apk.read_bytes()).hexdigest()}  {apk.name}\n")
        (stage / "SHA256SUMS").write_text("".join(checksums))
        stage.rename(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("check").add_argument("tag")
    package = commands.add_parser("sign")
    package.add_argument("tag")
    package.add_argument("unsigned", type=Path)
    package.add_argument("output", type=Path)
    args = parser.parse_args()
    name, code = version(args.tag, (ROOT / "gradle.properties").read_text())
    if args.action == "sign":
        sign(check_apks(args.unsigned, name, code), args.tag, args.output)
