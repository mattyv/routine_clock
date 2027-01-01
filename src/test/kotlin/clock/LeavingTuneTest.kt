package clock.probe

import org.junit.Assert.*
import org.junit.Test

class LeavingTuneTest {
    @Test fun previousTabletSettingsKeepSoundWithoutOptingIn() {
        val old = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(old).use {
            it.writeInt(1)
            it.writeBoolean(false)
            it.writeInt(0)
            it.writeLong(7)
            it.writeLong(0)
            it.writeBoolean(false)
            it.writeInt(1200)
            it.writeInt(400)
            it.writeBoolean(true)
            it.writeInt(45)
            it.writeInt(0)
            it.writeInt(0)
        }
        val restored = decode(old.toByteArray())
        assertEquals(7L, restored.session.revision)
        assertEquals(Options(1200, 400, true, 45, false), restored.options)
    }

    @Test fun onlyDepartureActivitiesUseTheTuneOnTheChosenTablet() {
        val chosen = Options(sound = true, leavingTune = true)
        assertTrue(chosen.playsTune("Leave home"))
        assertTrue(chosen.playsTune("Shoes on"))
        assertFalse(chosen.playsTune("TV time"))
        assertFalse(chosen.playsTune(null))
        assertFalse(chosen.copy(sound = false).playsTune("Leave home"))
        assertFalse(chosen.copy(leavingTune = false).playsTune("Leave home"))
    }

    @Test fun eachTabletRemembersItsOwnChoice() {
        val original = Preferences(options = Options(sound = true))
        val chosen = original.copy(options = original.options.copy(leavingTune = true))
        assertEquals(chosen, decode(encode(chosen)))
        assertFalse(decode(encode(original)).options.leavingTune)
    }

    @Test fun onlyEligibleLeavingStartsReplaceTheChime() {
        val cue = LinkedFinish()
        val slots = listOf(Slot("Leave home", 1000, 61000))
        val clock = Mirror(DisplaySnapshot(1, 0, null, null), 0, Week("test", 1, 120000, slots))
        assertFalse(cue.update(clock, 0, true, false))
        assertTrue(cue.update(clock, 1000, true, false))
        assertEquals("Leave home", cue.startedName)
        assertFalse(cue.update(clock, 2000, true, false))
        assertNull(cue.startedName)
        assertTrue(cue.update(clock, 61000, true, false))
        assertNull(cue.startedName)
    }

    @Test fun tunesHaveASharedOpeningAndDifferentGentleEndings() {
        val a = leavingSamples(0)
        val b = leavingSamples(1)
        assertTrue(a.size in 22050..66150)
        assertTrue(a.max() in 1000..18000)
        assertEquals(0, a.last().toInt())
        assertArrayEquals(a.copyOf(9000), b.copyOf(9000))
        assertFalse(a.contentEquals(b))
    }
}
