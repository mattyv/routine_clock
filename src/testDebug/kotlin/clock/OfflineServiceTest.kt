package clock.probe

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID
import java.util.concurrent.TimeUnit

class OfflineServiceTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun queueContinuesAfterStoppingServerAndRestartingApp() {
        val service = ProcessBuilder("build/routine-test-server", "-demo").start()
        val port = service.inputStream.bufferedReader().readLine().trimEnd('/').substringAfterLast(':').toInt()
        var elapsed = 5000L
        val tablet = PreviewSession(port, directory.root, boot = 8) { elapsed }
        try {
            val api = ParentApi(port)
            val live = requireNotNull(api.review())
            fun schedule(name: String, revision: Long, choice: String, minutes: Long) {
                val edit = Edit(live.instance, UUID.randomUUID().toString(), revision,
                    choice, name, live.now + minutes * 60000, false)
                assertEquals(Receipt("applied", revision + 1), api.send(edit))
            }
            schedule("Get dressed", 0, "start", 15)
            schedule("Breakfast", 1, "queue", 35)
            runBlocking { tablet.refresh(false) }
            assertEquals("Get dressed",tablet.mirror?.snapshot?.current?.name)
            assertNull(tablet.review)
        } finally {
            service.destroy()
            if (!service.waitFor(5, TimeUnit.SECONDS)) service.destroyForcibly()
        }
        elapsed += 15 * 60000
        val restart = PreviewSession(port, directory.root, boot = 8) { elapsed }
        runBlocking { restart.refresh(false) }
        val clock = requireNotNull(restart.childClock()) { "No offline clock after restart" }
        assertEquals("Breakfast",clock.frameAt(elapsed).current?.name)
        assertTrue(clock.remainingAt(elapsed)!! in 1190000L..1200000L)
        assertNull(clock.frameAt(elapsed+20*60000).current)
        val wall = requireNotNull(clock.snapshot.current).endsMs + 60000
        val reboot = PreviewSession(port, directory.root, boot = 9, automaticWall = { wall }) { 8000L }
        runBlocking { reboot.refresh(false) }
        val recovered = requireNotNull(reboot.childClock()) { "No clock after offline reboot" }
        assertEquals("Breakfast", recovered.frameAt(8000).current?.name)
        assertEquals(19 * 60000L, recovered.remainingAt(8000))
    }
}
