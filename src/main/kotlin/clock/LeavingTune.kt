package clock.probe

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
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

internal fun Options.playsTune(name: String?) =
    sound && leavingTune && name != null && activityIcon(name) == ActivityIcon.Shoes

// Synthesize locally so a departure never waits for a download.
internal suspend fun playLeavingTune(variation: Int) = withContext(Dispatchers.Default) {
    val samples = leavingSamples(variation)
    val track = musicTrack(samples.size)
    try {
        check(track.write(samples, 0, samples.size) == samples.size)
        track.play()
        delay(samples.size * 1000L / SAMPLE_RATE + 250)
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

// A short rising bell call followed by a different answer on each start.
internal fun leavingSamples(variation: Int): ShortArray {
    val answers = listOf(listOf(9, 7, 12), listOf(4, 9, 7), listOf(12, 9, 7), listOf(7, 11, 12))
    val notes = listOf(0, 4, 7) + answers[Math.floorMod(variation, answers.size)]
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
