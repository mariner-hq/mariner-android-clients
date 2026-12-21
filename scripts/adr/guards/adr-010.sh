#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

OFFLINE="core/offline/src/main/kotlin/blue/mariner/mariner/core/offline"
require_file "$OFFLINE/OfflineDatabase.kt"
require_file "$OFFLINE/OfflineDownloadEntity.kt"
require_file "$OFFLINE/OfflineDownloadDao.kt"
require_file "$OFFLINE/OfflineStoragePaths.kt"
grep -q 'RoomDatabase' "$OFFLINE/OfflineDatabase.kt" || fail "offline module must define the Room database"
grep -q 'exportSchema = true' "$OFFLINE/OfflineDatabase.kt" || fail "offline database schema must be exported"
grep -q 'serverKey' "$OFFLINE/OfflineDownloadEntity.kt" || fail "offline storage must be server-scoped"
grep -q 'accountId' "$OFFLINE/OfflineDownloadEntity.kt" || fail "offline storage must be account-scoped"
grep -q 'primaryKeys = \["serverKey", "accountId", "itemId"\]' "$OFFLINE/OfflineDownloadEntity.kt" \
  || fail "offline primary key must be server, account and item scoped"
grep -q 'safeComponent' "$OFFLINE/OfflineStoragePaths.kt" || fail "offline paths must sanitize components"
grep -q 'isWithin' "$OFFLINE/OfflineStoragePaths.kt" || fail "offline paths must enforce root containment"
grep -q 'androidx.work.runtime.ktx' core/offline/build.gradle.kts || fail "offline module must wire WorkManager"
hits="$(find app-mobile app-tv core/api core/design core/playback core/session core/testing -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -exec grep -Hn 'androidx.room' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "Room access belongs in core:offline repositories"
fi
ok "offline storage isolation, scoping and path safety intact"
