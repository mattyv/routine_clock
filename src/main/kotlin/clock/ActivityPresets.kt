package clock.probe

internal val activities = listOf("Get dressed", "Breakfast", "Brush teeth", "Leave home", "Reading", "Playtime", "TV time")
internal val linkedTimers = listOf("Brush teeth" to "2", "Get dressed" to "15", "Breakfast" to "20", "TV time" to "15")

internal fun isTelevision(name: String) = when (name.trim().lowercase()) {
    "tv", "tv time" -> true
    else -> false
}
