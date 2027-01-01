package clock.probe

import org.junit.Assert.*
import org.junit.Test

class UpdateCheckTest {
    private val installed = AppIdentity("clock.probe", 3, "trusted")
    private val update = installed.copy(version = 4)
    private val idle = Review("home", 10, 12000, null)

    @Test fun onlyTheExpectedNewReleaseFromTheSameSigner() {
        assertTrue(installed.accepts(update, 4))
        assertFalse(installed.accepts(update.copy(name = "other"), 4))
        assertFalse(installed.accepts(update.copy(signer = "another"), 4))
        assertFalse(installed.accepts(update.copy(debug = true), 4))
        assertFalse(installed.accepts(update, 5))
        assertFalse(installed.accepts(installed, 3))
        assertFalse(installed.accepts(update.copy(version = 1), 1))
        assertFalse(installed.copy(signer = "").accepts(update.copy(signer = ""), 4))
    }

    @Test fun requireAnIdleClockAndFreshParentReview() {
        assertTrue(canInstallUpdate(true, false, idle, null))
        assertFalse(canInstallUpdate(false, false, idle, null))
        assertFalse(canInstallUpdate(true, true, idle, null))
        assertFalse(canInstallUpdate(true, false, null, null))
        assertFalse(canInstallUpdate(true, false, idle.copy(current = DisplayStep("Active", 13000)), null))
        for (warning in listOf(true, false)) {
            assertFalse(canInstallUpdate(true, false, idle, FaceCountdown("Step", "", 500, warning)))
        }
    }
}
