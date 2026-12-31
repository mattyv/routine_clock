package clock.probe

import org.junit.Assert.*
import org.junit.Test

class FinishTest {
    private val end = 100_000L
    private val tv = Slot("TV time", 0, end)
    private val teeth = Slot("Teeth", end, end + MINUTE)
    private fun clock(vararg slots: Slot, origin: Long = 0) =
        Mirror(DisplaySnapshot(1, origin, null, null), 0, Week("test", 1, 10 * MINUTE, slots.toList()))
    private val cue = LinkedFinish()

    @Test fun fourGentleBackgroundPulsesOnlyDuringCompletion() {
        assertEquals(0f, finishPulse(-1, true), 0f)
        for (start in 0L until 20000L step 5000L) {
            assertEquals(0f, finishPulse(start, true), 0.0001f)
            assertEquals(0.5f, finishPulse(start + 1250, true), 0.0001f)
            assertEquals(1f, finishPulse(start + 2500, true), 0.0001f)
            assertEquals(0.5f, finishPulse(start + 3750, true), 0.0001f)
            assertEquals(0f, finishPulse(start + 2500, false), 0f)
        }
        assertEquals(0f, finishPulse(20000, true), 0f)
        assertEquals(0f, finishPulse(22500, true), 0f)
    }

    @Test fun refreshedWeekCanDropExpiredSlot() {
        assertFalse(cue.update(clock(tv), end - 1, true, false))
        assertTrue(cue.update(clock(), end, true, false))
        assertEquals(Finish("TV time", end + 20000), cue.screen)
        assertFalse(cue.update(clock(), end + 19999, true, false))
        assertNotNull(cue.screen)
        assertFalse(cue.update(clock(), end + 20000, true, false))
        assertNull(cue.screen)
    }

    @Test fun cachedStepsChimeOnceAndKeepTheNextStepVisible() {
        val offline = clock(tv, teeth)
        cue.update(offline, end - 1, true, false)
        assertTrue(cue.update(offline, end, true, false))
        assertEquals(end + 20000, cue.ringUntil)
        assertNull(cue.screen)
        assertFalse(cue.update(offline, end + 1, true, false))
        assertFalse(cue.update(offline, teeth.end, false, false))
        assertEquals("Teeth", cue.screen?.name)
    }

    @Test fun cancellationsQuietHoursAndLateReconnectAreSilent() {
        cue.update(clock(tv), end - 2, true, false)
        cue.update(clock(), end - 1, true, false)
        assertFalse(cue.update(clock(), end, true, false))
        assertNull(cue.screen)
        cue.update(clock(tv), end - 1, true, false)
        assertFalse(cue.update(clock(tv), end, true, true))
        assertNull(cue.screen)
        assertFalse(cue.update(clock(tv), end + 1, true, false))
        assertNull(cue.screen)
        cue.update(clock(teeth), end, true, false)
        assertFalse(cue.update(clock(), teeth.end + 20000, true, false))
        assertNull(cue.screen)
    }

    @Test fun extensionAndServerTimeAreRespected() {
        cue.update(clock(tv), end - 2, true, false)
        cue.update(clock(tv.copy(end = end + MINUTE)), end - 1, true, false)
        assertFalse(cue.update(clock(tv.copy(end = end + MINUTE)), end, true, false))
        assertNull(cue.screen)
        assertTrue(cue.update(clock(origin = 3000), end + MINUTE - 2000, true, false))
        assertEquals(end + MINUTE + 17000, cue.screen?.until)
    }

    @Test fun startOnceAfterIdleEvenWithoutNetwork() {
        val offline = clock(teeth)
        assertFalse(cue.update(offline, end - 1, true, false))
        assertTrue(cue.update(offline, end, true, false))
        assertNull(cue.screen)
        assertEquals(0L, cue.ringUntil)
        assertFalse(cue.update(offline, end + 1, true, false))
        assertFalse(cue.update(clock(teeth.copy(start = end + 2)), end + 2, true, false))
    }

    @Test fun manualStartAndReconnection() {
        assertFalse(cue.update(clock(), end - 1, true, false))
        assertTrue(cue.update(clock(teeth), end + 2000, true, false))
        assertFalse(cue.update(null, end + 2500, true, false))
        assertFalse(cue.update(clock(teeth), end + 3000, true, false))
    }

    @Test fun neverReplayMutedOrLateStarts() {
        for ((enabled, silent, delay) in listOf(Triple(false, false, 0L), Triple(true, true, 0L), Triple(true, false, 15000L))) {
            val fresh = LinkedFinish()
            fresh.update(clock(), end - 1, true, false)
            assertFalse(fresh.update(clock(teeth), end + delay, enabled, silent))
            assertFalse(fresh.update(clock(teeth), end + delay + 1, true, false))
        }
    }

    @Test fun refreshedScheduleCanClipTheOriginalStart() {
        cue.update(clock(teeth), end - 1, true, false)
        val late = end + 20000
        val clipped = clock(teeth.copy(start = late), origin = late).copy(received = late)
        assertFalse(cue.update(clipped, late, true, false))
    }

    @Test fun manualReplacementStartsBeforePreviousExpiry() {
        cue.update(clock(tv), end - 20000, true, false)
        val replacement = clock(teeth.copy(start = end - 10000))
        assertTrue(cue.update(replacement, end - 9000, true, false))
        assertFalse(cue.update(replacement, end - 8000, true, false))
        assertNull(cue.screen)
    }
}
