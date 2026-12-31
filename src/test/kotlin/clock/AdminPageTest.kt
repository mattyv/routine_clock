package clock.probe

import org.junit.Assert.*
import org.junit.Test

class AdminPageTest {
    @Test fun permitsOnlyThePairedHttpsOrigin() {
        val origin = AdminOrigin.parse("https://clock.example:8443")!!
        assertTrue(origin.permits("https://clock.example:8443/"))
        assertTrue(origin.permits("https://clock.example:8443/planner?week=1"))
        assertTrue(origin.permits("https://clock.example:8443/calendar"))
        assertFalse(origin.permits("https://clock.example/"))
        assertFalse(origin.permits("http://clock.example:8443/"))
        assertFalse(origin.permits("https://clock.example.evil:8443/"))
        assertFalse(origin.permits("https://clock.example:8443@evil.example/"))
        assertFalse(origin.permits("file:///data/local/test"))
        assertFalse(origin.permits("content://clock.example/test"))
    }

    @Test fun rejectsInvalidPairingOrigins() {
        for (value in listOf("http://clock.example", "https://user@clock.example", "https://clock.example/path", "https://clock.example?x=1", "https://clock.example#x", "https://", "https://clock.example:99999")) {
            assertNull(value, AdminOrigin.parse(value))
        }
        assertNotNull(AdminOrigin.parse("https://clock.example/"))
    }

    @Test fun treatsDefaultHttpsPortAsEquivalent() {
        val origin = AdminOrigin.parse("https://clock.example")!!
        assertTrue(origin.permits("https://CLOCK.EXAMPLE:443/calendar"))
        assertFalse(origin.permits("https://clock.example:444/calendar"))
    }
}
