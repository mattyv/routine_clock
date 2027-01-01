package clock.probe

import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class VoiceHoldTest {
    @Test fun acceptsInstalledEnglishVoicesIncludingSamsungThreeLetterLocales() {
        assertTrue(isReplyVoice(Locale("eng", "GBR", "default"), false, emptySet()))
        assertTrue(isReplyVoice(Locale("en", "AU"), false, emptySet()))
        assertFalse(isReplyVoice(Locale.FRENCH, false, emptySet()))
        assertFalse(isReplyVoice(Locale.US, true, emptySet()))
        assertFalse(isReplyVoice(Locale.US, false, setOf("notInstalled")))
    }

    private val requests = mutableListOf<String>()
    private val mic = FakeMic()
    private val hold = VoiceHold { mic }

    private fun press() = hold.press(true, {}) { requests += it }

    @Test fun requestingPermissionNeverStartsListeningAndRequiresFreshHold() {
        var granted = false
        hold.press(granted, { granted = true }) { requests += it }
        hold.release()
        assertTrue(granted)
        assertEquals(0, mic.starts)
        assertEquals(VoicePhase.Idle, hold.phase)
        hold.press(granted, { fail("Already granted") }) { requests += it }
        assertEquals(1, mic.starts)
    }

    @Test fun releaseBeforeReadyCancelsDelayedRecognitionService() {
        press()
        hold.release()
        mic.ready()
        mic.result("Should never send")
        assertTrue(requests.isEmpty())
        assertEquals(1, mic.closes)
        assertEquals(0, mic.stops)
    }

    @Test fun declaresPermissionAndServiceVisibility() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.RECORD_AUDIO"))
        assertTrue(manifest.contains("android.speech.RecognitionService"))
        assertTrue(manifest.contains("android.intent.action.TTS_SERVICE"))
    }

    @Test fun onlyShowOnConnectedVisibleForegroundClockOutsideQuietHours() {
        assertTrue(showVoice(true, true, true, false))
        assertFalse(showVoice(false, true, true, false))
        assertFalse(showVoice(true, false, true, false))
        assertFalse(showVoice(true, true, false, false))
        assertFalse(showVoice(true, true, true, true))
    }

    @Test fun speakOnlyConfirmedReplyOnceWhenSoundIsEnabled() {
        val spoken = mutableListOf<String>()
        fun request() {
            press()
            mic.result("Start a shower")
            hold.release()
        }
        request()
        hold.answer("Started.", true) { spoken += it }
        hold.answer("Duplicate", true) { spoken += it }
        request()
        hold.answer("Muted", false) { spoken += it }
        assertEquals("Muted", hold.message)
        request()
        hold.cancel()
        hold.answer("Stale", true) { spoken += it }
        assertEquals(listOf("Started."), spoken)
    }

    @Test fun finalResultWaitsForReleaseAndSendsOnce() {
        press()
        assertEquals(1, mic.starts)
        mic.ready()
        assertEquals(VoicePhase.Listening, hold.phase)
        mic.result("  Another five please  ")
        assertTrue(requests.isEmpty())
        hold.release()
        mic.result("Duplicate")
        hold.release()
        press()
        assertEquals(listOf("Another five please"), requests)
        assertEquals(1, mic.starts)
        assertEquals(1, mic.closes)
        assertEquals(VoicePhase.Sending, hold.phase)
        hold.answer("Added five minutes.")
        assertEquals("Added five minutes.", hold.message)
        assertEquals(VoicePhase.Feedback, hold.phase)
    }

    @Test fun releaseStopsListeningAndWaitsForFinalText() {
        press()
        mic.ready()
        hold.release()
        assertEquals(1, mic.stops)
        assertEquals(VoicePhase.Transcribing, hold.phase)
        mic.result("  Time for a shower ")
        assertEquals(listOf("Time for a shower"), requests)
    }

    @Test fun cancellationDiscardsEvenEarlyFinalResultsAndOldCallbacks() {
        press()
        val old = mic.result
        mic.result("Cancel")
        hold.cancel()
        press()
        mic.ready()
        old("Cancel")
        hold.release()
        assertTrue(requests.isEmpty())
        mic.result("New request")
        hold.cancel()
        hold.answer("Too late")
        assertEquals(listOf("New request"), requests)
        assertEquals(VoicePhase.Idle, hold.phase)
        assertTrue(hold.message.isEmpty())
    }

    @Test fun noSpeechAndErrorsNeverSubmitOrLeaveMicrophoneRunning() {
        press()
        mic.ready()
        hold.release()
        mic.result("  ")
        assertEquals(VoicePhase.Feedback, hold.phase)
        press()
        mic.failed("Check microphone access.")
        hold.release()
        assertEquals("Check microphone access.", hold.message)
        press()
        hold.timeout()
        mic.result("Late result")
        hold.release()
        assertTrue(requests.isEmpty())
        assertEquals(3, mic.closes)
    }

    @Test fun missingRecognizerIsRecoverable() {
        val unsupported = VoiceHold { throw IllegalStateException("No recognizer") }
        unsupported.press(true, {}) { fail("Unexpected request") }
        assertEquals(VoicePhase.Feedback, unsupported.phase)
        assertTrue(unsupported.message.isNotBlank())
    }

    private class FakeMic : VoiceMic {
        var starts = 0
        var closes = 0
        var stops = 0
        var result: (String) -> Unit = {}
        var failed: (String) -> Unit = {}
        var ready: () -> Unit = {}
        override fun start(ready: () -> Unit, result: (String) -> Unit, failed: (String) -> Unit) {
            starts++
            this.ready = ready
            this.result = result
            this.failed = failed
        }
        override fun stop() { stops++ }
        override fun close() { closes++ }
    }
}
