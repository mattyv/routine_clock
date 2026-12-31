package clock.probe

import RoutineClock.__default as Rules
import java.io.InputStream
import java.math.BigInteger

private data class Result(val millis: BigInteger, val minutes: BigInteger, val allowed: Boolean)

private data class Example(
    val name: String, val now: BigInteger, val deadline: BigInteger,
    val running: Boolean, val confirmed: Boolean,
    val expected: BigInteger, val current: BigInteger, val wanted: Result
) {
    fun verify(): Result {
        val remaining = Rules.RemainingMillis(now, deadline)
        val allowed = Rules.MayStart(running, confirmed, expected, current)
        val actual = Result(remaining, Rules.DisplayMinutes(remaining), allowed)
        check(actual == wanted) { "$name expected $wanted, got $actual" }
        return actual
    }
}

data class Report(
    val count: Int, val offer: String, val breakfast: String, val lastTick: String, val deadline: String,
    val departure: String, val replace: String, val stale: String
)

fun checkClock(input: InputStream, commands: InputStream): Report = input.bufferedReader().useLines { lines ->
    val examples = lines.drop(1).map(::parseExample).toList()
    val results = examples.associate { it.name to it.verify() }
    check(results.size == examples.size) { "Duplicate example name" }
    summarize(results, checkCommands(commands))
}

private fun summarize(results: Map<String, Result>, commands: CommandReport): Report {
    fun minutes(name: String) = "${results.getValue(name).minutes} min"
    fun decision(name: String) = if (results.getValue(name).allowed) "Allowed" else "Blocked"
    return Report(
        results.size + commands.count, "${commands.offeredMinutes} min", minutes("breakfast"), minutes("lastTick"), minutes("deadline"),
        decision("departure"), decision("replace"), decision("stale")
    )
}

// Only this reader depends on fixture field order.
private fun parseExample(line: String): Example {
    val f = line.split(' ')
    return Example(
        f[0], f[1].toBigInteger(), f[2].toBigInteger(),
        f[3].toBooleanStrict(), f[4].toBooleanStrict(),
        f[5].toBigInteger(), f[6].toBigInteger(),
        Result(f[7].toBigInteger(), f[8].toBigInteger(), f[9].toBooleanStrict())
    )
}
