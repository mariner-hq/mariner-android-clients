#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file scripts/verify.sh
[ -x scripts/verify.sh ] || fail "scripts/verify.sh must be executable"
for gate in guards lint unit-test assemble-mobile assemble-tv release-build; do
  file="scripts/verify/${gate}.sh"
  require_file "$file"
  [ -x "$file" ] || fail "$file must be executable"
  grep -q "add_gate $gate" scripts/verify.sh || fail "$file is not wired into verify.sh"
done
grep -q 'ALL_GATES=(guards lint unit-test assemble-mobile assemble-tv release-build)' scripts/verify.sh \
  || fail "verify.sh must register every gate"
grep -q -- '--all' scripts/verify.sh || fail "verify.sh must support --all"
grep -q -- '--scope=' scripts/verify.sh || fail "verify.sh must support --scope="
grep -q -- '--only=' scripts/verify.sh || fail "verify.sh must support --only="
grep -q -- '--skip=' scripts/verify.sh || fail "verify.sh must support --skip="
grep -q -- '--base=' scripts/verify.sh || fail "verify.sh must support --base="
grep -q -- '--list' scripts/verify.sh || fail "verify.sh must support --list"
require_file .github/workflows/verify.yml
grep -q 'scripts/verify.sh --all' .github/workflows/verify.yml \
  || fail "CI must run scripts/verify.sh --all"
ok "verification orchestrator, gates and CI are aligned"
