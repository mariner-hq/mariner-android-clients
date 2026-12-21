#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file core/session/src/main/kotlin/blue/mariner/mariner/core/session/SessionStore.kt
require_file core/session/src/main/kotlin/blue/mariner/mariner/core/session/SessionPersistence.kt

hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -exec grep -Hn 'SharedPreferences' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "secrets and session data must not use SharedPreferences"
fi
ok "session ownership and credential storage boundary intact"
