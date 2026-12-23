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

Build, start (or reuse) a dedicated Android emulator, install over existing
data and launch Mariner.

Targets:
  mobile   Phone/tablet debug build (default)
  tv       Android TV Google Play debug build
  amazon   Amazon debug build in the Android TV emulator (not Fire OS)

Persistent dev AVDs are created on first use from installed system images:
  mariner-dev-phone  (android-35 google_apis x86_64)
  mariner-dev-tv     (android-36 android-tv x86_64)

The emulator window is left running when the script exits. The script never
wipes AVD data, uninstalls the app, touches non-emulator devices or downloads
SDK packages automatically.

New and existing stopped dev AVDs are configured with hardware keyboard input
(hw.keyboard=yes, hw.keyboard.lid=no), GPU enabled and an automatic or host GPU
mode. Other AVD settings and data are preserved. A running dev AVD is never
edited; stop it and rerun the script to apply updated settings.

SDK resolution: sdk.dir in local.properties, then ANDROID_HOME, then
ANDROID_SDK_ROOT. Missing images report the exact sdkmanager command to run.

Environment:
  MARINER_DEV_BOOT_TIMEOUT   Seconds allowed for emulator boot (default 240)
  MARINER_DEV_PM_TIMEOUT     Seconds allowed for package manager (default 90)
  MARINER_DEV_GPU_MODE       Dev AVD GPU mode: auto (default), host (Linux host
                             GPU) or software (SwiftShader)
EOF
}

TARGET="${1:-mobile}"
if [ "$#" -gt 1 ]; then
    usage >&2
    fail "expected at most one target"
fi
case "$TARGET" in
    -h|--help)
        usage
        exit 0
        ;;
    mobile|tv|amazon) ;;
    *)
        usage >&2
        fail "unknown target '$TARGET'"
        ;;
esac
case "$BOOT_TIMEOUT" in
    ''|*[!0-9]*) fail "MARINER_DEV_BOOT_TIMEOUT must be a decimal number of seconds" ;;
esac
case "$PM_TIMEOUT" in
    ''|*[!0-9]*) fail "MARINER_DEV_PM_TIMEOUT must be a decimal number of seconds" ;;
esac
BOOT_TIMEOUT=$((10#$BOOT_TIMEOUT))
PM_TIMEOUT=$((10#$PM_TIMEOUT))

resolve_gpu_mode() {
    local requested="${MARINER_DEV_GPU_MODE:-auto}"
    case "$requested" in
        auto)
            GPU_MODE="auto"
            ;;
        host)
            [ "$(uname -s)" = "Linux" ] || fail "MARINER_DEV_GPU_MODE=host is only supported on Linux; use auto or software"
            GPU_MODE="host"
            ;;
        software|swiftshader_indirect)
            GPU_MODE="swiftshader_indirect"
            ;;
        *)
            fail "MARINER_DEV_GPU_MODE must be auto, host or software"
            ;;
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
    if [ -z "$sdk" ] && [ -n "${ANDROID_HOME:-}" ]; then
        sdk="$ANDROID_HOME"
        source="ANDROID_HOME"
    fi
    if [ -z "$sdk" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
        sdk="$ANDROID_SDK_ROOT"
        source="ANDROID_SDK_ROOT"
    fi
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
    for candidate in \
        "$SDK/cmdline-tools/latest/bin/avdmanager" \
        "$SDK"/cmdline-tools/*/bin/avdmanager \
        "$SDK/tools/bin/avdmanager"; do
        if [ -x "$candidate" ]; then
            AVDMANAGER="$candidate"
            break
        fi
    done
    [ -n "$AVDMANAGER" ] || fail "avdmanager not found in $SDK/cmdline-tools; install Android SDK command-line tools"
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
    if ! "$ROOT/gradlew" "$GRADLE_TASK"; then
        fail "Gradle build failed for $GRADLE_TASK"
    fi
    [ -f "$ROOT/$APK" ] || fail "Debug APK not found after build: $APK"
}

avd_exists() {
    "$AVDMANAGER" list avd -c 2>/dev/null | tr -d '\r' | grep -Fx "$AVD_NAME" >/dev/null
}

ensure_avd() {
    if avd_exists; then
        return 0
    fi
    echo "Creating persistent dev AVD '$AVD_NAME' from $SYSTEM_IMAGE..."
    if ! printf 'no\n' | "$AVDMANAGER" create avd --name "$AVD_NAME" --package "$SYSTEM_IMAGE" --device "$AVD_DEVICE"; then
        fail "Could not create dev AVD '$AVD_NAME'; check the system image and avdmanager output above"
    fi
}

avd_config_path() {
    local avd_home
    if [ -n "${ANDROID_AVD_HOME:-}" ]; then
        avd_home="$ANDROID_AVD_HOME"
    elif [ -n "${ANDROID_USER_HOME:-}" ]; then
        avd_home="$ANDROID_USER_HOME/avd"
    elif [ -n "${ANDROID_EMULATOR_HOME:-}" ]; then
        avd_home="$ANDROID_EMULATOR_HOME/avd"
    elif [ -n "${ANDROID_SDK_HOME:-}" ]; then
        avd_home="$ANDROID_SDK_HOME/.android/avd"
    else
        avd_home="$HOME/.android/avd"
    fi
    printf '%s/%s.avd/config.ini\n' "$avd_home" "$AVD_NAME"
}

config_value() {
    local config="$1" key="$2"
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
    ' "$config"
}

avd_config_matches() {
    local config="$1" mode
    [ "$(config_value "$config" hw.keyboard)" = "yes" ] || return 1
    [ "$(config_value "$config" hw.keyboard.lid)" = "no" ] || return 1
    [ "$(config_value "$config" hw.gpu.enabled)" = "yes" ] || return 1
    mode="$(config_value "$config" hw.gpu.mode)"
    if [ "$GPU_MODE" = "auto" ]; then
        case "$mode" in
            auto|host) return 0 ;;
            *) return 1 ;;
        esac
    fi
    [ "$mode" = "$GPU_MODE" ]
}

write_avd_config() {
    local config="$1" tmp
    tmp="$(mktemp "$(dirname "$config")/.config.ini.XXXXXX")" || fail "Could not create a temporary config for dev AVD '$AVD_NAME'"
    if ! cp -p "$config" "$tmp"; then
        rm -f "$tmp"
        fail "Could not prepare dev AVD config '$config'"
    fi
    if ! awk -v gpu_mode="$GPU_MODE" '
        function emit(key, value) { print key "=" value }
        {
            raw = $0
            line = raw
            sub(/\r$/, "", line)
            if (line ~ /^[[:space:]]*#/) {
                print raw
                next
            }
            pos = index(line, "=")
            if (pos == 0) {
                print raw
                next
            }
            name = substr(line, 1, pos - 1)
            gsub(/^[[:space:]]+|[[:space:]]+$/, "", name)
            if (name == "hw.keyboard") {
                if (!seen["hw.keyboard"]++) emit("hw.keyboard", "yes")
                next
            }
            if (name == "hw.keyboard.lid") {
                if (!seen["hw.keyboard.lid"]++) emit("hw.keyboard.lid", "no")
                next
            }
            if (name == "hw.gpu.enabled") {
                if (!seen["hw.gpu.enabled"]++) emit("hw.gpu.enabled", "yes")
                next
            }
            if (name == "hw.gpu.mode") {
                if (!seen["hw.gpu.mode"]++) emit("hw.gpu.mode", gpu_mode)
                next
            }
            print raw
        }
        END {
            if (!seen["hw.keyboard"]) emit("hw.keyboard", "yes")
            if (!seen["hw.keyboard.lid"]) emit("hw.keyboard.lid", "no")
            if (!seen["hw.gpu.enabled"]) emit("hw.gpu.enabled", "yes")
            if (!seen["hw.gpu.mode"]) emit("hw.gpu.mode", gpu_mode)
        }
    ' "$config" > "$tmp"; then
        rm -f "$tmp"
        fail "Could not update dev AVD config '$config'"
    fi
    if cmp -s "$config" "$tmp"; then
        rm -f "$tmp"
        return 0
    fi
    if ! mv "$tmp" "$config"; then
        rm -f "$tmp"
        fail "Could not replace dev AVD config '$config'"
    fi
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

ensure_emulator() {
    if SERIAL="$(avd_running_serial)"; then
        echo "Reusing running emulator $SERIAL ($AVD_NAME)"
        EMULATOR_PID=""
        return 0
    fi
    EMULATOR_LOG="$(mktemp "${TMPDIR:-/tmp}/mariner-dev-$AVD_NAME.XXXXXX")" || fail "Could not create a private emulator log"
    echo "Starting emulator '$AVD_NAME'..."
    nohup "$EMULATOR" -avd "$AVD_NAME" >"$EMULATOR_LOG" 2>&1 </dev/null &
    EMULATOR_PID=$!
    disown "$EMULATOR_PID" 2>/dev/null || true
    local deadline=$((SECONDS + BOOT_TIMEOUT))
    while :; do
        if SERIAL="$(avd_running_serial)"; then
            return 0
        fi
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
        if [ "$state" = "device" ] && [ "$boot" = "1" ]; then
            return 0
        fi
        if (( SECONDS >= deadline )); then
            fail "Timed out after ${BOOT_TIMEOUT}s waiting for emulator $SERIAL ($AVD_NAME) to boot"
        fi
        sleep 1
    done
}

wait_for_package_manager() {
    local deadline=$((SECONDS + PM_TIMEOUT)) path
    while :; do
        path="$("$ADB" -s "$SERIAL" shell pm path android 2>/dev/null | tr -d '\r' || true)"
        if printf '%s\n' "$path" | grep -Eq '^package:/'; then
            return 0
        fi
        if (( SECONDS >= deadline )); then
            fail "Timed out after ${PM_TIMEOUT}s waiting for package manager on emulator $SERIAL ($AVD_NAME)"
        fi
        sleep 1
    done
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
require_system_image
ensure_avd
ensure_avd_config
build_app
ensure_emulator
wait_for_boot
wait_for_package_manager
install_and_launch
echo "Mariner $TARGET is running on $SERIAL ($AVD_NAME); emulator left running."
