package clock.probe

import RoutineClock.Request
import RoutineClock.Timer
import RoutineClock.__default as Rules
import dafny.DafnySequence
import dafny.TypeDescriptor
import java.math.BigInteger

data class TimerState(
    val activity: BigInteger, val started: BigInteger, val ends: BigInteger,
    val revision: BigInteger, val applied: List<BigInteger>
)

data class TimerDecision(val state: TimerState, val status: String, val offer: BigInteger)

data class TimerCommand(
    val now: BigInteger, val id: BigInteger, val expected: BigInteger,
    val request: Request, val cutoff: BigInteger, val minima: List<BigInteger>
) {
    fun applyTo(state: TimerState): TimerDecision {
        val result = Rules.Apply(state.generated(), now, id, expected, request, cutoff, minima.generated())
        return TimerDecision(result.dtor_state().snapshot(), result.dtor_status().verbatimString(), result.dtor_offer())
    }
}

// Generated Java types and sequence conversions stay at this boundary.
private fun List<BigInteger>.generated() = DafnySequence.fromList(TypeDescriptor.BIG_INTEGER, this)
private fun TimerState.generated() = Timer.create(activity, started, ends, revision, applied.generated())
private fun Timer.snapshot() = TimerState(
    dtor_activity(), dtor_started(), dtor_ends(), dtor_revision(), dtor_applied().toList()
)
