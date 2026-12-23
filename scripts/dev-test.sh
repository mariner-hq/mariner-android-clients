#!/usr/bin/env bash
# Fake-SDK tests for scripts/dev.sh. Never touches a real SDK, emulator or ~/.android.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CLEANUP_DIRS=()
unset TEST_GPU_MODE || true

cleanup() {
    local dir pidfile pid
    for dir in "${CLEANUP_DIRS[@]:-}"; do
        [ -n "$dir" ] || continue
        pidfile="$dir/state/emulator.pid"
        if [ -f "$pidfile" ]; then
            pid="$(cat "$pidfile" 2>/dev/null || true)"
            if [ -n "$pid" ]; then
                kill "$pid" 2>/dev/null || true
            fi
        fi
        rm -rf "$dir"
    done
}
trap cleanup EXIT

fail_test() {
    echo "dev-test: FAIL: $*" >&2
    exit 1
}

pass_test() {
    echo "dev-test: PASS: $*"
}

assert_eq() {
    local actual="$1" expected="$2" message="$3"
    [ "$actual" = "$expected" ] || fail_test "$message (expected '$expected', got '$actual')"
}

assert_contains() {
    local file="$1" pattern="$2" message="$3"
    grep -Eq -- "$pattern" "$file" || fail_test "$message (missing '$pattern' in $file)"
}

assert_not_contains() {
    local file="$1" pattern="$2" message="$3"
    if grep -Eq -- "$pattern" "$file"; then
        fail_test "$message (found '$pattern' in $file)"
    fi
}

config_file() {
    printf '%s/%s.avd/config.ini\n' "$SANDBOX/avd" "$1"
}

config_value() {
    local file="$1" key="$2"
    awk -v key="$key" '
        {
            line = $0
            sub(/\r$/, "", line)
            if (line ~ /^[[:space:]]*#/) next
            pos = index(line, "=")
            if (pos == 0) next
            name = substr(line, 1, pos - 1)
            gsub(/^[[:space:]]+|[[:space:]]+$/, "", name)
            if (name != key) next
            value = substr(line, pos + 1)
            gsub(/^[[:space:]]+|[[:space:]]+$/, "", value)
            result = value
            seen = 1
        }
        END { if (seen) print result }
    ' "$file"
}

assert_config_key() {
    local file="$1" key="$2" expected="$3"
    assert_eq "$(config_value "$file" "$key")" "$expected" "$file $key"
}

write_fake_tools() {
    mkdir -p \
        "$SANDBOX/sdk/platform-tools" \
        "$SANDBOX/sdk/emulator" \
        "$SANDBOX/sdk/cmdline-tools/latest/bin" \
        "$SANDBOX/sdk/system-images/android-35/google_apis/x86_64" \
        "$SANDBOX/sdk/system-images/android-36/android-tv/x86_64" \
        "$SANDBOX/avd" \
        "$SANDBOX/home" \
        "$SANDBOX/state" \
        "$SANDBOX/tmp"
    cp "$ROOT/scripts/dev.sh" "$SANDBOX/scripts/dev.sh"
    chmod +x "$SANDBOX/scripts/dev.sh"

    cat > "$SANDBOX/gradlew" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" >> "$FAKE_STATE/gradle.log"
case "${1:-}" in
    :app-mobile:assembleDebug)
        mkdir -p app-mobile/build/outputs/apk/debug
        : > app-mobile/build/outputs/apk/debug/app-mobile-debug.apk
        ;;
    :app-tv:assemblePlaystoreDebug)
        mkdir -p app-tv/build/outputs/apk/playstore/debug
        : > app-tv/build/outputs/apk/playstore/debug/app-tv-playstore-debug.apk
        ;;
    :app-tv:assembleAmazonDebug)
        mkdir -p app-tv/build/outputs/apk/amazon/debug
        : > app-tv/build/outputs/apk/amazon/debug/app-tv-amazon-debug.apk
        ;;
    *)
        echo "unexpected gradle task: $*" >&2
        exit 1
        ;;
esac
EOF
    cat > "$SANDBOX/sdk/platform-tools/adb" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" >> "$FAKE_STATE/adb.log"
serial=""
if [ "${1:-}" = "-s" ]; then
    serial="$2"
    shift 2
fi
case "${1:-}" in
    devices)
        echo "List of devices attached"
        if [ -f "$FAKE_STATE/running_avd" ]; then
            printf 'emulator-5554\tdevice\n'
        fi
        if [ -f "$FAKE_STATE/unrelated_avd" ]; then
            printf 'emulator-5556\tdevice\n'
        fi
        ;;
    emu)
        [ "${2:-}" = "avd" ] && [ "${3:-}" = "name" ] || exit 1
        if [ "$serial" = "emulator-5554" ] && [ -f "$FAKE_STATE/running_avd" ]; then
            cat "$FAKE_STATE/running_avd"
        elif [ "$serial" = "emulator-5556" ] && [ -f "$FAKE_STATE/unrelated_avd" ]; then
            cat "$FAKE_STATE/unrelated_avd"
        else
            exit 1
        fi
        ;;
    get-state)
        echo device
        ;;
    shell)
        shift
        case "$*" in
            "getprop sys.boot_completed") echo 1 ;;
            "pm path android") echo "package:/system/framework/framework-res.apk" ;;
            "am start -W -n "*) printf 'Status: ok\n' ;;
            *)
                echo "unexpected adb shell: $*" >&2
                exit 1
                ;;
        esac
        ;;
    install)
        if [ "${2:-}" = "-r" ] && [ -f "${3:-}" ]; then
            echo Success
        else
            echo "Failure [bad install]" >&2
            exit 1
        fi
        ;;
    *)
        echo "unexpected adb: $*" >&2
        exit 1
        ;;
esac
EOF
    cat > "$SANDBOX/sdk/emulator/emulator" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" > "$FAKE_STATE/emulator.args"
avd=""
previous=""
for arg in "$@"; do
    if [ "$previous" = "-avd" ]; then
        avd="$arg"
        break
    fi
    previous="$arg"
done
[ -n "$avd" ] || exit 1
printf '%s\n' "$avd" > "$FAKE_STATE/running_avd"
printf '%s\n' "$$" > "$FAKE_STATE/emulator.pid"
exec sleep 300
EOF
    cat > "$SANDBOX/sdk/cmdline-tools/latest/bin/avdmanager" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
avd_home="${ANDROID_AVD_HOME:-${HOME:?}/.android/avd}"
printf '%s\n' "$*" >> "$FAKE_STATE/avdmanager.log"
case "${1:-}" in
    list)
        [ "${2:-}" = "avd" ] && [ "${3:-}" = "-c" ] || exit 1
        for dir in "$avd_home"/*.avd; do
            [ -d "$dir" ] || continue
            base="$(basename "$dir")"
            printf '%s\n' "${base%.avd}"
        done
        ;;
    create)
        shift
        name=""
        package=""
        while [ "$#" -gt 0 ]; do
            case "$1" in
                --name) name="$2"; shift 2 ;;
                --package) package="$2"; shift 2 ;;
                --device) shift 2 ;;
                *) shift ;;
            esac
        done
        [ -n "$name" ] && [ -n "$package" ] || exit 1
        cat >/dev/null || true
        mkdir -p "$avd_home/$name.avd"
        cat > "$avd_home/$name.avd/config.ini" <<CONFIG
AvdId=$name
avd.ini.displayname=$name
abi.type=x86_64
hw.cpu.arch=x86_64
hw.gpu.enabled=no
hw.gpu.mode=auto
hw.keyboard=no
hw.keyboard.lid=yes
hw.lcd.density=420
hw.lcd.height=2400
hw.lcd.width=1080
hw.ramSize=2048
image.sysdir.1=${package//;/\/}
tag.id=google_apis
CONFIG
        ;;
    *)
        echo "unexpected avdmanager args: $*" >&2
        exit 1
        ;;
esac
EOF
    chmod +x \
        "$SANDBOX/gradlew" \
        "$SANDBOX/sdk/platform-tools/adb" \
        "$SANDBOX/sdk/emulator/emulator" \
        "$SANDBOX/sdk/cmdline-tools/latest/bin/avdmanager"
}

setup_sandbox() {
    SANDBOX="$(mktemp -d "${TMPDIR:-/tmp}/mariner-dev-test.XXXXXX")"
    CLEANUP_DIRS+=("$SANDBOX")
    mkdir -p "$SANDBOX/scripts"
    write_fake_tools
    TEST_GPU_MODE=""
    unset TEST_GPU_MODE || true
}

run_dev() {
    local -a extra_env=()
    if [ "${TEST_GPU_MODE+x}" = x ]; then
        extra_env+=("MARINER_DEV_GPU_MODE=$TEST_GPU_MODE")
    fi
    set +e
    LAST_OUTPUT="$(env \
        -u ANDROID_SDK_ROOT \
        -u ANDROID_USER_HOME \
        -u ANDROID_EMULATOR_HOME \
        -u ANDROID_SDK_HOME \
        -u MARINER_DEV_GPU_MODE \
        HOME="$SANDBOX/home" \
        ANDROID_HOME="$SANDBOX/sdk" \
        ANDROID_AVD_HOME="$SANDBOX/avd" \
        FAKE_STATE="$SANDBOX/state" \
        TMPDIR="$SANDBOX/tmp" \
        MARINER_DEV_BOOT_TIMEOUT=3 \
        MARINER_DEV_PM_TIMEOUT=3 \
        "${extra_env[@]}" \
        bash "$SANDBOX/scripts/dev.sh" "$@" 2>&1)"
    LAST_STATUS=$?
    set -e
    printf '%s\n' "$LAST_OUTPUT" > "$SANDBOX/last-output"
}

stop_fake_emulator() {
    local pid=""
    if [ -f "$SANDBOX/state/emulator.pid" ]; then
        pid="$(cat "$SANDBOX/state/emulator.pid" 2>/dev/null || true)"
    fi
    if [ -n "$pid" ]; then
        kill "$pid" 2>/dev/null || true
    fi
    rm -f "$SANDBOX/state/running_avd" "$SANDBOX/state/emulator.pid"
}

write_avd_config() {
    local name="$1"
    mkdir -p "$SANDBOX/avd/$name.avd"
    cat > "$SANDBOX/avd/$name.avd/config.ini"
}

test_new_mobile_avd_is_configured_and_launches() {
    setup_sandbox
    run_dev
    assert_eq "$LAST_STATUS" 0 "new mobile launcher run should succeed: $LAST_OUTPUT"
    local config
    config="$(config_file mariner-dev-phone)"
    [ -f "$config" ] || fail_test "new mobile AVD config missing"
    assert_config_key "$config" hw.keyboard yes
    assert_config_key "$config" hw.keyboard.lid no
    assert_config_key "$config" hw.gpu.enabled yes
    assert_config_key "$config" hw.gpu.mode auto
    assert_config_key "$config" hw.ramSize 2048
    assert_config_key "$config" hw.lcd.width 1080
    assert_config_key "$config" avd.ini.displayname mariner-dev-phone
    assert_contains "$SANDBOX/state/gradle.log" ':app-mobile:assembleDebug' "mobile build task"
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 install -r ' "install preserves data with -r"
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 shell am start -W -n blue\.mariner\.mariner/blue\.mariner\.mariner\.MainActivity$' "mobile launch"
    assert_eq "$(cat "$SANDBOX/state/emulator.args")" "-avd mariner-dev-phone" "emulator starts the dedicated AVD without wipe flags"
    assert_not_contains "$SANDBOX/state/emulator.args" 'wipe-data|uninstall' "no destructive emulator flags"
    pass_test "new mobile AVD gets keyboard and GPU config and launches"
}

test_tv_target_configures_tv_avd() {
    setup_sandbox
    run_dev tv
    assert_eq "$LAST_STATUS" 0 "new tv launcher run should succeed: $LAST_OUTPUT"
    local config
    config="$(config_file mariner-dev-tv)"
    [ -f "$config" ] || fail_test "new tv AVD config missing"
    assert_config_key "$config" hw.keyboard yes
    assert_config_key "$config" hw.keyboard.lid no
    assert_config_key "$config" hw.gpu.enabled yes
    assert_config_key "$config" hw.gpu.mode auto
    assert_config_key "$config" hw.lcd.width 1080
    [ ! -f "$(config_file mariner-dev-phone)" ] || fail_test "tv target must not create phone AVD"
    assert_contains "$SANDBOX/state/gradle.log" ':app-tv:assemblePlaystoreDebug' "tv build task"
    assert_contains "$SANDBOX/state/adb.log" 'blue\.mariner\.mariner\.tv/blue\.mariner\.mariner\.tv\.MainActivity' "tv launch"
    pass_test "tv profile AVD gets keyboard and GPU config"
}

test_existing_stopped_avd_is_repaired_and_data_preserved() {
    setup_sandbox
    write_avd_config mariner-dev-phone <<'EOF'
# existing user comment
AvdId=mariner-dev-phone
hw.keyboard=no
hw.keyboard.lid=yes
hw.gpu.enabled=no
hw.ramSize=3072
custom.setting=keep-me
skin.name=pixel_6
hw.lcd.density=420
EOF
    printf 'precious app data\n' > "$SANDBOX/avd/mariner-dev-phone.avd/userdata-qemu.img"
    write_avd_config other-device <<'EOF'
AvdId=other-device
hw.keyboard=no
hw.keyboard.lid=yes
hw.gpu.enabled=no
hw.gpu.mode=swiftshader_indirect
EOF
    printf 'other-device\n' > "$SANDBOX/state/unrelated_avd"
    cp "$(config_file other-device)" "$SANDBOX/other-before.ini"
    cp "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini"

    run_dev
    assert_eq "$LAST_STATUS" 0 "existing stopped AVD repair should succeed: $LAST_OUTPUT"
    local config
    config="$(config_file mariner-dev-phone)"
    assert_config_key "$config" hw.keyboard yes
    assert_config_key "$config" hw.keyboard.lid no
    assert_config_key "$config" hw.gpu.enabled yes
    assert_config_key "$config" hw.gpu.mode auto
    assert_config_key "$config" hw.ramSize 3072
    assert_config_key "$config" custom.setting keep-me
    assert_config_key "$config" skin.name pixel_6
    assert_contains "$config" '^# existing user comment$' "comment preserved"
    assert_eq "$(cat "$SANDBOX/avd/mariner-dev-phone.avd/userdata-qemu.img")" "precious app data" "AVD data preserved"
    cmp -s "$(config_file other-device)" "$SANDBOX/other-before.ini" || fail_test "unrelated AVD config was edited"
    assert_eq "$(cat "$SANDBOX/state/emulator.args")" "-avd mariner-dev-phone" "only dedicated emulator started"
    assert_not_contains "$SANDBOX/state/emulator.args" 'wipe-data|other-device' "no wipe and no unrelated device"
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 install -r ' "installed on dedicated emulator"
    assert_not_contains "$SANDBOX/state/adb.log" '^\-s emulator-5556 (install|shell am start)' "unrelated device untouched"
    pass_test "existing stopped AVD repaired in place with data and unrelated settings preserved"
}

test_running_misconfigured_avd_requires_restart() {
    setup_sandbox
    write_avd_config mariner-dev-phone <<'EOF'
AvdId=mariner-dev-phone
hw.keyboard=no
hw.keyboard.lid=yes
hw.gpu.enabled=no
hw.gpu.mode=auto
EOF
    printf 'precious app data\n' > "$SANDBOX/avd/mariner-dev-phone.avd/userdata-qemu.img"
    cp "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini"
    printf 'mariner-dev-phone\n' > "$SANDBOX/state/running_avd"

    run_dev
    [ "$LAST_STATUS" -ne 0 ] || fail_test "misconfigured running AVD should fail"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'never edits a running AVD' \
        || fail_test "error should explain running AVD is never edited: $LAST_OUTPUT"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'emu kill' \
        || fail_test "error should include stop command: $LAST_OUTPUT"
    printf '%s\n' "$LAST_OUTPUT" | grep -q './scripts/dev.sh mobile' \
        || fail_test "error should include restart command: $LAST_OUTPUT"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'App data is preserved' \
        || fail_test "error should note data preservation: $LAST_OUTPUT"
    cmp -s "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini" \
        || fail_test "running AVD config was edited"
    assert_eq "$(cat "$SANDBOX/avd/mariner-dev-phone.avd/userdata-qemu.img")" "precious app data" "running AVD data preserved"
    [ ! -f "$SANDBOX/state/gradle.log" ] || fail_test "misconfigured running AVD should fail before build"
    [ ! -f "$SANDBOX/state/emulator.args" ] || fail_test "misconfigured running AVD should not start another emulator"
    assert_not_contains "$SANDBOX/state/adb.log" 'install|shell am start' "misconfigured running AVD not installed or launched"
    pass_test "misconfigured running AVD is left untouched with clear restart instructions"
}

test_running_configured_avd_reused_without_edit() {
    setup_sandbox
    write_avd_config mariner-dev-phone <<'EOF'
AvdId=mariner-dev-phone
hw.keyboard=yes
hw.keyboard.lid=no
hw.gpu.enabled=yes
hw.gpu.mode=host
EOF
    cp "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini"
    printf 'mariner-dev-phone\n' > "$SANDBOX/state/running_avd"

    run_dev
    assert_eq "$LAST_STATUS" 0 "correctly configured running AVD should be reused: $LAST_OUTPUT"
    cmp -s "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini" \
        || fail_test "configured running AVD config was edited"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'Reusing running emulator emulator-5554' \
        || fail_test "expected reuse message: $LAST_OUTPUT"
    [ ! -f "$SANDBOX/state/emulator.args" ] || fail_test "running emulator should not be restarted"
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 install -r ' "install on reused emulator"
    pass_test "correctly configured running AVD is reused without edits"
}

test_gpu_mode_overrides() {
    setup_sandbox
    write_avd_config mariner-dev-phone <<'EOF'
AvdId=mariner-dev-phone
hw.keyboard=no
hw.keyboard.lid=yes
hw.gpu.enabled=no
hw.gpu.mode=auto
EOF
    cp "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini"

    TEST_GPU_MODE=bogus
    run_dev
    [ "$LAST_STATUS" -ne 0 ] || fail_test "invalid GPU mode should fail"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'MARINER_DEV_GPU_MODE must be auto, host or software' \
        || fail_test "invalid GPU mode should explain allowed values: $LAST_OUTPUT"
    cmp -s "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini" \
        || fail_test "invalid GPU mode should not edit config"
    [ ! -f "$SANDBOX/state/gradle.log" ] || fail_test "invalid GPU mode should fail before build"

    TEST_GPU_MODE=software
    run_dev
    assert_eq "$LAST_STATUS" 0 "software GPU override should succeed: $LAST_OUTPUT"
    assert_config_key "$(config_file mariner-dev-phone)" hw.gpu.mode swiftshader_indirect
    stop_fake_emulator

    unset TEST_GPU_MODE || true
    if [ "$(uname -s)" = "Linux" ]; then
        TEST_GPU_MODE=host
        run_dev
        assert_eq "$LAST_STATUS" 0 "host GPU override should succeed on Linux: $LAST_OUTPUT"
        assert_config_key "$(config_file mariner-dev-phone)" hw.gpu.mode host
        stop_fake_emulator
        unset TEST_GPU_MODE || true
    fi
    pass_test "GPU mode override supports software and Linux host"
}

test_new_mobile_avd_is_configured_and_launches
test_tv_target_configures_tv_avd
test_existing_stopped_avd_is_repaired_and_data_preserved
test_running_misconfigured_avd_requires_restart
test_running_configured_avd_reused_without_edit
test_gpu_mode_overrides
echo "dev-test: all dev launcher tests passed"
