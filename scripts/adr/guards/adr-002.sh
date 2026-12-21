#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file core/api/src/main/kotlin/blue/mariner/mariner/core/api/MarinerApiClient.kt
require_file core/api/src/main/kotlin/blue/mariner/mariner/core/api/MarinerError.kt
require_file core/api/src/main/kotlin/blue/mariner/mariner/core/api/ServerAddress.kt

hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' -not -path 'core/api/*' \
  -exec grep -HnE '^import (retrofit2|okhttp3)\.' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "Retrofit/OkHttp imports belong only in core:api"
fi
ok "networking boundary stays in core:api"
