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
hits=""
while IFS= read -r file; do
  [ -n "$file" ] || continue
  case "$file" in
    *.png|*.jpg|*.jpeg|*.webp|*.woff2|*.pdf|*.gif|*.ico|*.zip|*.tar|*.gz|*.jar) continue ;;
  esac
  found="$(grep -InE "$em_pattern" "$file" 2>/dev/null || true)"
  if [ -n "$found" ]; then
    hits+="${found}"$'\n'
  fi
done < <(find . \( -type d \( -name .git -o -name .gradle -o -name build -o -name .kotlin -o -name .idea \) -prune \) -o -type f -print | sort)
if [ -n "$hits" ]; then
  printf '%s' "$hits" >&2
  fail "em dash found; use commas, colons, parentheses or -- instead"
fi
ok "documentation, ADR discipline and typography intact"
