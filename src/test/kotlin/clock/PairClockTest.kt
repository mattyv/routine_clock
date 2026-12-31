package clock.probe

import org.junit.Assert.*
import org.junit.Test

class PairClockTest {
    private val read = "r".repeat(32)
    private val command = "c".repeat(32)
    private val config get() = "https://nas.example $read $command"

    @Test fun parsesConfigurationAndRejectsInvalidInputs() {
        val link = TabletLink.parse(config)
        assertEquals("https://nas.example", link.origin)
        assertEquals(read, link.readToken)
        assertEquals(command, link.commandToken)
        listOf("http://nas.example $read $command", "https://nas.example $read $read",
            "https://nas.example $read\n$command", "$config extra").forEach {
            assertThrows(IllegalArgumentException::class.java) { TabletLink.parse(it) }
        }
    }

    @Test fun acceptsOnlyMatchingAuthenticatedResponses() {
        val review = Review("home", 1, 1000, null, "", 0)
        val snapshot = DisplaySnapshot(1, 1000, null, null)
        val matching = Mirror(snapshot, 100, Week("home", 1, 2000, emptyList()))
        val other = matching.copy(week = matching.week!!.copy(instance = "other"))
        assertTrue(pairingMatches(review, matching))
        assertFalse(pairingMatches(null, matching))
        assertFalse(pairingMatches(review, null))
        assertFalse(pairingMatches(review, other))
        assertFalse(pairingMatches(review, matching.copy(week = null)))
    }
}
