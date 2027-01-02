package clock.probe

import org.json.JSONObject
import java.io.File

import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

// The capability belongs to a live response only. Never save it with the cached week.
internal data class OfflinePoll(val mirror: Mirror, val voiceEnabled: Boolean)

internal class ParentApi private constructor(
    private val readToken: String,
    private val commandToken: String,
    private val open: (String) -> HttpURLConnection
) {
    // Only the disposable loopback demo accepts these public test credentials.
    constructor(port: Int) : this("local-preview-only", "local-command-preview-only", { endpoint ->
        URL("http://127.0.0.1:$port/v1/$endpoint").openConnection(Proxy.NO_PROXY) as HttpURLConnection
    })

    companion object {
        // Two 22-second NAS attempts plus transport overhead.
        private const val VOICE_TIMEOUT_MS = 50_000
        private const val MAX_TRANSCRIPT = 240
        private const val MAX_REPLY = 200
        private val token = Regex("[A-Za-z0-9_-]{32,128}")

        fun https(
            origin: String, readToken: String, commandToken: String,
            open: (URL) -> HttpsURLConnection = { it.openConnection(Proxy.NO_PROXY) as HttpsURLConnection }
        ): ParentApi {
            val base = validatedOrigin(origin)
            require(token.matches(readToken) && token.matches(commandToken) && readToken != commandToken)
            return ParentApi(readToken, commandToken) { endpoint -> open(base.resolve("/v1/$endpoint").toURL()) }
        }

        private fun validatedOrigin(origin: String): URI {
            val uri = URI.create(origin)
            require(uri.scheme == "https" && !uri.host.isNullOrEmpty())
            require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
            require(uri.rawPath.isEmpty() || uri.rawPath == "/")
            require(!uri.rawAuthority.endsWith(":") && (uri.port == -1 || uri.port in 1..65535))
            return uri
        }
    }

    fun updateInfo(): TabletUpdate? = fetchUpdateInfo(open, readToken)

    fun downloadUpdate(update: TabletUpdate, directory: File): File =
        fetchUpdateFile(open, readToken, update, directory)

    fun display() = previewRequest(open, "display", readToken) { json, _ -> decodePreview(json) }

    fun readOffline(elapsedTime: () -> Long) = poll(elapsedTime)?.mirror

    fun poll(elapsedTime: () -> Long) =
        previewRequest(open, "offline", readToken, limit = WEEK_BYTES) { json, response ->
            OfflinePoll(decodeOffline(json, elapsedTime()), response.getHeaderField("X-Clock-Voice") == "enabled")
        }

    fun voice(text: String, target: VoiceTarget, commandId: String): String? {
        if (text.isBlank() || text.codePointCount(0, text.length) > MAX_TRANSCRIPT) return null
        val request = JSONObject().put("instance", target.instance).put("expectedRevision", target.revision)
            .put("text", text).put("commandId", commandId)
        return previewRequest(open, "voice", commandToken, request, readTimeoutMs = VOICE_TIMEOUT_MS) { json, _ ->
            val reply = json.get("reply")
            require(reply is String && reply.isNotBlank() && reply.codePointCount(0, reply.length) <= MAX_REPLY)
            reply
        }
    }

    fun review(): Review? = previewRequest(open, "review", commandToken) { json, _ ->
        val current = json.optJSONObject("current")
        val step = current?.let { DisplayStep(it.label("name"), it.getLong("endsMs"), it.optBoolean("untimed", false)) }
        Review(json.getString("instance"), json.getLong("revision"), json.getLong("nowMs"),
            step, current?.getString("actor").orEmpty(), current?.getLong("startedMs") ?: 0L)
    }

    fun send(edit: Edit): Receipt? {
        val request = JSONObject().put("version", 1).put("instance", edit.instance)
            .put("id", edit.id).put("expected", edit.expected).put("choice", edit.choice)
            .put("name", edit.name).put("deadlineMs", edit.deadline)
        return previewRequest(open, "commands", commandToken, request) { json, _ ->
            Receipt(json.getString("status"), json.getLong("appliedRevision"))
        }
    }
}
