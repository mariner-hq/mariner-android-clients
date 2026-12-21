#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

gradle_bin ktlintCheck :app-mobile:lintDebug :app-tv:lintPlaystoreDebug :app-tv:lintAmazonDebug
ok "lint passed"
