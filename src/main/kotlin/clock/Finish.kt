package clock.probe

import RoutineClock.__default as Rules

// Presentation only. The shared rules determine expiry and chime eligibility.
internal const val FINISH_DISPLAY_MS = 20_000L
internal data class Finish(val name: String, val until: Long)

internal class LinkedFinish {
    var skipped: String? = null
        private set
    var cue: TimerCue? = null
        private set
    var ringUntil = 0L
        private set
    var screen: Finish? = null
        private set
    private var observed: DisplayStep? = null
    private var lastWeek: Week? = null

    // Keep the last displayed step because a fresh week may omit it at expiry.
    fun update(mirror: Mirror?, elapsed: Long, sound: Boolean, quiet: Boolean): Boolean {
        cue = null
        skipped = null
        val baseline = lastWeek
        val source = mirror?.week
        val changed = source != null && baseline != null && source.instance != baseline.instance
        val previous = observed.takeUnless { changed }
        lastWeek = source
        val frame = mirror?.frameAt(elapsed)
        observed = frame?.current?.takeIf { it.endsMs > frame.nowMs }
        if (changed || frame == null || quiet || elapsed >= ringUntil) ringUntil = 0L
        if (observed != null || ringUntil == 0L) screen = null
        if (frame == null) return false
        // A first snapshot establishes a baseline. Adjacent steps share the expiry tone.
        if (previous == null || previous.untimed || frame.nowMs < previous.endsMs) {
            val current = observed ?: return false
            if (previous?.name == current.name) return false
            if (changed || baseline == null) {
                skipped = "Start · Already running on connection"
                return false
            }
            // A refreshed forecast can clip an active slot to the time of the poll.
            val earlier = baseline.active(frame.nowMs)?.takeIf {
                it.name == current.name && it.end == current.endsMs
            }
            val start = earlier?.start ?: source?.active(frame.nowMs)?.start ?: frame.nowMs
            val eligible = Rules.ShouldChime(sound, quiet, frame.nowMs.toBigInteger(), start.toBigInteger())
            if (eligible) cue = TimerCue.Start
            else skipped = skippedSound(TimerCue.Start, sound, quiet, frame.nowMs - start)
            return eligible
        }

        val late = frame.nowMs - previous.endsMs
        if (!quiet && late < FINISH_DISPLAY_MS) {
            ringUntil = elapsed + FINISH_DISPLAY_MS - late
            if (observed == null) screen = Finish(previous.name, ringUntil)
        }
        val eligible = Rules.ShouldChime(sound, quiet, frame.nowMs.toBigInteger(), previous.endsMs.toBigInteger())
        val edge = if (observed == null) TimerCue.Finish else TimerCue.Transition
        if (eligible) cue = edge else skipped = skippedSound(edge, sound, quiet, late)
        return eligible
    }
}

internal fun finishPulse(age: Long, enabled: Boolean): Float {
    if (!enabled || age !in 0 until FINISH_DISPLAY_MS) return 0f
    val phase = 2 * Math.PI * age / 5_000
    return ((1 - kotlin.math.cos(phase)) / 2).toFloat()
}
