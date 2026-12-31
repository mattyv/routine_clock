#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
nas="${NAS_ROOT:-../nas-search-mcp}"
dafny="${DAFNY:-$nas/.tools/dafny/dafny}"
runtime="$(dirname "$dafny")/DafnyRuntime.jar"
source_file="$nas/core/RoutineClock.dfy"

verify_inputs() {
  "$dafny" --version | grep '^4\.11\.0+'
  echo "8230d5e566e41c0b131025538b56e32546c70cd7f45aeb4306d65ed3234cae08  $source_file" | shasum -a 256 -c -
  case "$(uname -s)" in
    Darwin) digest=9a614f7227cbe750b5327ac64aabc0b48fd06723fbb5e9199fe40301f23542ea ;;
    Linux) digest=d45b08b29e5699642aa85fd20f263c0af85dd121045ee374149d2a26c86665f0 ;;
    *) echo "Unsupported Dafny runtime" >&2; exit 1 ;;
  esac
  echo "$digest  $runtime" | shasum -a 256 -c -
}

package_rules() {
  mkdir -p build/rules build/fixtures
  "$dafny" translate java "$source_file" --output build/clock
  javac --release 17 -cp "$runtime" -d build/classes-clock build/clock-java/RoutineClock/*.java
  jar cf build/rules/clock.jar -C build/classes-clock RoutineClock
  cp "$runtime" build/rules/
  cp "$nas/internal/policy/testdata/clock.txt" build/fixtures/
  cp "$nas/internal/policy/testdata/commands.txt" build/fixtures/
  cp "$nas/internal/policy/testdata/lifecycle.txt" build/fixtures/
  cp "$nas/internal/policy/testdata/cache_time.txt" build/fixtures/
  cp "$nas/internal/policy/testdata/slots.txt" build/fixtures/
  cp "$nas/internal/policy/testdata/offline.txt" build/fixtures/
}

verify_inputs
package_rules
