package clock.probe

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineTest {
    @Test fun sharedOfflineCases() {
        assertEquals(14, checkOffline(requireNotNull(javaClass.getResourceAsStream("/offline.txt"))))
    }
}
