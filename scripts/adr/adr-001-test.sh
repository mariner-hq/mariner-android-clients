#!/usr/bin/env bash
# Exercise the real guard against isolated module build scripts and app manifests.
set -euo pipefail
cd "$(dirname "$0")/../.."
root="$(mktemp -d)"
trap 'rm -rf "$root"' EXIT
mkdir -p "$root/scripts/adr/guards"
cp scripts/adr/guards/{lib,adr-001}.sh "$root/scripts/adr/guards/"
cp scripts/adr/guards/project-dependencies.py "$root/scripts/adr/guards/"
for file in app-*/build.gradle.kts core/*/build.gradle.kts app-*/src/main/AndroidManifest.xml; do
  mkdir -p "$root/${file%/*}"
  cp "$file" "$root/$file"
done

guard="$root/scripts/adr/guards/adr-001.sh"
check() {
  local module="$1" declaration="$2" expected="$3" output status=0
  local file="$module/build.gradle.kts"
  printf '\ndependencies { %s }\n' "$declaration" >> "$root/$file"
  output="$(bash "$guard" 2>&1)" || status=$?
  cp "$file" "$root/$file"
  if [[ $status == 0 && -n "$expected" ]] ||
     [[ $status != 0 && ( -z "$expected" || "$output" != *"$expected"* ) ]]; then
    echo "Unexpected guard result for $module: $declaration: $output" >&2
    failed=1
  fi
}

failed=0
bash "$guard" >/dev/null
for shell in app-mobile app-tv; do
  file="$shell/src/main/AndroidManifest.xml"
  sed '/android.permission.ACCESS_LOCAL_NETWORK/d' "$file" > "$root/$file"
  if output="$(bash "$guard" 2>&1)" || [[ "$output" != *"$shell needs Android 17"* ]]; then
    echo "Missing local network permission in $shell: unexpected guard result: $output" >&2
    failed=1
  fi
  cp "$file" "$root/$file"
done
check core/design 'api(project( path = ":app-mobile" ))' ':core:design -> :app-mobile'
check core/api 'add("implementation", project(
    ":app-tv",
))' ':core:api -> :app-tv'
check core/session 'runtimeOnly(project(":core:offline"))' ':app-tv -> :core:session -> :core:offline'
check app-tv '"amazonImplementation"(project(":core:offline"))' ':app-tv -> :core:offline'
check app-tv 'testImplementation(project(":core:offline"))' ''
check app-tv 'compileOnly(project(":core:offline"))' ''
check core/design 'add("androidTestImplementation", project(":core:offline"))' ''
check app-tv '/* implementation(project(":core:offline")) */' ''

# A cycle must terminate, and a test-only first hop must not pull in the bridge.
mkdir "$root/bridge"
printf 'dependencies { api(project(":core:design")) }\n' > "$root/bridge/build.gradle.kts"
check core/design 'implementation(project(":bridge"))' ''
printf 'dependencies { api(project(":core:offline")) }\n' >> "$root/bridge/build.gradle.kts"
check core/design 'testImplementation(project(":bridge"))' ''
check core/design 'implementation(project(":bridge"))' ':app-tv -> :core:design -> :bridge -> :core:offline'
exit "$failed"
