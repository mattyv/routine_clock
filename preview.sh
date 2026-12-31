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

run_variant() {
    local variant="$1"
    tablet install -r "build/outputs/apk/$variant/RoutineClock-$variant.apk"
    tablet shell am start -W -S -n clock.probe/.ProbeActivity
    tablet shell uiautomator dump /data/local/tmp/clock.xml
    tablet exec-out cat /data/local/tmp/clock.xml > "build/$variant.xml"
    tablet exec-out screencap -p > "build/$variant.png"
    grep -Fq 'text="44 checks passed"' "build/$variant.xml"
    echo "$variant: 44 checks passed"
}

show_reference() {
    tablet install -r build/outputs/apk/debug/RoutineClock-debug.apk
    tablet shell am start -W -S -n clock.probe/.ReferenceActivity
    tablet shell uiautomator dump /data/local/tmp/reference.xml
    tablet exec-out cat /data/local/tmp/reference.xml > build/reference.xml
    grep -Fq 'content-desc="7:10, Get dressed, 15, minutes left, Next Breakfast"' build/reference.xml
    tablet exec-out screencap -p > build/reference.png
    echo "B4 preview ready"
}

./check.sh
start_tablet
run_variant debug
run_variant release
show_reference
