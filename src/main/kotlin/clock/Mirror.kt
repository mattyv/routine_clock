package clock.probe

internal data class DisplayStep(val name: String, val endsMs: Long, val untimed: Boolean = false)
internal data class DisplaySnapshot(val revision: Long, val nowMs: Long, val current: DisplayStep?, val next: String?)
private const val WARNING_WINDOW = 10 * MINUTE

internal data class Mirror(
    val snapshot: DisplaySnapshot, val received: Long, val week: Week? = null, val pendingSlot: Slot? = null
) {
    fun frameAt(elapsed: Long) = week?.frame(snapshot, serverTimeAt(elapsed)) ?: snapshot

    fun wakeIn(elapsed: Long): Long? {
        val now = serverTimeAt(elapsed)
        val untilStart = nextStart(now)?.start?.minus(now) ?: return null
        return if (untilStart > WARNING_WINDOW) untilStart - WARNING_WINDOW else untilStart
    }

    private fun nextStart(now: Long) = week?.slots?.firstOrNull { it.start > now }

    fun upcomingAt(elapsed: Long, silent: Boolean = false): DisplayStep? {
        if (silent || remainingAt(elapsed) != null) return null
        val now = serverTimeAt(elapsed)
        val next = nextStart(now) ?: return null
        if (next.start - now > WARNING_WINDOW) return null
        return DisplayStep(next.name, next.start)
    }

    fun countdownAt(elapsed: Long, silent: Boolean = false): FaceCountdown? {
        val remaining = remainingAt(elapsed)
        if (remaining != null) {
            val frame = frameAt(elapsed)
            return FaceCountdown(requireNotNull(frame.current).name, frame.next.orEmpty(), remaining, false,
                week?.faceSlots(frame.nowMs) ?: listOfNotNull(pendingSlot), frame.current.untimed)
        }
        val warning = upcomingAt(elapsed, silent) ?: return null
        return FaceCountdown(warning.name, "", warning.endsMs - serverTimeAt(elapsed), true,
            week?.faceSlots(warning.endsMs).orEmpty())
    }

    fun acceptWeek(update: Mirror): Mirror {
        val incoming = requireNotNull(update.week)
        if (week == null || incoming.instance != week.instance) return update
        if (incoming.revision < week.revision || update.snapshot.revision < snapshot.revision) return this
        val estimated = serverTimeAt(update.received)
        if (incoming == week && update.snapshot.revision == snapshot.revision &&
            update.snapshot.nowMs <= estimated) return this
        val lag = (estimated - update.snapshot.nowMs).coerceAtLeast(0)
        return update.copy(received = (update.received - lag).coerceAtLeast(0),
            week = incoming.withPastSteps(week, update.snapshot.nowMs))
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
internal data class FaceCountdown(val name: String, val next: String, val left: Long, val upcoming: Boolean, val slices: List<Slot> = emptyList(),
    val untimed: Boolean = false
) {
    val displayRemaining: Long? get() = left.takeUnless { untimed }
}
