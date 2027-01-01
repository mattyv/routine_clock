package clock.probe

import android.os.Bundle
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.time.LocalTime

// A deterministic rendering of the B4 reference, excluded from release.
class ReferenceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        if (intent.getBooleanExtra("icons", false)) {
            setContentView(iconSheet())
            return
        }
        val finished = intent.getBooleanExtra("finished", false)
        val until = android.os.SystemClock.elapsedRealtime() + FINISH_DISPLAY_MS
        val leaving = intent.getBooleanExtra("leaving", false)
        val minute = intent.getIntExtra("morning", -1)
        setContent {
            if (intent.getBooleanExtra("parent", false)) {
                val session = remember { PreviewSession(1, cacheDir) }
                EditPanel(session, updates = null, close = {})
            } else if (intent.getBooleanExtra("voice", false)) {
                Box {
                    ClockFace(LocalTime.of(7,10), "Get dressed", "Breakfast", 15 * MINUTE, false, false)
                    val hold = remember { VoiceHold { ReferenceMic() } }
                    VoiceOverlay(hold, reveal = {}) {
                        hold.press(true, {}) { hold.answer("Five minutes added.") }
                    }
                }
            } else if (minute in 26..59) {
                val base = java.time.LocalDate.now().atTime(7, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                val steps = listOf(Slot("Get dressed", base + 36 * MINUTE, base + 38 * MINUTE),
                    Slot("Breakfast", base + 38 * MINUTE, base + 58 * MINUTE),
                    Slot("Brush teeth", base + 58 * MINUTE, base + 60 * MINUTE))
                val week = Week("preview", 1, base + 60 * MINUTE, steps)
                val face = requireNotNull(Mirror(DisplaySnapshot(1, base, null, null), 0, week).countdownAt(minute * MINUTE))
                ClockFace(LocalTime.of(7, minute), face.name, face.next, face.left, false, false, upcoming = face.upcoming, slots = face.slices)
            } else if (leaving) ClockFace(LocalTime.of(7,45), LEAVE_HOME, "School", 15 * MINUTE, false, false)
            else if (finished) ClockFace(LocalTime.of(7,25), "Breakfast", "", null, false, true, ringUntil = until)
            else ClockFace(LocalTime.of(7,10), "Get dressed", "Breakfast", 15 * MINUTE, false, false)
        }
    }

    private fun iconSheet() = object : View(this@ReferenceActivity) {
        val face = Face(BitmapFactory.decodeResource(resources, R.drawable.shirt),
            BitmapFactory.decodeResource(resources, R.drawable.cereal))
        val labels = listOf("Leave home", "Swimming", "Bedtime", "Reading", "Playtime",
            "School", "Shower", "Dinner", "Music", "Homework",
            "Car ride", "TV time", "Get dressed", "Breakfast", "Brush teeth")
        val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 28f
            color = 0xff78d4bf.toInt()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(face.background)
            val scale = minOf(width / 1280f, height / 800f)
            canvas.translate((width - 1280 * scale) / 2, (height - 800 * scale) / 2)
            canvas.scale(scale, scale)
            labels.forEachIndexed { index, label ->
                val x = 128f + index % 5 * 256f
                val y = 112f + index / 5 * 260f
                with(face) { canvas.illustration(label, x, y, 160f, 150f) }
                canvas.drawText(label, x, y + 111f, caption)
            }
        }
    }
}

// Gesture preview only. Never opens a microphone or sends an actual command.
private class ReferenceMic : VoiceMic {
    private lateinit var heard: (String) -> Unit
    override fun start(ready: () -> Unit, result: (String) -> Unit, failed: (String) -> Unit) {
        heard = result
        ready()
    }
    override fun stop() = heard("Another five minutes")
    override fun close() = Unit
}
