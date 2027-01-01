package clock.probe

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ClockFaceTest {
    @Test fun warningHasNoCountdownEvenInItsLastSecond() {
        val start = LocalTime.of(7, 36)
        for (left in listOf(10 * MINUTE, 4 * MINUTE, 1L)) {
            val dial = Dial(start.minusNanos(left * 1_000_000), left)
            assertEquals(TimerText("", "Starts at 7:36"), timerText(dial, left, upcoming = true))
        }
    }

    @Test fun warningCrossesMidnight() {
        val dial = Dial(LocalTime.of(23, 58), 7 * MINUTE)
        assertEquals(TimerText("", "Starts at 12:05"), timerText(dial, 7 * MINUTE, upcoming = true))
    }

    @Test fun countdownAppearsOnceTheActivityBegins() {
        val dial = Dial(LocalTime.of(7, 36), 2 * MINUTE)
        assertEquals(TimerText("2", "minutes left"), timerText(dial, 2 * MINUTE, upcoming = false))
        val last = Dial(LocalTime.of(7, 37), MINUTE)
        assertEquals(TimerText("1", "minute left"), timerText(last, MINUTE, upcoming = false))
    }
}
