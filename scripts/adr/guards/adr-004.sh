#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

test_annotation='^[[:space:]]*@(org\.junit\.)?Test([^[:alnum:]_]|$)'
for module in app-mobile app-tv core/api core/design core/offline core/playback core/session core/testing; do
  [ -d "$module/src/test" ] || fail "$module must have a test source directory"
  grep -rqE --include='*.kt' "$test_annotation" "$module/src/test" ||
    fail "$module must contain JVM unit tests"
done

while IFS= read -r file; do
  [ -n "$file" ] || continue
  if grep -qE '@Ignore|@Disabled|@org\.junit\.Ignore' "$file"; then
    fail "disabled/ignored tests are not allowed: $file"
  fi
  if ! grep -qE "$test_annotation" "$file"; then
    case "$file" in
      *Fixture.kt|*Fixtures.kt)
        if grep -qE 'class[[:space:]]+[[:alnum:]_]+Tests?\b|@RunWith' "$file" ||
            ! grep -qE '^internal (suspend )?(fun|val|class|object) ' "$file"; then
          fail "expected shared fixture declarations, not an empty suite: $file"
        fi
        ;;
      *) fail "test file has no @Test: $file" ;;
    esac
  fi
done < <(find app-mobile app-tv core -path '*/src/test/*' -name '*.kt' -not -path '*/build/*' | sort)

for symbol in MarinerApiClient ServerScope SessionStore EncryptedSessionPersistence MarinerPalette MarinerTypography OfflineStoragePaths; do
  if ! grep -rl "$symbol" core --include='*.kt' --exclude-dir=build | grep -q '/src/test/'; then
    fail "no test exercises $symbol"
  fi
done

require_file scripts/verify/unit-test.sh
ok "test source directories, enabled tests and key coverage present"
