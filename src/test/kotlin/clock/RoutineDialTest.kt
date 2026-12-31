package clock.probe

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.ZoneOffset

class RoutineDialTest {
    private val steps = listOf(
        Slot("Get dressed", 36 * MINUTE, 38 * MINUTE),
        Slot("Breakfast", 38 * MINUTE, 58 * MINUTE),
        Slot("Brush teeth", 58 * MINUTE, 60 * MINUTE)
    )
    private fun mirror(at: Long, slots: List<Slot>, instance: String = "clock") =
        Mirror(DisplaySnapshot(1, at, null, null), at, Week(instance, 1, 300 * MINUTE, slots))

    @Test fun oneFaceThroughWarningAndEveryStep() {
        val day = mirror(0, steps + Slot("Dinner", 80 * MINUTE, 90 * MINUTE))
        for (minute in listOf(26L, 36L, 37L, 38L, 47L, 59L)) {
            val face = day.countdownAt(minute * MINUTE)!!
            assertEquals(steps, face.slices)
        }
        assertEquals(11 * MINUTE, day.countdownAt(47 * MINUTE)?.left)
        assertNull(day.countdownAt(60 * MINUTE))
    }

    @Test fun refreshKeepsCompletedSlicesButUsesChangedFuture() {
        val changed = steps.last().copy(name = "Shoes")
        val cached = mirror(0, steps)
        val fresh = cached.acceptWeek(mirror(41 * MINUTE, listOf(steps[1], changed)))
        assertEquals(steps.take(2) + changed, fresh.countdownAt(41 * MINUTE)?.slices)
        val other = fresh.acceptWeek(mirror(42 * MINUTE, listOf(steps[1]), "other"))
        assertEquals(listOf(steps[1]), other.countdownAt(42 * MINUTE)?.slices)
    }

    @Test fun handMovesThroughTheSameBreakfastSector() {
        val first = Dial(java.time.LocalTime.of(7, 38), 20 * MINUTE, listOf(steps[1]), ZoneOffset.UTC)
        val halfway = Dial(java.time.LocalTime.of(7, 48), 10 * MINUTE, listOf(steps[1]), ZoneOffset.UTC)
        assertEquals(228f, first.startAngle, 0.001f)
        assertEquals(first.startAngle, halfway.startAngle, 0.001f)
        assertEquals(120f, halfway.sweep, 0.001f)
        assertEquals(288f, halfway.minuteAngle, 0.001f)
    }

    @Test fun localCountdownKeepsItsWholeSliceAcrossTwelve() {
        val start = Moment(55 * MINUTE, 0, 1, ZoneOffset.UTC)
        val timer = start(Session(), start, Plan("Reading", 10 * MINUTE), 0).state
        val expected = listOf(Slot("Reading", 55 * MINUTE, 65 * MINUTE))
        for (age in listOf(0L, 6 * MINUTE)) {
            val now = start.copy(wall = start.wall + age, elapsed = age)
            val dial = Dial(now.local.toLocalTime(), remaining(timer, now), timer.faceSlots(), now.zone)
            assertEquals(expected, timer.faceSlots())
            assertEquals(330f, dial.startAngle, 0.001f)
            assertEquals(60f, dial.sweep, 0.001f)
        }
    }

    @get:Rule val folder = TemporaryFolder()

    @Test fun pendingOfflineTimerSurvivesReopeningWithoutShrinking() {
        var wall = 36 * MINUTE
        fun tablet() = PreviewSession(1234, folder.root, wallTime = { wall }, elapsedTime = { wall })
        val clock = tablet()
        clock.newEdit("Leave home", 48 * MINUTE, "start", null)
        wall += 4 * MINUTE
        val expected = listOf(Slot("Leave home", 36 * MINUTE, 48 * MINUTE))
        assertEquals(expected, clock.childClock()?.countdownAt(wall)?.slices)
        assertEquals(expected, tablet().childClock()?.countdownAt(wall)?.slices)
    }

    @Test fun fullTurnsUseFixedGroupsWithoutOverlap() {
        val sequence = listOf(Slot("Read", 0, 40 * MINUTE), Slot("Music", 40 * MINUTE, 60 * MINUTE),
            Slot("Dinner", 60 * MINUTE, 90 * MINUTE), Slot("Play", 90 * MINUTE, 180 * MINUTE))
        val clock = mirror(0, sequence)
        assertEquals(sequence.take(2), clock.countdownAt(59 * MINUTE)?.slices)
        assertEquals(listOf(sequence[2]), clock.countdownAt(60 * MINUTE)?.slices)
        assertEquals(listOf(sequence[3]), clock.countdownAt(179 * MINUTE)?.slices)
    }

    @Test fun savedWeekKeepsPriorStepsAfterTwoPollsAndARestart() {
        val clock = mirror(0, steps)
        val breakfast = clock.acceptWeek(mirror(40 * MINUTE, steps.drop(1)))
        val teeth = breakfast.acceptWeek(mirror(59 * MINUTE, steps.drop(2)))
        val disk = WeekDisk(folder.newFile(), 1)
        disk.save(teeth.copy(snapshot = teeth.frameAt(59 * MINUTE)))
        assertEquals(steps, disk.load(59 * MINUTE)?.countdownAt(59 * MINUTE)?.slices)
    }
}
