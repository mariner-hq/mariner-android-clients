#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

ALLOWLIST="scripts/adr/module-size-allowlist.txt"
require_file "$ALLOWLIST"

counts="$(LC_ALL=C find app-mobile app-tv core build-logic -name '*.kt' \
  -not -path '*/build/*' -not -path '*/test/*' -exec wc -l {} +)"
while read -r lines file; do
  [ "$file" != total ] || continue
  base="${file##*/}"
  case "$base" in
    [A-Z][A-Za-z0-9]*.kt) ;;
    *) fail "Kotlin source filenames must be PascalCase: $file" ;;
  esac
  case "$base" in
    Utils.kt|Helpers.kt|Common.kt|Utilities.kt)
      fail "forbidden helper filename (name it for its responsibility): $file"
      ;;
  esac
  if [ "$lines" -gt 500 ]; then
    grep -qx "$file" "$ALLOWLIST" \
      || fail "$file has $lines lines (> 500); split it or add to $ALLOWLIST"
  fi
done <<< "$counts"

hits="$(find app-mobile app-tv core build-logic -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -exec grep -HnE '(!!)|(TODO\()|(^|[^A-Za-z])println\(|(^|[^A-Za-z])lateinit[[:space:]]' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "banned production Kotlin construct found (!!, lateinit, TODO( or println)"
fi
package_hits="$(find app-mobile app-tv core build-logic -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -exec grep -HnE '^package .*\.(utils|helpers|common)(\.|$)' {} + 2>/dev/null || true)"
if [ -n "$package_hits" ]; then
  printf '%s\n' "$package_hits" >&2
  fail "package by capability: utils, helpers and common packages are not allowed"
fi
ok "code organisation, safety and file-size budget guard intact"
