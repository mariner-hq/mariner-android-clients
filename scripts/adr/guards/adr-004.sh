#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

for module in app-mobile app-tv core/api core/design core/offline core/playback core/session core/testing; do
  [ -d "$module/src/test" ] || fail "$module must have a test source directory"
done
require_file scripts/verify/unit-test.sh
ok "test source directories and unit-test gate present"
