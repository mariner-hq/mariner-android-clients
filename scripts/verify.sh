#!/usr/bin/env bash
# Scoped verification gate for mariner-android-clients (ADR-008).
#
# Flags:
#   --all                    run every gate regardless of the diff
#   --scope=core|app|docs|all force a scope
#   --base=<ref>             diff against <ref> instead of HEAD
#   --only=a,b               run only the named gates
#   --skip=a,b               skip the named gates
#   --serial                 accepted for compatibility
#   --list                   print the gates that would run, then exit
set -euo pipefail
. "$(dirname "$0")/verify/lib.sh"

ALL=0
SCOPE=""
BASE="HEAD"
ONLY=""
SKIP=""
LIST=0

while [ $# -gt 0 ]; do
    case "$1" in
        --all) ALL=1 ;;
        --scope=core|--scope=app|--scope=docs|--scope=all) SCOPE="${1#--scope=}" ;;
        --base=*) BASE="${1#--base=}" ;;
        --only=*) ONLY="${1#--only=}" ;;
        --skip=*) SKIP="${1#--skip=}" ;;
        --serial|--jobs=*) ;;
        --list) LIST=1 ;;
        *) fail "unknown argument: $1" ;;
    esac
    shift
done

if ! git rev-parse --verify "$BASE^{commit}" >/dev/null 2>&1; then
    fail "--base ref '$BASE' is not a commit"
fi

ALL_GATES=(guards lint unit-test assemble-mobile assemble-tv release-build)

valid_gate() {
    local candidate="$1" gate
    for gate in "${ALL_GATES[@]}"; do
        [ "$candidate" = "$gate" ] && return 0
    done
    return 1
}

if [ -n "$ONLY" ]; then
    IFS=',' read -r -a requested <<< "$ONLY"
    for gate in "${requested[@]}"; do
        valid_gate "$gate" || fail "unknown gate '$gate'; valid gates: ${ALL_GATES[*]}"
    done
fi
if [ -n "$SKIP" ]; then
    IFS=',' read -r -a skipped <<< "$SKIP"
    for gate in "${skipped[@]}"; do
        valid_gate "$gate" || fail "unknown gate '$gate'; valid gates: ${ALL_GATES[*]}"
    done
fi

mapfile -t changed < <(
    {
        git diff --name-only "$BASE" 2>/dev/null || true
        git ls-files --others --exclude-standard
    } | sort -u
)

has_change() {
    local prefix="$1"
    local f
    for f in "${changed[@]}"; do
        case "$f" in
            $prefix*) return 0 ;;
        esac
    done
    return 1
}

HAS_CORE=0
HAS_MOBILE=0
HAS_TV=0
case "$SCOPE" in
    all)
        HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1
        ;;
    core)
        HAS_CORE=1
        ;;
    app)
        HAS_MOBILE=1; HAS_TV=1
        ;;
    docs)
        ;;
    "")
        if [ "$ALL" = "1" ]; then
            HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1
        else
            has_change "core/" && HAS_CORE=1
            has_change "build-logic/" && { HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1; }
            has_change "gradle/" && { HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1; }
            has_change "gradle.properties" && { HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1; }
            has_change "build.gradle.kts" && { HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1; }
            has_change "settings.gradle.kts" && { HAS_CORE=1; HAS_MOBILE=1; HAS_TV=1; }
            has_change "localization/" && { HAS_MOBILE=1; HAS_TV=1; }
            has_change "app-mobile/" && HAS_MOBILE=1
            has_change "app-tv/" && HAS_TV=1
        fi
        ;;
esac

gates=()
add_gate() { gates+=("$1"); }

if [ -n "$ONLY" ]; then
    IFS=',' read -r -a requested <<< "$ONLY"
    for gate in "${requested[@]}"; do gates+=("$gate"); done
else
    add_gate guards
    if [ "$HAS_CORE" = "1" ] || [ "$HAS_MOBILE" = "1" ] || [ "$HAS_TV" = "1" ]; then
        add_gate lint
        add_gate unit-test
    fi
    [ "$HAS_MOBILE" = "1" ] && add_gate assemble-mobile
    [ "$HAS_TV" = "1" ] && add_gate assemble-tv
    if [ "$HAS_MOBILE" = "1" ] || [ "$HAS_TV" = "1" ]; then
        add_gate release-build
    fi
fi

if [ -n "$SKIP" ]; then
    IFS=',' read -r -a skipped <<< "$SKIP"
    filtered=()
    for gate in "${gates[@]}"; do
        skip=0
        for s in "${skipped[@]}"; do
            [ "$gate" = "$s" ] && skip=1
        done
        [ "$skip" = "0" ] && filtered+=("$gate")
    done
    gates=("${filtered[@]}")
fi

if [ "$LIST" = "1" ]; then
    printf '%s\n' "${gates[@]}"
    exit 0
fi

echo "=== Mariner Android verification ==="
printf 'Gates: %s\n' "${gates[*]}"
started=$SECONDS
for gate in "${gates[@]}"; do
    echo "--- $gate"
    gate_started=$SECONDS
    status=0
    bash "scripts/verify/$gate.sh" || status=$?
    printf 'Time: %s %ds (total %ds)\n' "$gate" "$((SECONDS - gate_started))" "$((SECONDS - started))"
    if [ "$status" -ne 0 ]; then
        exit "$status"
    fi
done
echo "Verification passed"
