package clock.probe

import org.junit.Assert.*
import org.junit.Test

class SoundHistoryTest {
    @Test fun logOnlyRealBoundariesWithReason() {
        val cue = LinkedFinish()
        val slots = listOf(Slot("Private name", 1000, 61000))
        val clock = Mirror(DisplaySnapshot(1, 0, null, null), 0, Week("test", 1, 180000, slots))
        cue.update(clock, 0, true, false)
        assertNull(cue.skipped)
        cue.update(clock, 1000, false, false)
        assertEquals("Start · Sound off", cue.skipped)
        cue.update(clock, 2000, false, false)
        assertNull(cue.skipped)
        cue.update(clock, 61000, true, true)
        assertEquals("Finish · Quiet hours", cue.skipped)
        cue.update(clock, 62000, true, true)
        assertNull(cue.skipped)
    }

    @Test fun distinguishReconnectAndLateFinish() {
        val cue = LinkedFinish()
        val clock = Mirror(DisplaySnapshot(1, 0, null, null), 0, Week("test", 1, 180000, listOf(Slot("TV", 0, 61000))))
        cue.update(clock, 500, true, false)
        assertEquals("Start · Already running on connection", cue.skipped)
        cue.update(clock, 91000, true, false)
        assertEquals("Finish · Late by 30s", cue.skipped)
    }

    @Test fun keepOnlyTwentyMostRecentEvents() {
        val log = (1..24).fold("") { history, row -> appendSound(history, "Entry $row") }
        assertEquals((24 downTo 5).map { "Entry $it" }, log.lines())
    }
}
