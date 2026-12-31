package clock.probe

import org.json.JSONObject

// Only the disposable loopback demo accepts this public test credential.
internal class ParentApi(private val port: Int) {
    private val credential = "local-command-preview-only"

    fun review(): Review? = previewRequest(port, "review", credential) { json ->
        val current = json.optJSONObject("current")
        val step = current?.let { DisplayStep(it.label("name"), it.getLong("endsMs")) }
        Review(json.getString("instance"), json.getLong("revision"), json.getLong("nowMs"),
            step, current?.getString("actor").orEmpty(), current?.getLong("startedMs") ?: 0L)
    }

    fun send(edit: Edit): Receipt? {
        val request = JSONObject().put("version", 1).put("instance", edit.instance)
            .put("id", edit.id).put("expected", edit.expected).put("choice", edit.choice)
            .put("name", edit.name).put("deadlineMs", edit.deadline)
        return previewRequest(port, "commands", credential, request) { json ->
            Receipt(json.getString("status"), json.getLong("appliedRevision"))
        }
    }
}
