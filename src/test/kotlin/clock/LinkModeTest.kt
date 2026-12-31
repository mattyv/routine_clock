package clock.probe

import org.junit.Assert.*
import org.junit.Test

class LinkModeTest {
    @Test fun onlyPairFromAnUnlockedIdleClock() {
        val active = Running(Plan("Brush teeth"), Moment(0, 0, 1, java.time.ZoneOffset.UTC), null)
        assertTrue(canLink(Session(), true, false))
        assertFalse(canLink(Session(current = active), true, false))
        assertFalse(canLink(Session(queue = listOf(Plan("Cereal"))), true, false))
        assertFalse(canLink(Session(), false, false))
        assertFalse(canLink(Session(), true, true))
    }

    @Test fun doNotDisconnectWithUnsentChanges() {
        assertTrue(canUnlink(false, false, false))
        assertFalse(canUnlink(true, false, false))
        assertFalse(canUnlink(false, true, false))
        assertFalse(canUnlink(false, false, true))
    }
}
