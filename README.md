# Routine Clock for Android

The launcher opens a local tablet clock. Tap the idle black screen to see the time for 15 seconds. Hold for three seconds to set a parent PIN on first use or unlock the controls thereafter. Set the PIN before giving the tablet to a child. Sound defaults to off.

Use a preset, custom duration, fixed end time or untimed activity. Starting another activity requires a choice to keep, replace or queue. Durations support pause and extension. A fixed end time stays fixed. Parent settings include brightness, quiet hours, PIN changes and exit. Data stays on this tablet. The NAS supplies build-time rules only.

## Preview on this Mac

Run `./preview.sh` from this directory. It builds and tests debug and R8-minified release on RoutineClockTablet at port 5580. It then reinstalls debug and leaves a static B4 reference at 7:10 with dressing followed by cereal. Screenshots go to `build/debug.png`, `build/release.png` and `build/reference.png`. Both variants use the local debug key for testing.

For the interactive version, launch Routine Clock from the emulator or run `adb -s emulator-5580 shell am start -S -W -n clock.probe/.ClockActivity`.

Run `./check.sh clean` to rebuild without launching Android. For Android Studio, open this directory and select RoutineClockTablet. Gradle verifies the pinned inputs and generates the Java library before compilation.

## Setup on another Apple Silicon Mac

Use Android Studio's bundled JDK, Android SDK platform 36, build tools 36.0.0, platform tools, the emulator and Go 1.25 or later. The wrapper pins Gradle 9.6.0 with Android Gradle Plugin 9.5.3. With Android command line tools on PATH and ANDROID_HOME set to the SDK directory, create the preview device once.

```sh
sdkmanager --sdk_root="$ANDROID_HOME" "emulator" "system-images;android-35;default;arm64-v8a"
"$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd -n RoutineClockTablet -k "system-images;android-35;default;arm64-v8a" -d medium_tablet
```

Keep the matching nas-search-mcp checkout beside this folder or set NAS_ROOT. It supplies the source, generated Go, shared examples and Dafny 4.11.0 with its matching Java runtime in .tools/dafny. To use another copy of that distribution, set DAFNY to its executable. After changing shared rules, run `scripts/build-core.sh` in the NAS checkout, review the changes and update the source checksum in package-rules.sh.

## Milestone one evidence

| Check | First result | Latest local result |
| --- | --- | --- |
| NAS `.tools/dafny/dafny verify core/RoutineClock.dfy` | Three failed postconditions with zero time, zero minutes and unconditional permission | Four verified, zero errors |
| NAS `scripts/build-core.sh` | Integration after proof | Core verification and executable examples passed |
| `./check.sh clean` | Clean Gradle compilation initially lacked both JARs | Gradle generates the library and copies the runtime. Go and Kotlin passed nine identical examples |
| `./gradlew testDebugUnitTest` | Report expected 15 min and received empty text | Countdown and confirmation labels passed |

The examples inject timestamps, running state, confirmation and revisions. No fake scheduler or external services are involved. The proof covers remaining time, rounding and permission to start. The adapters, Android runtime, display and eventual transactional revision check remain outside it.

**Physical device verified.** On 31 December 2026 the Galaxy Tab S6 (SM-T865, Android 12, API 32) ran both variants from 3a6e857. Both cold launches succeeded. UI Automator reported nine checks passed in each build and the app text matched byte for byte. This completes the milestone-one integration check. The test app uses fixed examples. Live countdown, kiosk and reboot checks remain for later milestones.

To repeat, enable USB debugging and authorize the Mac. Confirm the Tab S6 serial with `adb devices -l`. For each APK under build/outputs/apk, run `adb -s SERIAL install -r APK_PATH` then `adb -s SERIAL shell am start -W -S -n clock.probe/.ProbeActivity`. Verify the current check count on each build.

**Emulator verified.** On Android 15 (API 35, ARM64, 2560 × 1600), the first preview script rejected the correct emulator because its name ended with a carriage return. After normalizing that line ending, `./preview.sh` launched debug and minified release. Both reported nine passes through Android UI Automator and produced byte-identical screenshots. The emulator does not validate Samsung firmware, kiosk mode or reboot behaviour.

## GitHub Actions

Pushes to main, pull requests and manual runs verify the pinned NAS revision, regenerate Go and check for changes. The workflow runs the same local preview checks on a headless Linux x86_64 Android 15 tablet. When updating the NAS dependency, update the checkout revision in .github/workflows/clock.yml alongside any changed rule digest.

The original macOS runtime pin correctly rejected the Linux JAR. The Linux digest comes from the checksum-verified Ubuntu Dafny 4.11.0 release. Each platform checks its own runtime before compilation.

## Milestone two evidence

The milestone two probe ran 30 shared examples, including 21 start and extension commands. Each command compares the complete timer, revision, applied IDs, status and offer with the expected result, then repeats the command to check that the state stays the same.

| Requirement | Evidence |
| --- | --- |
| Preserve essential preparation and the next deadline | Requesting ten extra minutes with five available offers five without applying anything. A separate request for five succeeds. The fixtures also check zero room, one millisecond, invalid durations, expiry and integer limits. |
| Protect a running departure | Unconfirmed playtime leaves the timer intact. A fresh confirmation changes it once. A stale choice cannot change it. |
| Reject replay | An older command ID still has no effect after another command. Two malformed histories initially advanced the timer and now return invalid. |
| Resolve exceptions only where active | The NAS verifies positive non-overlapping segments, precedence, isolation, termination and unique selection. Go tests cover all seven levels and resumption at the original deadline. Same-priority overlaps are rejected pending an explicit tie policy. |

The first expanded Android test expected 28 and saw 9. After adding the adapter and two history cases, `./check.sh clean` passed with 30. The earlier preview check could accept stale output with 28 successes. `./preview.sh` now requires the exact current total. Debug and minified release both reported 30 on the Android 15 emulator and the Android 12 Galaxy Tab S6. UI Automator confirmed identical probe text across both physical builds, including the five-minute offer.

These checks inject timestamps, a fixed cutoff and the budgets of the following timed steps. The caller supplies the fixed duration or essential minimum for each step. Calendar expansion, persistence across restarts, authentication, real concurrent commands and the live clock screen are outside these checks.

## Milestone three evidence

The workflow pins the NAS revision in `.github/workflows/clock.yml`. Publish that revision on the NAS branch before pushing this Android update.

| Check | Initial failure | Passing evidence |
| --- | --- | --- |
| NAS `.tools/dafny/dafny verify core/RoutineClock.dfy` | Five unsatisfied postconditions | 14 verified. The full core build verified 193 and passed executable examples. |
| `./gradlew testDebugUnitTest` | Five dial examples, three PIN examples and seven initial timer examples failed against placeholders. Four snapshot and lifecycle examples also failed before wiring the adapters. | Geometry, rounding, PIN throttling, storage and generated Java lifecycle examples pass. |
| `./gradlew testDebugUnitTest --tests '*LocalTimerTest'` | Four queue, rewind and reboot cases failed. Three more exposed movable departures, loss of elapsed timing after reboot and missed queue chimes. Two clock jumps lost time across reboot or backdated the following activity. | All 16 pass with injected clocks, including brushing through noon, midnight, quiet hours and deadline protection. |
| `./check.sh clean lintDebug` | Lint report generation crashed on a resource shrinking warning. | Enabled release resource shrinking. Both APKs build. Lint has 17 warnings and no errors. Two AndroidX lifecycle lint checks were unavailable because the dependency uses obsolete lint APIs. |
| `./preview.sh` | The prior preview ended on diagnostics without the B4 reference. | Android 15 debug and minified release each report 44 shared checks. The final assertion reads the 7:10 reference and its next activity through UI Automator. |

On a separate Android 15 emulator, a temporary PIN protected the parent panel. A wrong PIN was rejected. Started two-minute brushing, then tested breakfast, queued brushing, pause, cold restart and resume. A full virtual reboot and manual relaunch restored the countdown and queue. After PIN entry some screenshots were black despite the expected UI Automator state. Returning to the app restored capture. Check this visually on hardware.

The local snapshot records timers and settings in private storage. Elapsed time drives durations during a boot. Recovery uses the saved wall deadline until the next elapsed anchor. Transitions run in the foreground and catch up on return. There is no background alarm or automatic boot launch. The PIN protects in-app controls, while Android system navigation remains available.

Pending hardware checks include across-room legibility, audible chime, idle brightness, kiosk provisioning, startup after reboot and Samsung charging protection. NAS sync and the web planner are later milestones.

### Preview startup on CI

The first milestone-three GitHub run (52912220655) passed both sets of 44 checks, then UI Automator returned a null root on the first B4 capture. The preview script now waits for fresh XML containing the expected screen, with up to eight attempts. Only disposable CI emulators pre-confirm Android's immersive navigation tip. A shell double rejected stale text after eight attempts and accepted the expected text after one missing root. Local `./preview.sh` passed both APKs and the B4 assertion.

Run 52913448725 lost the streamed release install with a broken pipe. A simulated first install failure exercised the fallback with a real non-streamed release install on RoutineClockTablet. A subsequent `./preview.sh` passed all three screen checks.
