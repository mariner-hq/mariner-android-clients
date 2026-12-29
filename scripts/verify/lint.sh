#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

gradle_bin ktlintCheck \
    :core:api:lintDebug \
    :core:offline:lintDebug \
    :core:design:lintDebug \
    :core:playback:lintDebug \
    :core:session:lintDebug \
    :core:testing:lintDebug \
    :app-mobile:lintDebug \
    :app-tv:lintPlaystoreDebug \
    :app-tv:lintAmazonDebug
ok "lint passed"
