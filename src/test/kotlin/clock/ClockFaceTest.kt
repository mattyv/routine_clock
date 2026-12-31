package clock.probe

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockFaceTest {
    @Test fun upcomingActivityUsesStartsInWording() {
        assertEquals("minute until start", countdownStatus(1, upcoming = true))
        assertEquals("minutes until start", countdownStatus(2, upcoming = true))
        assertEquals("minute left", countdownStatus(1, upcoming = false))
        assertEquals("minutes left", countdownStatus(2, upcoming = false))
    }
}
