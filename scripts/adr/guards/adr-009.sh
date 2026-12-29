#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file .agents/decisions/README.md
require_file docs/architecture.md
require_file docs/testing.md
require_file docs/release.md
require_file AGENTS.md
require_file README.md

grep -q '.agents/decisions/README.md' README.md || fail "README.md must link the ADR index"
grep -q '.agents/decisions/README.md' AGENTS.md || fail "AGENTS.md must link the ADR index"
python3 scripts/adr/adr.py index >/dev/null || fail "ADR index is stale; run: python3 scripts/adr/adr.py index --write"

EM_DASH="$(printf '\xe2\x80\x94')"
MDASH_ENTITY='&md'"ash;"
MDASH_NUMERIC='&#82'"12;"
em_pattern="${EM_DASH}|${MDASH_ENTITY}|${MDASH_NUMERIC}"
hits="$(find . \( -type d \( -name .git -o -name .gradle -o -name build -o -name .kotlin -o -name .idea \) -prune \) -o \
  -type f ! \( -name '*.png' -o -name '*.jpg' -o -name '*.jpeg' -o -name '*.webp' -o -name '*.woff2' -o \
    -name '*.pdf' -o -name '*.gif' -o -name '*.ico' -o -name '*.zip' -o -name '*.tar' -o -name '*.gz' -o -name '*.jar' \) \
  -exec bash -c 'grep -IHnE "$@" || [ "$?" -eq 1 ]' _ "$em_pattern" {} +)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "em dash found; use commas, colons, parentheses or -- instead"
fi
ok "documentation, ADR discipline and typography intact"
