package clock.probe

internal data class Review(
    val instance: String, val revision: Long, val now: Long, val current: DisplayStep?,
    val actor: String = "", val started: Long = 0
)
internal data class Edit(
    val instance: String, val id: String, val expected: Long, val choice: String,
    val name: String, val deadline: Long, val local: Boolean, val attempted: Boolean = false,
    val blocked: String = "", val started: Long = 0
)
internal enum class Delivery { Expired, Wait, Review, Send }
internal data class Receipt(val status: String, val revision: Long)
internal interface Journal {
    fun load(): Edit?
    fun save(edit: Edit?)
}

internal class Outbox(private val journal: Journal) {
    var edit = journal.load()
        private set

    fun stage(value: Edit?) {
        journal.save(value)
        edit = value
    }

    fun action(server: Review?, now: Long): Delivery {
        val pending = edit ?: return Delivery.Wait
        val time = maxOf(now, server?.now ?: now)
        val action = offlineAction(time, pending.deadline, pending.expected, server?.revision ?: -1,
            server?.current != null, pending.choice != "start", server != null)
        if (action == 0) return Delivery.Expired
        if (server == null) return Delivery.Wait
        if (pending.instance != server.instance || pending.blocked.isNotEmpty()) return Delivery.Review
        // A lost reply needs a receipt lookup. Retry only the identical command with
        // its original expected revision. The server checks the receipt before freshness.
        if (pending.attempted) return Delivery.Send
        return if (action == 3) Delivery.Send else Delivery.Review
    }

    fun prepare(): Edit {
        val value = requireNotNull(edit)
        if (value.attempted) return value
        return value.copy(attempted = true).also(::stage)
    }

    fun received(sent: Edit, receipt: Receipt?) {
        if (sent != edit || receipt == null) return
        when (receipt.status) {
            "applied", "replay" -> if (receipt.revision == sent.expected + 1) stage(null)
            else -> stage(sent.copy(blocked = receipt.status))
        }
    }

    fun localAt(now: Long): DisplayStep? {
        val pending = edit ?: return null
        if (!pending.local || pending.choice == "queue" || action(null, now) == Delivery.Expired) return null
        return DisplayStep(pending.name, pending.deadline)
    }
}
