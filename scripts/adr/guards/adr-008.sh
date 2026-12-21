#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file scripts/verify.sh
for gate in guards lint unit-test assemble-mobile assemble-tv; do
  require_file "scripts/verify/$gate.sh"
  [ -x "scripts/verify/$gate.sh" ] || fail "scripts/verify/$gate.sh must be executable"
done
require_file .github/workflows/verify.yml
grep -q 'scripts/verify.sh --all' .github/workflows/verify.yml || fail "CI must run scripts/verify.sh --all"
ok "verification orchestrator, gates and CI are aligned"
