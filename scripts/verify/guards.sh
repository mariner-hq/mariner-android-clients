#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

python3 scripts/adr/adr.py check
bash scripts/adr/run-guards.sh
bash scripts/adr/adr-001-test.sh
bash scripts/dev-test.sh
ok "guards passed"
