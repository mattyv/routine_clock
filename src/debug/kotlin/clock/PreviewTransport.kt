package clock.probe

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

private const val MAX_BYTES = 4096

// The debug preview only talks to the disposable server through adb reverse.
// A failed request leaves the last countdown running on elapsed time.
internal fun readPreview(port: Int) =
    previewRequest(port, "display", "local-preview-only", decode = ::decodePreview)

internal fun readOffline(port: Int, elapsedTime: () -> Long) =
    previewRequest(port, "offline", "local-preview-only", limit = WEEK_BYTES) {
        decodeOffline(it, elapsedTime())
    }

internal fun <T> previewRequest(
    port: Int, endpoint: String, token: String, request: JSONObject? = null,
    limit: Int = MAX_BYTES, decode: (JSONObject) -> T
): T? {
    val address = URL("http://127.0.0.1:$port/v1/$endpoint")
    val connection = address.openConnection(Proxy.NO_PROXY) as HttpURLConnection
    return try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 1500
        connection.readTimeout = 1500
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Connection", "close")
        if (request != null) {
            val body = request.toString().toByteArray()
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body) }
        }
        if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
        val bytes = connection.inputStream.use { it.readBounded(limit) } ?: return null
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        require(json.getInt("version") == 1)
        decode(json)
    } catch (_: IOException) {
        null
    } catch (_: org.json.JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } finally {
        connection.disconnect()
    }
}

internal fun decodePreview(json: JSONObject): DisplaySnapshot {
    require(json.getInt("version") == 1 && json.has("current") && json.has("next"))
    val revision = json.getLong("revision")
    val now = json.getLong("nowMs")
    require(revision >= 0 && now in 0..253402300799999L)
    val current = if (json.isNull("current")) null else json.getJSONObject("current").let {
        DisplayStep(it.label("name"), it.getLong("endsMs"))
    }
    val next = if (json.isNull("next")) null else json.label("next")
    require(current != null || next == null)
    return DisplaySnapshot(revision, now, current, next)
}

internal fun JSONObject.label(key: String): String {
    val value = get(key)
    require(value is String && value.isNotBlank() && value.codePointCount(0, value.length) <= 48)
    return value
}

// Most snapshots are small. Avoid allocating the whole week limit on every poll.
private fun InputStream.readBounded(limit: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(MAX_BYTES)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (count > limit - output.size()) return null
        output.write(buffer, 0, count)
    }
}
