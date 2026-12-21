#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

fail() {
    echo "ERROR: $*" >&2
    exit 1
}

ok() {
    echo "OK - $*"
}

gradle_bin() {
    if [ -x "$ROOT/gradlew" ]; then
        "$ROOT/gradlew" "$@"
    else
        fail "gradlew is missing or not executable"
    fi
}
