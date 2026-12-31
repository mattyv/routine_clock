package clock.probe

import org.junit.Assert.*
import org.junit.Test

class OutboxTest {
    private class Memory : Journal {
        var value: Edit? = null
        override fun save(edit: Edit?) { value = edit }
        override fun load() = value
    }

    private val disk = Memory()
    private val start = Edit("mac", "first", 2, "start", "Brush teeth", 121000, true)
    private val idle = Review("mac", 2, 1000, null)
    private val other = Review("mac", 3, 11000, DisplayStep("Leave home", 89000), "Parent", 2000)
    private val box = Outbox(disk).apply { stage(start) }

    @Test fun disconnectedTimerSurvivesProcessLossAndKeepsItsDeadline() {
        val restored = Outbox(disk)
        assertEquals(start, restored.edit)
        assertEquals(Delivery.Wait, restored.action(null, 60000))
        assertEquals(DisplayStep("Brush teeth", 121000), restored.localAt(60000))
        assertEquals(Delivery.Send, restored.action(idle, 60000))
        assertEquals(121000L, restored.prepare().deadline)
    }

    @Test fun differentParentsCannotSilentlyDisplaceEachOther() {
        assertEquals(Delivery.Review, box.action(other, 11000))
        val confirmed = start.copy(expected = 3, choice = "replace", id = "second")
        box.stage(confirmed)
        assertEquals(Delivery.Send, box.action(other, 11000))
        assertEquals(Delivery.Review, box.action(other.copy(revision = 4), 13000))
        assertEquals(Delivery.Review, box.action(other.copy(instance = "new"), 13000))
    }

    @Test fun expiredTimersNeverRestartOrReplay() {
        assertEquals(Delivery.Expired, box.action(null, 121000))
        assertNull(box.localAt(121000))
        assertEquals(Delivery.Expired, box.action(idle.copy(now = 121001), 120000))
    }

    @Test fun lostAcknowledgementRetriesSameIdEvenAfterRevisionMoves() {
        val sent = box.prepare()
        assertTrue(disk.value!!.attempted)
        box.received(sent, null)
        val restarted = Outbox(disk)
        assertEquals(Delivery.Send, restarted.action(other, 11000))
        assertEquals(sent, restarted.prepare())
        restarted.received(sent, Receipt("replay", 3))
        assertNull(disk.value)
    }

    @Test fun refusalStopsRetriesAndOldResponsesDoNotClearANewerChoice() {
        val sent = box.prepare()
        box.received(sent, Receipt("invalid", 0))
        assertEquals(Delivery.Review, box.action(idle, 11000))
        val changed = start.copy(id = "second", choice = "queue", expected = 3)
        box.stage(changed)
        box.received(sent, Receipt("applied", 3))
        assertEquals(changed, disk.value)
        assertNull(box.localAt(2000))
    }
}
