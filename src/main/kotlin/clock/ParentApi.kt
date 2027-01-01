package clock.probe

import org.json.JSONObject
import java.io.File

import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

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

    fun display() = previewRequest(open, "display", readToken, decode = ::decodePreview)

    fun readOffline(elapsedTime: () -> Long) =
        previewRequest(open, "offline", readToken, limit = WEEK_BYTES) { decodeOffline(it, elapsedTime()) }

    fun review(): Review? = previewRequest(open, "review", commandToken) { json ->
        val current = json.optJSONObject("current")
        val step = current?.let { DisplayStep(it.label("name"), it.getLong("endsMs")) }
        Review(json.getString("instance"), json.getLong("revision"), json.getLong("nowMs"),
            step, current?.getString("actor").orEmpty(), current?.getLong("startedMs") ?: 0L)
    }

    fun send(edit: Edit): Receipt? {
        val request = JSONObject().put("version", 1).put("instance", edit.instance)
            .put("id", edit.id).put("expected", edit.expected).put("choice", edit.choice)
            .put("name", edit.name).put("deadlineMs", edit.deadline)
        return previewRequest(open, "commands", commandToken, request) { json ->
            Receipt(json.getString("status"), json.getLong("appliedRevision"))
        }
    }
}
