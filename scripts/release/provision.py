"""First-time local provisioning. Never run this in CI or print private material."""

import argparse
import base64
import getpass
import hashlib
import json
import os
from pathlib import Path
import shutil
import ssl
import subprocess
import sys
import tempfile

REPO = "mariner-hq/mariner-android-clients"
ENVIRONMENT = "android-release"
ROOT = Path(__file__).resolve().parents[2]
KEYS = {"ANDROID": "distribution", "PLAY": "upload"}
FILES = {"distribution.p12", "upload.p12", "archive.key", "archive.pem",
         "distribution.pem", "upload.pem", "fingerprints.txt"}


def command(args, *, password=None, data=None):
    env = os.environ.copy()
    if password is not None:
        env["MARINER_LOCAL_PASSWORD"] = password
    return subprocess.run(args, input=data, env=env, stdout=subprocess.PIPE, check=True).stdout


def outside(path):
    path = path.expanduser().resolve()
    if path.is_relative_to(ROOT) or any((p / ".git").exists() for p in (path, *path.parents)):
        raise ValueError("Choose a private location outside version control")
    return path


def identity(directory, name, password, create=False):
    args = ["-alias", name, "-keystore", directory / f"{name}.p12",
            "-storetype", "PKCS12", "-storepass:env", "MARINER_LOCAL_PASSWORD"]
    if create:
        command(["keytool", "-genkeypair", *args, "-keyalg", "RSA", "-keysize", "4096",
                 "-sigalg", "SHA256withRSA", "-validity", "18263",
                 "-dname", f"CN=Mariner Android {name}"], password=password)
    cert = command(["keytool", "-exportcert", *args], password=password)
    return ssl.DER_cert_to_PEM_cert(cert).encode()


def create(directory, passwords):
    if directory.exists():
        raise ValueError("Already provisioned or incomplete; inspect the directory before proceeding")
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=directory.parent) as tmp:
        stage = Path(tmp) / "keys"
        stage.mkdir(mode=0o700)
        for name in KEYS.values():
            (stage / f"{name}.pem").write_bytes(identity(stage, name, passwords[name], True))
        command(["openssl", "req", "-x509", "-newkey", "rsa:4096", "-sha256", "-days", "18263",
                 "-subj", "/CN=Mariner Play archive", "-keyout", stage / "archive.key",
                 "-passout", "env:MARINER_LOCAL_PASSWORD", "-out", stage / "archive.pem"],
                password=passwords["archive"])
        (stage / "fingerprints.txt").write_text(fingerprints(stage))
        stage.rename(directory)


def fingerprints(directory):
    return "".join(f"{name} {digest(directory / (name + '.pem'))}\n"
                   for name in (*KEYS.values(), "archive"))


def digest(path):
    return hashlib.sha256(ssl.PEM_cert_to_DER_cert(path.read_text())).hexdigest()


def verify(directory, passwords):
    if {p.name for p in directory.iterdir()} != FILES or any(
        p.is_symlink() or not p.is_file() for p in directory.iterdir()
    ):
        raise ValueError("Unexpected signing directory contents")
    for name in KEYS.values():
        if identity(directory, name, passwords[name]) != (directory / f"{name}.pem").read_bytes():
            raise ValueError("Signing certificate mismatch")
    public = command(["openssl", "pkey", "-in", directory / "archive.key", "-pubout",
                      "-passin", "env:MARINER_LOCAL_PASSWORD"], password=passwords["archive"])
    if public != command(["openssl", "x509", "-in", directory / "archive.pem", "-pubkey", "-noout"]):
        raise ValueError("Archive key mismatch")
    if fingerprints(directory) != (directory / "fingerprints.txt").read_text():
        raise ValueError("Fingerprint mismatch")


def backup(directory, destinations):
    if len(set((directory, *destinations))) != 3 or any(
        dest.is_relative_to(directory) for dest in destinations
    ):
        raise ValueError("Choose two separate backup destinations")
    for dest in destinations:
        if not dest.parent.is_dir():
            raise ValueError("Mount backup media first")
        if not dest.exists():
            shutil.copytree(directory, dest)
        if any((dest / name).is_symlink() or (dest / name).samefile(directory / name)
               or (dest / name).read_bytes() != (directory / name).read_bytes() for name in FILES):
            raise ValueError("Backup does not match; no existing files overwritten")


def configure(directory, passwords):
    endpoint = f"repos/{REPO}/environments/{ENVIRONMENT}"
    settings = json.loads(command(["gh", "api", endpoint]))
    rules = settings["protection_rules"]
    if settings.get("can_admins_bypass", True) or not any(
        rule["type"] == "required_reviewers" and rule["reviewers"] for rule in rules
    ):
        raise ValueError("Review approval and admin bypass settings first")
    policies = json.loads(command(["gh", "api", endpoint + "/deployment-branch-policies"]))
    if {(p["type"], p["name"]) for p in policies["branch_policies"]} != {
        ("branch", "main"), ("tag", "v*")
    } or policies["total_count"] != 2:
        raise ValueError("Unexpected deployment policy")
    args = ["--repo", REPO, "--env", ENVIRONMENT]
    existing = json.loads(command(["gh", "variable", "list", *args, "--json", "name,value"]))
    variables = {f"{prefix}_CERT_SHA256": digest(directory / f"{name}.pem")
                 for prefix, name in KEYS.items()}
    variables["STORE_RECIPIENT_CERT_BASE64"] = base64.b64encode(
        (directory / "archive.pem").read_bytes()).decode()
    if any(v["name"] in variables and variables[v["name"]] != v["value"] for v in existing):
        raise ValueError("Refusing to replace an established signing identity")
    secrets = json.loads(command(["gh", "secret", "list", *args, "--json", "name"]))
    if any(s["name"].startswith(("ANDROID_", "PLAY_")) for s in secrets) and not (
        variables.items() <= {v["name"]: v["value"] for v in existing}.items()
    ):
        raise ValueError("Existing credentials without matching pins; inspect before proceeding")
    for key, value in variables.items():
        command(["gh", "variable", "set", key, *args, "--body", value])
    for prefix, name in KEYS.items():
        values = {"KEYSTORE_BASE64": base64.b64encode((directory / f"{name}.p12").read_bytes()),
                  "KEY_ALIAS": name.encode(), "STORE_PASSWORD": passwords[name].encode(),
                  "KEY_PASSWORD": passwords[name].encode()}
        for suffix, value in values.items():
            command(["gh", "secret", "set", f"{prefix}_{suffix}", *args], data=value)


def main():
    if not sys.stdin.isatty() or os.getenv("CI"):
        raise SystemExit("Use a trusted local terminal")
    os.umask(0o077)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    directory = outside(args.directory)
    new = not directory.exists()
    if new and input("Type CREATE to generate first-time Mariner keys: ") != "CREATE":
        raise SystemExit("Cancelled")
    passwords = {}
    for name in (*KEYS.values(), "archive"):
        value = getpass.getpass(f"{name} password from your password manager: ")
        if (len(value) < 32 or not value.isascii() or not value.isprintable()
                or value.strip() != value or value in passwords.values()):
            raise SystemExit("Use three distinct random printable ASCII passwords, 32+ characters")
        if new and getpass.getpass("Confirm password: ") != value:
            raise SystemExit("Passwords differ")
        passwords[name] = value
    if new:
        create(directory, passwords)
    verify(directory, passwords)
    print(fingerprints(directory))
    copies = [outside(Path(input(f"Backup {n} full directory path on mounted media: ")))
              for n in (1, 2)]
    backup(directory, copies)
    print("Both copies match. Keep them separately and retain passwords independently.")
    if input(f"Type UPLOAD to provision {REPO}/{ENVIRONMENT}: ") != "UPLOAD":
        raise SystemExit("Kept keys local")
    configure(directory, passwords)
    print("Signing environment configured. No release created.")


if __name__ == "__main__":
    main()
