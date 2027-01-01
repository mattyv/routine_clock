package clock.probe

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

private const val SAMPLE_RATE = 22050
private const val STEP = 0.185
private const val RING = 0.55

internal enum class TimerCue { Start, Finish, Transition }
internal fun Options.playsTune() = sound && timerMusic

internal suspend fun playTimerTune(cue: TimerCue, variation: Int) = withContext(Dispatchers.Default) {
    val samples = timerSamples(cue, variation)
    val track = musicTrack(samples.size)
    try {
        check(track.write(samples, 0, samples.size) == samples.size)
        track.play()
        delay(150)
        val route = runCatching { track.routedDevice?.type }.getOrNull()
        delay(samples.size * 1000L / SAMPLE_RATE + 100)
        val frames = runCatching { track.playbackHeadPosition }.getOrNull() ?: return@withContext "Music started · Progress unavailable"
        val destination = when (route) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
            null -> "Route unavailable"
            else -> "Output $route"
        }
        "Music · $destination · $frames/${samples.size} frames"
    } finally {
        track.release()
    }
}

private fun musicTrack(sampleCount: Int) = AudioTrack.Builder()
    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
    .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
    .setTransferMode(AudioTrack.MODE_STATIC)
    .setBufferSizeInBytes(sampleCount * Short.SIZE_BYTES)
    .build()

// At a shared boundary, answer the descending finish with a rising start.
private fun melody(cue: TimerCue, variation: Int): List<Int> {
    val answers = listOf(listOf(9, 7, 12), listOf(4, 9, 7), listOf(12, 9, 7), listOf(7, 11, 12))
    val answer = answers[Math.floorMod(variation, answers.size)]
    return when (cue) {
        TimerCue.Start -> listOf(0, 4, 7) + answer
        TimerCue.Finish -> listOf(12, 9, 7, answer.first(), 4, 0)
        TimerCue.Transition -> listOf(7, 4, 0, 4, 7, 12)
    }
}

internal fun timerSamples(cue: TimerCue, variation: Int): ShortArray {
    val notes = melody(cue, variation)
    val mix = DoubleArray(((notes.size * STEP + RING) * SAMPLE_RATE).toInt())
    notes.forEachIndexed { index, pitch ->
        val beat = if (index < 3) index else index + 1
        addBell(mix, beat * STEP, 392.0 * 2.0.pow(pitch / 12.0))
    }
    return ShortArray(mix.size) { mix[it].toInt().toShort() }
}

private fun addBell(mix: DoubleArray, start: Double, hz: Double) {
    val offset = (start * SAMPLE_RATE).toInt()
    val length = (RING * SAMPLE_RATE).toInt()
    for (i in 0 until length) {
        val t = i.toDouble() / SAMPLE_RATE
        val phase = 2 * PI * hz * t
        val envelope = minOf(1.0, t / 0.008, (RING - t) / 0.04) * exp(-7 * t)
        mix[offset + i] += 7800 * envelope * (sin(phase) + 0.17 * sin(2.01 * phase))
    }
}

internal fun soundPreview(enabled: Boolean, music: Boolean): List<TimerCue> = when {
    !enabled -> emptyList()
    music -> listOf(TimerCue.Start, TimerCue.Finish)
    else -> listOf(TimerCue.Start)
}

private suspend fun playTimerSound(music: Boolean, cue: TimerCue, variation: Int): String {
    if (music) {
        try {
            return playTimerTune(cue, variation)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // Fall back to the chime if the device cannot play generated audio.
        }
    }
    val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 25) }.getOrNull() ?: return "Audio unavailable"
    try {
        val started = tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
        delay(500)
        return when {
            !started -> "Chime failed"
            music -> "Music failed · Chime fallback"
            else -> "Chime started"
        }
    } finally {
        tone.release()
    }
}

internal suspend fun playLoggedSound(context: android.content.Context, music: Boolean,
                                    cue: TimerCue, variation: Int, preview: Boolean = false) {
    val source = if (preview) "Test $cue" else cue.name
    val result = try {
        playTimerSound(music, cue, variation)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        context.logSound("$source · Interrupted")
        throw cancelled
    } catch (error: RuntimeException) {
        "Playback failed · ${error.javaClass.simpleName}"
    }
    context.logSound("$source · $result")
}
