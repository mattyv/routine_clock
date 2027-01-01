package clock.probe

import android.os.Bundle
import android.provider.Settings
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime

// Separate debug activity. Never reads or overwrites the household's local timers.
class MirrorActivity : ComponentActivity() {
    private var unlocked by mutableStateOf(false)
    private val handler = Handler(Looper.getMainLooper())
    private val lock = Runnable { unlocked = false }

    override fun onPause() {
        handler.removeCallbacks(lock)
        unlocked = false
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (unlocked) resetTimeout()
    }

    private fun resetTimeout() {
        handler.removeCallbacks(lock)
        handler.postDelayed(lock, 120000)
    }

    private fun openPanel() {
        requestParentPin(this) {
            unlocked = true
            resetTimeout()
        }
    }

    private fun automaticWall(): Long {
        val automatic = Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME, 0)
        return if (automatic == 1) System.currentTimeMillis() else -1L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val port = intent.getIntExtra("port", 0)
        if (port !in 1024..65535) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        val boot = Settings.Global.getInt(contentResolver,
            Settings.Global.BOOT_COUNT, -1)
        val session = PreviewSession(port, noBackupFilesDir, boot, ::automaticWall)
        setContent {
            BackHandler(enabled = unlocked) { unlocked = false }
            if (unlocked) EditPanel(session, updates = null) { unlocked = false }
            else MirrorFace(session.childClock(), ::openPanel)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    session.refresh(unlocked)
                    delay(2000)
                }
            }
        }
    }
}

@Composable
private fun MirrorFace(mirror: Mirror?, unlock: () -> Unit) {
    var elapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var revealUntil by remember { mutableLongStateOf(0) }
    LaunchedEffect(mirror, revealUntil) {
        while (true) {
            elapsed = SystemClock.elapsedRealtime()
            val left = mirror?.countdownAt(elapsed)?.left
            val clockEdge = MINUTE - Math.floorMod(System.currentTimeMillis(), MINUTE)
            val countdown = left?.let { Math.floorMod(it - 1, MINUTE) + 1 }
            delay(listOfNotNull(clockEdge, countdown, mirror?.wakeIn(elapsed), revealUntil - elapsed).filter { it > 0 }.min())
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown()
            when (withTimeoutOrNull(HOLD) { waitForUpOrCancellation() != null }) {
                true -> revealUntil = SystemClock.elapsedRealtime() + REVEAL
                null -> unlock()
                false -> Unit
            }
        }
    }) {
        val tick = maxOf(elapsed, SystemClock.elapsedRealtime())
        val face = mirror?.countdownAt(tick)
        if (face != null || elapsed < revealUntil) {
            ClockFace(LocalTime.now(), face?.name.orEmpty(), face?.next.orEmpty(),
                face?.left, paused = false, completed = false, upcoming = face?.upcoming == true, slots = face?.slices.orEmpty())
        }
    }
}
