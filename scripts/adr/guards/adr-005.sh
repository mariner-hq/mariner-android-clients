#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file core/design/src/main/kotlin/blue/mariner/mariner/core/design/MarinerPalette.kt
require_file core/design/src/main/kotlin/blue/mariner/mariner/core/design/MarinerTheme.kt

hits="$(find app-mobile app-tv core -name '*.kt' -not -path '*/build/*' -not -path '*/test/*' \
  -not -path 'core/design/*' -exec grep -Hn 'Color(0x' {} + 2>/dev/null || true)"
if [ -n "$hits" ]; then
  printf '%s\n' "$hits" >&2
  fail "raw colour literals belong only in core:design palette/tokens"
fi
xml_hits="$(find app-mobile app-tv core -name '*.xml' -not -path '*/build/*' -not -path 'core/design/*' \
  -exec grep -HnE '#[0-9A-Fa-f]{3,8}' {} + 2>/dev/null || true)"
if [ -n "$xml_hits" ]; then
  printf '%s\n' "$xml_hits" >&2
  fail "raw colour literals in XML belong only in core:design"
fi
for module in app-mobile app-tv; do
  for locale in ar de es fr pt; do
    require_file "$module/src/main/res/values-$locale/strings.xml"
  done
  grep -q 'android:supportsRtl="true"' "$module/src/main/AndroidManifest.xml" \
    || fail "$module must enable RTL support"
done
ok "design tokens are the colour boundary and locales are scaffolded"
