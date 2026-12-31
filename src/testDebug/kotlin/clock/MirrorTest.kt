package clock.probe

import org.junit.Assert.*
import org.junit.Test

class MirrorTest {
    private val active = DisplaySnapshot(4, 100000, DisplayStep("Get dressed", 220000), "Breakfast")
    private val mirror = Mirror(active, 5000)

    @Test fun offlineCountdownDoesNotInventQueuedTimes() {
        assertEquals(120000L, mirror.remainingAt(5000))
        assertEquals(1L, mirror.remainingAt(124999))
        assertNull(mirror.remainingAt(125000))
        assertNull(mirror.remainingAt(180000))
    }

    @Test fun gapAcceptsWholeSnapshotAndIgnoresOlderReplies() {
        val newer = DisplaySnapshot(8, 220000, DisplayStep("Breakfast", 520000), null)
        val fresh = mirror.accept(newer, 125000)
        assertEquals(newer, fresh.snapshot)
        assertSame(fresh, fresh.accept(active, 126000))
        assertSame(fresh, fresh.accept(newer.copy(nowMs = 219000), 127000))
        assertSame(fresh, fresh.accept(newer.copy(next = "unexpected"), 128000))
    }

    @Test fun reconnectDoesNotExtendOrReplayExpiredStep() {
        val late = mirror.accept(active.copy(nowMs = 110000), 18000)
        assertEquals(107000L, late.remainingAt(18000))
        assertNull(late.accept(active.copy(nowMs = 210000), 128000).remainingAt(128000))
        val corrected = mirror.accept(active.copy(nowMs = 200000), 20000)
        assertEquals(20000L, corrected.remainingAt(20000))
    }

    @Test fun newerIdleRevisionClearsRunningClock() {
        val idle = DisplaySnapshot(5, 110000, null, null)
        val cleared = mirror.accept(idle, 15000)
        assertEquals(idle, cleared.snapshot)
        assertNull(cleared.remainingAt(15000))
        assertSame(cleared, cleared.accept(active, 16000))
    }
}
