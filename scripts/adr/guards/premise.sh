#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file .agents/decisions/founding-premise.md
grep -q "pre-1.0" .agents/decisions/founding-premise.md || fail "founding premise must state the pre-1.0 posture"
grep -q "No breaking changes" .agents/decisions/founding-premise.md || fail "founding premise must state the no-breaking-changes policy"
ok "founding premise present"
