"""Check unsigned Play bundles or sign both with the dedicated upload key."""

import argparse
import base64
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

from android import PACKAGES, ROOT, check_package, tool, version


BUILDS = {
    "mobile": ROOT / "app-mobile/build/outputs/bundle/release/app-mobile-release.aab",
    "tv-playstore": ROOT / "app-tv/build/outputs/bundle/playstoreRelease/app-tv-playstore-release.aab",
}


def current_tag():
    properties = (ROOT / "gradle.properties").read_text()
    return "v" + next(line.split("=", 1)[1] for line in properties.splitlines()
                      if line.startswith("mariner.versionName="))


def inputs(folder):
    files = [p for p in folder.rglob("*") if p.suffix.lower() == ".aab"]
    if (sorted(p.name for p in files) != sorted(p.name for p in BUILDS.values())
            or any(p.is_symlink() or not p.is_file() for p in files)):
        raise ValueError("Expected one mobile and one Play TV release bundle")
    by_name = {p.name: p for p in files}
    return {variant: by_name[path.name] for variant, path in BUILDS.items()}


def check_bundle(path, variant, name, code, *, signed=False):
    with ZipFile(path) as bundle, tempfile.TemporaryDirectory() as tmp:
        entries = bundle.namelist()
        if len(entries) != len(set(entries)):
            raise ValueError("Duplicate bundle entry")
        if not signed and any(entry.upper().startswith("META-INF/") for entry in entries):
            raise ValueError("Expected an unsigned bundle")
        # AAPT2 reads protobuf resources in proto APK layout, without conversion.
        proto = Path(tmp) / "base.apk"
        with ZipFile(proto, "w") as apk:
            apk.writestr("AndroidManifest.xml", bundle.read("base/manifest/AndroidManifest.xml"))
            apk.writestr("resources.pb", bundle.read("base/resources.pb"))
        check_package(tool("aapt2", "dump", "badging", proto), PACKAGES[variant][1], name, code)


def fingerprint(key):
    value = os.environ.get(key, "").replace(":", "").lower()
    if not re.fullmatch("[a-f0-9]{64}", value):
        raise ValueError(f"Missing or invalid {key}")
    return value


def upload_certificate():
    expected = fingerprint("PLAY_CERT_SHA256")
    if expected == fingerprint("ANDROID_CERT_SHA256"):
        raise ValueError("Play upload and APK signing certificates must differ")
    return expected


# JarFile verifies digests when streams reach EOF. Check the leaf per entry:
# jarsigner's default exit status alone allows partially signed archives.
VERIFIER = r"""
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.jar.JarFile;

class VerifyBundle {
    public static void main(String[] args) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        for (int i = 1; i < args.length; i++) {
            try (var jar = new JarFile(args[i], true)) {
                var entries = jar.entries();
                int count = 0;
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    if (entry.getName().matches("META-INF/(MANIFEST\\.MF|PLAY\\.(SF|RSA|DSA|EC))"))
                        continue;
                    try (var stream = jar.getInputStream(entry)) {
                        stream.transferTo(OutputStream.nullOutputStream());
                    }
                    var signers = entry.getCodeSigners();
                    if (signers == null || signers.length != 1)
                        throw new SecurityException("Expected one signer per bundle entry");
                    var leaf = signers[0].getSignerCertPath().getCertificates().getFirst();
                    if (!HexFormat.of().formatHex(digest.digest(leaf.getEncoded())).equals(args[0]))
                        throw new SecurityException("Unexpected Play upload certificate");
                    count++;
                }
                if (count == 0) throw new SecurityException("Empty bundle");
                System.out.printf("Verified %d signed entries in %s%n", count, jar.getName());
            }
        }
    }
}
"""


def verify(paths, expected):
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / "VerifyBundle.java"
        source.write_text(VERIFIER)
        result = subprocess.run(["java", source, expected, *paths], stderr=subprocess.PIPE, text=True)
        if result.returncode:
            raise ValueError(f"Play signature verification failed: {result.stderr.strip()}")


def sign(tag, unsigned, output):
    name, code = version(tag, (ROOT / "gradle.properties").read_text())
    expected = upload_certificate()
    for key in ("PLAY_KEYSTORE_BASE64", "PLAY_KEY_ALIAS", "PLAY_STORE_PASSWORD", "PLAY_KEY_PASSWORD"):
        if not os.environ.get(key):
            raise ValueError(f"Missing {key}")
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        work = Path(tmp)
        stage = work / "signed"
        stage.mkdir()
        sources = {}
        for variant, path in inputs(unsigned).items():
            sources[variant] = shutil.copyfile(path, work / path.name)
            check_bundle(sources[variant], variant, name, code)

        store = work / "key"
        store.write_bytes(base64.b64decode(os.environ.pop("PLAY_KEYSTORE_BASE64"), validate=True))
        alias = os.environ["PLAY_KEY_ALIAS"]
        options = ["-keystore", store, "-storepass:env", "PLAY_STORE_PASSWORD"]
        cert = subprocess.check_output(["keytool", "-exportcert", *options, "-alias", alias])
        if hashlib.sha256(cert).hexdigest() != expected:
            raise ValueError("Unexpected Play upload certificate")

        outputs = []
        for variant, source in sources.items():
            bundle = stage / f"mariner-{variant}-{tag}.aab"
            subprocess.run(["jarsigner", *options, "-keypass:env", "PLAY_KEY_PASSWORD",
                            "-sigfile", "PLAY", "-signedjar", bundle, source, alias], check=True)
            check_bundle(bundle, variant, name, code, signed=True)
            outputs.append(bundle)
        verify(outputs, expected)
        stage.rename(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("check")
    package = commands.add_parser("sign")
    package.add_argument("tag")
    package.add_argument("unsigned", type=Path)
    package.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.action == "sign":
        sign(args.tag, args.unsigned, args.output)
    else:
        name, code = version(current_tag(), (ROOT / "gradle.properties").read_text())
        for variant, path in BUILDS.items():
            check_bundle(path, variant, name, code)
