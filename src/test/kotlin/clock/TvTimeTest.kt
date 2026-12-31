package clock.probe

import org.junit.Assert.*
import org.junit.Test

class TvTimeTest {
    @Test fun oneOffOptionInBothParentPanels() {
        assertEquals(1, activities.count { it == "TV time" })
        assertEquals("15", linkedTimers.toMap()["TV time"])
        assertNull(Preferences().session.current)
        assertTrue(Preferences().session.queue.isEmpty())
    }

    @Test fun tvArtworkRecognizesTypedNames() {
        assertTrue(isTelevision("TV time"))
        assertTrue(isTelevision(" tv "))
        assertFalse(isTelevision("Playtime"))
    }
}
