package clock.probe

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class LeavingTimerTest {
    @Test fun leavingIsAvailableInBothPanels() {
        assertTrue("Leave home" in activities)
        assertEquals(listOf("15"), linkedTimers.filter { it.first == "Leave home" }.map { it.second })
    }

    @Test fun choosingAClockTimeDoesNotMoveItDuringReview() {
        val leave = Instant.parse("2027-01-01T16:05:00Z").toEpochMilli()
        val plan = Plan("Leave home", deadline = leave)
        assertEquals(leave, linkedDeadline(plan, leave - 2 * MINUTE))
        assertNull(linkedDeadline(plan, leave))
        assertNull(linkedDeadline(plan, leave + 1))
    }

    @Test fun minutesStillCountFromConfirmation() {
        val plan = Plan("Leave home", duration = 15 * MINUTE)
        assertEquals(20 * MINUTE, linkedDeadline(plan, 5 * MINUTE))
    }
}
