#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file core/offline/src/main/kotlin/blue/mariner/mariner/core/offline/OfflineDatabase.kt
require_file core/offline/src/main/kotlin/blue/mariner/mariner/core/offline/OfflineDownloadEntity.kt
require_file core/offline/src/main/kotlin/blue/mariner/mariner/core/offline/OfflineDownloadDao.kt
grep -q 'RoomDatabase' core/offline/src/main/kotlin/blue/mariner/mariner/core/offline/OfflineDatabase.kt || fail "offline module must define the Room database"
grep -q 'exportSchema = true' core/offline/src/main/kotlin/blue/mariner/mariner/core/offline/OfflineDatabase.kt || fail "offline database schema must be exported"
grep -q 'accountId' core/offline/src/main/kotlin/blue/mariner/mariner/core/offline/OfflineDownloadEntity.kt || fail "offline storage must be account-scoped"
grep -q 'androidx.work.runtime.ktx' core/offline/build.gradle.kts || fail "offline module must wire WorkManager"
hits="$(find app-mobile app-tv core/api core/design core/playback core/session core/testing -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -exec grep -Hn 'androidx.room' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "Room access belongs in core:offline repositories"
fi
ok "offline storage is isolated to core:offline"
