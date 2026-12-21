#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

DESIGN="core/design/src/main/kotlin/blue/mariner/mariner/core/design"
require_file "$DESIGN/MarinerTypography.kt"
require_file "$DESIGN/MarinerSpacing.kt"
require_file "$DESIGN/MarinerRadius.kt"
require_file core/design/src/test/kotlin/blue/mariner/mariner/core/design/MarinerTypographyTest.kt

grep -q 'minTouchTarget' "$DESIGN/MarinerSpacing.kt" || fail "touch target token missing"
grep -q '48.dp' "$DESIGN/MarinerSpacing.kt" || fail "minimum touch target must be at least 48dp"
grep -q 'MarinerTypography' core/design/src/main/kotlin/blue/mariner/mariner/core/design/MarinerTheme.kt \
  || fail "MarinerTheme must consume semantic typography tokens"

fixed_hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -not -path 'core/design/*' -exec grep -HnE '(^|[^A-Za-z])[0-9]+(\.[0-9]+)?\.sp\b|TextStyle\(|fontSize[[:space:]]*=' {} + 2>/dev/null || true)"
if [ -n "$fixed_hits" ]; then
  printf '%s\n' "$fixed_hits" >&2
  fail "raw typography literals belong only in core:design tokens"
fi
grep -q '@Test' core/design/src/test/kotlin/blue/mariner/mariner/core/design/MarinerTypographyTest.kt \
  || fail "typography token tests are missing"
ok "accessible typography, spacing and touch token guard intact"
