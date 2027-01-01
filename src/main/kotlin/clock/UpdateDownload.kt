package clock.probe

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest

internal data class TabletUpdate(val versionCode: Int, val sha256: String, val size: Long)

private const val MAX_UPDATE_SIZE = 32L * 1024 * 1024
private const val MAX_METADATA_SIZE = 8192
private const val APK_CONTENT_TYPE = "application/vnd.android.package-archive"
private val SHA256 = Regex("[0-9a-f]{64}")

internal fun fetchUpdateInfo(open: (String) -> HttpURLConnection, token: String): TabletUpdate? =
    updateRequest(open, "update", token) { connection ->
        when (connection.responseCode) {
            HttpURLConnection.HTTP_NOT_FOUND -> null
            HttpURLConnection.HTTP_OK -> parseUpdate(readMetadata(connection))
            else -> throw IOException("Update request failed")
        }
    }

internal fun fetchUpdateFile(open: (String) -> HttpURLConnection, token: String, update: TabletUpdate, directory: File): File {
    validateUpdate(update)
    var file: File? = null
    try {
        return updateRequest(open, "update.apk", token) { connection ->
            if (connection.responseCode != HttpURLConnection.HTTP_OK ||
                connection.contentType?.substringBefore(';')?.trim() != APK_CONTENT_TYPE ||
                (connection.contentLengthLong >= 0 && connection.contentLengthLong != update.size)) {
                throw IOException("Invalid update response")
            }
            val temporary = File.createTempFile("routine-update-", ".apk", directory)
            file = temporary
            val digest = MessageDigest.getInstance("SHA-256")
            var length = 0L
            connection.inputStream.use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        length += count
                        if (length > update.size) throw IOException("Invalid update length")
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (length != update.size || digest.digest().toHex() != update.sha256) throw IOException("Invalid update file")
            temporary
        }
    } catch (error: Exception) {
        file?.delete()
        throw IOException("Update download failed")
    }
}

private fun parseUpdate(text: String): TabletUpdate {
    val json = JSONObject(text)
    val version = json.get("versionCode")
    val size = json.get("size")
    if (version !is Int || size !is Number || (size !is Int && size !is Long)) throw IOException("Invalid update metadata")
    return TabletUpdate(version, json.get("sha256") as? String ?: throw IOException("Invalid update metadata"), size.toLong())
        .also(::validateUpdate)
}

private fun validateUpdate(update: TabletUpdate) {
    if (update.versionCode <= 0 || update.size !in 1..MAX_UPDATE_SIZE || !SHA256.matches(update.sha256)) {
        throw IOException("Invalid update metadata")
    }
}

private fun readMetadata(connection: HttpURLConnection): String {
    val output = ByteArrayOutputStream()
    connection.inputStream.use { input ->
        val buffer = ByteArray(1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > MAX_METADATA_SIZE) throw IOException("Invalid update metadata")
            output.write(buffer, 0, count)
        }
    }
    return output.toString("UTF-8")
}

private fun <T> updateRequest(open: (String) -> HttpURLConnection, endpoint: String, token: String, block: (HttpURLConnection) -> T): T {
    var connection: HttpURLConnection? = null
    try {
        connection = open(endpoint)
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.setRequestProperty("Authorization", "Bearer $token")
        return block(connection)
    } catch (error: Exception) {
        throw IOException("Update request failed")
    } finally {
        connection?.disconnect()
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
