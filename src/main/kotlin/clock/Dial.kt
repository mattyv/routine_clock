package clock.probe

import RoutineClock.__default as Rules
import java.time.LocalTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val TURN = 360f
private val digitalTime = DateTimeFormatter.ofPattern("h:mm", Locale.US)

// Angles run clockwise from twelve. Only the text rounds up to whole minutes.
internal class Dial(time: LocalTime, remaining: Long?, slots: List<Slot> = emptyList(), zone: ZoneId = ZoneId.systemDefault()) {
    private val elapsed = time.toNanoOfDay() / 1_000_000
    private val left = remaining?.coerceAtLeast(0) ?: 0L
    val timeLabel: String = time.format(digitalTime)
    val startLabel = (slots.firstOrNull()?.let { Instant.ofEpochMilli(it.start).atZone(zone).toLocalTime() }
        ?: time.plusNanos(left * 1_000_000)).format(digitalTime)
    val hourAngle = (elapsed % (12 * HOUR_MS)) * TURN / (12 * HOUR_MS)
    val minuteAngle = (elapsed % HOUR_MS) * TURN / HOUR_MS
    val sectors = slots.map { it.sector(zone) }
    val startAngle = sectors.firstOrNull()?.angle ?: minuteAngle
    val sweep = sectors.firstOrNull()?.degrees ?: degrees(left)
    val deadlineAngle = (minuteAngle + degrees(left)) % TURN
    val minutes = Rules.DisplayMinutes(left.toBigInteger()).toLong()
}

internal data class Sector(val name: String, val angle: Float, val degrees: Float, val untimed: Boolean = false)

private fun degrees(ms: Long) = ms.coerceIn(0L, HOUR_MS) * TURN / HOUR_MS

private fun Slot.sector(zone: ZoneId): Sector {
    val local = Instant.ofEpochMilli(start).atZone(zone).toLocalTime()
    val angle = degrees(local.toNanoOfDay() / 1_000_000 % HOUR_MS)
    return Sector(name, angle, degrees(end - start), untimed)
}
