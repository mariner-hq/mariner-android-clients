#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

gradle_bin :app-mobile:assembleRelease :app-tv:assemblePlaystoreRelease :app-tv:assembleAmazonRelease
ok "unsigned release builds passed"
