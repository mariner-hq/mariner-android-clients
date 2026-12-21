#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

SESSION_DIR="core/session/src/main/kotlin/blue/mariner/mariner/core/session"
require_file "$SESSION_DIR/SessionStore.kt"
require_file "$SESSION_DIR/SessionPersistence.kt"
require_file "$SESSION_DIR/EncryptedSessionPersistence.kt"
require_file "$SESSION_DIR/SessionCipher.kt"

grep -q 'AndroidKeyStore' "$SESSION_DIR/SessionCipher.kt" \
  || fail "session persistence must encrypt with the Android Keystore"
grep -q 'AES/GCM/NoPadding' "$SESSION_DIR/SessionCipher.kt" \
  || fail "session cipher must use AES-GCM"
grep -q 'EncryptedSessionPersistence' "$SESSION_DIR/EncryptedSessionPersistence.kt" \
  || fail "encrypted session persistence implementation is missing"
grep -q 'DataStore' "$SESSION_DIR/EncryptedSessionPersistence.kt" \
  || fail "encrypted session persistence must store ciphertext in DataStore"

hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -exec grep -Hn 'SharedPreferences' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "secrets and session data must not use SharedPreferences"
fi

for file in "$SESSION_DIR/Session.kt" "$SESSION_DIR/SessionPersistence.kt" "$SESSION_DIR/EncryptedSessionPersistence.kt"; do
  if grep -qi 'password' "$file"; then
    fail "passwords must never be part of session models or persistence: $file"
  fi
done
ok "session ownership, encrypted persistence and credential boundary intact"
