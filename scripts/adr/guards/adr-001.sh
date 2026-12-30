#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

for module in app-mobile app-tv core/api core/design core/offline core/playback core/session core/testing; do
  require_file "$module/build.gradle.kts"
done
python3 scripts/adr/guards/project-dependencies.py
grep -q 'flavorDimensions += "store"' app-tv/build.gradle.kts || fail "app-tv needs separate store flavors"
grep -q 'create("amazon")' app-tv/build.gradle.kts || fail "app-tv needs an amazon flavor"
ok "one repository with shared core modules and separate mobile/TV shells"
