package clock.probe

import RoutineClock.__default as Rules
import java.io.InputStream

fun checkLifecycle(input: InputStream): Int = input.bufferedReader().useLines { lines ->
    lines.drop(1).onEach(::checkRow).count()
}

// Keep the NAS fixture column order local to this reader.
private fun checkRow(line: String) {
    val fields = line.split(' ')
    fun number(index: Int) = fields[index].toBigInteger()
    fun flag(index: Int) = fields[index].toBooleanStrict()
    val quiet = Rules.Quiet(number(6), number(7), number(8))
    val now = number(1)
    val end = number(2)
    val result = listOf(
        Rules.PauseMillis(now, end), Rules.ResumeDeadline(now, number(3)),
        Rules.ExpiryAction(now, end, flag(4)), Rules.ShouldChime(flag(5), quiet, now, end), quiet
    )
    check(result.map { it.toString() } == fields.drop(9)) { "Lifecycle check failed for ${fields.first()}" }
}
