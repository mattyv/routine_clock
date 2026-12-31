package clock.probe

import java.time.ZoneId
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class LocalTimerTest {
    private val at = Moment(Instant.parse("2026-12-31T11:59:00Z").toEpochMilli(), 5000L, 2, ZoneId.of("UTC"))
    private val brush = Plan("Brush teeth", 2 * MINUTE)
    private val cereal = Plan("Breakfast", 5 * MINUTE)
    private val timer = Session(Running(brush, at, at.wall + 2 * MINUTE), revision = 1)
    private fun after(ms: Long) = at.copy(wall = at.wall + ms, elapsed = at.elapsed + ms)

    @Test fun blackUntilTapOrCountdown() {
        assertFalse(visible(Session(), at, 0))
        assertTrue(visible(Session(), after(14999), at.elapsed + REVEAL))
        assertFalse(visible(Session(), after(15000), at.elapsed + REVEAL))
        assertTrue(visible(timer, at, 0))
        val free = start(Session(), at, Plan("Reading"), 0).state
        assertEquals("Reading", free.current?.plan?.name)
        assertFalse(visible(free, at, 0))
    }

    @Test fun twoMinuteBrushingChimesOnceAcrossNoon() {
        val sound = Options(sound = true)
        val last = after(119999)
        assertEquals(1L, remaining(timer, last))
        assertEquals(1L, nextWake(timer, last, 0))
        assertFalse(tick(timer, last, sound).chime)
        val result = tick(timer, after(120000), sound)
        assertTrue(result.chime)
        assertNull(result.session.current)
        assertFalse(tick(result.session, after(120001), sound).chime)
        assertTrue(visible(result.session, after(139999), 0))
        assertFalse(visible(result.session, after(140000), 0))
        assertFalse(tick(timer, after(135000), sound).chime)
    }

    @Test fun transitionSignalsCompletionWithoutDelayingBreakfast() {
        val result = tick(timer.copy(queue = listOf(cereal)), after(120000), Options())
        assertEquals("Brush teeth", result.finished)
        assertEquals("Breakfast", result.session.current?.plan?.name)
        assertEquals(5 * MINUTE, remaining(result.session, after(120000)))
        assertFalse(result.chime)
        assertEquals(20000L, result.ringFor)
    }

    @Test fun quietAcrossMidnight() {
        val night = Options(22*60, 7*60, true)
        val bedtime = at.copy(zone = ZoneId.of("Pacific/Auckland"))
        assertTrue(quiet(night, bedtime))
        assertFalse(quiet(night, at))
        assertFalse(tick(timer, after(120000).copy(zone=bedtime.zone), night).chime)
        assertFalse(visible(tick(timer, after(120000).copy(zone=bedtime.zone), night).session, after(120000), 0))
    }

    @Test fun wallChangesAndReboot() {
        assertEquals(90000L, remaining(timer, after(30000).copy(wall = at.wall + 999999)))
        assertEquals(90000L, remaining(timer, after(30000).copy(boot = 3, elapsed = 100)))
        val deadline = start(Session(), at, Plan("Leave", deadline = at.wall + 120000), 0).state
        assertEquals(5000L, remaining(deadline, at.copy(wall = at.wall + 115000)))
        assertNull(tick(timer, after(150000).copy(boot = 3), Options(sound=true)).session.current)
    }

    @Test fun pauseResumeAndExtend() {
        val frozen = control(timer, after(10000), Control.Pause).state
        assertEquals(110000L, remaining(frozen, after(300000).copy(boot=3)))
        val resumed = control(frozen, after(300000), Control.Resume).state
        assertEquals(110000L, remaining(resumed, after(300000)))
        val extended = control(resumed, after(300000), Control.Extend, MINUTE).state
        assertEquals(170000L, remaining(extended, after(300000)))
        assertNull(control(extended, after(301000), Control.Cancel).state.current)
    }

    @Test fun explicitReplacementAndQueue() {
        assertEquals("conflict", start(timer, at, cereal, 1).message)
        assertEquals(timer, start(timer, at, cereal, 0, Choice.Replace).state)
        assertEquals(cereal, start(timer, at, cereal, 1, Choice.Replace).state.current?.plan)
        val queued = start(timer, at, cereal, 1, Choice.Queue).state
        assertEquals(timer.current, queued.current)
        assertEquals(cereal, control(queued, at, Control.Skip).state.current?.plan)
        val waiting = control(queued, at, Control.Wait).state
        assertTrue(waiting.waiting)
        assertEquals(cereal, tick(waiting, after(120000), Options()).session.current?.plan)
        assertEquals(290000L, remaining(tick(queued, after(130000), Options()).session, after(130000)))
        assertNull(tick(queued, after(500000), Options()).session.current)
    }

    @Test fun nextCivilDeadlineCrossesMidnight() {
        val late = after(12*60*MINUTE)
        assertEquals(late.wall + 3*MINUTE, nextDeadline(late, 0, 2))
    }

    @Test fun reservedPreparationLimitsOffer() {
        val leaving = Plan("Leave home", deadline = at.wall + 12 * MINUTE)
        val morning = timer.copy(queue=listOf(cereal, leaving))
        val offer = control(morning, at, Control.Extend, 10 * MINUTE)
        assertEquals(morning, offer.state)
        assertEquals("offer", offer.message)
        assertEquals(at.wall+7*MINUTE, control(morning, at, Control.Extend, 5 * MINUTE).state.current?.end)
        assertEquals("invalid", start(morning, at, Plan("Playtime", 20*MINUTE), 1, Choice.Replace).message)
    }

    @Test fun impossibleQueuedDeadlinesAndAmbiguousPlans() {
        val tooSoon = Plan("Leave home", deadline = at.wall + MINUTE)
        assertEquals("invalid", start(timer, at, tooSoon, 1, Choice.Queue).message)
        val ambiguous = Plan("Mixed", MINUTE, at.wall + 10000)
        assertEquals("invalid", start(Session(), at, ambiguous, 0).message)
    }

    @Test fun neverRewindToExpiredCompletion() {
        val ended = tick(timer, after(120000), Options()).session
        val cleared = tick(ended, after(140000), Options()).session
        assertFalse(visible(cleared, after(125000), 0))
    }

    @Test fun chimeConsumedAfterRestartAndNotReplayed() {
        val result = tick(timer, after(120000).copy(boot=3, elapsed=120), Options(sound=true))
        assertFalse(result.chime)
    }

    @Test fun fixedDepartureCannotMoveByChangingDuration() {
        val plan = Plan("Leave home", deadline = at.wall + 5 * MINUTE)
        val departure = start(Session(), at, plan, 0).state
        for (op in listOf(Control.Pause, Control.Extend)) {
            assertEquals(Change(departure, "invalid"), control(departure, at, op, MINUTE))
        }
    }

    @Test fun runningTimerReturnsToElapsedTimeAfterReboot() {
        val restored = after(30000).copy(boot = 3, elapsed = 100)
        val recovered = tick(timer, restored, Options()).session
        val jump = restored.copy(wall = restored.wall + 3600000, elapsed = 1100)
        assertEquals(89000L, remaining(recovered, jump))
        assertEquals(at.wall, recovered.current?.start?.wall)
    }

    @Test fun recoveredQueueCannotChimeForMissedSteps() {
        val reboot = after(7 * MINUTE).copy(boot = 3, elapsed = 20)
        val queued = timer.copy(queue = listOf(cereal))
        val result = tick(queued, reboot, Options(sound = true))
        assertFalse(result.chime)
        assertFalse(visible(result.session, reboot, 0))
    }

    @Test fun adjustedWallDeadlineSurvivesSubsequentRestart() {
        val jump = after(30000).copy(wall = at.wall + 3630000)
        val saved = tick(timer, jump, Options()).session
        val reboot = jump.copy(wall = jump.wall + 10000, elapsed = 300, boot = 3)
        assertEquals(80000L, remaining(saved, reboot))
        assertEquals(90000L, remaining(saved, jump))
        assertEquals(at.wall, saved.current?.start?.wall)
    }

    @Test fun missedDeadlineInQueueCannotBackdateTheNextStep() {
        val departure = Plan("Leave", deadline = at.wall + 3 * MINUTE)
        val queued = timer.copy(queue = listOf(departure, cereal))
        val jump = after(2 * MINUTE).copy(wall = at.wall + 62 * MINUTE)
        val result = tick(queued, jump, Options()).session
        assertEquals(cereal, result.current?.plan)
        assertEquals(5 * MINUTE, remaining(result, jump))
    }

    @Test fun onlyStartingATimedActivityMakesASound() {
        val sound = Options(sound = true)
        val begin = start(Session(), at, brush, 0)
        assertTrue(begin.startChime(at, sound))
        assertTrue(start(timer, at, cereal, 1, Choice.Replace).startChime(at, sound))
        assertFalse(begin.startChime(at, Options()))
        assertFalse(begin.startChime(at, sound.copy(quietStart = 600, quietEnd = 750)))
        assertFalse(start(Session(), at, Plan("Read"), 0).startChime(at, sound))
        assertFalse(start(timer, at, cereal, 1, Choice.Queue).startChime(at, sound))
        assertFalse(start(timer, at, cereal, 1).startChime(at, sound))
        assertFalse(control(timer, at, Control.Extend, MINUTE).startChime(at, sound))
    }
}
