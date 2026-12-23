#!/usr/bin/env bash
# One-command local Android dev launcher for Mariner.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

BOOT_TIMEOUT="${MARINER_DEV_BOOT_TIMEOUT:-240}"
PM_TIMEOUT="${MARINER_DEV_PM_TIMEOUT:-90}"

fail() {
    echo "dev: error: $*" >&2
    exit 1
}

usage() {
    cat <<'EOF'
Usage: ./scripts/dev.sh [mobile|tv|amazon]
       ./scripts/dev.sh --help

Build local debug source, start or reuse the dedicated dev emulator, install
over existing data, launch Mariner and show it on the desktop.

Targets:
  mobile   Phone/tablet debug build (default)
  tv       Android TV Google Play debug build
  amazon   Amazon debug build in the Android TV emulator (not Fire OS)

AVDs (created on first use from installed images):
  mariner-dev-phone  android-35 google_apis x86_64
  mariner-dev-tv     android-36 android-tv x86_64

The emulator is left running; the script never wipes data, uninstalls the app,
touches non-emulator devices or downloads SDK packages. On Linux Wayland with
scrcpy in PATH or ~/.local/bin, stopped AVDs start headless with host GPU,
-feature -Vulkan and an scrcpy preview using UHID keyboard input; running
headless AVDs reattach or reuse that preview without duplicates. Otherwise a
stopped AVD starts with its visible emulator window.

Stopped AVDs get hw.keyboard=yes, hw.keyboard.lid=no, hw.gpu.enabled=yes and
hw.gpu.mode=auto or host, preserving other settings and data. Running AVDs are
never edited; stop and rerun to apply settings.

SDK: sdk.dir in local.properties, then ANDROID_HOME, then ANDROID_SDK_ROOT.
Missing images print the exact sdkmanager command.

Environment:
  MARINER_DEV_BOOT_TIMEOUT   Boot timeout in seconds (default 240)
  MARINER_DEV_PM_TIMEOUT     Package manager timeout in seconds (default 90)
  MARINER_DEV_GPU_MODE       auto (default), host (Linux) or software
EOF
}

decimal_seconds() {
    case "$2" in
        ''|*[!0-9]*) fail "$1 must be a decimal number of seconds" ;;
    esac
    printf '%s\n' "$((10#$2))"
}

TARGET="${1:-mobile}"
if [ "$#" -gt 1 ]; then
    usage >&2
    fail "expected at most one target"
fi
case "$TARGET" in
    -h|--help) usage; exit 0 ;;
    mobile|tv|amazon) ;;
    *) usage >&2; fail "unknown target '$TARGET'" ;;
esac
BOOT_TIMEOUT="$(decimal_seconds MARINER_DEV_BOOT_TIMEOUT "$BOOT_TIMEOUT")"
PM_TIMEOUT="$(decimal_seconds MARINER_DEV_PM_TIMEOUT "$PM_TIMEOUT")"

resolve_gpu_mode() {
    case "${MARINER_DEV_GPU_MODE:-auto}" in
        auto) GPU_MODE="auto" ;;
        host)
            [ "$(uname -s)" = "Linux" ] || fail "MARINER_DEV_GPU_MODE=host is only supported on Linux; use auto or software"
            GPU_MODE="host"
            ;;
        software|swiftshader_indirect) GPU_MODE="swiftshader_indirect" ;;
        *) fail "MARINER_DEV_GPU_MODE must be auto, host or software" ;;
    esac
}
configure_target() {
    case "$TARGET" in
        mobile)
            GRADLE_TASK=":app-mobile:assembleDebug"
            APK="app-mobile/build/outputs/apk/debug/app-mobile-debug.apk"
            PACKAGE="blue.mariner.mariner"
            AVD_NAME="mariner-dev-phone"
            AVD_DEVICE="pixel_6"
            SYSTEM_IMAGE="system-images;android-35;google_apis;x86_64"
            IMAGE_DIR="system-images/android-35/google_apis/x86_64"
            ;;
        tv|amazon)
            if [ "$TARGET" = "tv" ]; then
                GRADLE_TASK=":app-tv:assemblePlaystoreDebug"
                APK="app-tv/build/outputs/apk/playstore/debug/app-tv-playstore-debug.apk"
            else
                GRADLE_TASK=":app-tv:assembleAmazonDebug"
                APK="app-tv/build/outputs/apk/amazon/debug/app-tv-amazon-debug.apk"
            fi
            PACKAGE="blue.mariner.mariner.tv"
            AVD_NAME="mariner-dev-tv"
            AVD_DEVICE="tv_1080p"
            SYSTEM_IMAGE="system-images;android-36;android-tv;x86_64"
            IMAGE_DIR="system-images/android-36/android-tv/x86_64"
            ;;
    esac
    COMPONENT="$PACKAGE/$PACKAGE.MainActivity"
}
resolve_sdk() {
    local sdk="" source=""
    if [ -f "$ROOT/local.properties" ]; then
        sdk="$(sed -n 's/^[[:space:]]*sdk\.dir[[:space:]]*=[[:space:]]*//p' "$ROOT/local.properties" | tail -n 1 | tr -d '\r')"
        sdk="${sdk%"${sdk##*[![:space:]]}"}"
        [ -n "$sdk" ] && source="$ROOT/local.properties"
    fi
    if [ -z "$sdk" ] && [ -n "${ANDROID_HOME:-}" ]; then sdk="$ANDROID_HOME"; source="ANDROID_HOME"; fi
    if [ -z "$sdk" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then sdk="$ANDROID_SDK_ROOT"; source="ANDROID_SDK_ROOT"; fi
    [ -n "$sdk" ] || fail "Android SDK not found; set ANDROID_HOME, ANDROID_SDK_ROOT or sdk.dir in local.properties"
    case "$sdk" in
        "~") sdk="$HOME" ;;
        "~/"*) sdk="$HOME/${sdk#\~/}" ;;
        /*) ;;
        *) sdk="$ROOT/$sdk" ;;
    esac
    [ -d "$sdk" ] || fail "Android SDK from $source does not exist: $sdk"
    SDK="$sdk"
}
resolve_tools() {
    ADB="$SDK/platform-tools/adb"
    EMULATOR="$SDK/emulator/emulator"
    [ -x "$ADB" ] || fail "adb not found at $ADB; install Android SDK platform-tools"
    [ -x "$EMULATOR" ] || fail "emulator not found at $EMULATOR; install the Android SDK emulator package"
    AVDMANAGER=""
    for candidate in "$SDK/cmdline-tools/latest/bin/avdmanager" "$SDK"/cmdline-tools/*/bin/avdmanager "$SDK/tools/bin/avdmanager"; do
        [ -x "$candidate" ] && { AVDMANAGER="$candidate"; break; }
    done
    [ -n "$AVDMANAGER" ] || fail "avdmanager not found in $SDK/cmdline-tools; install Android SDK command-line tools"
}
resolve_scrcpy() {
    SCRCPY="$(command -v scrcpy 2>/dev/null || true)"
    if [ -z "$SCRCPY" ] && [ -x "${HOME:-}/.local/bin/scrcpy" ]; then
        SCRCPY="${HOME}/.local/bin/scrcpy"
    fi
    if [ -n "$SCRCPY" ] && [ ! -x "$SCRCPY" ]; then SCRCPY=""; fi
}
is_linux_wayland() {
    [ "$(uname -s)" = "Linux" ] || return 1
    [ "${XDG_SESSION_TYPE:-}" = "wayland" ] || [ -n "${WAYLAND_DISPLAY:-}" ]
}
require_system_image() {
    [ -d "$SDK/$IMAGE_DIR" ] || {
        local sdkmanager="$SDK/cmdline-tools/latest/bin/sdkmanager"
        [ -x "$sdkmanager" ] || sdkmanager="sdkmanager"
        fail "system image '$SYSTEM_IMAGE' is not installed; install it explicitly with: $sdkmanager '$SYSTEM_IMAGE'"
    }
}
build_app() {
    [ -x "$ROOT/gradlew" ] || fail "Gradle wrapper is missing or not executable: $ROOT/gradlew"
    echo "Building $TARGET ($GRADLE_TASK)..."
    "$ROOT/gradlew" "$GRADLE_TASK" || fail "Gradle build failed for $GRADLE_TASK"
    [ -f "$ROOT/$APK" ] || fail "Debug APK not found after build: $APK"
}
avd_exists() {
    "$AVDMANAGER" list avd -c 2>/dev/null | tr -d '\r' | grep -Fx "$AVD_NAME" >/dev/null
}
ensure_avd() {
    avd_exists && return 0
    echo "Creating persistent dev AVD '$AVD_NAME' from $SYSTEM_IMAGE..."
    printf 'no\n' | "$AVDMANAGER" create avd --name "$AVD_NAME" --package "$SYSTEM_IMAGE" --device "$AVD_DEVICE" \
        || fail "Could not create dev AVD '$AVD_NAME'; check the system image and avdmanager output above"
}
avd_config_path() {
    local base="${ANDROID_AVD_HOME:-}"
    if [ -z "$base" ] && [ -n "${ANDROID_USER_HOME:-}" ]; then base="$ANDROID_USER_HOME/avd"; fi
    if [ -z "$base" ] && [ -n "${ANDROID_EMULATOR_HOME:-}" ]; then base="$ANDROID_EMULATOR_HOME/avd"; fi
    if [ -z "$base" ] && [ -n "${ANDROID_SDK_HOME:-}" ]; then base="$ANDROID_SDK_HOME/.android/avd"; fi
    printf '%s/%s.avd/config.ini\n' "${base:-$HOME/.android/avd}" "$AVD_NAME"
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
avd_config_matches() {
    local config="$1" mode
    [ "$(config_value "$config" hw.keyboard)" = yes ] || return 1
    [ "$(config_value "$config" hw.keyboard.lid)" = no ] || return 1
    [ "$(config_value "$config" hw.gpu.enabled)" = yes ] || return 1
    mode="$(config_value "$config" hw.gpu.mode)"
    if [ "$GPU_MODE" = auto ]; then
        [ "$mode" = auto ] || [ "$mode" = host ]
    else
        [ "$mode" = "$GPU_MODE" ]
    fi
}
write_avd_config() {
    local config="$1" tmp
    tmp="$(mktemp "$(dirname "$config")/.config.ini.XXXXXX")" || fail "Could not create a temporary config for dev AVD '$AVD_NAME'"
    cp -p "$config" "$tmp" || { rm -f "$tmp"; fail "Could not prepare dev AVD config '$config'"; }
    awk -v gpu="$GPU_MODE" '
        BEGIN {
            want["hw.keyboard"] = "yes"; want["hw.keyboard.lid"] = "no"
            want["hw.gpu.enabled"] = "yes"; want["hw.gpu.mode"] = gpu
        }
        function set(k) { if (!seen[k]++) print k "=" want[k] }
        /^[[:space:]]*#/ { print; next }
        {
            raw = $0; line = raw; sub(/\r$/, "", line); pos = index(line, "=")
            if (pos == 0) { print raw; next }
            k = substr(line, 1, pos - 1); gsub(/^[[:space:]]+|[[:space:]]+$/, "", k)
            if (k in want) { set(k); next }
            print raw
        }
        END {
            set("hw.keyboard"); set("hw.keyboard.lid")
            set("hw.gpu.enabled"); set("hw.gpu.mode")
        }
    ' "$config" > "$tmp" || { rm -f "$tmp"; fail "Could not update dev AVD config '$config'"; }
    if cmp -s "$config" "$tmp"; then rm -f "$tmp"; return 0; fi
    mv "$tmp" "$config" || { rm -f "$tmp"; fail "Could not replace dev AVD config '$config'"; }
}
ensure_avd_config() {
    local config running_serial
    config="$(avd_config_path)"
    if running_serial="$(avd_running_serial)"; then
        if [ ! -f "$config" ] || ! avd_config_matches "$config"; then
            fail "Running dev AVD '$AVD_NAME' ($running_serial) still has outdated keyboard or GPU settings, and the launcher never edits a running AVD. Stop it with '$ADB -s $running_serial emu kill' (or close the emulator window), then rerun './scripts/dev.sh $TARGET'. App data is preserved when the stopped AVD is repaired."
        fi
        return 0
    fi
    [ -f "$config" ] || fail "Dev AVD '$AVD_NAME' config not found at $config"
    if ! avd_config_matches "$config"; then
        echo "Updating dev AVD '$AVD_NAME' settings (hardware keyboard, GPU $GPU_MODE)..."
        write_avd_config "$config"
    fi
}
adb_emulator_serials() {
    "$ADB" devices 2>/dev/null | tr -d '\r' | awk 'NR > 1 && $1 ~ /^emulator-/ { print $1 }'
}
avd_running_serial() {
    local serial name
    while IFS= read -r serial; do
        [ -n "$serial" ] || continue
        name="$("$ADB" -s "$serial" emu avd name 2>/dev/null | tr -d '\r' | sed -n '1p' || true)"
        if [ "$name" = "$AVD_NAME" ]; then
            printf '%s\n' "$serial"
            return 0
        fi
    done < <(adb_emulator_serials)
    return 1
}
assert_emulator_identity() {
    local name
    name="$("$ADB" -s "$SERIAL" emu avd name 2>/dev/null | tr -d '\r' | sed -n '1p' || true)"
    if [ "$name" != "$AVD_NAME" ]; then
        fail "Emulator $SERIAL is no longer '$AVD_NAME'; refusing to install or launch"
    fi
}
emulator_is_headless() {
    ps -ww -eo args= 2>/dev/null | awk -v avd="$AVD_NAME" '
        {
            has_avd = 0
            for (i = 1; i < NF; i++)
                if (($i == "-avd" || $i == "--avd") && $(i + 1) == avd) has_avd = 1
            if (!has_avd) next
            for (i = 1; i <= NF; i++)
                if ($i == "-no-window" || $i == "--no-window") found = 1
        }
        END { exit found ? 0 : 1 }
    '
}
scrcpy_preview_pid() {
    ps -ww -eo pid=,args= 2>/dev/null | awk -v serial="$1" '
        {
            cmd = $2; sub(/^.*\//, "", cmd)
            if (cmd != "scrcpy") next
            for (i = 2; i <= NF; i++) {
                if (($i == "-s" || $i == "--serial") && $(i + 1) == serial) found = $1
                if ($i == "--serial=" serial) found = $1
            }
        }
        END { if (found) print found }
    '
}
ensure_emulator() {
    if SERIAL="$(avd_running_serial)"; then
        echo "Reusing running emulator $SERIAL ($AVD_NAME)"
        EMULATOR_PID=""
        if emulator_is_headless; then HEADLESS=1; else HEADLESS=0; fi
        return 0
    fi
    local -a args=(-avd "$AVD_NAME")
    if [ "$PREFER_HEADLESS" = 1 ]; then
        HEADLESS=1
        local gpu="host"
        [ "$GPU_MODE" = swiftshader_indirect ] && gpu="swiftshader_indirect"
        args+=(-no-window -gpu "$gpu" -feature -Vulkan)
        echo "Starting headless emulator '$AVD_NAME' with scrcpy preview..."
    else
        HEADLESS=0
        echo "Starting emulator '$AVD_NAME'..."
    fi
    EMULATOR_LOG="$(mktemp "${TMPDIR:-/tmp}/mariner-dev-$AVD_NAME.XXXXXX")" || fail "Could not create a private emulator log"
    chmod 600 "$EMULATOR_LOG" 2>/dev/null || true
    nohup "$EMULATOR" "${args[@]}" >"$EMULATOR_LOG" 2>&1 </dev/null &
    EMULATOR_PID=$!
    disown "$EMULATOR_PID" 2>/dev/null || true
    local deadline=$((SECONDS + BOOT_TIMEOUT))
    while :; do
        if SERIAL="$(avd_running_serial)"; then return 0; fi
        if ! kill -0 "$EMULATOR_PID" 2>/dev/null; then
            tail -n 30 "$EMULATOR_LOG" >&2 2>/dev/null || true
            fail "Emulator exited before '$AVD_NAME' appeared in adb; log: $EMULATOR_LOG"
        fi
        if (( SECONDS >= deadline )); then
            tail -n 30 "$EMULATOR_LOG" >&2 2>/dev/null || true
            fail "Timed out after ${BOOT_TIMEOUT}s waiting for '$AVD_NAME' to appear in adb; log: $EMULATOR_LOG"
        fi
        sleep 1
    done
}
wait_for_boot() {
    local deadline=$((SECONDS + BOOT_TIMEOUT)) state boot
    while :; do
        if [ -n "$EMULATOR_PID" ] && ! kill -0 "$EMULATOR_PID" 2>/dev/null; then
            fail "Emulator for '$AVD_NAME' stopped while booting; log: $EMULATOR_LOG"
        fi
        state="$("$ADB" -s "$SERIAL" get-state 2>/dev/null || true)"
        boot="$("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r[:space:]' || true)"
        [ "$state" = device ] && [ "$boot" = 1 ] && return 0
        (( SECONDS >= deadline )) && fail "Timed out after ${BOOT_TIMEOUT}s waiting for emulator $SERIAL ($AVD_NAME) to boot"
        sleep 1
    done
}
wait_for_package_manager() {
    local deadline=$((SECONDS + PM_TIMEOUT)) path
    while :; do
        path="$("$ADB" -s "$SERIAL" shell pm path android 2>/dev/null | tr -d '\r' || true)"
        printf '%s\n' "$path" | grep -Eq '^package:/' && return 0
        (( SECONDS >= deadline )) && fail "Timed out after ${PM_TIMEOUT}s waiting for package manager on emulator $SERIAL ($AVD_NAME)"
        sleep 1
    done
}
ensure_preview() {
    [ "$HEADLESS" = 1 ] || return 0
    if [ -n "$(scrcpy_preview_pid "$SERIAL" || true)" ]; then
        echo "Reusing scrcpy preview for $SERIAL"
        return 0
    fi
    [ -n "$SCRCPY" ] || fail "Emulator $SERIAL ($AVD_NAME) is headless and scrcpy is not available; install scrcpy or stop it with '$ADB -s $SERIAL emu kill' and rerun for a visible window"
    SCRCPY_LOG="$(mktemp "${TMPDIR:-/tmp}/mariner-dev-scrcpy-$AVD_NAME.XXXXXX")" || fail "Could not create a private scrcpy log"
    chmod 600 "$SCRCPY_LOG" 2>/dev/null || true
    echo "Attaching scrcpy preview to $SERIAL..."
    nohup "$SCRCPY" "--serial=$SERIAL" --keyboard=uhid --no-clipboard-autosync \
        --hwdec=disabled --max-size=1280 "--window-title=Mariner $TARGET ($AVD_NAME)" \
        >"$SCRCPY_LOG" 2>&1 </dev/null &
    local pid=$!
    disown "$pid" 2>/dev/null || true
    sleep 1
    if ! kill -0 "$pid" 2>/dev/null || [ -z "$(scrcpy_preview_pid "$SERIAL" || true)" ]; then
        tail -n 30 "$SCRCPY_LOG" >&2 2>/dev/null || true
        fail "scrcpy preview failed to start for emulator $SERIAL; emulator left running; log: $SCRCPY_LOG"
    fi
    echo "scrcpy preview attached to $SERIAL."
}
install_and_launch() {
    local output
    assert_emulator_identity
    echo "Installing $APK on $SERIAL..."
    if ! output="$("$ADB" -s "$SERIAL" install -r "$ROOT/$APK" 2>&1)"; then
        printf '%s\n' "$output" >&2
        fail "Could not install $APK on emulator $SERIAL; emulator left running"
    fi
    printf '%s\n' "$output"
    if printf '%s\n' "$output" | grep -E '^Failure' >/dev/null; then
        fail "Could not install $APK on emulator $SERIAL; emulator left running"
    fi
    assert_emulator_identity
    echo "Launching $COMPONENT on $SERIAL..."
    if ! output="$("$ADB" -s "$SERIAL" shell am start -W -n "$COMPONENT" 2>&1)"; then
        printf '%s\n' "$output" >&2
        fail "Could not launch $COMPONENT on emulator $SERIAL; emulator left running"
    fi
    printf '%s\n' "$output"
    if ! printf '%s\n' "$output" | tr -d '\r' | grep -Eq '^Status:[[:space:]]*ok[[:space:]]*$'; then
        fail "Could not launch $COMPONENT on emulator $SERIAL: am start -W did not report 'Status: ok'; emulator left running"
    fi
}

resolve_sdk
configure_target
resolve_gpu_mode
resolve_tools
resolve_scrcpy
PREFER_HEADLESS=0
if is_linux_wayland && [ -n "$SCRCPY" ]; then PREFER_HEADLESS=1; fi
require_system_image
ensure_avd
ensure_avd_config
build_app
ensure_emulator
wait_for_boot
wait_for_package_manager
ensure_preview
install_and_launch
if [ "$HEADLESS" = 1 ]; then
    echo "Mariner $TARGET is running on $SERIAL ($AVD_NAME) with scrcpy preview; emulator left running."
else
    echo "Mariner $TARGET is running on $SERIAL ($AVD_NAME); emulator left running."
fi
