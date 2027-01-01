package clock.probe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class VoicePhase { Idle, Starting, Listening, Captured, Transcribing, Sending, Feedback }

internal fun showVoice(enabled: Boolean, visible: Boolean, focused: Boolean, quiet: Boolean) =
    enabled && visible && focused && !quiet

internal interface VoiceMic {
    fun start(ready: () -> Unit, result: (String) -> Unit, failed: (String) -> Unit)
    fun stop()
    fun close()
}

internal class VoiceHold(private val microphone: () -> VoiceMic) {
    var phase by mutableStateOf(VoicePhase.Idle)
        private set
    var message by mutableStateOf("")
        private set
    val available get() = phase == VoicePhase.Idle || phase == VoicePhase.Feedback
    private var active: VoiceMic? = null
    private var generation = 0
    private var captured = ""
    private var submit: ((String) -> Unit)? = null

    fun press(granted: Boolean, requestPermission: () -> Unit, send: (String) -> Unit) {
        if (!available) return
        if (!granted) return requestPermission()
        val turn = ++generation
        submit = send
        show(VoicePhase.Starting, "Getting ready…")
        try {
            val mic = microphone()
            active = mic
            mic.start(
                ready = {
                    if (turn == generation && phase == VoicePhase.Starting)
                        show(VoicePhase.Listening, "Listening…")
                },
                result = { if (turn == generation) heard(it.trim()) },
                failed = { if (turn == generation) feedback(it) }
            )
        } catch (_: RuntimeException) {
            feedback("Speech recognition unavailable.")
        }
    }

    fun release() {
        when (phase) {
            VoicePhase.Captured -> dispatch()
            VoicePhase.Starting -> feedback("Hold until you see Listening.")
            VoicePhase.Listening -> {
                show(VoicePhase.Transcribing, "Finishing…")
                try {
                    active?.stop()
                } catch (_: RuntimeException) {
                    feedback("Hold and try again.")
                }
            }
            else -> Unit
        }
    }

    private fun heard(text: String) {
        closeMic()
        if (text.isEmpty()) return feedback("I didn’t hear that. Try again.")
        captured = text
        if (phase == VoicePhase.Transcribing) dispatch()
        else show(VoicePhase.Captured, "Release to send")
    }

    private fun dispatch() {
        val send = submit ?: return
        val text = captured
        clear()
        show(VoicePhase.Sending, "Checking…")
        send(text)
    }

    fun timeout() {
        if (phase != VoicePhase.Sending && !available) feedback("Hold and try again.")
    }

    fun answer(reply: String, sound: Boolean = false, speak: (String) -> Unit = {}) {
        if (phase != VoicePhase.Sending) return
        feedback(reply)
        if (sound) speak(reply)
    }

    fun feedback(text: String) {
        clear()
        show(VoicePhase.Feedback, text)
    }

    fun cancel() {
        clear()
        show(VoicePhase.Idle, "")
    }

    private fun clear() {
        closeMic()
        submit = null
        captured = ""
    }

    private fun closeMic() {
        // A recognizer can deliver callbacks from a previous gesture, even after cancel.
        generation++
        val mic = active
        active = null
        mic?.close()
    }

    private fun show(state: VoicePhase, text: String) {
        phase = state
        message = text
    }
}
