#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file gradlew
require_file gradle/wrapper/gradle-wrapper.properties
require_file gradle/wrapper/gradle-wrapper.jar
require_file gradle/libs.versions.toml
require_file build-logic/convention/build.gradle.kts
require_file build-logic/settings.gradle.kts

if grep -RIn --include='*.gradle.kts' 'org.jetbrains.kotlin.android' . >/dev/null 2>&1; then
  fail "legacy kotlin-android plugin is not allowed with AGP built-in Kotlin"
fi
grep -q 'includeBuild("build-logic")' settings.gradle.kts || fail "settings must include build-logic"
grep -q 'alias(libs.plugins' build.gradle.kts || fail "root build must use the shared version catalog"
ok "Gradle toolchain, wrapper and version catalog are pinned"
