package clock.probe

internal data class DisplayStep(val name: String, val endsMs: Long)
internal data class DisplaySnapshot(val revision: Long, val nowMs: Long, val current: DisplayStep?, val next: String?)
internal data class Mirror(val snapshot: DisplaySnapshot, val received: Long) {
    // Each reply is complete. Even a gap needs no local reconstruction.
    fun accept(update: DisplaySnapshot, elapsed: Long): Mirror {
        if (update.revision < snapshot.revision) return this
        val fresh = Mirror(update, elapsed)
        if (update.revision > snapshot.revision) return fresh
        if (snapshot.copy(nowMs = update.nowMs) != update) return this
        // A delayed response cannot put time back onto this revision.
        return if (update.nowMs > serverTimeAt(elapsed)) fresh else this
    }

    fun remainingAt(elapsed: Long): Long? {
        val step = snapshot.current ?: return null
        return RoutineClock.__default.RemainingMillis(
            serverTimeAt(elapsed).toBigInteger(), step.endsMs.toBigInteger()
        ).toLong().takeIf { it > 0L }
    }

    private fun serverTimeAt(elapsed: Long) = snapshot.nowMs + (elapsed - received).coerceAtLeast(0)
}
