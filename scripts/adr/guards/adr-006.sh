#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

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
ok "Kotlin production safety checks passed"
