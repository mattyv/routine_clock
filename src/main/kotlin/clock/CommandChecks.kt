package clock.probe

import RoutineClock.Request
import RoutineClock.__default as Rules
import java.io.InputStream
import java.math.BigInteger

private data class CommandCase(
    val name: String, val before: TimerState, val command: TimerCommand, val wanted: TimerDecision
) {
    fun verify(): TimerDecision {
        val actual = command.applyTo(before)
        check(actual == wanted) { "$name expected $wanted, got $actual" }
        check(command.applyTo(actual.state).state == actual.state) { "$name changed on replay" }
        return actual
    }
}

data class CommandReport(val count: Int, val offeredMinutes: BigInteger)

fun checkCommands(input: InputStream): CommandReport = input.bufferedReader().useLines { lines ->
    val examples = lines.drop(1).map(::readCommand).toList()
    val decisions = examples.associate { it.name to it.verify() }
    check(decisions.size == examples.size) { "Duplicate command example" }
    CommandReport(decisions.size, Rules.DisplayMinutes(decisions.getValue("offerFive").offer))
}

// Shared command fixtures use signed millisecond fields and comma-separated lists.
private fun readCommand(line: String): CommandCase {
    val f = line.split(' ')
    fun number(i: Int) = f[i].toBigInteger()
    fun numbers(i: Int) = if (f[i] == "-") emptyList() else f[i].split(',').map { it.toBigInteger() }
    fun state(i: Int) = TimerState(number(i), number(i+1), number(i+2), number(i+3), numbers(i+4))
    val request = when (f[9]) {
        "start" -> Request.create_Start(number(10), number(11), f[12].toBooleanStrict())
        "extend" -> Request.create_Extend(number(11))
        else -> error("Unknown request in $line")
    }
    return CommandCase(
        f[0], state(1), TimerCommand(number(6), number(7), number(8), request, number(13), numbers(14)),
        TimerDecision(state(17), f[15], number(16))
    )
}
