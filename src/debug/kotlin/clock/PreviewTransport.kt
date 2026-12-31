package clock.probe

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

private const val MAX_BYTES = 4096

// The debug preview only talks to the disposable server through adb reverse.
// A failed request leaves the last countdown running on elapsed time.
internal fun readPreview(port: Int) =
    previewRequest(port, "display", "local-preview-only", decode = ::decodePreview)

internal fun <T> previewRequest(
    port: Int, endpoint: String, token: String, request: JSONObject? = null, decode: (JSONObject) -> T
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
        val bytes = ByteArray(MAX_BYTES + 1)
        val count = connection.inputStream.use { input ->
            var used = 0
            while (used < bytes.size) {
                val read = input.read(bytes, used, bytes.size - used)
                if (read < 0) break
                used += read
            }
            used
        }
        if (count > MAX_BYTES) return null
        val json = JSONObject(String(bytes, 0, count, Charsets.UTF_8))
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

private fun decodePreview(json: JSONObject): DisplaySnapshot {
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
