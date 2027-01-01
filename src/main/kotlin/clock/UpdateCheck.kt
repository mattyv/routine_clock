package clock.probe

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.DigestInputStream
import java.security.MessageDigest

internal data class AppIdentity(val name: String, val version: Long, val signer: String, val debug: Boolean = false)

internal fun AppIdentity.accepts(candidate: AppIdentity, expected: Int): Boolean =
    candidate.version == expected.toLong() && candidate.version > version &&
        candidate.name == name && !candidate.debug && signer.isNotBlank() && candidate.signer == signer

internal fun canInstallUpdate(unlocked: Boolean, pending: Boolean, review: Review?, countdown: FaceCountdown?): Boolean =
    unlocked && !pending && review != null && review.current == null && countdown == null

internal class UpdateInbox(
    private val directory: File,
    val installed: AppIdentity,
    private val inspect: (File) -> AppIdentity,
    private val fetch: (TabletUpdate, File) -> File
) {
    private val ready = File(directory, "RoutineClock.apk")

    @Synchronized fun prepare(update: TabletUpdate?): File? {
        if (update == null || update.versionCode <= installed.version) {
            ready.delete()
            return null
        }
        if (valid(ready, update)) return ready
        ready.delete()
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Update storage unavailable")
        val download = fetch(update, directory)
        try {
            if (!valid(download, update)) throw IOException("Unexpected clock package")
            Files.move(download.toPath(), ready.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            return ready
        } finally {
            download.delete()
        }
    }

    private fun valid(file: File, update: TabletUpdate): Boolean =
        file.isFile && file.length() == update.size && file.digest() == update.sha256 &&
            installed.accepts(inspect(file), update.versionCode)
}

private fun File.digest(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(inputStream(), digest).use { stream ->
        val buffer = ByteArray(8192)
        while (stream.read(buffer) >= 0) Unit
    }
    return digest.digest().toHex()
}

internal fun allowAutomaticInstall(home: Boolean, uptime: Long, enabled: Boolean, permitted: Boolean, idleScreen: Boolean,
    version: Int, attempted: Int, mirror: Mirror?, elapsed: Long, pending: Boolean, review: Review?): Boolean {
    if (!home || uptime < MINUTE) return false
    if (!enabled || !permitted || !idleScreen || version <= attempted) return false
    val week = mirror?.week ?: return false
    if (review == null || review.instance != week.instance || review.revision != mirror.snapshot.revision) return false
    if (review.now >= week.until || mirror.snapshot.current != null) return false
    return canInstallUpdate(true, pending, review, mirror.countdownAt(elapsed))
}
