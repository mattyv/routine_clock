package clock.probe

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.util.UUID
import java.util.concurrent.TimeUnit

class SyncRoundTripTest {
    @get:Rule val directory = TemporaryFolder()
    private class Memory : Journal {
        private var saved: Edit? = null
        override fun save(edit: Edit?) { saved = edit }
        override fun load() = saved
    }

    @Test fun twoParentsAndALostResponse() {
        val server = ProcessBuilder("build/routine-test-server", "-demo").start()
        try {
            val port = server.inputStream.bufferedReader().readLine().trimEnd('/').substringAfterLast(':').toInt()
            val session = PreviewSession(port, directory.root) { 1000L }
            runBlocking { session.refresh(false) }
            assertNull("Idle child mode fetched parent details", session.review)
            assertNotNull(session.mirror)
            runBlocking { session.refresh(true) }
            assertNotNull(session.review)
            val api = ParentApi(port)
            val idle = requireNotNull(api.review()) { "Missing parent review" }
            val disk = Memory()
            val tablet = Outbox(disk)
            val offline = Edit(idle.instance, id(), idle.revision, "start", "Brush teeth", idle.now + 120000, true)
            tablet.stage(offline)
            assertEquals(Delivery.Wait, tablet.action(null, idle.now))
            val other = offline.copy(id = id(), name = "Leave home", deadline = idle.now + 60000)
            assertEquals(Receipt("applied", 1), api.send(other))
            val latest = requireNotNull(api.review())
            assertEquals("Tablet parent", latest.actor)
            assertEquals("Leave home", latest.current?.name)
            assertEquals(Delivery.Review, tablet.action(latest, latest.now))
            assertEquals("stale", api.send(offline)?.status)
            assertEquals("Leave home", readPreview(port)?.current?.name)
            val resolved = offline.copy(choice = "queue", id = id(), expected = latest.revision)
            tablet.stage(resolved)
            assertEquals(Delivery.Send, tablet.action(latest, latest.now))
            val sent = tablet.prepare()
            assertEquals(Receipt("applied", 2), api.send(sent))
            // Simulate losing the reply before the tablet can save it.
            val restarted = Outbox(disk)
            val state = requireNotNull(api.review())
            assertEquals(Delivery.Send, restarted.action(state, state.now))
            val retry = restarted.prepare()
            val receipt = api.send(retry)
            assertEquals(Receipt("replay", 2), receipt)
            restarted.received(retry, receipt)
            assertNull(disk.load())
            val display = requireNotNull(readPreview(port))
            assertEquals(2L, display.revision)
            assertEquals("Brush teeth", display.next)
        } finally {
            server.destroy()
            if (!server.waitFor(5, TimeUnit.SECONDS)) server.destroyForcibly()
        }
    }

    private fun id() = UUID.randomUUID().toString()
}
