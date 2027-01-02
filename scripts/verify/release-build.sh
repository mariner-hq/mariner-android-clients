#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

gradle_bin :app-mobile:assembleRelease :app-tv:assemblePlaystoreRelease :app-tv:assembleAmazonRelease \
    :app-mobile:bundleRelease :app-tv:bundlePlaystoreRelease
python3 -B scripts/release/bundles.py check
for store in playstore amazon; do
    variant="${store}Release"
    manifests="app-tv/build/intermediates/merged_manifests/$variant"
    python3 scripts/verify/tv-manifest.py "$manifests/process${variant^}Manifest/AndroidManifest.xml"
done
ok "TV release permissions, startup providers, initializers, services and receivers match ADR-001"
ok "unsigned release builds passed"
