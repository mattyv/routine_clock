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

    @Test fun automaticInstallNeedsConsentAndAnIdleCurrentDisplay() {
        val screen = Mirror(DisplaySnapshot(10, idle.now, null, null), 100, Week("home", 1, 100000, emptyList()))
        fun allowed(home: Boolean = true, uptime: Long = MINUTE, enabled: Boolean = true, permitted: Boolean = true, idleScreen: Boolean = true,
                    attempted: Int = 0, mirror: Mirror? = screen, pending: Boolean = false, review: Review? = idle) =
            allowAutomaticInstall(home, uptime, enabled, permitted, idleScreen, 5, attempted, mirror, 100, pending, review)
        assertTrue(allowed())
        assertFalse(allowed(home = false))
        assertFalse(allowed(uptime = MINUTE - 1))
        assertTrue(allowed(attempted = 4))
        assertFalse(allowed(enabled = false))
        assertFalse(allowed(permitted = false))
        assertFalse(allowed(idleScreen = false))
        assertFalse(allowed(attempted = 5))
        assertFalse(allowed(mirror = null))
        assertFalse(allowed(mirror = screen.copy(week = null)))
        assertFalse(allowed(review = idle.copy(instance = "another")))
        assertFalse(allowed(pending = true))
        assertFalse(allowed(review = null))
        assertFalse(allowed(review = idle.copy(revision = 11)))
        assertFalse(allowed(mirror = screen.copy(snapshot = screen.snapshot.copy(current = DisplayStep("Teeth", 20000)))))
        val week = Week("home", 10, 100000, listOf(Slot("Reading", 15000, 25000)))
        assertFalse(allowed(mirror = screen.copy(week = week)))
    }
}
