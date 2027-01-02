# Family routine clock

Design baseline · 31 December 2026 · Galaxy Tab S6 · Reference mockup Clock-B4.png

The boys should be able to glance at the clock, identify the current activity and return to it. Keep the display quiet and predictable. No rewards, scoring, decorative motion or child-operated controls.

## Display contract

- Use full-screen landscape. Stay black until a tap or an active countdown. A tap reveals the clock for 15 seconds. Untimed activities remain available on tap. During configurable quiet hours suppress prompts and sound and dim the clock.
- Use a conventional face on the left with 12 hour numerals and an outer five-minute scale. Draw a short white hour hand and longer mint minute hand. Shade each timed step from its original start to its end. Keep the slices fixed as the hands move through them. Show consecutive steps together with different colours and activity icons. Keep the scale fixed at 60 minutes, saturating at a full circle for longer durations.
- On the right show 12-hour digital time, current activity, large whole minutes remaining and the next activity. Use monochrome illustrations, including cereal for breakfast, with a neutral fallback. No second hand. Update at minute boundaries and on state changes. A positive fraction of a minute rounds up. Finish at the actual deadline.
- Preserve B4 as the baseline. At 7:10 for a 7:25 deadline the sector spans 90 degrees. At 7:55 for 8:05 it spans 60 degrees across twelve.
- Target automatic startup, restricted navigation, PIN-protected exit, brightness caps, subtle position changes and battery protection where supported. Validate kiosk provisioning and reboot behaviour on the actual Samsung device.

## Parent controls

Both parents have equal access. The mobile web interface supports a weekly planner, exceptions, templates, quick actions, live state and device health. Expose the same scheduling operations through MCP. Keep device health and conflict prompts off the children's display.

On the tablet, long-press for three seconds and enter a PIN. Offer recent activities, configurable defaults, 5/10/15/20/30/45/60 minutes or a custom duration or deadline. Support start, pause, extend, skip, finish early, cancel and today's adjustments. Keep permanent edits on the NAS. A simple departure requires only a time. Optionally work backwards through a preparation template.

## Schedule and conflict rules

Resolve only overlapping intervals in this order, highest first.

1. Explicit temporary intervention
2. Specific date
3. Custom week
4. School holiday
5. Public holiday
6. Weekend
7. Standard weekday

Preserve the underlying template and resume at the current time after an exception expires. Import Hong Kong public holidays from 1823. Support AIS breaks and selected Google Calendar events. Validate the school calendar source before automatic import. Keep parent exceptions separate from imported records.

Use fixed deadlines, fixed durations, flexible durations and untimed steps. Support reusable sequences and automatic or parent-controlled progression. Preserve essential minima. If a requested extension cannot fit, offer the feasible maximum without applying it. On early finish offer immediate advance or wait. Chime once at timer start and once at expiry if enabled on this tablet. Share a single tone when steps meet. Keep the advance warning silent. Show a mint ring for 20 seconds while the background slowly fades between near-black and dark teal four times. Keep the background static when Android animations are disabled. Advance immediately if the next step is due. Otherwise show the activity icon, a tick and “All done” for those 20 seconds. During the ten-minute warning, show Up next, the activity and its scheduled start time. Reserve the numeric countdown for the active timer.

**Never silently replace a running activity.** Tell the parent the activity, initiator, start, deadline and time left. Offer keep, replace or queue. Recheck the revision before committing the choice. A prearranged automatic transition is already authorised. Offline, flag that remote state is unknown. Allow a local timer and reconcile divergent activities explicitly on reconnect. Do not replay expired timers.

## Two repositories

| Owner | Responsibilities |
| --- | --- |
| mattyv/nas-search-mcp | Canonical Dafny source, Go integration, authoritative schedule, SQLite event journal and undo, imports, parent web interface, MCP tools, authenticated snapshot and update API |
| TabletApp | Kotlin and Compose Canvas, generated Java rules with Dafny runtime, Room cache, offline commands, device lifecycle, quick actions and display |

Use one versioned Dafny source. Generate Go for the NAS and a pinned Java library for the tablet. Include only the rules the tablet executes locally. Keep recurrence and calendar resolution on the NAS. Proposed transport is HTTPS for snapshots and commands plus WebSocket notifications on LAN or Tailscale. Scope each device credential to routine operations. No paid service dependency.

Cache seven days of resolved schedules. Persist deadlines and paused state across restarts. Use distinct command IDs, actor and device IDs, expected revision and applied revision. Resynchronise on gaps. Record parental and AI changes for audit and undo without monitoring children's performance. Support multiple displays, initially testing one physical tablet.

## Implementation order and acceptance tests

1. **Prove the Android integration first.** Verify a small Dafny timer and conflict rule, generate Java and Go, package the Java runtime, call it from Kotlin and run on the Tab S6. Compare identical test vectors across both targets. Test a minified release build as well as debug. This is unverified. If blocked, revisit the integration before duplicating logic.
2. **Verify the scheduling rules.** Prove termination, deterministic resolution, positive timed durations, non-overlap, deadline and minimum preservation, nonnegative remaining time, override isolation and idempotent transitions. Reject invalid inputs. A ten-minute extension with only five available must leave state unchanged and offer five.
3. **Build the local display and parent timer.** Check B4 at distance, two-minute brushing, crossing noon and midnight, quiet hours, clock changes and reboot during countdown.
4. **Connect the NAS.** Add persistence, MCP, parent web controls, calendar feeds and live sync. Test concurrent parent commands, duplicate delivery, stale confirmation, disconnect and reconnect, and two displays. A parent must see a conflict before replacing a departure with playtime.
5. **Pilot one school week.** Verify holiday precedence, charging and screen behaviour on hardware. Test imported exceptions against parent overrides.

Proofs cover specified pure functions. Test storage transactions, time-zone conversion, device clocks, generated runtime compatibility, authentication, networking and rendering independently.

## Test strategy for both repositories

Start every behaviour change with a failing test or a failing Dafny obligation for a pure property. Confirm the intended failure, implement the smallest fix, refactor and rerun. Record the red and green results. A missing toolchain is a blocker. A proof can fully cover a specified invariant. Keep examples for requirements that the specification itself could misinterpret.

| Behaviour | Proof or first failing example | Integration evidence |
| --- | --- | --- |
| Countdown | Prove nonnegative remaining time and expiry at the deadline. | Run the generated Go and Java rules with identical inputs. Advance a fake clock through the last second and verify the displayed minute, expiry and single chime. |
| Active departure | A conflicting request without explicit replacement must leave the departure intact. | Stub a stale revision and check the parent sees the conflict. Repeat with two real clients and verify persistence. |
| Offline operation | Replay of the same command ID must have no second effect. | Disconnect a fake peer, queue a local timer, reconnect twice and check the journal. Repeat across a real restart and network loss. |
| School exceptions | Prove a parent exception wins over an imported holiday within its interval. | Stub a calendar refresh, then exercise the real parser and database with a fixture. Track live feed validation separately. |

Use deterministic substitutes only at unavailable boundaries. Keep the code being tested real. Check substitutes against the same contracts as their providers. Track verified properties, tests using doubles, live integrations and physical device results separately, with a reason and a rerun step for each blocked check.

## Voice controls in 0.5

A parent can enable voice and reconnect either provider from **Voice controls** on the private clock page. See the [matching server setup](https://github.com/mattyv/nas-search-mcp/blob/76fa5beccedd7bfe4b7414b275a5ae8a541858fe/docs/clock-voice.md). Earlier servers leave the microphone hidden.

Hold the microphone, grant permission on first use, then hold again. Wait for **Listening…**, speak naturally and release. Try “We need to get our shoes on and go in ten minutes”, “How much longer?”, “Five more minutes please” or “Stop the timer”. The clock shows a reply and can read it aloud with sound enabled. Voice only works online. Android may use a network speech service. Anyone using a paired tablet can control quick timers while voice is enabled.

The microphone and transport examples initially failed on missing hold behavior, stale requests and unavailable provider handling. Releasing before readiness and granting permission required additional regression cases. Run `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease`. The 125 checks passed with generated clock rules and a disposable real server using simulated providers. The emulator exercised the gesture with simulated recognition. Check English recognition, permission denial and spoken feedback on each physical tablet after deployment.

## Installed build

Show the installed version and build below the Parent controls heading in local and paired modes, including when offline. Read both from the installed build so they remain independent of the update offered by the NAS. The emulator check in `./preview.sh` first found the heading but timed out waiting for the version. It then passed with the new heading on 0.5 (5) and again on 0.6 (6).

## Voice replies in 0.7

Allow 50 seconds for a tablet to read a voice reply. This gives the NAS time for two 22-second attempts and leaves room for the network. Keep the connection timeout and normal refresh timeout at 1.5 seconds. A short reply still appears as soon as it arrives.

Run `./gradlew --offline testDebugUnitTest --tests clock.probe.VoiceTransportTest`. The new HTTPS test first observed 14,000 ms where 50,000 ms was expected. All five transport tests then passed against a disposable HTTPS endpoint. The test inspects the configured timeouts without delaying the reply. Run `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` for the full suite and `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 6` to verify build 7. Check a slow voice request on a paired tablet after rollout.

## Spoken confirmations in 0.8

Use installed offline English voices identified by either en or eng. Keep the preference for the tablet locale and skip voices flagged as not installed. Preserve the sound switch and quiet hours.

On a Galaxy Tab S6, the original filter found no English voices because Samsung returned eng_GBR_default. A temporary offline synthesis check with the revised filter found four and generated a sample with en-GB-default. The diagnostic was removed. This check did not measure audible playback.

Run `./gradlew --offline testDebugUnitTest --tests clock.probe.VoiceHoldTest`. The Samsung locale assertion initially failed. After the fix, `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed all 127 tests and both builds. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 7` accepted build 8. The Samsung installed the signed update in place, retained the self-installer and connected to its speech engine. For an audible check, hold the microphone and ask how much time remains.

## Leaving tune in 0.9

In Parent controls, enable **Sound on this tablet** and **Leaving tune on this tablet** on the one device that should play music. Each tablet saves its own choice. The tune starts off on every tablet. Enabling it on two devices lets both play.

A leaving or shoes activity replaces its usual start beep with a short bell melody generated on that device. Four endings rotate during the session. Regular finish chimes, quiet hours, warnings, spoken confirmations and other activities keep their existing rules.

All three initial examples in `./gradlew --offline testDebugUnitTest --tests clock.probe.LeavingTuneTest` failed for missing persistence, start identification and generated samples. The full `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` run passed with two more cases for version 1 settings and activity selection. The signed release passed `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 8`. Audible playback on a physical device requires enabling the switch there and starting a leaving timer.

## Bedtime clothing in 0.10

“Get dressed for bed” now uses the clothing icon. Bedtime keeps the ordinary chime when sound is enabled outside quiet hours.

The calendar and routine example in `./gradlew testDebugUnitTest --tests clock.probe.ActivityIconTest` returned Other instead of Dress. After adding the label, `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed and `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 9` accepted build 10.

## Timer music in 0.11

In Parent controls, turn on **Sound on this tablet** and choose **Chime** or **Music** under **Timer starts and finishes**. Each tablet keeps its own choice. The old leaving tune switch selects Music when enabled and Chime otherwise. Turn off sound for silence.

Music plays a rising tune at the start and a resolving tune at the finish of every eligible timer. Adjacent steps share one short transition that ends one step and starts the next. Warnings, quiet hours and reconnects follow the existing chime rules. The tablet synthesizes the music locally.

The original selection test and then four expanded examples failed in `./gradlew --offline testDebugUnitTest --tests clock.probe.LeavingTuneTest`. They covered general timer selection, distinct melodies, adjacent steps and finish identification. After renaming the suite to TimerTuneTest and implementing the choices, `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed with 134 tests. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 10` accepted build 11. No physical tablets were attached. Check the selected sound at both ends of a short timer on each tablet.

## Test sound in 0.12

In either parent screen, tap **Test sound** below **Chime / Music**. Chime plays once. Music previews the start and finish melodies in order. The preview uses this tablet only, including during quiet hours if you explicitly tap Test sound. Turning off sound disables the button. Changing the selection or closing the panel stops the preview. No timer is created.

The new preview example failed in `./gradlew --offline testDebugUnitTest --tests '*previewPlaysOnlyTheSelectedSoundAndNeverWhenMuted'` with no preview cues. After connecting the selector to the same playback as timers, `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 11` accepted build 12. Physical audio remains to be checked by tapping Test sound on a tablet.

## Tablet sound log in 0.13

Open **Parent controls → Sound log** under Test sound. The tablet keeps its 20 most recent sound events. Test entries identify previews. Start, Finish and Transition describe timer cues. Music reports volume, Android output when available and frames processed. A full frame count does not prove that someone heard it. Linked timers also report skipped cues for quiet hours, disabled sound, reconnection or late delivery. Entries stay on the tablet without activity names, microphone recordings or transcripts.

All three cases in `./gradlew --offline testDebugUnitTest --tests clock.probe.SoundHistoryTest` initially failed on missing reasons and empty history. `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed 138 tests after implementation. A real temporary clock service with a simulated interpreter selected start and finish music for a voice timer. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 12` accepted build 13. To investigate device playback, compare Test sound with the next real timer on the same tablet.

## Icons for combined activities in 0.14

Show the icon for the first recognized activity in the label. Use the longest matching phrase at that position so “bedtime story” keeps its book. Match whole words across capitalization and punctuation. Keep the full label and the original schedule.

In `./gradlew --offline testDebugUnitTest --tests clock.probe.ActivityIconTest`, a combined brushing label initially returned Other. After the narrow fix, the expanded examples for “leave house and do a dance” and “School fundraiser” still returned Other. All icon examples passed with whole-word matching. `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed 139 tests and both builds. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 13` accepted build 14. Check the toothbrush and shoes on the next combined activities after the tablets update.

## Stories in 0.15

“Stories” and “Bedtime stories” use the book illustration. The new example in `./gradlew --offline testDebugUnitTest --tests clock.probe.ActivityIconTest` initially returned Other for Stories. After adding the plural forms, all six icon tests passed. `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed 140 tests and both builds. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 14` accepted build 15. Check the book on a physical tablet at the next Stories step after installation.

## Untimed steps in 0.16

Set a planner template step to 0 minutes to show its name and picture for five minutes. The NAS supplies the display window. A trailing Stories step starts at the existing finish time. Its slice fades clockwise, the clock shows no remaining time and it clears without a finish sound or completion screen. Normal timed steps retain their cues. Build 16 includes the book from build 15.

The new Stories example in `./gradlew --offline testDebugUnitTest --tests clock.probe.OfflineWeekTest` first reported an unwanted finish cue. After carrying the display flag through the saved week, `./gradlew --offline testDebugUnitTest lintDebug assembleDebug assembleRelease` passed 141 tests and both builds. The saved-week example checks the five-minute boundary, slice and blank text with a synthetic forecast. `tools/verify-update.sh build/outputs/apk/release/RoutineClock-release.apk 14` accepted build 16. No tablet was connected over USB. Check the fade and quiet return on both tablets after updating.
