"""Compare a merged TV release manifest with the reviewed runtime surface."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

NAME = "{http://schemas.android.com/apk/res/android}name"
EXPECTED = {
    "permission": {
        "android.permission.ACCESS_LOCAL_NETWORK",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.INTERNET",
        "android.permission.WAKE_LOCK",
        "blue.mariner.mariner.tv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    },
    "provider": {"androidx.startup.InitializationProvider"},
    "initializer": {
        "androidx.emoji2.text.EmojiCompatInitializer",
        "androidx.lifecycle.ProcessLifecycleInitializer",
        "androidx.profileinstaller.ProfileInstallerInitializer",
        "okhttp3.internal.platform.PlatformInitializer",
    },
    "service": set(),
    "receiver": {"androidx.profileinstaller.ProfileInstallReceiver"},
}


def check(path: Path) -> None:
    root = ET.parse(path).getroot()
    actual = {
        "permission": {node.attrib[NAME] for node in root if node.tag.startswith("uses-permission")},
        "initializer": {
            node.attrib[NAME] for node in root.findall("application/provider/meta-data")
        },
    }
    for tag in ("provider", "service", "receiver"):
        actual[tag] = {node.attrib[NAME] for node in root.findall(f"application/{tag}")}
    changes = [
        f"{key}: added {sorted(actual[key] - expected)}, removed {sorted(expected - actual[key])}"
        for key, expected in EXPECTED.items()
        if actual[key] != expected
    ]
    if changes:
        raise SystemExit(f"Unexpected TV runtime declarations in {path}:\n" + "\n".join(changes))


if __name__ == "__main__":
    for manifest in sys.argv[1:]:
        check(Path(manifest))
