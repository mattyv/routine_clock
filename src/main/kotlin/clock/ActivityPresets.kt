package clock.probe

internal const val LEAVE_HOME = "Leave home"

internal val activities = listOf("Get dressed", "Breakfast", "Brush teeth", LEAVE_HOME, "Reading", "Playtime", "TV time", "Shower")
internal val linkedTimers = listOf("Brush teeth" to "2", "Get dressed" to "15", "Breakfast" to "20", "TV time" to "15", LEAVE_HOME to "15",
    "Reading" to "15", "Playtime" to "15", "Shower" to "15")

internal fun isTelevision(name: String) = when (name.trim().lowercase()) {
    "tv", "tv time" -> true
    else -> false
}
