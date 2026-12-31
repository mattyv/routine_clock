package clock.probe

// Present only times already resolved by the clock. Gaps separate routines.
// A longer sequence uses fixed groups that each fit one turn of the dial.
internal fun Week.faceSlots(at: Long): List<Slot> {
    val current = slots.indexOfFirst { it.contains(at) }
    if (current < 0) return emptyList()
    var first = current
    while (first > 0 && slots[first - 1].end == slots[first].start) first--
    var end = first
    while (end < slots.size) {
        val step = slots[end]
        if (end > first && (step.start != slots[end - 1].end || step.end - slots[first].start > 60 * MINUTE)) {
            if (end > current) break
            first = end
        }
        end++
    }
    return slots.subList(first, end)
}

// The server omits elapsed steps. Retain only the adjacent, already expired
// prefix for the picture. Incoming active and future slots always win.
internal fun Week.withPastSteps(previous: Week, now: Long): Week {
    val head = slots.firstOrNull() ?: return this
    if (!head.contains(now) || revision != previous.revision) return this
    val prefix = previous.faceSlots(head.start - 1).takeWhile { it.end <= head.start }
    if (prefix.lastOrNull()?.end != head.start) return this
    return copy(slots = prefix + slots)
}

internal fun Session.faceSlots(): List<Slot> {
    val active = current ?: return emptyList()
    val end = active.end ?: return emptyList()
    if (waiting || end <= active.start.wall) return emptyList()
    return listOf(Slot(active.plan.name, active.start.wall, end))
}
