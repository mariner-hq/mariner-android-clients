#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

CATALOG="gradle/libs.versions.toml"
ALLOWLIST="scripts/adr/dependency-allowlist.txt"
require_file "$CATALOG"
require_file "$ALLOWLIST"

allowed=()
while IFS= read -r entry; do
  [ -n "$entry" ] && allowed+=("$entry")
done < "$ALLOWLIST"

while IFS= read -r group; do
  [ -n "$group" ] || continue
  matched=0
  for prefix in "${allowed[@]}"; do
    case "$group" in
      "$prefix"|"$prefix"*) matched=1; break ;;
    esac
  done
  [ "$matched" = "1" ] || fail "dependency group not allowlisted: $group"
done < <(sed -nE 's/.*group = "([^"]+)".*/\1/p' "$CATALOG" | sort -u)

if grep -qE 'version.*(latest|\+)' "$CATALOG"; then
  fail "dependency versions must be pinned stable releases"
fi
if grep -qE 'version *= *"[~^><]' "$CATALOG"; then
  fail "dynamic version ranges are not allowed in $CATALOG"
fi

raw_deps="$(grep -RInE --include='build.gradle.kts' --exclude-dir=build \
  '(implementation|api|testImplementation|debugImplementation|ksp|compileOnly)\((["'"'"'])' \
  app-mobile app-tv core build-logic || true)"
if [ -n "$raw_deps" ]; then
  printf '%s\n' "$raw_deps" >&2
  fail "module dependencies must use the version catalog or project modules"
fi
repo_hits="$(grep -RIn --include='build.gradle.kts' --exclude-dir=build \
  'mavenCentral()\|google()' app-mobile app-tv core build-logic 2>/dev/null || true)"
if [ -n "$repo_hits" ]; then
  printf '%s\n' "$repo_hits" >&2
  fail "repository declarations belong only in settings.gradle.kts"
fi

ok "dependency allowlist and pinned catalog guard intact"
