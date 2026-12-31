package clock.probe

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class ProbeActivity : Activity() {
    private val mint = 0xff90efcf.toInt()
    private val white = 0xfff4f8fa.toInt()
    private val grey = 0xffafbec6.toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val outcome = runCatching {
            val report = checkClock(assets.open("clock.txt"), assets.open("commands.txt"))
            report.copy(count = report.count + checkLifecycle(assets.open("lifecycle.txt")) +
                checkOffline(assets.open("offline.txt")))
        }
        setContentView(column().apply {
            setBackgroundColor(0xff0d151b.toInt())
            addView(label("R O U T I N E   C L O C K", 15f, grey).apply { gravity = Gravity.CENTER })
            outcome.onSuccess { report ->
                addView(label("${report.count} checks passed", 42f, mint).apply { gravity = Gravity.CENTER })
                addView(results(report))
                addView(label("10 min requested · ${report.offer} offered · timer unchanged", 19f, white).apply { gravity = Gravity.CENTER })
            }.onFailure { addView(label("Check failed · $it", 19f, white)) }
        })
    }

    private fun results(report: Report) = LinearLayout(this).apply {
        this.gravity = Gravity.CENTER
        addView(column().apply {
            addView(label("Countdown", 24f, white))
            row("Breakfast", report.breakfast)
            row("Last millisecond", report.lastTick)
            row("At deadline", report.deadline)
        })
        addView(column().apply {
            addView(label("Replace departure", 24f, white))
            row("No confirmation", report.departure)
            row("Confirmed", report.replace)
            row("Stale confirmation", report.stale)
        })
    }

    // Layout primitives use density-independent spacing.
    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        this.gravity = Gravity.CENTER
        setPadding(dp(20), dp(20), dp(20), dp(20))
    }

    private fun LinearLayout.row(title: String, value: String) {
        addView(LinearLayout(this@ProbeActivity).apply {
            addView(label(title, 17f, grey), dp(175), LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(label(value, 17f, mint).apply { gravity = Gravity.END }, dp(90), LinearLayout.LayoutParams.WRAP_CONTENT)
        })
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
