#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"

require_file scripts/verify/release-build.sh
[ -x scripts/verify/release-build.sh ] || fail "release-build gate must be executable"
grep -q 'release-build' scripts/verify.sh || fail "verify.sh must wire release-build"
grep -q 'release-build' scripts/adr/guards/adr-008.sh || fail "ADR-008 guard must register release-build"
require_file .github/workflows/verify.yml
require_file .github/workflows/release.yml
python3 -B scripts/release/test_android.py || fail "Android release policy checks failed"
for suite in bundles sbom store_archive provision; do
  python3 -B "scripts/release/test_${suite}.py" || fail "Release $suite checks failed"
done
bash -n scripts/release/setup.sh
require_file .github/workflows/upstream-contract.yml
grep -q 'contents: read' .github/workflows/verify.yml || fail "CI must request read-only contents"
grep -q 'scripts/verify.sh --all' .github/workflows/verify.yml || fail "CI must run verify.sh --all"
grep -Fq 'contents: read' .github/workflows/upstream-contract.yml \
  || fail "upstream contract workflow must request read-only contents"
grep -Fq 'refresh_openapi_manifest.py --check --spec' .github/workflows/upstream-contract.yml \
  || fail "upstream workflow must compare the pinned manifest with server main"

while IFS= read -r line; do
  [ -n "$line" ] || continue
  if ! printf '%s\n' "$line" | grep -qE 'uses: .+@[0-9a-f]{40}'; then
    fail "GitHub Actions must be pinned to full commit SHAs: $line"
  fi
done < <(grep -RIn --include='*.yml' --include='*.yaml' 'uses:' .github/workflows |
  grep -vE 'uses: \./\.github/workflows/verify\.yml$' || true)

for app in app-mobile app-tv; do
  grep -q 'android:allowBackup="false"' "$app/src/main/AndroidManifest.xml" \
    || fail "$app must disable automatic backup"
done

for section in '## Release checklist' '## Physical device sign-off' '## Crash triage and rollback' '## Privacy and permissions'; do
  grep -Fq "$section" docs/release.md || fail "docs/release.md is missing section: $section"
done
ok "release build gate, privacy baseline and pinned CI workflow intact"
