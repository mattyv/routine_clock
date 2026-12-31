package clock.probe

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DialTest {
    @Test fun dressingAtSevenTen() {
        val dial = Dial(LocalTime.of(7, 10), 15 * 60_000L)
        assertEquals("7:10", dial.timeLabel)
        assertEquals(215f, dial.hourAngle, 0.001f)
        assertEquals(60f, dial.minuteAngle, 0.001f)
        assertEquals(90f, dial.sweep, 0.001f)
        assertEquals(150f, dial.deadlineAngle, 0.001f)
    }

    @Test fun acrossTwelve() {
        val dial = Dial(LocalTime.of(7, 55), 10 * 60_000L)
        assertEquals(60f, dial.sweep, 0.001f)
        assertEquals(30f, dial.deadlineAngle, 0.001f)
    }

    @Test fun twelveHourLabels() {
        assertEquals("12:00", Dial(LocalTime.MIDNIGHT, null).timeLabel)
        assertEquals("12:00", Dial(LocalTime.NOON, null).timeLabel)
        assertEquals("12:05", Dial(LocalTime.of(0, 5), null).timeLabel)
        assertEquals("1:05", Dial(LocalTime.of(13, 5), null).timeLabel)
    }

    @Test fun fixedSixtyMinuteScale() {
        val longTimer = Dial(LocalTime.NOON, 90 * 60_000L)
        assertEquals(360f, longTimer.sweep, 0f)
        assertEquals(90L, longTimer.minutes)
        assertEquals(0f, Dial(LocalTime.NOON, null).sweep, 0f)
        assertEquals(0f, Dial(LocalTime.NOON, 0).sweep, 0f)
    }

    @Test fun brushingRoundsTheLabelOnly() {
        val start = Dial(LocalTime.of(11, 59), 120_000L)
        val lastSecond = Dial(LocalTime.of(12, 0, 59), 1_000L)
        assertEquals(2L, start.minutes)
        assertEquals(12f, start.sweep, 0.001f)
        assertEquals(1L, lastSecond.minutes)
        assertEquals(0.1f, lastSecond.sweep, 0.001f)
        assertEquals(6f, lastSecond.deadlineAngle, 0.001f)
        assertEquals(0L, Dial(LocalTime.of(12, 1), 0).minutes)
    }
}
