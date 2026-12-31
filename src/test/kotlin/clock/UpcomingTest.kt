package clock.probe

import org.junit.Assert.*
import org.junit.Test

class UpcomingTest {
    private val start = 20 * MINUTE
    private val first = Slot("Read", start, start + 5 * MINUTE)
    private val second = Slot("Wash", first.end, first.end + MINUTE)
    private val mirror = Mirror(DisplaySnapshot(1, 0, null, null), 0,
        Week("preview", 1, 60 * MINUTE, listOf(first, second)))

    @Test fun idleScreenWakesTenMinutesEarly() {
        assertEquals(10 * MINUTE, mirror.wakeIn(0))
        assertNull(mirror.upcomingAt(start - 10 * MINUTE - 1))
        assertEquals(DisplayStep("Read", start), mirror.upcomingAt(start - 10 * MINUTE))
        assertEquals(1L, mirror.upcomingAt(start - 1)?.endsMs?.minus(start - 1))
        assertNull(mirror.upcomingAt(start))
    }

    @Test fun currentTimerAndQuietHoursTakePriority() {
        assertNull(mirror.upcomingAt(start - MINUTE, silent = true))
        assertNull(mirror.upcomingAt(first.end - 1))
        assertEquals("Wash", mirror.frameAt(first.end - 1).next)
        assertNull(mirror.upcomingAt(second.end))
        assertNull(mirror.copy(week = null).upcomingAt(start - MINUTE))
    }

    @Test fun cachedCountdownUsesServerTimeAndDropsRemovedItems() {
        val offset = mirror.copy(snapshot = mirror.snapshot.copy(nowMs = start - MINUTE), received = 500)
        assertEquals("Read", offset.upcomingAt(500)?.name)
        assertNull(offset.upcomingAt(500 + MINUTE))
        val cleared = offset.copy(week = mirror.week!!.copy(revision = 2, slots = emptyList()))
        assertNull(offset.acceptWeek(cleared).upcomingAt(500))
    }

    @Test fun adminRequiresCurrentUnlockedLink() {
        val origin = "https://clock.example.test:8445"
        assertEquals(origin, adminDestination(origin, true, true))
        assertNull(adminDestination(origin, false, true))
        assertNull(adminDestination(origin, true, false))
        assertNull(adminDestination(null, true, true))
    }
}
