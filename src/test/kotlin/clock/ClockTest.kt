package clock.probe

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockTest {
    @Test fun sharedExamples() {
        val input = requireNotNull(javaClass.getResourceAsStream("/clock.txt"))
        val report = checkClock(input, requireNotNull(javaClass.getResourceAsStream("/commands.txt")))
        assertEquals("5 min", report.offer)
        assertEquals(30, report.count)
        assertEquals("15 min", report.breakfast)
        assertEquals("1 min", report.lastTick)
        assertEquals("0 min", report.deadline)
        assertEquals("Blocked", report.departure)
        assertEquals("Allowed", report.replace)
        assertEquals("Blocked", report.stale)
        println("Passed " + report.count + " clock examples")
    }
}
