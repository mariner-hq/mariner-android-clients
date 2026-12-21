#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

API_DIR="core/api/src/main/kotlin/blue/mariner/mariner/core/api"
require_file "$API_DIR/MarinerApiClient.kt"
require_file "$API_DIR/MarinerError.kt"
require_file "$API_DIR/ServerAddress.kt"
require_file "$API_DIR/ServerScope.kt"
require_file "$API_DIR/RetryPolicy.kt"

hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' -not -path 'core/api/*' \
  -exec grep -HnE '^import (retrofit2|okhttp3)\.' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "Retrofit/OkHttp imports belong only in core:api"
fi

client="$API_DIR/MarinerApiClient.kt"
grep -q 'ServerScope' "$client" || fail "MarinerApiClient must scope credentials through ServerScope"
grep -q 'removeHeader' "$client" || fail "AuthInterceptor must strip credentials outside scope"
grep -q 'CookieJar.NO_COOKIES' "$client" || fail "API client must disable cookie persistence"
grep -q '\.cache(null)' "$client" || fail "API client must disable the HTTP response cache"
grep -q 'addNetworkInterceptor' "$client" || fail "redirect hops must pass through the scoped interceptor"

scope="$API_DIR/ServerScope.kt"
grep -q 'safePath' "$scope" || fail "ServerScope must validate paths"
grep -q 'sameOrigin' "$scope" || fail "ServerScope must compare scheme, host and port"

for manifest in app-mobile/src/main/AndroidManifest.xml app-tv/src/main/AndroidManifest.xml; do
  grep -q 'android:usesCleartextTraffic="true"' "$manifest" \
    || fail "$manifest must explicitly allow self-hosted cleartext HTTP"
done

ok "networking boundary, credential scope and cleartext policy intact"
