package clock.probe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.time.LocalTime

// A deterministic rendering of the B4 reference, excluded from release.
class ReferenceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        val finished = intent.getBooleanExtra("finished", false)
        val until = android.os.SystemClock.elapsedRealtime() + FINISH_DISPLAY_MS
        setContent {
            if (finished) ClockFace(LocalTime.of(7,25), "Breakfast", "", null, false, true, ringUntil = until)
            else ClockFace(LocalTime.of(7,10), "Get dressed", "Breakfast", 15 * MINUTE, false, false)
        }
    }
}
