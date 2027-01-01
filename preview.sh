#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
avd=RoutineClockTablet
port=5580
serial="emulator-$port"

tablet() {
    adb -s "$serial" "$@"
}

start_tablet() {
    if ! tablet get-state >/dev/null 2>&1; then
        local options=(-no-audio -no-boot-anim)
        if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
            options+=(-no-window -gpu swiftshader_indirect -no-snapshot)
        fi
        nohup emulator -avd "$avd" -port "$port" "${options[@]}" > build/emulator.log 2>&1 < /dev/null &
        local emulator_pid=$!
    fi
    for attempt in {1..120}; do
        if [[ "$(tablet shell getprop sys.boot_completed 2>/dev/null || true)" == 1 ]]; then
            tablet emu avd name | tr -d '\r' | grep -Fx "$avd" || { echo "Unexpected emulator on $port" >&2; exit 1; }
            return
        fi
        if [[ -n "${emulator_pid:-}" ]] && ! kill -0 "$emulator_pid" 2>/dev/null; then
            tail -30 build/emulator.log >&2
            exit 1
        fi
        sleep 1
    done
    echo "Emulator startup timed out. Check build/emulator.log" >&2
    exit 1
}

# Cold launches can briefly expose no accessibility root on the CI emulator.
wait_for_screen() {
    local name="$1" expected="$2" attempt
    local remote="/data/local/tmp/routine-clock-$name.xml" output="build/$name.xml"
    for attempt in {1..8}; do
        if tablet shell rm -f "$remote" &&
            tablet shell uiautomator dump "$remote" &&
            tablet exec-out cat "$remote" > "$output" &&
            grep -Fq "$expected" "$output"; then
            return 0
        fi
        sleep 2
    done
    echo "Timed out waiting for $name to show $expected" >&2
    tablet shell dumpsys window | grep mCurrentFocus >&2 || true
    return 1
}

install_variant() {
    local variant="$1"
    local apk="build/outputs/apk/$variant/RoutineClock-$variant.apk"
    if tablet install -r "$apk"; then
        return 0
    fi
    echo "Retrying $variant install without streaming" >&2
    start_tablet
    tablet install --no-streaming -r "$apk"
}

run_variant() {
    local variant="$1"
    install_variant "$variant"
    tablet shell am start -W -S -n clock.probe/.ProbeActivity
    wait_for_screen "$variant" 'text="58 checks passed"'
    tablet exec-out screencap -p > "build/$variant.png"
    echo "$variant: 58 checks passed"
}

show_reference() {
    install_variant debug
    if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
        # Keep first-use Android navigation tips off the disposable runner's preview.
        tablet shell settings put secure immersive_mode_confirmations confirmed
    fi
    local version_name version_code
    version_name=$(sed -n "s/.*versionName = '\([^']*\)'.*/\1/p" build.gradle)
    version_code=$(sed -n 's/.*versionCode = //p' build.gradle)
    tablet shell am start -W -S -n clock.probe/.ReferenceActivity --ez parent true
    wait_for_screen parent 'text="Parent controls"'
    wait_for_screen version "Version $version_name · Build $version_code"
    tablet shell am start -W -S -n clock.probe/.ReferenceActivity --ez finished true
    wait_for_screen finish 'content-desc="7:25, Breakfast, All done"'
    tablet exec-out screencap -p > build/finish.png
    tablet shell am start -W -S -n clock.probe/.ReferenceActivity
    wait_for_screen reference 'content-desc="7:10, Get dressed, 15, minutes left, Next Breakfast"'
    tablet exec-out screencap -p > build/reference.png
    echo "B4 preview ready"
}

./check.sh
start_tablet
run_variant debug
run_variant release
show_reference
