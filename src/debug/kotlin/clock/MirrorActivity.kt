package clock.probe

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

// Separate debug activity. Never reads or overwrites the household's local timers.
class MirrorActivity : ComponentActivity() {
    private var mirror by mutableStateOf<Mirror?>(null)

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
        setContent { MirrorFace(mirror) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val update = withContext(Dispatchers.IO) { readPreview(port) }
                    if (update != null) {
                        val elapsed = SystemClock.elapsedRealtime()
                        mirror = mirror?.accept(update, elapsed) ?: Mirror(update, elapsed)
                    }
                    delay(2000)
                }
            }
        }
    }
}

@Composable
private fun MirrorFace(mirror: Mirror?) {
    var elapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var revealUntil by remember { mutableLongStateOf(0) }
    LaunchedEffect(mirror, revealUntil) {
        while (true) {
            elapsed = SystemClock.elapsedRealtime()
            val left = mirror?.remainingAt(elapsed)
            val clockEdge = MINUTE - Math.floorMod(System.currentTimeMillis(), MINUTE)
            val countdown = left?.let { Math.floorMod(it - 1, MINUTE) + 1 }
            delay(listOfNotNull(clockEdge, countdown, revealUntil - elapsed).filter { it > 0 }.min())
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectTapGestures { revealUntil = SystemClock.elapsedRealtime() + REVEAL }
    }) {
        val left = mirror?.remainingAt(maxOf(elapsed, SystemClock.elapsedRealtime()))
        val active = mirror?.snapshot?.takeIf { left != null }
        if (left != null || elapsed < revealUntil) {
            ClockFace(LocalTime.now(), active?.current?.name.orEmpty(), active?.next.orEmpty(),
                left, paused = false, completed = false)
        }
    }
}
