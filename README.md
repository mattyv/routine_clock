# Routine Clock for Android

The launcher opens a local tablet clock. Tap the idle black screen to see the time for 15 seconds. Hold for three seconds to set a parent PIN on first use or unlock the controls thereafter. Set the PIN before giving the tablet to a child. Sound defaults to off.

Use a preset, custom duration, fixed end time or untimed activity. Starting another activity requires a choice to keep, replace or queue. Durations support pause and extension. A fixed end time stays fixed. Parent settings include brightness, quiet hours, PIN changes and exit. By default data stays on this tablet. The parent can opt into private NAS sync in Settings.

## Private tablet updates

Install the latest build once over USB, from GitHub or from `/tablet-update` in an authorized parent browser on the private clock site. Keep the existing installation and pairing.

Paired tablets check on launch, on returning to the clock and every 15 minutes while open (six hours on build 3). A newer signed release downloads automatically. Unlock **Parent controls** and choose **Update clock** while idle. If Android prompts for permission, allow installs from Routine Clock, return, unlock and tap **Update clock** again. Confirm in Android and reopen the app. **Check for updates** requests an immediate check. No GitHub account is needed on the tablet.

For hands-free updates on dedicated Android 12 or later tablets, install build 4 once using the steps above. In **Parent controls**, enable **Install updates automatically**. Allow installs from Routine Clock if asked. Return to Parent controls, select **Choose Home app** and pick **Routine Clock**. Press Home to check that it opens the clock. To undo, switch off automatic updates and choose the original launcher from Android’s default apps. Home mode does not lock other apps or bypass the system lock screen.

Automatic installation waits for an idle clock with a current NAS schedule and no pending changes. It skips the first minute after boot, warnings, active timers and parent interactions. The clock tries once per newer signed build. If Android needs confirmation, use **Update clock**.

After publishing to GitHub, run `python3 -B tools/publish_tablet_update.py --origin "$ROUTINE_CLOCK_ORIGIN"` on the signing Mac with the parent Tailscale HTTPS origin. The helper verifies the signed release and mirrors it to the NAS. Tablets check the digest, package, version and signing identity before handing the file to Android.

### Update checks

- `./gradlew testDebugUnitTest --tests '*UpdateCheckTest'` initially rejected a valid release and idle installation. The checks now accept both and reject mismatched signers, changed packages, debug builds, downgrades and busy or locked sessions.
- `./gradlew testDebugUnitTest --tests '*UpdateInboxTest'` initially failed to stage a valid download or reject tampering. The tests now pass. The HTTP adapter uses a loopback test server.
- `python3 -B -m unittest discover -s tools` passed after the publisher initially failed eight assertions for origin, version, size and upload handling. These tests use external command and HTTPS doubles.
- `./check.sh lintDebug` passed 108 tests and both builds. A disposable emulator running an instrumented build 2 with a loopback server downloaded the signed build 3, opened Android’s confirmation dialog and updated in place. A Galaxy Tab S6 accepted the same release over USB and its installed APK matched byte for byte.

## Update a tablet from GitHub

Open the [latest public release](https://github.com/mattyv/routine_clock/releases/latest) in a browser. Download **RoutineClock-release.apk** under Assets, open the download and choose **Update**. If Android asks, temporarily allow installs from that browser and switch the permission off afterwards. If Android rejects the update, keep the existing app installed to preserve pairing and settings.

For another release, increase the version code and version name in `build.gradle`, push to main and check CI. From a clean checkout on the original signing Mac run `tools/release-tablets.sh "What changed"`. This runs the local checks and publishes one signed APK to the public repository. The latest download link stays the same. Automatic installation requires the parent opt-in above.

Keep the original Android debug keystore private and backed up. These household builds use that existing identity for compatibility. GitHub runners use different keys. Never upload the keystore. The release check pins the tablet certificate, rejects debuggable packages and requires a higher version code.

The initial `tools/verify-update.sh` check rejected build 1 against version 1. After the version bump, `./check.sh lintDebug` passed and the same check accepted release build 2 and rejected the debug APK.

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

## Milestone four · Mac sync preview

Run `./preview.sh` and then `python3 sync-preview.py`. The second command builds a disposable clock service from the adjacent NAS checkout, connects it only to RoutineClockTablet on port 5580 and checks an actual link interruption. It removes the temporary forwarding rule and returns to the B4 reference. Use the pinned NAS revision in the workflow or set NAS_ROOT to that checkout. Python 3.9 or later is required.

For an interactive session, run `go run -tags sqlite_fts5 ./cmd/routine-clock -demo` in the NAS checkout. Open its printed loopback URL. With PORT set to the number in the URL, run the following in an Android SDK shell on the Mac.

```sh
adb -s emulator-5580 reverse --no-rebind tcp:$PORT tcp:$PORT
adb -s emulator-5580 shell am start -W -S -n clock.probe/.MirrorActivity --ei port "$PORT"
```

Start a timed activity from the page. The debug display fetches a full snapshot every two seconds in the foreground. It shows the next name, hides expired timers and uses elapsed time for the active countdown if disconnected. It waits for the server to confirm the next step. Idle screens are black until tapped. This activity uses the disposable test credential on loopback. It cannot read or replace a saved tablet routine. Stop the service with Control-C and remove the tunnel with `adb -s emulator-5580 reverse --remove tcp:$PORT`.

The debug mirror remains a separate disposable session. For the regular launcher see Private tablet pairing below.

### Evidence

- `./gradlew testDebugUnitTest --tests '*MirrorTest'` first failed four examples against a placeholder. The elapsed clock, stale revisions, revision gaps, reconnect and idle cases now pass.
- `python3 sync-preview.py` first failed to find the expected dressing countdown with an empty data source. The actual Go service, SQLite database, parent form and Android emulator now show dressing, retain it during a disconnect, and add breakfast after reconnection.
- The Galaxy Tab S6 running Android 12 launched the local release, showed the live analogue and digital clock on tap, returned to idle and passed the 44 shared checks. No PIN, reboot, kiosk or remote sync tests ran on the physical device.

### Two-way preview

In the interactive debug display hold the screen for three seconds, set or enter the parent PIN and wait for **Connected to Mac**. Choose an activity and review the timer. If another activity is running, keep it, replace it or queue the proposed step. Queue keeps the proposed end time, so a short step may not fit. The web page shows a snapshot. Select **Refresh** to see tablet changes. The debug app shares the local parent PIN with its normal launcher.

Disconnect the emulator tunnel to try one offline timer. Start locally and reconnect with the same port. The tablet keeps the original deadline in a private one-entry journal across app restarts. It discards expired requests. An unknown or changed routine requires a parent to review both activities. During that review the child display continues the unexpired local timer. A lost acknowledgement triggers a retry with the identical command ID and original revision. A fresh demo instance cannot receive the old request without a new decision.

Only the disposable Mac demo accepts these writes. The two public demo tokens are test values. No live NAS access or changes to the tablet release are needed. An ordinary child poll only fetches display data. The separate review request runs while parent controls are unlocked or a prior authorized edit needs reconciliation. The host integration test requires Go on PATH, builds the pinned NAS service for the host and starts it with temporary data on a loopback port.

### Offline verification

- The new proof failed before implementation, then the full NAS core build passed 198 obligations. Both generated targets now run 14 additional shared offline examples, bringing the Android total to 58.
- Five `OutboxTest` cases and two `EditJournalTest` cases failed against placeholders. They now cover stale decisions, replay, expiry, a changed demo, restart and corrupt input. The initial `SyncRoundTripTest` could not load a review. It now exercises the JVM HTTP adapter against the real Go service and temporary SQLite database. A further test first exposed an unnecessary review fetch during locked child polling and passed after the change.
- On an isolated emulator the initial long hold only revealed the time. The new PIN flow allowed dressing to start while disconnected, survive a force-stop and remain separate from a departure entered on the Mac. Confirming replacement updated the browser. An impossible queue initially hid the error and a later browser edit left the confirmation visible. Both issues were reproduced and corrected. The panel now stays open for the error and requires a new review after a changed revision.
- `./check.sh clean lintDebug`, `./preview.sh` and `python3 sync-preview.py` exercise the builds, shared examples, reference rendering and display reconnection. Live deployment, physical tablet sync, multiple pending edits and concurrent two-tablet enrollment remain untested.

### Weekly planner preview

Open `/planner` on the disposable Go service to build a reusable routine, select weekdays and set a departure time. The service resolves the active step in Hong Kong time. Refresh public holidays on the parent page and add school closures as date exceptions.

`NAS_ROOT=<previous checkout> python3 sync-preview.py` returned HTTP 404 for the planner at 4e94d09. With b0f75bf, `python3 sync-preview.py` showed scheduled breakfast on RoutineClockTablet, then verified the manual timer and queued breakfast after reconnect in a second fresh database. The test uses an all-day step so it runs at any hour. New edits made elsewhere require a connection to reach the device.

### Seven-day offline preview

Run `python3 sync-preview.py` after `./preview.sh` to check the debug display. The Mac resolves the rest of today and the following six Hong Kong dates. The tablet saves each changed week in its private no-backup directory. It uses elapsed time to progress through the downloaded steps, keeping gaps idle. An app restart on the same boot restores the original deadlines. After reboot, recovery depends on the automatic clock checks below. A missing boot count or an expired or unreadable cache requires reconnection. This is a disposable debug preview. The regular launcher uses its own credentials and cache when linked.

- `./gradlew testDebugUnitTest --tests '*OfflineWeekTest'` first failed four behaviour examples. The Java adapter passed all 14 shared boundary examples. The weekly tests now cover offline transitions, gaps, stale updates, changed instances, invalid ranges, expiry and same-boot restart.
- `./gradlew testDebugUnitTest --tests '*OfflineServiceTest'` first reported no offline clock after restart. It now stops the real temporary Go process, advances the injected clock and recovers breakfast without restarting the countdown.
- `./check.sh lintDebug` passed debug tests, lint and both APK builds. The previous emulator build failed the disconnected breakfast assertion in `python3 sync-preview.py`. The updated build passed restart and reconnection. In a separate real-time emulator check, dressing changed to breakfast after a one-minute timer while disconnected across a forced app restart. See the subsequent emulator reboot check below.

### Offline reboot recovery

Reopen the debug display on its original preview port. After a reboot, the tablet uses automatic date and time to locate the current step, including an idle gap. It saves a new elapsed-time anchor before displaying the result. The week stays unavailable if automatic time is disabled, the boot count decreases, the calculated boot instant predates the saved observation or the week has expired. A wrong automatic clock can still select the wrong step. Reconnect for fresh data.

The first test attempt was blocked by a stale source pin. After pinning the verified module, `./gradlew testDebugUnitTest --tests '*Offline*'` failed three examples for missing recovery. `./check.sh lintDebug` then passed the tests, including 20 shared Go and Java cache-time examples, and built both APKs. Lint reported 19 warnings and no errors.

On RoutineClockTablet, the debug preview cached a one-minute dressing timer followed by breakfast. With the preview connection removed, the emulator rebooted and its boot count increased from 2 to 3. Explicitly reopening the same preview showed dressing and then breakfast at the original deadline. This tested offline recovery after relaunch. Automatic startup and physical Samsung reboot behaviour remain open.

## Private tablet pairing

With no local timer or queue, hold for three seconds, unlock, and select **Settings → Link to NAS**. Enter the private HTTPS origin, read token and command token on one line separated by spaces. Keep this line secret. The server needs a matching device entry as documented in the companion repository. The Android app checks both credentials against the same device and stores the connection encrypted using Android Keystore. The linked panel supports timed starts, conflict choices and one pending offline edit. Local-only controls are available again after disconnect.

**Disconnect tablet** removes the encrypted link and its cached week. Resolve pending edits first. Remove the device entry on the server to revoke access. Server revocation alone cannot erase an offline copy. Each new pairing uses a separate cache.

### USB pairing on a Mac

Connect one authorised tablet over USB, either the Tab S6 (SM-T865) or Lenovo (TB330FU). With Android SDK platform tools installed at `~/Library/Android/sdk/platform-tools`, run `python3 tools/usb_pair.py` from the repository root in a Mac terminal. Paste the full HTTPS address and both tokens at the hidden prompt. For a raw line beginning with `tablet`, set `CLOCK_ORIGIN` to the private HTTPS origin first.

Tap the empty **Configuration** field and keep it focused while pressing Return on the Mac. The helper checks the model and foreground app but cannot verify which field has focus. Tap **Link** on the tablet to verify the credentials. Clear the clipboard after use and keep the pairing line out of shell commands, screenshots and logs.

Run `python3 -B -m unittest discover -s tools` to check the helper. Before removing the fixed address, the full example URL was rejected and the raw record was accepted without a configured address. Both cases now pass. The Lenovo test initially stopped at the Samsung-only guard. Both models now pass with Routine Clock open and fail with another app in front. These tests simulate ADB and do not pair a device.

### Local verification

- The HTTPS transport tests first accepted bad origins and credentials and failed the weekly read. They now cover separate credentials, certificate trust and redirects. The injected TLS fixture uses a throwaway certificate.
- The first private session test received no schedule. A real Go process, temporary SQLite database, test TLS proxy and Kotlin session now verify reads, a submitted timer and offline restart. A further test reproduced a surviving cache after disconnect and passed after cleanup.
- LinkModeTest first allowed linking with a running timer and unlinking with unsent changes. TabletLinkTest initially failed five examples. PairClockTest exposed missing matching logic. These tests now pass. The pairing comparison uses constructed response objects.
- A quick Home and return on a disposable Android 15 emulator left settings open. Relocking on pause fixed the release APK check. A separate temporary debug build trusted a local test certificate and verified Android Keystore pairing, a breakfast timer across connected and disconnected cold starts, reconnect and disconnect cleanup. The temporary trust configuration is absent from this repository.
- `./check.sh clean lintDebug` passed after moving sync code into the launcher. `./check.sh lintDebug` passed after the final cleanup changes. Lint reported 19 warnings and zero errors. Physical pairing, trusted private proxy and live NAS rollout are pending.

### TV time

Select TV time for a one-off timer in either tablet panel or the parent page. It starts with an editable 15 minutes. A typed “TV” also shows the monochrome television.

Both TvTimeTest examples initially failed. Moving the activity presets out of the graphics file isolated JVM tests from Android font initialization. The final `./check.sh lintDebug` passed. The Mac demo and emulator showed TV time and preserved the first deadline when a second request needed confirmation.

### Leaving timer on a linked tablet

Under **Parent controls → New timer**, select **Leave home**. Choose **Leave at** for a fixed Hong Kong time, or **Minutes** for a countdown from confirmation. The initial suggestion is 15 minutes. Check the day and time on **Review timer** before starting. A fixed departure that expires during review must be chosen again.

`./gradlew testDebugUnitTest --tests '*LeavingTimerTest'` first found the missing linked preset and then failed on a fixed deadline in the duration-only path. After the change, `./check.sh` passed all 70 Android unit tests, the shared rule checks and both builds. On a disposable RoutineClockTablet emulator connected to the local demo, switching between both options, reviewing the departure and starting it showed Leave home and 15 minutes left. Physical tablet verification requires reconnecting the Tab S6.

### Parent dashboard and ten-minute preview

Unlock the linked tablet and select **Open admin page**. It opens the paired HTTPS dashboard inside the parent controls. Return with **Back to controls**. Leaving the app or reaching the existing two-minute inactivity timeout closes the panel. Dashboard access still depends on the NAS allowing the tablet's Tailscale identity. The app PIN covers the in-app shortcut only. A separate browser uses its own access path.

While idle, the display shows **Up next** for the last ten minutes before the next resolved step. Quiet hours suppress this silent preview. A running activity keeps its countdown and next-step label. The preview uses the same cached schedule and server clock as active steps.

- `./gradlew testDebugUnitTest --tests '*UpcomingTest'` first failed on the missing early wake, server-time preview and unlocked destination. Admin origin tests rejected legitimate HTTPS navigation with the initial deny-all implementation. The face wording test first lacked its formatter.
- `./check.sh` passed 78 Android tests, shared rule checks and both builds. A disposable emulator connected to a temporary NAS demo showed the scheduled activity with nine minutes until start. The physical Tab S6 accepted the release in place, matched the APK checksum, opened ClockActivity and reached the dashboard over HTTPS. To verify the full embedded page on hardware, unlock the parent panel and open the admin page.

### Timer completion and paired tablet sound

Open Parent controls and switch on **Chime on this tablet** to hear a short tone when a timer starts and when it ends. Back-to-back steps share one tone. The advance warning stays silent. Sound uses the media channel. Each tablet keeps its own setting. Quiet hours suppress the sound and finish prompt. The tablet watches the current step while the clock runs, including cached steps when disconnected. It does not replay old completions on launch.

At expiry a mint outline appears for 20 seconds. When the next step starts immediately its countdown remains visible. Otherwise the clock shows the finished activity, a tick and **All done**. The visual duration is independent of the shared 15-second limit for playing a late chime. No NAS update is required.

- Before implementation, `./gradlew testDebugUnitTest --tests '*FinishTest' --tests '*LocalTimerTest'` failed three linked expiry examples and the local 20-second boundary. Two additional transition tests failed before the mint ring was implemented. Both suites now pass.
- `./check.sh lintDebug` passed 83 unit tests and both builds with 19 lint warnings and no errors. The shared rules were unchanged. Controlled clock tests check the chime decision, not speaker output.
- `./preview.sh` passed 58 checks on each emulator build and verified the completion and B4 reference screens. `python3 sync-preview.py` passed against a disposable local service. The release APK installed on the Lenovo and its checksum matched. Physical sound and live expiry remain unverified.

The finish background gently pulses from near-black to dark teal and back every five seconds. Android’s disabled animation setting keeps it static. The pulse test first failed at the rising quarter of the cycle, then passed with the cosine fade. Run `./check.sh lintDebug` to check all four cycles, disabled motion and the 20-second cutoff. The emulator reference screen was checked at both colours.

### Timer start sound checks

- `./gradlew testDebugUnitTest --tests '*FinishTest' --tests '*LocalTimerTest'` initially failed three examples for local, scheduled and NAS starts. Two additional tests caught a missed replacement and a late forecast that shortened the apparent age of a step.
- `./check.sh lintDebug` passed all 90 unit tests, shared Go checks, lint and both Android builds after the changes. The tests use controlled time and generated rules. They check the decision to play sound. Verify speaker output on each tablet after installation with sound enabled and quiet hours off.

### Activity icon preview

Use **Shower** or **Shower time** for the shower head and **Leave home** or **Shoes on** for the trainer. The same label selects the picture in the warning, countdown, next step and finish screen. Unrecognised names retain the neutral ring.

`./gradlew testDebugUnitTest --tests '*ActivityIconTest'` first reported Other for Leave home and later Bath for Shower. All three tests passed after adding the mappings. On a debug emulator, `adb shell am start -n clock.probe/.ReferenceActivity --ez icons true` shows the icon sheet. The emulator preview confirmed the shower head and the trainer.

### Fixed routine slices

The hands move across fixed slices. Each colour and picture represents one step. The number on the right counts down the active step. During the advance warning the clock shows **Up next**, the activity picture and its scheduled start time. The large countdown appears only when the activity starts. The display groups adjacent times because the tablet feed omits template IDs. A gap starts another group. Sequences longer than an hour split at step boundaries to avoid overlap. A single step longer than an hour fills the dial.

The tablet retains completed steps it saw earlier in the same plan. A newly linked tablet joining mid-routine can only show the steps it receives. For a debug preview run `adb shell am start -S -n clock.probe/.ReferenceActivity --ei morning 43` and repeat with 52.

- `./gradlew testDebugUnitTest --tests '*RoutineDialTest'` initially showed missing slices on the warning, after refresh and on a local timer. The breakfast start rotated from 228 to 288 degrees. An additional offline example lost its slice after reopening.
- `./gradlew testDebugUnitTest lintDebug assembleDebug` passed 100 tests including seven routine dial tests. A temporary emulator showed the same three slices at 7:37, 7:43 and 7:52. No scheduling rule changed.

### Distinguishing the warning from an active timer

`./gradlew testDebugUnitTest --tests '*ClockFaceTest'` failed when the warning still displayed 10 or 7 minutes until start. The new warning shows a fixed start time, including across midnight. `./gradlew testDebugUnitTest lintDebug` passed 102 tests with no lint errors. In the debug emulator, the morning reference at minute 30 showed **Starts at 7:36** and at minute 36 showed **2 minutes left**.

## Build 4 and household pilot

Both parent panels offer Shower, Reading and Playtime alongside the original quick timers. Paired tablets use the same 5, 10, 15, 20, 30, 45 and 60 minute choices as local timers. Custom minutes and Leave home deadlines remain available.

The paired emulator form initially lacked all seven duration buttons. After sharing the duration editor, a disposable Android 15 emulator running the disconnected debug mirror accepted Shower and 10, then asked “Start Shower for 10 minutes?” before submission. The preset parity test in `./gradlew testDebugUnitTest --tests '*ActivityIconTest'` initially failed. `./check.sh lintDebug` then passed. These checks did not change any household timer.

### Live checks

- The private NAS accepted both official date imports. Existing rules retain their own skip settings.
- Install build 4 from **Parent controls → Check for updates → Update clock** on both build 3 tablets. After reopening, verify the build number, pairing and identical next routine. Keep each existing installation.
- Connect the dedicated Google calendar, select one timed event with a child-friendly label and check its start and finish on the planner and both tablets. Verify changes on an occurrence explicitly marked to follow.
- During the two-week trial check the silent warning, start and finish tones, quiet hours, brightness, charging and offline recovery on both devices. Test a school-day exception during an actual school week.
- Kiosk provisioning, battery protection and automatic startup after a physical reboot remain separate hardware tasks. The parent PIN guards app controls only.


### Automatic installation checks

- `./gradlew testDebugUnitTest --tests '*UpdateCheckTest'` first rejected the eligible case. The Home and post-boot checks then failed when the respective guards were missing. Tests now cover consent, permission, Home selection, uptime, mismatched snapshots, pending changes, active steps, warnings and repeated attempts.
- An Android 15 emulator with a temporary debug build and loopback update server requested confirmation immediately after boot. A later install succeeded but returned to the launcher. With Routine Clock selected and active as Home, the unattended install of the signed release finished with build 4 and ClockActivity in the foreground. A separate release-to-release emulator test preserved the parent PIN. Repeat the unattended check on each physical tablet with the next signed release.
- The live private Google connection passed a timed import, a 15-minute move and an explicit cancellation with manual refresh. The label stayed separate from the source title. The temporary event and planner copy were removed. Automatic polling and overnight operation remain pilot checks.


### Release distribution

Build 4 and later signed packages are public on GitHub. Access to the household service still requires separate authorization. Never put a pairing string, account data or signing key in the release. The GitHub and private NAS downloads of build 4 matched byte for byte.

The previous publication guard stopped at the public repository. Both visibility cases initially failed in `python3 -B -m unittest discover -s tools -p test_release.py`. With the guard updated, the test repository reaches build checks only for public visibility. These tests replace Git and GitHub commands with local fixtures and stop before publication.
