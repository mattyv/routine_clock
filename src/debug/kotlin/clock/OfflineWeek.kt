package clock.probe

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

internal const val WEEK_BYTES = 2 * 1024 * 1024
private const val HORIZON = 7 * 24 * 60 * 60000L

internal data class Slot(val name: String, val start: Long, val end: Long) {
    fun contains(now: Long) = RoutineClock.__default.InSlot(
        now.toBigInteger(), start.toBigInteger(), end.toBigInteger())

    fun follows(previousEnd: Long, until: Long) = RoutineClock.__default.ValidSlot(
        previousEnd.toBigInteger(), start.toBigInteger(), end.toBigInteger(), until.toBigInteger())
}

internal data class Week(val instance: String, val revision: Long, val until: Long, val slots: List<Slot>) {
    fun active(now: Long) = slots.firstOrNull { it.contains(now) }

    fun frame(base: DisplaySnapshot, now: Long): DisplaySnapshot {
        val step = active(now)
        val next = step?.let { active(it.end) }
        return DisplaySnapshot(base.revision, now, step?.let { DisplayStep(it.name, it.end) }, next?.name)
    }
}

internal fun decodeOffline(data: JSONObject, elapsed: Long): Mirror {
    val snapshot = decodePreview(data)
    val until = data.getLong("untilMs")
    val revision = data.getLong("planRevision")
    require(elapsed >= 0 && revision >= 0 && until > snapshot.nowMs && until <= snapshot.nowMs + HORIZON)
    val week = Week(data.label("instance"), revision, until, decodeSlots(data.getJSONArray("slots"), until))
    val head = week.active(snapshot.nowMs)
    val expected = snapshot.current?.let { DisplayStep(it.name, minOf(it.endsMs, until)) }
    require(head?.let { DisplayStep(it.name, it.end) } == expected)
    return Mirror(snapshot, elapsed, week)
}

private fun decodeSlots(values: JSONArray, until: Long): List<Slot> = buildList {
    var previous = 0L
    for (index in 0 until values.length()) {
        val entry = values.getJSONObject(index)
        val slot = Slot(entry.label("name"), entry.getLong("startMs"), entry.getLong("endsMs"))
        require(slot.follows(previous, until))
        add(slot)
        previous = slot.end
    }
}

// The elapsed-time anchor survives process death on the same boot. After a reboot
// wait for the server rather than inferring elapsed time from an adjustable wall clock.
internal class WeekDisk(private val file: File, private val boot: Int) {
    fun load(elapsed: Long): Mirror? {
        if (boot < 0 || !file.isFile || file.length() > WEEK_BYTES + 1024) return null
        return try {
            val data = JSONObject(file.readText())
            if (data.getInt("boot") != boot) return null
            val received = data.getLong("received")
            if (received !in 0..elapsed) return null
            val saved = decodeOffline(data, received)
            saved.takeIf { elapsed - received < data.getLong("untilMs") - saved.snapshot.nowMs }
        } catch (_: IOException) { null }
          catch (_: JSONException) { null }
          catch (_: IllegalArgumentException) { null }
    }

    fun save(value: Mirror) {
        val week = value.week ?: return
        if (boot < 0) return
        val data = encode(value.snapshot, week).put("boot", boot).put("received", value.received)
        val temp = File(file.parentFile, file.name + ".new")
        FileOutputStream(temp).use {
            it.write(data.toString().toByteArray())
            it.fd.sync()
        }
        Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private fun encode(s: DisplaySnapshot, week: Week): JSONObject {
        val current = s.current?.let { JSONObject().put("name", it.name).put("endsMs", it.endsMs) }
        val slots = JSONArray()
        for (slot in week.slots) slots.put(JSONObject().put("name",slot.name)
            .put("startMs",slot.start).put("endsMs",slot.end))
        return JSONObject().put("version",1).put("instance",week.instance)
            .put("revision",s.revision).put("planRevision",week.revision)
            .put("nowMs",s.nowMs).put("untilMs",week.until).put("slots",slots)
            .put("current",current ?: JSONObject.NULL).put("next",s.next ?: JSONObject.NULL)
    }
}
