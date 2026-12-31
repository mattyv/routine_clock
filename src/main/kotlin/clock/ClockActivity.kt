package clock.probe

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

class ClockActivity : ComponentActivity() {
    private lateinit var store: ClockStore
    private val handler = Handler(Looper.getMainLooper())
    private var preferences by mutableStateOf(Preferences())
    private var now by mutableStateOf(Moment(0, 0, 0, ZoneId.systemDefault()))
    private var revealUntil by mutableLongStateOf(0)
    private var unlocked by mutableStateOf(false)
    private var failed by mutableStateOf(false)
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
        setContent {
            BackHandler { if (unlocked) closePanel() }
            if (unlocked) {
                ParentPanel(preferences, now, failed, ::submit, ::adjust, ::configure,
                    ::closePanel, { changeParentPin(this) }, { finishAndRemoveTask() })
            } else {
                ChildDisplay(preferences.session, now, revealUntil, ::reveal, ::askForPin)
            }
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

    override fun onStop() {
        unlocked = false
        revealUntil = 0
        unregisterReceiver(changes)
        handler.removeCallbacks(wake)
        handler.removeCallbacks(relock)
        super.onStop()
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (focus) immersive()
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
            unlocked = true
            resetLock()
            refresh()
        }
    }

    private fun closePanel() {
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
            if (result.chime) chime()
        }
        updateBrightness()
        handler.removeCallbacks(wake)
        handler.postDelayed(wake, nextWake(preferences.session, now, revealUntil))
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
        closePanel()
        return change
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
            !visible(preferences.session, now, revealUntil) -> 0.01f
            quiet(options, now) -> minOf(limit, 0.08f)
            else -> limit
        }
        if (window.attributes.screenBrightness != brightness) {
            window.attributes = window.attributes.apply { screenBrightness = brightness }
        }
    }

    private fun chime() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 25)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
            handler.postDelayed({ tone.release() }, 500)
        }
    }
}

@Composable
private fun ChildDisplay(s: Session, now: Moment, revealUntil: Long, reveal: () -> Unit, unlock: () -> Unit) {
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
        if (visible(s, now, revealUntil)) {
            val current = s.current.takeUnless { s.waiting }
            ClockFace(now.local.toLocalTime(), current?.plan?.name.orEmpty(), s.queue.firstOrNull()?.name.orEmpty(),
                if (current == null) null else remaining(s, now), current?.paused != null,
                now.wall < s.doneUntil)
        }
    }
}
