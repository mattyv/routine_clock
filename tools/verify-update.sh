#!/usr/bin/env bash
# Compare the actual signed package against the last tablet build.
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export PATH="$JAVA_HOME/bin:${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools/36.0.0:$PATH"
apk="${1:?APK required}"
previous="${2:?previous version code required}"
signer=baa8553e6361934d7bcf067f6db05012acb46fe93b5a0c03226820b8b8ba09fb

certificate=$(apksigner verify --print-certs "$apk" | awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print $NF}')
[[ "$certificate" == "$signer" ]] || { echo "Unexpected tablet signing certificate" >&2; exit 1; }
info=$(aapt dump badging "$apk")
package=$(printf '%s\n' "$info" | grep '^package: ')
[[ "$package" == "package: name='clock.probe' "* && "$info" != *application-debuggable* ]] || { echo "Expected a release build of clock.probe" >&2; exit 1; }
code=$(cut -d "'" -f 4 <<< "$package")
[[ "$previous" =~ ^[0-9]+$ && "$code" =~ ^[0-9]+$ && "$code" -gt "$previous" ]] || { echo "Version code $code must exceed $previous" >&2; exit 1; }
echo "$code"
