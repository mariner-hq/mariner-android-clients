#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

CATALOG="localization/catalog.json"
GENERATOR="scripts/localization/generate.py"
require_file "$CATALOG"
require_file "$GENERATOR"
require_file scripts/localization/test_generate.py

python3 "$GENERATOR" --check >/dev/null \
  || fail "localization resources are stale; run python3 scripts/localization/generate.py"
python3 -B -m unittest discover -s scripts/localization -p 'test_*.py' >/dev/null

ok "generated localization catalogues are current"
