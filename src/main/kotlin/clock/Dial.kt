package clock.probe

import RoutineClock.__default as Rules
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val TURN = 360f
private val digitalTime = DateTimeFormatter.ofPattern("h:mm", Locale.US)

// Angles run clockwise from twelve. Only the text rounds up to whole minutes.
internal class Dial(time: LocalTime, remaining: Long?) {
    private val elapsed = time.toNanoOfDay() / 1_000_000
    private val left = remaining?.coerceAtLeast(0) ?: 0L
    val timeLabel: String = time.format(digitalTime)
    val hourAngle = (elapsed % (12 * HOUR_MS)) * TURN / (12 * HOUR_MS)
    val minuteAngle = (elapsed % HOUR_MS) * TURN / HOUR_MS
    val sweep = left.coerceAtMost(HOUR_MS) * TURN / HOUR_MS
    val deadlineAngle = (minuteAngle + sweep) % TURN
    val minutes = Rules.DisplayMinutes(left.toBigInteger()).toLong()
}
