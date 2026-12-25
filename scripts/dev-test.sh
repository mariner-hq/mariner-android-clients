#!/usr/bin/env bash
# Fake-SDK tests for scripts/dev.sh. Never touches a real SDK, emulator, scrcpy or ~/.android.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CLEANUP_DIRS=()
unset TEST_GPU_MODE TEST_WAYLAND FAKE_SCRCPY_FAIL || true
cleanup() {
    local dir pidfile pid
    for dir in "${CLEANUP_DIRS[@]:-}"; do
        [ -n "$dir" ] || continue
        for pidfile in "$dir/state/emulator.pid" "$dir/state/scrcpy.pid"; do
            if [ -f "$pidfile" ]; then
                pid="$(cat "$pidfile" 2>/dev/null || true)"
                if [ -n "$pid" ]; then kill "$pid" 2>/dev/null || true; fi
            fi
        done
        rm -rf "$dir"
    done
}
fail_test() {
    echo "dev-test: FAIL: $*" >&2
    exit 1
}
pass_test() {
    echo "dev-test: PASS: $*"
}
assert_eq() {
    [ "$1" = "$2" ] || fail_test "$3 (expected '$2', got '$1')"
}
assert_contains() {
    grep -Eq -- "$2" "$1" || fail_test "$3 (missing '$2' in $1)"
}
assert_not_contains() {
    if grep -Eq -- "$2" "$1"; then fail_test "$3 (found '$2' in $1)"; fi
}
config_file() {
    printf '%s/%s.avd/config.ini\n' "$SANDBOX/avd" "$1"
}
config_value() {
    awk -v key="$2" -F= '
        /^[[:space:]]*#/ { next }
        NF < 2 { next }
        {
            name = $1; gsub(/^[[:space:]]+|[[:space:]]+$/, "", name)
            if (name != key) next
            value = substr($0, index($0, "=") + 1); sub(/\r$/, "", value)
            gsub(/^[[:space:]]+|[[:space:]]+$/, "", value)
            result = value; seen = 1
        }
        END { if (seen) print result }
    ' "$1"
}
assert_config_key() {
    assert_eq "$(config_value "$1" "$2")" "$3" "$1 $2"
}
write_config() {
    local name="$1"
    mkdir -p "$SANDBOX/avd/$name.avd"
    cat > "$SANDBOX/avd/$name.avd/config.ini"
}
write_configured_config() {
    local name="$1" gpu="${2:-auto}"
    write_config "$name" <<EOF
AvdId=$name
hw.keyboard=yes
hw.keyboard.lid=no
hw.gpu.enabled=yes
hw.gpu.mode=$gpu
EOF
}
write_fake_tools() {
    mkdir -p \
        "$SANDBOX/sdk/platform-tools" \
        "$SANDBOX/sdk/emulator" \
        "$SANDBOX/sdk/cmdline-tools/latest/bin" \
        "$SANDBOX/sdk/system-images/android-35/google_apis/x86_64" \
        "$SANDBOX/sdk/system-images/android-36/android-tv/x86_64" \
        "$SANDBOX/avd" "$SANDBOX/home" "$SANDBOX/state" "$SANDBOX/tmp" "$SANDBOX/bin"
    cp "$ROOT/scripts/dev.sh" "$SANDBOX/scripts/dev.sh"
    chmod +x "$SANDBOX/scripts/dev.sh"

    cat > "$SANDBOX/gradlew" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" >> "$FAKE_STATE/gradle.log"
case "${1:-}" in
    :app-mobile:assembleDebug) apk=app-mobile/build/outputs/apk/debug/app-mobile-debug.apk ;;
    :app-tv:assemblePlaystoreDebug) apk=app-tv/build/outputs/apk/playstore/debug/app-tv-playstore-debug.apk ;;
    :app-tv:assembleAmazonDebug) apk=app-tv/build/outputs/apk/amazon/debug/app-tv-amazon-debug.apk ;;
    *) echo "unexpected gradle task: $*" >&2; exit 1 ;;
esac
mkdir -p "$(dirname "$apk")"
: > "$apk"
EOF

    cat > "$SANDBOX/sdk/platform-tools/adb" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" >> "$FAKE_STATE/adb.log"
serial=""
if [ "${1:-}" = "-s" ]; then serial="$2"; shift 2; fi
case "${1:-}" in
    devices)
        echo "List of devices attached"
        [ -f "$FAKE_STATE/running_avd" ] && printf 'emulator-5554\tdevice\n'
        [ -f "$FAKE_STATE/unrelated_avd" ] && printf 'emulator-5556\tdevice\n'
        ;;
    emu)
        [ "${2:-}" = avd ] && [ "${3:-}" = name ] || exit 1
        if [ "$serial" = emulator-5554 ] && [ -f "$FAKE_STATE/running_avd" ]; then cat "$FAKE_STATE/running_avd"
        elif [ "$serial" = emulator-5556 ] && [ -f "$FAKE_STATE/unrelated_avd" ]; then cat "$FAKE_STATE/unrelated_avd"
        else exit 1; fi
        ;;
    get-state) echo device ;;
    shell)
        shift
        case "$*" in
            "getprop sys.boot_completed") echo 1 ;;
            "pm path android") echo "package:/system/framework/framework-res.apk" ;;
            "am start -W -n "*) printf 'Status: ok\n' ;;
            *) echo "unexpected adb shell: $*" >&2; exit 1 ;;
        esac
        ;;
    install)
        if [ "${2:-}" = -r ] && [ -f "${3:-}" ]; then echo Success
        else echo "Failure [bad install]" >&2; exit 1; fi
        ;;
    *) echo "unexpected adb: $*" >&2; exit 1 ;;
esac
EOF

    cat > "$SANDBOX/sdk/emulator/emulator" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" > "$FAKE_STATE/emulator.args"
printf '%s %s\n' "$0" "$*" > "$FAKE_STATE/emulator.cmdline"
avd=""; previous=""
for arg in "$@"; do
    if [ "$previous" = -avd ]; then avd="$arg"; break; fi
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
        [ "${2:-}" = avd ] && [ "${3:-}" = -c ] || exit 1
        for dir in "$avd_home"/*.avd; do
            [ -d "$dir" ] || continue
            base="$(basename "$dir")"
            printf '%s\n' "${base%.avd}"
        done
        ;;
    create)
        shift; name=""; package=""
        while [ "$#" -gt 0 ]; do
            case "$1" in
                --name) name="$2"; shift 2 ;;
                --package) package="$2"; shift 2 ;;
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
    *) echo "unexpected avdmanager args: $*" >&2; exit 1 ;;
esac
EOF

    cat > "$SANDBOX/bin/scrcpy" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
printf '%s\n' "$*" > "$FAKE_STATE/scrcpy.args"
printf '%s\n' "$*" >> "$FAKE_STATE/scrcpy.log"
printf '%s /scrcpy %s\n' "$$" "$*" > "$FAKE_STATE/scrcpy.cmdline"
printf '%s\n' "$$" > "$FAKE_STATE/scrcpy.pid"
if [ "${FAKE_SCRCPY_FAIL:-0}" = 1 ]; then
    echo "simulated scrcpy failure" >&2
    rm -f "$FAKE_STATE/scrcpy.cmdline" "$FAKE_STATE/scrcpy.pid"
    exit 1
fi
exec sleep 300
EOF

    cat > "$SANDBOX/bin/ps" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
: "${FAKE_STATE:?}"
for file in emulator.cmdline scrcpy.cmdline extra.cmdline; do
    if [ -f "$FAKE_STATE/$file" ]; then cat "$FAKE_STATE/$file"; fi
done
EOF

    chmod +x \
        "$SANDBOX/gradlew" \
        "$SANDBOX/sdk/platform-tools/adb" \
        "$SANDBOX/sdk/emulator/emulator" \
        "$SANDBOX/sdk/cmdline-tools/latest/bin/avdmanager" \
        "$SANDBOX/bin/scrcpy" \
        "$SANDBOX/bin/ps"
}
setup_sandbox() {
    SANDBOX="$(mktemp -d "${TMPDIR:-/tmp}/mariner-dev-test.XXXXXX")"
    CLEANUP_DIRS+=("$SANDBOX")
    mkdir -p "$SANDBOX/scripts"
    write_fake_tools
    unset TEST_GPU_MODE TEST_WAYLAND FAKE_SCRCPY_FAIL || true
}
run_dev() {
    local -a env_args=(
        -u ANDROID_SDK_ROOT -u ANDROID_USER_HOME -u ANDROID_EMULATOR_HOME
        -u ANDROID_SDK_HOME -u MARINER_DEV_GPU_MODE
        -u WAYLAND_DISPLAY -u XDG_SESSION_TYPE
        HOME="$SANDBOX/home"
        ANDROID_HOME="$SANDBOX/sdk"
        ANDROID_AVD_HOME="$SANDBOX/avd"
        FAKE_STATE="$SANDBOX/state"
        TMPDIR="$SANDBOX/tmp"
        MARINER_DEV_BOOT_TIMEOUT=3
        MARINER_DEV_PM_TIMEOUT=3
        PATH="$SANDBOX/bin:/usr/bin:/bin"
    )
    if [ "${TEST_GPU_MODE+x}" = x ]; then env_args+=("MARINER_DEV_GPU_MODE=$TEST_GPU_MODE"); fi
    if [ "${TEST_WAYLAND:-}" = 1 ]; then env_args+=("WAYLAND_DISPLAY=wayland-0" "XDG_SESSION_TYPE=wayland"); fi
    set +e
    LAST_OUTPUT="$(env "${env_args[@]}" bash "$SANDBOX/scripts/dev.sh" "$@" 2>&1)"
    LAST_STATUS=$?
    set -e
    printf '%s\n' "$LAST_OUTPUT" > "$SANDBOX/last-output"
}
run_dev_wayland() {
    TEST_WAYLAND=1
    run_dev "$@"
    TEST_WAYLAND=""
}
stop_fake_emulator() {
    local pid=""
    if [ -f "$SANDBOX/state/emulator.pid" ]; then
        pid="$(cat "$SANDBOX/state/emulator.pid" 2>/dev/null || true)"
    fi
    if [ -n "$pid" ]; then kill "$pid" 2>/dev/null || true; fi
    rm -f "$SANDBOX/state/running_avd" "$SANDBOX/state/emulator.pid" "$SANDBOX/state/emulator.cmdline"
}
stop_fake_scrcpy() {
    local pid=""
    if [ -f "$SANDBOX/state/scrcpy.pid" ]; then
        pid="$(cat "$SANDBOX/state/scrcpy.pid" 2>/dev/null || true)"
    fi
    if [ -n "$pid" ]; then kill "$pid" 2>/dev/null || true; fi
    rm -f "$SANDBOX/state/scrcpy.pid" "$SANDBOX/state/scrcpy.cmdline"
}
mark_running_headless() {
    local name="$1"
    printf '%s\n' "$name" > "$SANDBOX/state/running_avd"
    printf '%s\n' "/fake/emulator -avd $name -no-window -gpu host -feature -Vulkan" > "$SANDBOX/state/emulator.cmdline"
}
assert_scrcpy_arg() {
    local pattern="$1"
    assert_contains "$SANDBOX/state/scrcpy.args" "$pattern" "scrcpy args"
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
    assert_eq "$(cat "$SANDBOX/state/emulator.args")" "-avd mariner-dev-phone" "visible emulator fallback outside Wayland"
    assert_not_contains "$SANDBOX/state/emulator.args" 'wipe-data|uninstall' "no destructive emulator flags"
    pass_test "new mobile AVD gets keyboard and GPU config and launches visibly outside Wayland"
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
    write_config mariner-dev-phone <<'EOF'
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
    write_config other-device <<'EOF'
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
    write_config mariner-dev-phone <<'EOF'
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
    for needle in 'never edits a running AVD' 'emu kill' './scripts/dev.sh mobile' 'App data is preserved'; do
        printf '%s\n' "$LAST_OUTPUT" | grep -q -- "$needle" || fail_test "error should contain '$needle': $LAST_OUTPUT"
    done
    cmp -s "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini" || fail_test "running AVD config was edited"
    assert_eq "$(cat "$SANDBOX/avd/mariner-dev-phone.avd/userdata-qemu.img")" "precious app data" "running AVD data preserved"
    [ ! -f "$SANDBOX/state/gradle.log" ] || fail_test "misconfigured running AVD should fail before build"
    [ ! -f "$SANDBOX/state/emulator.args" ] || fail_test "misconfigured running AVD should not start another emulator"
    assert_not_contains "$SANDBOX/state/adb.log" 'install|shell am start' "misconfigured running AVD not installed or launched"
    pass_test "misconfigured running AVD is left untouched with clear restart instructions"
}
test_running_configured_avd_reused_without_edit() {
    setup_sandbox
    write_configured_config mariner-dev-phone host
    cp "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini"
    printf 'mariner-dev-phone\n' > "$SANDBOX/state/running_avd"

    run_dev
    assert_eq "$LAST_STATUS" 0 "correctly configured running AVD should be reused: $LAST_OUTPUT"
    cmp -s "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini" || fail_test "configured running AVD config was edited"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'Reusing running emulator emulator-5554' || fail_test "expected reuse message: $LAST_OUTPUT"
    [ ! -f "$SANDBOX/state/emulator.args" ] || fail_test "running emulator should not be restarted"
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 install -r ' "install on reused emulator"
    pass_test "correctly configured running AVD is reused without edits"
}
test_gpu_mode_overrides() {
    setup_sandbox
    write_config mariner-dev-phone <<'EOF'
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
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'MARINER_DEV_GPU_MODE must be auto, host or software' || fail_test "invalid GPU mode should explain allowed values: $LAST_OUTPUT"
    cmp -s "$(config_file mariner-dev-phone)" "$SANDBOX/phone-before.ini" || fail_test "invalid GPU mode should not edit config"
    [ ! -f "$SANDBOX/state/gradle.log" ] || fail_test "invalid GPU mode should fail before build"

    TEST_GPU_MODE=software
    run_dev
    assert_eq "$LAST_STATUS" 0 "software GPU override should succeed: $LAST_OUTPUT"
    assert_config_key "$(config_file mariner-dev-phone)" hw.gpu.mode swiftshader_indirect
    stop_fake_emulator

    unset TEST_GPU_MODE || true
    if [ "$(uname -s)" = Linux ]; then
        TEST_GPU_MODE=host
        run_dev
        assert_eq "$LAST_STATUS" 0 "host GPU override should succeed on Linux: $LAST_OUTPUT"
        assert_config_key "$(config_file mariner-dev-phone)" hw.gpu.mode host
        stop_fake_emulator
        unset TEST_GPU_MODE || true
    fi
    pass_test "GPU mode override supports software and Linux host"
}
test_wayland_scrcpy_cold_launch_is_headless() {
    setup_sandbox
    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "Wayland scrcpy cold launch should succeed: $LAST_OUTPUT"
    assert_eq "$(cat "$SANDBOX/state/emulator.args")" "-avd mariner-dev-phone -no-window -gpu host -feature -Vulkan" "headless host GPU launch"
    assert_scrcpy_arg '^--serial=emulator-5554( |$)'
    assert_scrcpy_arg ' --keyboard=uhid( |$)'
    assert_scrcpy_arg ' --no-clipboard-autosync( |$)'
    assert_scrcpy_arg ' --hwdec=disabled( |$)'
    assert_scrcpy_arg ' --max-size=1280( |$)'
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 install -r ' "install on headless emulator"
    assert_contains "$SANDBOX/state/adb.log" '^\-s emulator-5554 shell am start -W -n ' "launch on headless emulator"
    local log
    for log in "$SANDBOX"/tmp/mariner-dev-*; do
        [ -f "$log" ] || continue
        assert_eq "$(stat -c %a "$log")" 600 "log should be private: $log"
    done
    pass_test "Wayland scrcpy cold launch starts headless host GPU and mirrors exact serial with private logs"
}
test_wayland_scrcpy_from_local_bin() {
    setup_sandbox
    mkdir -p "$SANDBOX/home/.local/bin"
    mv "$SANDBOX/bin/scrcpy" "$SANDBOX/home/.local/bin/scrcpy"
    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "scrcpy from ~/.local/bin should be found: $LAST_OUTPUT"
    assert_eq "$(cat "$SANDBOX/state/emulator.args")" "-avd mariner-dev-phone -no-window -gpu host -feature -Vulkan" "headless launch with local-bin scrcpy"
    assert_scrcpy_arg '^--serial=emulator-5554( |$)'
    pass_test "scrcpy is also discovered in ~/.local/bin"
}
test_wayland_without_scrcpy_falls_back_to_visible() {
    setup_sandbox
    rm "$SANDBOX/bin/scrcpy"
    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "Wayland without scrcpy should use visible fallback: $LAST_OUTPUT"
    assert_eq "$(cat "$SANDBOX/state/emulator.args")" "-avd mariner-dev-phone" "visible fallback without scrcpy"
    [ ! -f "$SANDBOX/state/scrcpy.log" ] || fail_test "scrcpy must not run when unavailable"
    pass_test "stopped AVD falls back to visible emulator without scrcpy"
}
test_running_headless_reattaches_preview_without_duplicates() {
    setup_sandbox
    write_configured_config mariner-dev-phone host
    mark_running_headless mariner-dev-phone

    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "running headless AVD should attach preview: $LAST_OUTPUT"
    [ ! -f "$SANDBOX/state/emulator.args" ] || fail_test "running emulator must not be restarted"
    assert_scrcpy_arg '^--serial=emulator-5554( |$)'
    assert_eq "$(wc -l < "$SANDBOX/state/scrcpy.log" | tr -d ' ')" 1 "one preview launch"

    stop_fake_scrcpy
    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "closed preview should be reattached: $LAST_OUTPUT"
    assert_eq "$(wc -l < "$SANDBOX/state/scrcpy.log" | tr -d ' ')" 2 "preview reattached after close"
    assert_contains "$SANDBOX/last-output" 'Attaching scrcpy preview to emulator-5554' "reattach message"

    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "existing preview should be reused: $LAST_OUTPUT"
    assert_eq "$(wc -l < "$SANDBOX/state/scrcpy.log" | tr -d ' ')" 2 "no duplicate preview window"
    assert_contains "$SANDBOX/last-output" 'Reusing scrcpy preview for emulator-5554' "reuse message"
    pass_test "running headless AVD reattaches a closed preview and never duplicates it"
}
test_external_serial_scrcpy_is_detected() {
    setup_sandbox
    write_configured_config mariner-dev-phone host
    mark_running_headless mariner-dev-phone
    printf '7777 /opt/scrcpy --serial=emulator-5554 --keyboard=uhid\n' > "$SANDBOX/state/extra.cmdline"

    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "external serial scrcpy should be reused: $LAST_OUTPUT"
    [ ! -f "$SANDBOX/state/scrcpy.log" ] || fail_test "must not duplicate externally started serial scrcpy"
    assert_contains "$SANDBOX/last-output" 'Reusing scrcpy preview for emulator-5554' "external reuse message"

    printf '7777 /opt/scrcpy --serial=emulator-5556 --keyboard=uhid\n' > "$SANDBOX/state/extra.cmdline"
    run_dev_wayland
    assert_eq "$LAST_STATUS" 0 "scrcpy for another serial should not block preview: $LAST_OUTPUT"
    [ -f "$SANDBOX/state/scrcpy.log" ] || fail_test "preview should launch when only another serial has scrcpy"
    assert_scrcpy_arg '^--serial=emulator-5554( |$)'
    pass_test "externally started serial-specific scrcpy is detected without duplicates"
}
test_running_headless_without_scrcpy_fails_clearly() {
    setup_sandbox
    write_configured_config mariner-dev-phone host
    mark_running_headless mariner-dev-phone
    rm "$SANDBOX/bin/scrcpy"

    run_dev_wayland
    [ "$LAST_STATUS" -ne 0 ] || fail_test "headless AVD without scrcpy should fail"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'headless' || fail_test "error should mention headless: $LAST_OUTPUT"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'scrcpy' || fail_test "error should mention scrcpy: $LAST_OUTPUT"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'emu kill' || fail_test "error should include stop command: $LAST_OUTPUT"
    assert_not_contains "$SANDBOX/state/adb.log" 'install|shell am start' "headless failure must not install or launch"
    pass_test "running headless AVD without scrcpy fails clearly"
}
test_scrcpy_startup_failure_fails_clearly() {
    setup_sandbox
    export FAKE_SCRCPY_FAIL=1
    run_dev_wayland
    unset FAKE_SCRCPY_FAIL || true
    [ "$LAST_STATUS" -ne 0 ] || fail_test "scrcpy startup failure should fail the launcher"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'scrcpy preview failed to start' || fail_test "error should explain scrcpy failed: $LAST_OUTPUT"
    printf '%s\n' "$LAST_OUTPUT" | grep -q 'simulated scrcpy failure' || fail_test "error should show private scrcpy log tail: $LAST_OUTPUT"
    assert_not_contains "$SANDBOX/state/adb.log" 'install|shell am start' "viewer failure must not report success"
    pass_test "scrcpy startup failure fails clearly instead of reporting false success"
}

# Each case owns a fake SDK and its own child processes. Keep cleanup local
# to the subshell, and reap every case even when an earlier one failed.
cases=(
    test_new_mobile_avd_is_configured_and_launches
    test_tv_target_configures_tv_avd
    test_existing_stopped_avd_is_repaired_and_data_preserved
    test_running_misconfigured_avd_requires_restart
    test_running_configured_avd_reused_without_edit
    test_gpu_mode_overrides
    test_wayland_scrcpy_cold_launch_is_headless
    test_wayland_scrcpy_from_local_bin
    test_wayland_without_scrcpy_falls_back_to_visible
    test_running_headless_reattaches_preview_without_duplicates
    test_external_serial_scrcpy_is_detected
    test_running_headless_without_scrcpy_fails_clearly
    test_scrcpy_startup_failure_fails_clearly
)
pids=()
for test_case in "${cases[@]}"; do
    (trap cleanup EXIT; "$test_case") &
    pids+=("$!")
done
failed=0
for pid in "${pids[@]}"; do
    wait "$pid" || failed=1
done
if [ "$failed" -ne 0 ]; then exit 1; fi
echo "dev-test: all dev launcher tests passed"
