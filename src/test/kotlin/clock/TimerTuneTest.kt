package clock.probe

import org.junit.Assert.*
import org.junit.Test

class TimerTuneTest {
    @Test fun previewPlaysOnlyTheSelectedSoundAndNeverWhenMuted() {
        assertTrue(soundPreview(false, true).isEmpty())
        assertTrue(soundPreview(false, false).isEmpty())
        assertEquals(listOf(TimerCue.Start), soundPreview(true, false))
        assertEquals(listOf(TimerCue.Start, TimerCue.Finish), soundPreview(true, true))
    }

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

    @Test fun everyStartAndFinishUsesMusicOnTheChosenTablet() {
        val chosen = Options(sound = true, timerMusic = true)
        assertTrue(chosen.playsTune())
        assertFalse(chosen.copy(sound = false).playsTune())
        assertFalse(chosen.copy(timerMusic = false).playsTune())
    }

    @Test fun eachTabletRemembersItsOwnChoice() {
        val original = Preferences(options = Options(sound = true))
        val chosen = original.copy(options = original.options.copy(timerMusic = true))
        assertEquals(chosen, decode(encode(chosen)))
        assertFalse(decode(encode(original)).options.timerMusic)
    }

    @Test fun linkedTimersMarkStartsAndFinishesOnce() {
        val cue = LinkedFinish()
        val slots = listOf(Slot("Leave home", 1000, 61000))
        val clock = Mirror(DisplaySnapshot(1, 0, null, null), 0, Week("test", 1, 120000, slots))
        assertFalse(cue.update(clock, 0, true, false))
        assertTrue(cue.update(clock, 1000, true, false))
        assertEquals(TimerCue.Start, cue.cue)
        assertFalse(cue.update(clock, 2000, true, false))
        assertNull(cue.cue)
        assertTrue(cue.update(clock, 61000, true, false))
        assertEquals(TimerCue.Finish, cue.cue)
    }

    @Test fun adjacentStepsGetOneTransition() {
        val cues = LinkedFinish()
        val slots = listOf(Slot("Teeth", 1000, 61000), Slot("Get dressed for bed", 61000, 121000))
        val clock = Mirror(DisplaySnapshot(1, 0, null, null), 0, Week("test", 1, 180000, slots))
        assertFalse(cues.update(clock, 5000, true, false))
        assertTrue(cues.update(clock, 61000, true, false))
        assertEquals(TimerCue.Transition, cues.cue)
        assertFalse(cues.update(clock, 61001, true, false))
        assertNull(cues.cue)
        assertFalse(cues.update(clock, 121000, true, true))
        assertNull(cues.cue)
    }

    @Test fun distinctMusicForStartFinishAndTransition() {
        val tunes = TimerCue.values().map { timerSamples(it, 0) }
        assertEquals(3, tunes.map { it.contentHashCode() }.distinct().size)
        for (samples in tunes) {
            assertTrue(samples.size in 22050..66150)
            assertTrue(samples.max() in 1000..18000)
            assertEquals(0, samples.last().toInt())
        }
    }

    @Test fun tunesHaveASharedOpeningAndDifferentGentleEndings() {
        val a = timerSamples(TimerCue.Start, 0)
        val b = timerSamples(TimerCue.Start, 1)
        assertTrue(a.size in 22050..66150)
        assertTrue(a.max() in 1000..18000)
        assertEquals(0, a.last().toInt())
        assertArrayEquals(a.copyOf(9000), b.copyOf(9000))
        assertFalse(a.contentEquals(b))
    }
}
