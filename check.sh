#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
nas="${NAS_ROOT:-../nas-search-mcp}"
(cd "$nas" && go test -count=1 -tags sqlite_fts5 ./internal/policy -run "TestClock|TestResolveSchedule")
./gradlew "$@" testDebugUnitTest assembleDebug assembleRelease
