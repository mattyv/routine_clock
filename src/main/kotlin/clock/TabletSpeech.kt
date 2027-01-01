package clock.probe

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

// Android's recognizer owns the microphone. Only its final text reaches the app.
internal class TabletMic(context: Context) : VoiceMic {
    private val recognizer = if (Build.VERSION.SDK_INT >= 31 &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    } else {
        check(SpeechRecognizer.isRecognitionAvailable(context))
        SpeechRecognizer.createSpeechRecognizer(context)
    }

    override fun start(ready: () -> Unit, result: (String) -> Unit, failed: (String) -> Unit) {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = ready()
            override fun onResults(results: Bundle?) {
                result(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            }
            override fun onError(error: Int) = failed(when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Check microphone permission."
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Install English speech recognition on this tablet."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service offline."
                else -> "I didn’t catch that. Hold and try again."
            })
            override fun onBeginningOfSpeech() = Unit
            override fun onEndOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val locale = Locale.getDefault().takeIf { it.language == "en" } ?: Locale.US
        recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        })
    }

    override fun stop() = recognizer.stopListening()
    override fun close() {
        runCatching { recognizer.cancel() }
        runCatching { recognizer.destroy() }
    }
}

// Always show the written reply. Speech is optional and uses only installed voices.
internal class TabletSpeaker(context: Context) {
    @Volatile private var ready = false
    private val engine = runCatching {
        TextToSpeech(context.applicationContext) { ready = it == TextToSpeech.SUCCESS }
    }.getOrNull()

    fun speak(reply: String) {
        val tts = engine ?: return
        if (!ready) return
        runCatching {
            val voices = tts.voices.filter { isReplyVoice(it.locale, it.isNetworkConnectionRequired, it.features) }
            val selected = voices.firstOrNull { it.locale == Locale.getDefault() } ?: voices.firstOrNull() ?: return
            if (tts.setVoice(selected) == TextToSpeech.SUCCESS) {
                tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "clock-reply")
            }
        }
    }

    fun stop() { runCatching { engine?.stop() } }
    fun close() {
        stop()
        runCatching { engine?.shutdown() }
    }
}

internal fun isReplyVoice(locale: Locale, networkRequired: Boolean, features: Set<String>) =
    !networkRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features &&
        (locale.language == "en" || locale.language == "eng")
