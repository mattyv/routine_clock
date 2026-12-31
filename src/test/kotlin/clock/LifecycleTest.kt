package clock.probe

import org.junit.Test
import org.junit.Assert.assertEquals

class LifecycleTest {
    @Test fun sharedLifecycle() {
        val input = requireNotNull(javaClass.getResourceAsStream("/lifecycle.txt"))
        assertEquals(14, checkLifecycle(input))
    }
}
