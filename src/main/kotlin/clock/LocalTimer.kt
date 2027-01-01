package clock.probe

import RoutineClock.__default as Rules
import RoutineClock.Request
import java.math.BigInteger
import java.time.Instant
import java.time.ZoneId

const val MINUTE = 60_000L
const val REVEAL = 15_000L
const val HOLD = 3_000L

data class Moment(val wall: Long, val elapsed: Long, val boot: Int, val zone: ZoneId) {
    val local get() = Instant.ofEpochMilli(wall).atZone(zone)
}

data class Plan(val name: String, val duration: Long? = null, val deadline: Long? = null)
data class Running(val plan: Plan, val start: Moment, val end: Long?, val paused: Long? = null)
data class Session(
    val current: Running? = null, val queue: List<Plan> = emptyList(),
    val revision: Long = 0, val doneUntil: Long = 0, val waiting: Boolean = false
)
data class Options(val quietStart: Int = 0, val quietEnd: Int = 0, val sound: Boolean = false, val brightness: Int = 60, val leavingTune: Boolean = false)
data class Tick(val session: Session, val chime: Boolean = false, val finished: String? = null, val ringFor: Long = 0)
enum class Choice { Ask, Replace, Queue }
enum class Control { Pause, Resume, Skip, Wait, Cancel, Extend }
data class Change(val state: Session, val message: String = "", val offer: Long = 0, val started: Boolean = false)

fun visible(s: Session, now: Moment, revealUntil: Long) =
    now.elapsed < revealUntil || now.wall < s.doneUntil ||
        (!s.waiting && s.current?.end != null && s.current.paused == null)

fun quiet(options: Options, now: Moment) = Rules.Quiet(
    (now.local.toLocalTime().toSecondOfDay() / 60).toBigInteger(),
    options.quietStart.toBigInteger(), options.quietEnd.toBigInteger()
)

// Relative timers follow elapsed time within a boot. Civil deadlines always use wall time.
fun Running.endAt(now: Moment): Long? {
    val original = end ?: return null
    if (plan.deadline != null || now.boot != start.boot) return original
    val elapsed = now.elapsed - start.elapsed
    return now.wall + (original - start.wall) - elapsed
}

fun remaining(s: Session, now: Moment): Long? {
    val current = s.current ?: return null
    return current.paused ?: current.endAt(now)?.let {
        Rules.PauseMillis(now.wall.toBigInteger(), it.toBigInteger()).toLong()
    }
}

private fun resumeAt(now: Moment, duration: Long) =
    Rules.ResumeDeadline(now.wall.toBigInteger(), duration.toBigInteger()).toLong()

private fun Plan.begin(now: Moment): Running {
    val end = deadline ?: duration?.let { resumeAt(now, it) }
    return Running(this, now, end)
}

fun tick(s: Session, now: Moment, options: Options): Tick {
    if (s.doneUntil != 0L && now.wall >= s.doneUntil) return Tick(s.copy(doneUntil = 0))
    val restoring = s.current?.start?.boot?.let { it != now.boot } ?: false
    var state = s
    var ring = false
    var finished: String? = null
    var ringFor = 0L
    fun result(session: Session) = Tick(session, ring, finished, ringFor)
    while (true) {
        val active = state.current ?: return result(state)
        if (active.paused != null) return result(state)
        val end = active.endAt(now) ?: return result(state)
        val action = Rules.ExpiryAction(now.wall.toBigInteger(), end.toBigInteger(), state.queue.isNotEmpty())
        if (action == Rules.NotDue()) {
            val anchored = active.anchor(now, end)
            return result(if (anchored == active) state else state.copy(current = anchored))
        }
        val silent = quiet(options, now) || state.waiting || restoring
        ring = ring || Rules.ShouldChime(options.sound, silent, now.wall.toBigInteger(), end.toBigInteger())
        ringFor = if (silent) 0L else (FINISH_DISPLAY_MS - (now.wall - end)).coerceAtLeast(0L)
        finished = active.plan.name.takeIf { ringFor > 0 }
        if (action == Rules.Complete()) {
            val until = if (silent) 0 else end + FINISH_DISPLAY_MS
            return result(Session(revision = state.revision + 1, doneUntil = until))
        }
        // Consume one queued step each time. A late wake never restarts a missed timer.
        val transition = if (active.plan.deadline == null) end else maxOf(end, active.start.wall)
        val boundary = now.copy(wall = transition, elapsed = now.elapsed - (now.wall - transition))
        state = state.advance(boundary)
    }
}

// Save the new wall deadline for the next boot, keeping the displayed start time.
// Ignore sub-second clock drift to avoid writing a snapshot on every minute tick.
private fun Running.anchor(now: Moment, projectedEnd: Long): Running {
    if (start.boot == now.boot && kotlin.math.abs(projectedEnd - requireNotNull(end)) < 1000L) return this
    val origin = now.elapsed - (now.wall - start.wall)
    return copy(start = start.copy(boot = now.boot, elapsed = origin), end = projectedEnd)
}

private fun Session.advance(now: Moment): Session {
    val next = queue.firstOrNull() ?: return Session(revision = revision + 1)
    return Session(next.begin(now), queue.drop(1), revision + 1)
}

fun start(s: Session, now: Moment, plan: Plan, expected: Long, choice: Choice = Choice.Ask): Change {
    if (expected != s.revision) return Change(s, "stale")
    val candidate = plan.begin(now)
    if (plan.duration != null && plan.deadline != null) return Change(s, "invalid")
    if (plan.name.isBlank() || (candidate.end != null && candidate.end <= now.wall)) return Change(s, "invalid")
    if (choice == Choice.Queue && s.current != null) {
        if (s.queue.size >= 64) return Change(s, "full")
        return validated(s, s.copy(queue = s.queue + plan, revision = s.revision + 1), now)
    }
    val allowed = Rules.MayStart(s.current != null, choice == Choice.Replace,
        expected.toBigInteger(), s.revision.toBigInteger())
    if (!allowed) return Change(s, "conflict")
    return validated(s, Session(candidate, s.queue, s.revision + 1), now).copy(started = true)
}

// Rebuild the local queue horizon from the actual activation time of each step.
private fun validated(original: Session, proposed: Session, now: Moment): Change {
    var cursor = remaining(proposed, now)?.let { now.wall + it }
    for (step in proposed.queue) {
        val deadline = step.deadline
        if (deadline != null && (cursor == null || deadline < cursor)) return Change(original, "invalid")
        cursor = deadline ?: step.duration?.let { duration -> cursor?.plus(duration) }
    }
    return Change(proposed)
}

fun control(s: Session, now: Moment, op: Control, extra: Long = 0L): Change {
    val current = s.current ?: return Change(s, "stale")
    if (current.plan.deadline != null && (op == Control.Pause || op == Control.Extend)) {
        return Change(s, "invalid")
    }
    val left = remaining(s, now)
    fun updated(timer: Running) = validated(s, s.copy(current = timer, revision = s.revision + 1), now)
    return when (op) {
        Control.Cancel -> Change(Session(revision = s.revision + 1))
        Control.Skip -> Change(s.advance(now), started = true)
        Control.Wait -> if (left == null || current.paused != null) Change(s, "invalid")
            else Change(s.copy(waiting = true, revision = s.revision + 1))
        Control.Pause -> if (left == null || left <= 0) Change(s, "invalid")
            else Change(s.copy(current = current.copy(paused = left), revision = s.revision + 1))
        Control.Resume -> if (current.paused == null) Change(s, "invalid")
            else updated(current.withDuration(now, current.paused))
        Control.Extend -> extend(s, now, extra)
    }
}

private fun Running.withDuration(now: Moment, duration: Long) =
    Running(Plan(plan.name, duration), now, resumeAt(now, duration))

private fun extend(s: Session, now: Moment, extra: Long): Change {
    val active = s.current ?: return Change(s, "invalid")
    val left = remaining(s, now) ?: return Change(s, "invalid")
    // Use relative milliseconds in the extension adapter, including a paused budget.
    val state = TimerState(BigInteger.ONE, BigInteger.ZERO, left.toBigInteger(),
        s.revision.toBigInteger(), emptyList())
    val cutoff = s.queue.firstNotNullOfOrNull { it.deadline }
    val budgets = if (cutoff == null) emptyList() else
        s.queue.takeWhile { it.deadline == null }.mapNotNull { it.duration?.toBigInteger() }
    // A queued departure is a deadline marker and can be reached exactly on time.
    val command = TimerCommand(BigInteger.ZERO, (s.revision + 1).toBigInteger(), state.revision,
        Request.create_Extend(extra.toBigInteger()), ((cutoff ?: Long.MAX_VALUE) - now.wall).toBigInteger(), budgets)
    val result = command.applyTo(state)
    if (result.status != "applied") return Change(s, result.status, result.offer.toLong())
    val length = result.state.ends.toLong()
    val changed = if (active.paused == null) active.withDuration(now, length) else active.copy(paused = length)
    return Change(s.copy(current = changed, revision = result.state.revision.toLong()))
}

fun nextDeadline(now: Moment, hour: Int, minute: Int): Long {
    val local = now.local
    val time = local.toLocalDate().atTime(hour, minute)
    val today = time.atZone(now.zone)
    return (if (today.isAfter(local)) today else time.plusDays(1).atZone(now.zone)).toInstant().toEpochMilli()
}

fun nextWake(s: Session, now: Moment, revealUntil: Long): Long {
    val clockEdge = MINUTE - Math.floorMod(now.wall, MINUTE)
    val left = if (s.current?.paused == null) remaining(s, now) else null
    val countdownEdge = left?.let { Math.floorMod(it - 1, MINUTE) + 1 }
    return listOfNotNull(clockEdge, countdownEdge, revealUntil - now.elapsed, s.doneUntil - now.wall)
        .filter { it > 0 }.min()
}

internal fun Change.startChime(now: Moment, options: Options): Boolean {
    val timer = state.current ?: return false
    if (!started || message.isNotEmpty() || timer.end == null) return false
    return Rules.ShouldChime(options.sound, quiet(options, now), now.wall.toBigInteger(), timer.start.wall.toBigInteger())
}
