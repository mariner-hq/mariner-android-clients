#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file core/api/src/main/kotlin/blue/mariner/mariner/core/api/MarinerEndpoint.kt
require_file core/api/src/test/resources/contracts/openapi-used.json
require_file core/api/src/test/resources/contracts/openapi-dto-fixtures.json
require_file core/api/src/test/kotlin/blue/mariner/mariner/core/api/ContractManifestTest.kt
require_file scripts/contracts/refresh_openapi_manifest.py
require_file scripts/contracts/test_openapi_manifest.py
[ -x scripts/contracts/refresh_openapi_manifest.py ] || fail "contract refresh script must be executable"

grep -q '@Test' core/api/src/test/kotlin/blue/mariner/mariner/core/api/ContractManifestTest.kt \
  || fail "ContractManifestTest must contain JUnit tests"
grep -q 'MarinerEndpointCatalog' core/api/src/main/kotlin/blue/mariner/mariner/core/api/MarinerEndpoint.kt \
  || fail "endpoint catalog missing"

python3 scripts/contracts/refresh_openapi_manifest.py --pinned >/dev/null
python3 -B -m unittest discover -s scripts/contracts -p 'test_*.py' >/dev/null
if [ "${MARINER_OPENAPI_SPEC+x}" = x ]; then
  python3 scripts/contracts/refresh_openapi_manifest.py --spec "$MARINER_OPENAPI_SPEC" --check >/dev/null
fi

ok "OpenAPI contract manifest, endpoint catalog and fixtures guard intact"
