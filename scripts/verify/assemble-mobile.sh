#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

gradle_bin :app-mobile:assembleDebug
ok "mobile debug build passed"
