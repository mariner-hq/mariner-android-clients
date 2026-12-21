#!/usr/bin/env bash
# Shared helpers for the ADR guards. Every guard sources this file.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
cd "$ROOT"

fail() {
  echo "ERROR: $*" >&2
  exit 1
}

ok() {
  echo "OK - $*"
}

require_file() {
  [ -e "$1" ] || fail "missing required file: $1"
}
