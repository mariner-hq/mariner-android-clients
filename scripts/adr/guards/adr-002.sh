#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

API_DIR="core/api/src/main/kotlin/blue/mariner/mariner/core/api"
require_file "$API_DIR/MarinerApiClient.kt"
require_file "$API_DIR/MarinerError.kt"
require_file "$API_DIR/ServerAddress.kt"
require_file "$API_DIR/ServerScope.kt"
require_file "$API_DIR/RetryPolicy.kt"

playback_dir="core/playback/src/main/kotlin/blue/mariner/mariner/core/playback"
allowed_playback_okhttp=(
  "$playback_dir/PlaybackOkHttpDataSource.kt"
  "$playback_dir/PlaybackOkHttpDataSourceFactory.kt"
  "$playback_dir/PlaybackMediaRequest.kt"
)
hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' -not -path 'core/api/*' \
  -exec grep -HnE '^import (retrofit2|okhttp3)\.' {} + 2>/dev/null || true)"
disallowed=""
while IFS= read -r line; do
  [ -n "$line" ] || continue
  file="${line%%:*}"
  allowed=0
  if [ "${line#*:import okhttp3.}" != "$line" ]; then
    for candidate in "${allowed_playback_okhttp[@]}"; do
      if [ "$file" = "$candidate" ]; then
        allowed=1
      fi
    done
  fi
  if [ "$allowed" = "0" ]; then
    disallowed+="${line}"$'\n'
  fi
done <<< "$hits"
if [ -n "$disallowed" ]; then
  printf '%s' "$disallowed" >&2
  fail "Retrofit belongs only in core:api; OkHttp belongs only in core:api or named core:playback Media3 transport files"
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
