package clock.probe

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class SavedTest {
    private val before = Moment(1787400000000, 4500, 3, ZoneId.of("Asia/Hong_Kong"))
    private val active = Running(Plan("Brush teeth", 120000), before, before.wall + 120000)
    private val sample = Preferences(
        Session(active, listOf(Plan("Breakfast"), Plan("Leave home", deadline = before.wall + 900000)), 22),
        Options(1290, 390, true, 43), listOf("Breakfast", "換衣服"), mapOf("換衣服" to 8)
    )

    @Test fun rebootPreservesCountdownAndQueue() {
        val restored = decode(encode(sample))
        assertEquals(sample, restored)
        val reboot = before.copy(wall = before.wall + 70000, elapsed = 100, boot = 4)
        assertEquals(50000L, remaining(restored.session, reboot))
    }

    @Test fun pausedTimerSurvivesRestart() {
        val paused = sample.copy(session = control(sample.session, before, Control.Pause).state)
        val restored = decode(encode(paused))
        assertEquals(120000L, remaining(restored.session, before.copy(wall = before.wall + 300000, boot = 4)))
    }

    @Test fun corruptStateRejected() {
        assertThrows(java.io.IOException::class.java) { decode(byteArrayOf(1,2,3)) }
    }
}
