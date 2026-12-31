package clock.probe

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONException
import org.json.JSONObject

// Each pairing keeps a separate one-entry journal in noBackupFilesDir.
internal class EditJournal(private val file: File) : Journal {
    override fun load(): Edit? {
        if (!file.exists()) return null
        try {
            val data = JSONObject(file.readText())
            if (data.getInt("version") != 1) throw IOException("Unsupported pending timer format")
            return Edit(data.getString("instance"), data.getString("id"), data.getLong("revision"),
                data.getString("choice"), data.getString("name"), data.getLong("deadline"),
                data.getBoolean("local"), data.getBoolean("attempted"), data.getString("blocked"),
                data.optLong("started", 0L))
        } catch (failure: JSONException) {
            throw IOException("Unreadable pending timer", failure)
        }
    }

    override fun save(edit: Edit?) {
        if (edit == null) {
            Files.deleteIfExists(file.toPath())
            return
        }
        val data = JSONObject().put("version", 1).put("instance", edit.instance)
            .put("id", edit.id).put("revision", edit.expected).put("choice", edit.choice)
            .put("name", edit.name).put("deadline", edit.deadline).put("local", edit.local)
            .put("attempted", edit.attempted).put("blocked", edit.blocked).put("started", edit.started)
        val temporary = File(file.parentFile, file.name + ".new")
        FileOutputStream(temporary).use { stream ->
            stream.write(data.toString().toByteArray())
            stream.fd.sync()
        }
        Files.move(temporary.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }
}
