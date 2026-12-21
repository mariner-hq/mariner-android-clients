#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

gradle_bin :app-tv:assemblePlaystoreDebug :app-tv:assembleAmazonDebug
ok "TV debug builds passed"
