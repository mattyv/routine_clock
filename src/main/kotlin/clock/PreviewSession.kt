package clock.probe

import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class VoiceTarget(
    val instance: String, val revision: Long, val planRevision: Long, val current: DisplayStep?
)

internal class PreviewSession(private val port: Int, directory: File, boot: Int = -1,
    private val automaticWall: () -> Long = { -1L },
    internal val api: ParentApi = ParentApi(port),
    cacheId: String = port.toString(),
    val adminOrigin: String? = null,
    private val wallTime: () -> Long = System::currentTimeMillis,
    private val elapsedTime: () -> Long = SystemClock::elapsedRealtime
) {
    private val cache = WeekDisk(File(directory, "week-$cacheId.json"), boot)
    private var restored = false
    private val box = try {
        Outbox(EditJournal(File(directory, "mirror-$cacheId.json")))
    } catch (_: IOException) {
        null
    }
    var pending by mutableStateOf(box?.edit)
        private set
    var review by mutableStateOf<Review?>(null)
        private set
    var online by mutableStateOf(false)
        private set
    var notice by mutableStateOf("")
        private set
    var applied by mutableIntStateOf(0)
        private set
    var busy by mutableStateOf(false)
        private set
    var storageFailed by mutableStateOf(box == null)
        private set
    var mirror by mutableStateOf<Mirror?>(null)
        private set
    private var anchor: Pair<Long, Long>? = null

    private var voiceAvailable by mutableStateOf(false)
    val voiceEnabled: Boolean
        get() = voiceAvailable && adminOrigin != null && pending == null && !storageFailed
    val voiceTarget: VoiceTarget?
        get() {
            if (!voiceEnabled) return null
            val displayed = mirror ?: return null
            val week = displayed.week ?: return null
            val frame = displayed.frameAt(elapsedTime())
            return VoiceTarget(week.instance, frame.revision, week.revision, frame.current)
        }

    // Voice is an immediate action. Never journal, replay or retarget what was heard.
    suspend fun voice(transcript: String, target: VoiceTarget?): String {
        if (busy || target == null || target != voiceTarget) return "The clock changed. Please try again."
        busy = true
        try {
            val commandId = UUID.randomUUID().toString()
            return withContext(Dispatchers.IO) { api.voice(transcript, target, commandId) }
                ?: "I couldn't confirm that. Check the clock."
        } finally {
            busy = false
        }
    }

    fun now(): Long = anchor?.let { (wall, elapsed) ->
        wall + (elapsedTime() - elapsed)
    } ?: wallTime()

    fun newEdit(name: String, deadline: Long, choice: String, seen: Review?) {
        if (busy || storageFailed) return
        if (!sameRoutine(seen, review)) {
            notice = "The routine changed. Review it again."
            return
        }
        val edit = Edit(seen?.instance.orEmpty(), UUID.randomUUID().toString(),
            seen?.revision ?: -1, choice, name, deadline, !online, started = now())
        change { stage(edit) }
        notice = if (online) "Saving…" else "Local timer saved. Remote state unknown."
    }

    fun keep() {
        if (busy) return
        change { stage(null) }
        notice = "Kept the remote routine."
    }

    suspend fun refresh(unlocked: Boolean) {
        // A child-only poll needs just the redacted display endpoint.
        if (!unlocked && pending == null) {
            review = null
            online = false
            refreshDisplay()
            return
        }
        val latest = withContext(Dispatchers.IO) { api.review() }
        online = latest != null
        if (latest != null) {
            if (review != null && review?.instance != latest.instance) mirror = null
            review = latest
            anchor = latest.now to elapsedTime()
        }
        if (box != null && !storageFailed && pending != null) {
            when (box.action(latest, now())) {
                Delivery.Expired -> {
                    change { stage(null) }
                    notice = "The pending timer expired."
                }
                Delivery.Send -> send()
                Delivery.Review -> notice = when (pending?.blocked) {
                    "invalid" -> "This deadline does not fit. Keep the routine or try a different time."
                    else -> "The routine changed. Choose which activity to keep."
                }
                Delivery.Wait -> notice = "Offline · Remote state unknown"
            }
        }
        refreshDisplay()
    }

    private suspend fun refreshDisplay() {
        if (!restored) {
            restored = true
            mirror = withContext(Dispatchers.IO) { cache.load(elapsedTime(), automaticWall()) }
        }
        val poll = withContext(Dispatchers.IO) { api.poll(elapsedTime) }
        if (poll == null) {
            voiceAvailable = false
            return
        }
        val update = poll.mirror
        val previous = mirror
        val fresh = previous?.acceptWeek(update) ?: update
        voiceAvailable = poll.voiceEnabled && update.snapshot.revision == fresh.snapshot.revision &&
            update.week?.revision == fresh.week?.revision
        mirror = fresh
        if (previous?.week != fresh.week || previous?.snapshot?.revision != fresh.snapshot.revision) {
            try {
                withContext(Dispatchers.IO) { cache.save(fresh) }
            } catch (_: IOException) {
                notice = "Schedule available until the app closes. Could not save offline."
            }
        }
    }

    fun forgetWeek() = cache.forget()

    fun childClock(): Mirror? {
        val time = now()
        val edit = pending ?: return mirror
        val local = box?.localAt(time) ?: return mirror
        val slot = if (edit.started in 1 until local.endsMs) Slot(local.name, edit.started, local.endsMs) else null
        return Mirror(DisplaySnapshot(-1, time, local, null), elapsedTime(), pendingSlot = slot)
    }

    private suspend fun send() {
        busy = true
        try {
            change { prepare() }
            if (storageFailed) return
            val sent = pending ?: return
            val response = withContext(Dispatchers.IO) { api.send(sent) }
            change { received(sent, response) }
            if (pending == null) applied++
            if (response == null) online = false
            notice = when {
                pending == null -> "Timer saved."
                response == null -> "Waiting for confirmation. The same request will be retried."
                else -> "Change not applied. Review the current routine."
            }
        } finally {
            busy = false
        }
    }

    private fun change(block: Outbox.() -> Unit) {
        try {
            box?.block()
            pending = box?.edit
        } catch (_: IOException) {
            storageFailed = true
        }
    }
}

internal fun sameRoutine(seen: Review?, latest: Review?) =
    seen?.instance == latest?.instance && seen?.revision == latest?.revision
