package clock.probe

import RoutineClock.__default as Rules

// Presentation only. The shared rules determine expiry and chime eligibility.
internal const val FINISH_DISPLAY_MS = 20_000L
internal data class Finish(val name: String, val until: Long)

internal class LinkedFinish {
    var ringUntil = 0L
        private set
    var screen: Finish? = null
        private set
    private var observed: DisplayStep? = null
    private var instance: String? = null

    // Keep the last displayed step because a fresh week may omit it at expiry.
    fun update(mirror: Mirror?, elapsed: Long, sound: Boolean, quiet: Boolean): Boolean {
        val source = mirror?.week?.instance
        val changed = source != null && instance != null && source != instance
        val previous = observed.takeUnless { changed }
        instance = source
        val frame = mirror?.frameAt(elapsed)
        observed = frame?.current?.takeIf { it.endsMs > frame.nowMs }
        if (changed || frame == null || quiet || elapsed >= ringUntil) ringUntil = 0L
        if (observed != null || ringUntil == 0L) screen = null
        if (quiet || previous == null || frame == null || frame.nowMs < previous.endsMs) return false

        val late = frame.nowMs - previous.endsMs
        if (late < FINISH_DISPLAY_MS) {
            ringUntil = elapsed + FINISH_DISPLAY_MS - late
            if (observed == null) screen = Finish(previous.name, ringUntil)
        }
        return Rules.ShouldChime(sound, quiet, frame.nowMs.toBigInteger(), previous.endsMs.toBigInteger())
    }
}

internal fun finishPulse(age: Long, enabled: Boolean): Float {
    if (!enabled || age !in 0 until FINISH_DISPLAY_MS) return 0f
    val phase = 2 * Math.PI * age / 5_000
    return ((1 - kotlin.math.cos(phase)) / 2).toFloat()
}
