#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

for module in app-mobile app-tv core/api core/design core/offline core/playback core/session core/testing; do
  require_file "$module/build.gradle.kts"
done
for project in ':core:api' ':core:design' ':core:playback' ':core:session'; do
  grep -q "implementation(project(\"$project\"))" app-mobile/build.gradle.kts || fail "app-mobile must depend on $project"
  grep -q "implementation(project(\"$project\"))" app-tv/build.gradle.kts || fail "app-tv must depend on $project"
done
grep -Fq 'implementation(project(":core:offline"))' app-mobile/build.gradle.kts || fail "mobile downloads require :core:offline"
if grep -Fq ':core:offline' app-tv/build.gradle.kts; then
  fail "TV does not provide offline downloads; keep :core:offline mobile-only"
fi
if grep -RIn --include='build.gradle.kts' 'project(":app-' core >/dev/null 2>&1; then
  fail "core modules must not depend on app modules"
fi
grep -q 'flavorDimensions += "store"' app-tv/build.gradle.kts || fail "app-tv needs separate store flavors"
grep -q 'create("amazon")' app-tv/build.gradle.kts || fail "app-tv needs an amazon flavor"
ok "one repository with shared core modules and separate mobile/TV shells"
