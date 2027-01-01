package clock.probe

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.ZoneId
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import android.widget.Toast

class ClockActivity : ComponentActivity() {
    private val links by lazy { LinkStore(this) }
    private var linked by mutableStateOf<PreviewSession?>(null)
    private var finishes = LinkedFinish()
    private var linkedFinish by mutableStateOf<Finish?>(null)
    private var ringUntil by mutableLongStateOf(0L)
    private var localFinishedName by mutableStateOf("")
    private var linkFailed = false
    private lateinit var store: ClockStore
    private val handler = Handler(Looper.getMainLooper())
    private var preferences by mutableStateOf(Preferences())
    private var now by mutableStateOf(Moment(0, 0, 0, ZoneId.systemDefault()))
    private var revealUntil by mutableLongStateOf(0)
    private var adminOpen by mutableStateOf(false)
    private var unlocked by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var focused by mutableStateOf(false)
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        reveal()
        val hint = if (granted) "Hold the microphone again to speak." else "Allow microphone access to use voice timers."
        Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
    }
    private val boot by lazy { Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1) }
    private val wake = Runnable { refresh() }
    private val relock = Runnable { closePanel() }
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        immersive()
        store = ClockStore(this)
        preferences = runCatching { store.load() }.getOrElse { failed = true; Preferences() }
        restoreLink()
        observeLink()
        setContent {
            BackHandler { if (adminOpen) adminOpen = false else if (unlocked) closePanel() }
            val remote = linked
            val updates = remember(remote) {
                remote?.takeIf { it.adminOrigin != null }?.let { session ->
                    TabletUpdates(this, session, idleScreen = {
                        val elapsed = SystemClock.elapsedRealtime()
                        linked === session && !unlocked && !adminOpen && hasWindowFocus() &&
                            elapsed >= revealUntil && elapsed >= ringUntil && linkedFinish == null
                    }) { unlocked && !adminOpen && linked === session && hasWindowFocus() }
                }
            }
            LaunchedEffect(updates) {
                if (updates != null) repeatOnLifecycle(Lifecycle.State.STARTED) { updates.watch() }
            }
            val destination = adminDestination(remote?.adminOrigin, unlocked, adminOpen)
            if (destination != null) {
                AdminPage(destination) { adminOpen = false }
            } else if (remote != null && unlocked) {
                EditPanel(remote, ::disconnect, { adminOpen = true }, updates = updates, sound = preferences.options.sound,
                    onSound = ::setSound, timerMusic = preferences.options.timerMusic,
                    onTune = ::setTune, close = ::closePanel)
            } else if (remote != null) {
                val silent = quiet(preferences.options, now)
                val countdown = remote.childClock()?.countdownAt(now.elapsed, silent)
                val shown = countdown != null || linkedFinish != null || now.elapsed < revealUntil
                Box(Modifier.fillMaxSize()) {
                    ChildDisplay(Session(), now, revealUntil, ::reveal, ::askForPin,
                        countdown, linkedFinish?.name, ringUntil)
                    if (showVoice(remote.voiceEnabled, shown, focused, silent)) {
                        VoiceButton(remote, preferences.options.sound, ::reveal, ::askForMicrophone)
                    }
                }
            } else if (unlocked) {
                ParentPanel(preferences, now, failed, ::submit, ::adjust, ::configure,
                    ::closePanel, { changeParentPin(this) }, { finishAndRemoveTask() }, ::connect)
            } else {
                val completed = now.wall < preferences.session.doneUntil && !quiet(preferences.options, now)
                ChildDisplay(preferences.session, now, revealUntil, ::reveal, ::askForPin,
                    finished = localFinishedName.takeIf { completed }, ringUntil = ringUntil)
            }
        }
    }

    private fun restoreLink() {
        if (!canLink(preferences.session, true, failed)) return
        try {
            linked = links.load()?.let(::linkedSession)
        } catch (_: Exception) {
            linkFailed = true
        }
    }

    private fun linkedSession(link: TabletLink) = PreviewSession(
        0, noBackupFilesDir, boot,
        automaticWall = {
            if (Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME, 0) == 1)
                System.currentTimeMillis() else -1L
        },
        api = ParentApi.https(link.origin, link.readToken, link.commandToken),
        adminOrigin = link.origin,
        cacheId = link.cacheId
    )

    private fun observeLink() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { linked }.collectLatest { remote ->
                    if (remote == null) return@collectLatest
                    while (true) {
                        remote.refresh(unlocked)
                        refresh()
                        delay(2000)
                    }
                }
            }
        }
    }

    private fun connect(link: TabletLink) {
        if (linked != null || !canLink(preferences.session, unlocked, failed)) return
        try {
            val remote = linkedSession(link)
            links.save(link)
            linked = remote
            linkFailed = false
            closePanel()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not save the link. Local timers are unchanged.", Toast.LENGTH_LONG).show()
        }
    }

    private fun disconnect() {
        val remote = linked ?: return
        if (!unlocked || !canUnlink(remote.pending != null, remote.busy, remote.storageFailed)) return
        try {
            remote.forgetWeek()
            links.clear()
            finishes = LinkedFinish()
            linkedFinish = null
            ringUntil = 0L
            linked = null
            closePanel()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not remove the link.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(changes, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        refresh()
    }

    // A rapid task switch may resume before Android ever calls onStop.
    override fun onPause() {
        focused = false
        adminOpen = false
        unlocked = false
        revealUntil = 0
        handler.removeCallbacks(relock)
        super.onPause()
    }

    override fun onStop() {
        unregisterReceiver(changes)
        handler.removeCallbacks(wake)
        super.onStop()
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        focused = focus
        if (focus) immersive()
    }

    override fun onResume() {
        super.onResume()
        focused = hasWindowFocus()
    }

    private fun askForMicrophone() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Use voice timers?")
            .setMessage("Hold the microphone to speak. Android may send audio to its speech service. " +
                "The clock sends the words to your NAS and its selected AI service.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ -> microphone.launch(Manifest.permission.RECORD_AUDIO) }
            .show()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (unlocked) resetLock()
    }

    private fun resetLock() {
        handler.removeCallbacks(relock)
        handler.postDelayed(relock, 120000)
    }

    private fun askForPin() {
        requestParentPin(this) {
            if (linkFailed) Toast.makeText(this, "Could not restore NAS access. Link again in Settings.", Toast.LENGTH_LONG).show()
            unlocked = true
            resetLock()
            refresh()
        }
    }

    private fun closePanel() {
        adminOpen = false
        unlocked = false
        handler.removeCallbacks(relock)
        reveal()
    }

    private fun reveal() {
        revealUntil = SystemClock.elapsedRealtime() + REVEAL
        refresh()
    }

    private fun refresh() {
        now = Moment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot, ZoneId.systemDefault())
        val result = tick(preferences.session, now, preferences.options)
        if (result.session != preferences.session && persist(preferences.copy(session = result.session))) {
            if (result.ringFor > 0) {
                localFinishedName = result.finished.orEmpty()
                ringUntil = now.elapsed + result.ringFor
            }
            if (result.chime) chime(if (result.session.current == null) TimerCue.Finish else TimerCue.Transition)
        }
        val remote = linked?.childClock()
        val silent = quiet(preferences.options, now)
        if (finishes.update(remote, now.elapsed, preferences.options.sound, silent)) finishes.cue?.let(::chime)
        linkedFinish = finishes.screen
        if (linked != null) ringUntil = finishes.ringUntil
        if (silent || now.elapsed >= ringUntil) ringUntil = 0L
        updateBrightness()
        handler.removeCallbacks(wake)
        val left = remote?.countdownAt(now.elapsed, silent)?.left
        val edge = left?.let { Math.floorMod(it - 1, MINUTE) + 1 }
        handler.postDelayed(wake, listOfNotNull(nextWake(preferences.session, now, revealUntil),
            edge, remote?.wakeIn(now.elapsed), ringUntil - now.elapsed).filter { it > 0 }.min())
    }

    private fun submit(plan: Plan, revision: Long, choice: Choice): Change {
        refresh()
        val change = start(preferences.session, now, plan, revision, choice)
        val recent = (listOf(plan.name) + preferences.recent).distinct().take(8)
        return commit(change, preferences.copy(recent = recent))
    }

    private fun adjust(op: Control, amount: Long, revision: Long): Change {
        refresh()
        if (preferences.session.revision != revision) return Change(preferences.session, "stale")
        return commit(control(preferences.session, now, op, amount), preferences)
    }

    private fun commit(change: Change, base: Preferences): Change {
        if (change.message.isNotEmpty()) return change
        if (!persist(base.copy(session = change.state))) return Change(preferences.session, "save")
        if (change.startChime(now, preferences.options)) chime(TimerCue.Start)
        ringUntil = 0L
        closePanel()
        return change
    }

    private fun setSound(enabled: Boolean) {
        if (!persist(preferences.copy(options = preferences.options.copy(sound = enabled)))) {
            Toast.makeText(this, "Could not save chime setting.", Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    private fun configure(options: Options, defaults: Map<String, Int>) {
        persist(preferences.copy(options = options, defaults = defaults))
        refresh()
    }

    private fun persist(value: Preferences): Boolean {
        try {
            store.save(value)
            preferences = value
            failed = false
            return true
        } catch (_: java.io.IOException) {
            failed = true
            return false
        }
    }

    private fun immersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun updateBrightness() {
        val options = preferences.options
        val limit = options.brightness.coerceIn(10,100) / 100f
        val brightness = when {
            unlocked -> limit
            linkedFinish == null && !visible(preferences.session, now, revealUntil) && linked?.childClock()?.countdownAt(now.elapsed, quiet(options, now)) == null -> 0.01f
            quiet(options, now) -> minOf(limit, 0.08f)
            else -> limit
        }
        if (window.attributes.screenBrightness != brightness) {
            window.attributes = window.attributes.apply { screenBrightness = brightness }
        }
    }

    private fun setTune(enabled: Boolean) {
        if (!persist(preferences.copy(options = preferences.options.copy(timerMusic = enabled)))) {
            Toast.makeText(this, "Could not save tune setting.", Toast.LENGTH_LONG).show()
        }
    }

    private var variation = 0

    private fun chime(cue: TimerCue) {
        if (preferences.options.playsTune()) {
            lifecycleScope.launch {
                try {
                    playTimerTune(cue, variation++)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: RuntimeException) {
                    beep()
                }
            }
        } else beep()
    }

    private fun beep() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 25)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
            handler.postDelayed({ tone.release() }, 500)
        }
    }
}

@Composable
private fun ChildDisplay(s: Session, now: Moment, revealUntil: Long, reveal: () -> Unit, unlock: () -> Unit, remote: FaceCountdown? = null, finished: String? = null, ringUntil: Long = 0L) {
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown()
            val tap = withTimeoutOrNull(HOLD) { waitForUpOrCancellation() != null }
            when (tap) {
                true -> reveal()
                null -> unlock()
                false -> Unit
            }
        }
    }) {
        if (finished != null && remote?.upcoming != false) {
            ClockFace(now.local.toLocalTime(), finished, "", null, paused = false, completed = true, ringUntil = ringUntil)
        } else if (remote != null) {
            ClockFace(now.local.toLocalTime(), remote.name, remote.next, remote.left,
                paused = false, completed = false, upcoming = remote.upcoming, ringUntil = ringUntil, slots = remote.slices)
        } else if (visible(s, now, revealUntil)) {
            val current = s.current.takeUnless { s.waiting }
            ClockFace(now.local.toLocalTime(), current?.plan?.name.orEmpty(), s.queue.firstOrNull()?.name.orEmpty(),
                if (current == null) null else remaining(s, now), current?.paused != null,
                completed = false, ringUntil = ringUntil, slots = s.faceSlots())
        }
    }
}

internal fun adminDestination(origin: String?, unlocked: Boolean, requested: Boolean): String? =
    origin?.takeIf { unlocked && requested }
