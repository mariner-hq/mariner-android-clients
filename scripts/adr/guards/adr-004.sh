#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

for module in app-mobile app-tv core/api core/design core/offline core/playback core/session core/testing; do
  [ -d "$module/src/test" ] || fail "$module must have a test source directory"
done
for module in core/api core/design core/offline core/playback core/session core/testing; do
  count="$(find "$module/src/test" -name '*.kt' -type f | wc -l | tr -d ' ')"
  [ "$count" -gt 0 ] || fail "$module must contain JVM unit tests"
done

while IFS= read -r file; do
  [ -n "$file" ] || continue
  grep -q '@Test' "$file" || fail "test file has no @Test: $file"
  if grep -qE '@Ignore|@Disabled|@org\.junit\.Ignore' "$file"; then
    fail "disabled/ignored tests are not allowed: $file"
  fi
done < <(find app-mobile app-tv core -path '*/src/test/*' -name '*.kt' -not -path '*/build/*' | sort)

for symbol in MarinerApiClient ServerScope SessionStore EncryptedSessionPersistence MarinerPalette MarinerTypography OfflineStoragePaths; do
  if ! grep -rl "$symbol" core --include='*.kt' --exclude-dir=build | grep -q '/src/test/'; then
    fail "no test exercises $symbol"
  fi
done

require_file scripts/verify/unit-test.sh
ok "test source directories, enabled tests and key coverage present"
