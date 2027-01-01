package clock.probe

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.ZoneId

data class Preferences(
    val session: Session = Session(),
    val options: Options = Options(),
    val recent: List<String> = emptyList(),
    val defaults: Map<String, Int> = mapOf("Brush teeth" to 2, "Get dressed" to 15, "Breakfast" to 20)
)

class ClockStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "local-clock"))

    fun load(): Preferences = try {
        decode(file.readFully())
    } catch (_: FileNotFoundException) {
        Preferences()
    }

    fun save(value: Preferences) {
        val data = encode(value)
        val stream = file.startWrite()
        try {
            stream.write(data)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (error: IOException) {
            file.failWrite(stream)
            throw error
        }
    }
}

// The private snapshot is versioned independently of the future NAS transport.
private const val VERSION = 2
private const val LIMIT = 256

internal fun encode(value: Preferences): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        out.writeInt(VERSION)
        out.writeSession(value.session)
        with(value.options) {
            out.writeInt(quietStart)
            out.writeInt(quietEnd)
            out.writeBoolean(sound)
            out.writeInt(brightness)
            out.writeBoolean(leavingTune)
        }
        out.writeInt(value.recent.size)
        value.recent.forEach(out::writeUTF)
        out.writeInt(value.defaults.size)
        value.defaults.forEach { (name, minutes) -> out.writeUTF(name); out.writeInt(minutes) }
    }
    return bytes.toByteArray()
}

internal fun decode(bytes: ByteArray) = DataInputStream(bytes.inputStream()).use { input ->
    val version = input.readInt()
    if (version !in 1..VERSION) throw IOException("Unknown timer format")
    val session = input.readSession()
    val options = Options(input.readInt(), input.readInt(), input.readBoolean(), input.readInt(),
        leavingTune = version >= 2 && input.readBoolean())
    val recent = List(input.count()) { input.readUTF() }
    val defaults = List(input.count()) { input.readUTF() to input.readInt() }.toMap()
    if (input.available() != 0) throw IOException("Extra timer data")
    Preferences(session, options, recent, defaults)
}

private fun DataOutputStream.writeSession(s: Session) {
    writeBoolean(s.current != null)
    s.current?.let {
        writePlan(it.plan)
        writeLong(it.start.wall)
        writeLong(it.start.elapsed)
        writeInt(it.start.boot)
        writeUTF(it.start.zone.id)
        optional(it.end)
        optional(it.paused)
    }
    writeInt(s.queue.size)
    s.queue.forEach { writePlan(it) }
    writeLong(s.revision)
    writeLong(s.doneUntil)
    writeBoolean(s.waiting)
}

private fun DataInputStream.readSession(): Session {
    val current = if (readBoolean()) {
        val plan = readPlan()
        val start = Moment(readLong(), readLong(), readInt(), ZoneId.of(readUTF()))
        Running(plan, start, optional(), optional())
    } else null
    return Session(current, List(count()) { readPlan() }, readLong(), readLong(), readBoolean())
}

private fun DataInputStream.count() = readInt().also {
    if (it !in 0..LIMIT) throw IOException("Invalid timer list")
}

private fun DataOutputStream.writePlan(plan: Plan) {
    writeUTF(plan.name)
    optional(plan.duration)
    optional(plan.deadline)
}
private fun DataInputStream.readPlan() = Plan(readUTF(), optional(), optional())
private fun DataOutputStream.optional(value: Long?) {
    writeBoolean(value != null)
    value?.let(::writeLong)
}
private fun DataInputStream.optional(): Long? = if (readBoolean()) readLong() else null
