package clock.probe

import org.junit.Assert.*
import org.junit.Test

class ParentPinTest {
    @Test fun setupRequiresMatchingNumericEntriesAndResetsWhenCancelled() {
        val first = PinGate(PinRecord())
        for (bad in listOf("", "123", "12ab", "123456789", "１２３４")) {
            assertEquals(PinResult.INVALID, first.enter(bad.toCharArray(), 0))
        }
        val pin = "0012".toCharArray()
        assertEquals(PinResult.CONFIRM, first.enter(pin, 0))
        assertArrayEquals(CharArray(pin.size), pin)
        assertEquals(PinRecord(), first.record)
        val next = PinGate(first.record)
        assertEquals(PinResult.CONFIRM, next.enter("0012".toCharArray(), 0))
        assertEquals(PinResult.MISMATCH, next.enter("1111".toCharArray(), 0))
        assertEquals(PinRecord(), next.record)
        assertEquals(PinResult.CONFIRM, next.enter("0012".toCharArray(), 0))
        assertEquals(PinResult.GRANTED, next.enter("0012".toCharArray(), 0))
    }

    @Test fun newSaltOnSetupAndNoChangeUntilConfirmed() {
        val stored = create("00001111")
        assertNotNull(stored.verifier)
        assertNotEquals("00001111", stored.verifier)
        assertNotEquals(stored.verifier, create("00001111").verifier)
        val change = PinGate(stored, changing = true)
        assertEquals(PinResult.CONFIRM, change.enter("5678".toCharArray(), 0))
        assertEquals(stored, change.record)
        assertEquals(PinResult.GRANTED, change.enter("5678".toCharArray(), 0))
        val again = PinGate(change.record)
        assertEquals(PinResult.DENIED, again.enter("00001111".toCharArray(), 0))
        assertEquals(PinResult.GRANTED, again.enter("5678".toCharArray(), 0))
    }

    @Test fun fiveFailuresBlockEvenCorrectPinAcrossReopensUntilCooldownEnds() {
        var state = create("1234")
        repeat(5) { i ->
            val fresh = PinGate(state)
            val expected = if (i == 4) PinResult.LOCKED else PinResult.DENIED
            assertEquals(expected, fresh.enter("4321".toCharArray(), 100))
            state = fresh.record
        }
        val fresh = PinGate(state)
        assertEquals(PinResult.LOCKED, fresh.enter("1234".toCharArray(), 30_099))
        assertEquals(PinResult.GRANTED, fresh.enter("1234".toCharArray(), 30_100))
        assertEquals(0, fresh.record.failures)
        assertEquals(0L, fresh.record.retryAt)
    }

    private fun create(pin: String): PinRecord {
        val gate = PinGate(PinRecord())
        assertEquals(PinResult.CONFIRM, gate.enter(pin.toCharArray(), 0))
        assertEquals(PinResult.GRANTED, gate.enter(pin.toCharArray(), 0))
        return gate.record
    }
}
