package clock.probe

internal data class DisplayStep(val name: String, val endsMs: Long)
internal data class DisplaySnapshot(val revision: Long, val nowMs: Long, val current: DisplayStep?, val next: String?)
internal data class Mirror(val snapshot: DisplaySnapshot, val received: Long, val week: Week? = null) {
    fun frameAt(elapsed: Long) = week?.frame(snapshot, serverTimeAt(elapsed)) ?: snapshot

    fun wakeIn(elapsed: Long): Long? {
        val now = serverTimeAt(elapsed)
        return week?.slots?.firstOrNull { it.start > now }?.let { it.start - now }
    }

    fun acceptWeek(update: Mirror): Mirror {
        val incoming = requireNotNull(update.week)
        if (week == null || incoming.instance != week.instance) return update
        if (incoming.revision < week.revision || update.snapshot.revision < snapshot.revision) return this
        val estimated = serverTimeAt(update.received)
        if (incoming == week && update.snapshot.revision == snapshot.revision &&
            update.snapshot.nowMs <= estimated) return this
        val lag = (estimated - update.snapshot.nowMs).coerceAtLeast(0)
        return update.copy(received = (update.received - lag).coerceAtLeast(0))
    }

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
        val step = frameAt(elapsed).current ?: return null
        return RoutineClock.__default.RemainingMillis(
            serverTimeAt(elapsed).toBigInteger(), step.endsMs.toBigInteger()
        ).toLong().takeIf { it > 0L }
    }

    private fun serverTimeAt(elapsed: Long) = snapshot.nowMs + (elapsed - received).coerceAtLeast(0)
}
