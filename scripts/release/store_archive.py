"""Deliver Play bundles privately. Verify the release source and AAB signers separately."""

import argparse
import base64
import hashlib
import io
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

from android import TAG


def bundle_names(tag):
    if not TAG.fullmatch(tag):
        raise ValueError("Invalid release tag")
    return [f"mariner-{variant}-{tag}.aab" for variant in ("mobile", "tv-playstore")]


def archive(bundles):
    output = io.BytesIO()
    sums = []
    with zipfile.ZipFile(output, "w") as package:
        for name, data in bundles.items():
            if not data:
                raise ValueError("Empty bundle")
            package.writestr(zipfile.ZipInfo(name), data)
            sums.append(f"{hashlib.sha256(data).hexdigest()}  {name}\n")
        package.writestr(zipfile.ZipInfo("SHA256SUMS"), "".join(sums))
    return output.getvalue()


def validate(payload, names):
    with zipfile.ZipFile(io.BytesIO(payload)) as package:
        if package.namelist() != [*names, "SHA256SUMS"] or any(
            item.compress_type != zipfile.ZIP_STORED for item in package.infolist()
        ):
            raise ValueError("Unexpected archive entries")
        files = {name: package.read(name) for name in names}
        # Require the exact emitted ZIP, including checksums, metadata and end record.
        if archive(files) != payload:
            raise ValueError("Invalid archive or SHA256SUMS")
        files["SHA256SUMS"] = package.read("SHA256SUMS")
        return files


def encrypt(payload, cert):
    return subprocess.run([
        "openssl", "cms", "-encrypt", "-binary", "-outform", "DER", "-aes-256-gcm",
        "-recip", cert, "-keyopt", "rsa_padding_mode:oaep",
        "-keyopt", "rsa_oaep_md:sha256", "-keyopt", "rsa_mgf1_md:sha256",
    ], input=payload, stdout=subprocess.PIPE, check=True).stdout


def fields(data, tags):
    """Split one fixed DER record, rejecting extra fields and noncanonical lengths."""
    values = []
    for tag in tags:
        if len(data) < 2 or data[0] != tag:
            raise ValueError("Unexpected CMS field")
        size = data[1]
        data = data[2:]
        if size >= 128:
            count = size - 128
            if not 1 <= count <= 4 or len(data) < count or data[0] == 0:
                raise ValueError("Invalid DER length")
            size = int.from_bytes(data[:count], "big")
            data = data[count:]
            if size < 128:
                raise ValueError("Nonminimal DER length")
        if len(data) < size:
            raise ValueError("Truncated CMS")
        values.append(data[:size])
        data = data[size:]
    if data:
        raise ValueError("Unexpected trailing CMS data")
    return values


def profile(message):
    # cms -decrypt alone accepts other algorithms. Compare all fixed fields to
    # OpenSSL's own AuthEnvelopedData for this recipient, including OAEP parameters.
    outer, = fields(memoryview(message), [0x30])
    kind, explicit = fields(outer, [0x06, 0xA0])
    envelope, = fields(explicit, [0x30])
    version, recipients, content, mac = fields(envelope, [0x02, 0x31, 0x30, 0x04])
    recipient, = fields(recipients, [0x30])
    transport, identity, oaep, wrapped = fields(recipient, [0x02, 0x30, 0x30, 0x04])
    media, algorithm, ciphertext = fields(content, [0x06, 0x30, 0x80])
    cipher, parameters = fields(algorithm, [0x06, 0x30])
    nonce, tag_size = fields(parameters, [0x04, 0x02])
    if len(wrapped) < 256 or len(nonce) != 12 or len(mac) != 16 or not ciphertext:
        raise ValueError("Invalid recipient key or GCM parameters")
    return kind, version, transport, identity, oaep, len(wrapped), media, cipher, tag_size


def seal(tag, store, output):
    names = bundle_names(tag)
    if store.is_symlink() or sorted(p.name for p in store.iterdir()) != names:
        raise ValueError("Expected exactly the two Play bundles")
    bundles = {}
    for name in names:
        path = store / name
        if path.is_symlink() or not path.is_file():
            raise ValueError("Expected regular bundle files")
        bundles[name] = path.read_bytes()
    pem = base64.b64decode(os.environ.get("STORE_RECIPIENT_CERT_BASE64", ""), validate=True)
    if not re.fullmatch(rb"-----BEGIN CERTIFICATE-----\r?\n[A-Za-z0-9+/=\r\n]+"
                        rb"-----END CERTIFICATE-----\s*", pem):
        raise ValueError("Expected one base64-encoded PEM recipient certificate")
    with tempfile.TemporaryDirectory() as tmp:
        cert = Path(tmp) / "recipient.pem"
        cert.write_bytes(pem)
        subprocess.run(["openssl", "x509", "-in", cert, "-noout", "-checkend", "0"], check=True)
        message = encrypt(archive(bundles), cert)
        profile(message)
    with output.open("xb") as destination:
        destination.write(message)


def unseal(tag, source, cert, key, target):
    names = bundle_names(tag)
    if target.exists() or target.is_symlink():
        raise ValueError("Destination must not exist")
    message = source.read_bytes()
    if profile(message) != profile(encrypt(b"probe", cert)):
        raise ValueError("Unexpected CMS algorithms or recipient")
    with tempfile.TemporaryDirectory() as tmp:
        # Use the checked bytes and leave stdin available for OpenSSL's key prompt.
        checked = Path(tmp) / "checked.cms"
        checked.write_bytes(message)
        # OpenSSL can emit plaintext before checking the tag. Never stream it to disk.
        payload = subprocess.run([
            "openssl", "cms", "-decrypt", "-binary", "-inform", "DER",
            "-in", checked, "-recip", cert, "-inkey", key,
        ], stdout=subprocess.PIPE, check=True).stdout
    files = validate(payload, names)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        stage = Path(tmp) / "verified"
        stage.mkdir(mode=0o700)
        for name, data in files.items():
            (stage / name).write_bytes(data)
        stage.rename(target)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(required=True)
    for command, handler, paths in (
        ("seal", seal, ("store", "output")),
        ("open", unseal, ("source", "cert", "key", "target")),
    ):
        action = commands.add_parser(command)
        action.set_defaults(handler=handler)
        action.add_argument("tag")
        for path in paths:
            action.add_argument(path, type=Path)
    args = vars(parser.parse_args())
    handler = args.pop("handler")
    try:
        handler(**args)
    except (ValueError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        parser.exit(1, f"Store archive failed: {error}\n")


if __name__ == "__main__":
    main()
