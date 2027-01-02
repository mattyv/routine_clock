package clock.probe

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.runtime.produceState
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.delay
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.core.graphics.withSave
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
internal fun ClockFace(
    time: LocalTime,
    activity: String,
    next: String,
    remaining: Long?,
    paused: Boolean,
    completed: Boolean,
    modifier: Modifier = Modifier,
    upcoming: Boolean = false,
    ringUntil: Long = 0L,
    slots: List<Slot> = emptyList()
) {
    val shirt = ImageBitmap.imageResource(R.drawable.shirt).asAndroidBitmap()
    val cereal = ImageBitmap.imageResource(R.drawable.cereal).asAndroidBitmap()
    val face = remember(shirt, cereal) { Face(shirt, cereal) }
    val tint = finishBackground(ringUntil)
    val dial = Dial(time, remaining, slots)
    val (number, status) = timerText(dial, remaining, upcoming, paused, completed)
    val description = listOf(dial.timeLabel, if (upcoming) "Up next" else "", activity, number, status, next.takeIf { it.isNotBlank() }?.let { "Next $it" })
        .filterNot { it.isNullOrBlank() }.joinToString(", ")
    ComposeCanvas(modifier.fillMaxSize().semantics { contentDescription = description }) {
        drawIntoCanvas { canvas ->
            face.background = tint.value
            face.draw(canvas.nativeCanvas, size.width, size.height, time, dial, activity, next, number, status, upcoming, completed, completed || ringUntil > 0L)
        }
    }
}

internal data class TimerText(val number: String, val status: String)

internal fun timerText(dial: Dial, remaining: Long?, upcoming: Boolean,
                       paused: Boolean = false, completed: Boolean = false): TimerText {
    if (completed) return TimerText("", "All done")
    if (remaining == null) return TimerText("", "")
    if (upcoming) return TimerText("", "Starts at ${dial.startLabel}")
    val unit = if (dial.minutes == 1L) "minute" else "minutes"
    val status = if (paused) "Paused" else "$unit left"
    return TimerText(dial.minutes.toString(), status)
}

// Coordinates follow the original B4 drawing at 1280 × 800 logical units.
private const val WIDTH = 1280f
private const val HEIGHT = 800f
private const val CX = 380f
private const val CY = 400f
private const val RADIUS = 302f
private const val PANEL = 1009f
private val idleBackground = 0xff090909.toInt()
private val finishTeal = 0xff104039.toInt()

@Composable
private fun finishBackground(until: Long) = produceState(idleBackground, until) {
    value = idleBackground
    if (until == 0L) return@produceState
    val start = until - FINISH_DISPLAY_MS
    while (SystemClock.elapsedRealtime() < until && ValueAnimator.areAnimatorsEnabled()) {
        val intensity = finishPulse(SystemClock.elapsedRealtime() - start, true)
        value = ColorUtils.blendARGB(idleBackground, finishTeal, intensity)
        delay(50)
    }
    value = idleBackground
}
private val white = 0xffededed.toInt()
private val grey = 0xffa8a8a8.toInt()
private val mint = 0xff78d4bf.toInt()
private val sliceColors = intArrayOf(mint, 0xffffbf73.toInt(), 0xffbdabff.toInt(), 0xff79baff.toInt(), 0xffff92a6.toInt())
private val medium by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }

internal class Face(private val shirt: Bitmap, private val cereal: Bitmap) {
    var background = idleBackground
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun draw(
        canvas: Canvas, width: Float, height: Float, time: LocalTime,
        dial: Dial, activity: String, next: String, number: String, status: String, upcoming: Boolean, completed: Boolean, ring: Boolean
    ) = with(canvas) {
        save()
        drawColor(background)
        val scale = min(width / WIDTH, height / HEIGHT)
        translate((width - WIDTH * scale) / 2, (height - HEIGHT * scale) / 2)
        scale(scale, scale)
        // Shift the fixed numerals by a few pixels without animating the face.
        translate((time.minute % 3 - 1) * 1.5f, (time.minute / 3 % 3 - 1) * 1.5f)
        if (ring) {
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = 7f
            ink.color = mint
            drawCircle(CX, CY, RADIUS + 5f, ink)
            ink.style = Paint.Style.FILL
        }
        countdown(dial)
        numerals(dial)
        hands(dial)
        line(763f, 91f, 763f, 709f, 0xff2b2b2b.toInt(), 1f)
        if (activity.isBlank() && status.isBlank()) {
            label(dial.timeLabel, PANEL, CY, 126f, white, 448f)
        } else {
            label(dial.timeLabel, PANEL, 118f, 78f, white)
            when {
                completed -> finishedActivity(activity, status)
                upcoming -> upcomingActivity(activity, status)
                else -> currentActivity(activity, number, status)
            }
        }
        if (next.isNotBlank()) nextActivity(next)
        restore()
    }

    private fun Canvas.countdown(dial: Dial) {
        if (dial.sweep <= 0f) return
        if (dial.sectors.isEmpty()) {
            sector(Sector("", dial.startAngle, dial.sweep), mint)
            return
        }
        dial.sectors.forEachIndexed { index, step ->
            sector(step, sliceColors[index % sliceColors.size])
        }
        if (dial.sectors.size > 1) dial.sectors.forEach { stepIcon(it) }
    }

    private fun fadingSlice(start: Float, sweep: Float, color: Int): SweepGradient {
        val clear = ColorUtils.setAlphaComponent(color, 0)
        return SweepGradient(CX, CY, intArrayOf(color, clear, clear),
            floatArrayOf(0f, sweep / 360f, 1f)).apply {
            setLocalMatrix(Matrix().apply { setRotate(start, CX, CY) })
        }
    }

    private fun Canvas.sector(step: Sector, color: Int) {
        val start = step.angle - 90f
        if (step.untimed) ink.shader = fadingSlice(start, step.degrees, color)
        ink.color = ColorUtils.setAlphaComponent(color, 82)
        drawArc(CX - RADIUS, CY - RADIUS, CX + RADIUS, CY + RADIUS, start, step.degrees, true, ink)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 6f
        ink.strokeCap = Paint.Cap.BUTT
        ink.color = color
        drawArc(CX - 266f, CY - 266f, CX + 266f, CY + 266f, start, step.degrees, false, ink)
        ink.strokeCap = Paint.Cap.ROUND
        ink.style = Paint.Style.FILL
        ink.shader = null
        if (step.degrees < 360f) {
            radial(step.angle, 0f, 199f, background, 2f)
            if (!step.untimed) radial(step.angle + step.degrees, 0f, 199f, background, 2f)
        }
    }

    private fun Canvas.stepIcon(step: Sector) {
        val angle = Math.toRadians((step.angle + step.degrees / 2).toDouble())
        val size = (step.degrees * 3f).coerceIn(18f, 68f)
        val radius = 199f - size / 2
        withSave {
            translate(CX + radius * sin(angle).toFloat(), CY - radius * cos(angle).toFloat())
            scale(size / 150f, size / 150f)
            illustration(step.name, 0f, 0f, 150f, 150f)
        }
    }

    private fun Canvas.numerals(dial: Dial) {
        for (minute in 0 until 60) {
            val angle = minute * 6f
            if (minute % 5 == 0) {
                radial(angle, 281f, RADIUS, white, 4f)
                val marker = if (minute == 0) 60 else minute
                val deadline = dial.sweep > 0f && dial.sweep < 360f && abs(angle - dial.deadlineAngle) < 0.001f
                radialLabel((marker / 5).toString(), angle, 237f, 55f, white)
                radialLabel(marker.toString(), angle, 338f, 28f, if (deadline) mint else grey)
            } else {
                radial(angle, 293f, RADIUS, grey, 2f)
            }
        }
    }

    private fun Canvas.hands(dial: Dial) {
        radial(dial.hourAngle, 0f, 157f, white, 16f)
        radial(dial.minuteAngle, 0f, 200f, mint, 10f)
        radial(dial.minuteAngle, 273f, 299f, mint, 6f)
        drawCircle(CX, CY, 13f, ink)
    }

    private fun Canvas.upcomingActivity(activity: String, status: String) {
        label("Up next", PANEL, 242f, 46f, mint)
        illustration(activity, PANEL, 388f, 192f, 176f)
        label(activity, PANEL, 542f, 58f, white, 428f)
        label(status, PANEL, 638f, 36f, grey, 428f, regular = true)
    }

    private fun Canvas.finishedActivity(activity: String, status: String) {
        if (activity.isNotBlank()) {
            illustration(activity, PANEL, 282f, 190f, 175f)
            label(activity, PANEL, 421f, 48f, white, 426f)
        }
        line(PANEL - 58f, 536f, PANEL - 17f, 577f, mint, 18f)
        line(PANEL - 17f, 577f, PANEL + 63f, 494f, mint, 18f)
        label(status, PANEL, 668f, 76f, mint, 430f)
    }

    private fun Canvas.currentActivity(activity: String, number: String, status: String) {
        val row = if (number.isBlank() && status.isBlank()) CY else 252f
        if (activity.isNotBlank()) {
            illustration(activity, 856f, row, 160f, 150f)
            label(activity, 1071f, row, 45f, white, 268f)
        }
        if (number.isNotEmpty()) {
            label(number, PANEL, 412f, 166f, mint, 420f)
            label(status, PANEL, 520f, 36f, white, regular = true)
        } else if (status.isNotBlank()) {
            label(status, PANEL, 440f, 80f, mint)
        }
    }

    private fun Canvas.nextActivity(next: String) {
        line(811f, 595f, 1207f, 595f, 0xff3b3b3b.toInt(), 1f)
        label("Next", 841f, 673f, 30f, grey)
        illustration(next, 951f, 671f, 145f, 143f)
        label(next, 1123f, 673f, 38f, white, 186f)
    }

    fun Canvas.illustration(name: String, x: Float, y: Float, width: Float, height: Float) {
        when (val icon = activityIcon(name)) {
            ActivityIcon.Television -> television(x, y)
            ActivityIcon.Dress -> picture(shirt, shirt.width / 2, x, y, width, height)
            ActivityIcon.Cereal -> picture(cereal, cereal.width, x, y, width, height)
            ActivityIcon.Teeth -> toothbrush(x, y)
            ActivityIcon.Other -> {
                ink.color = grey
                drawCircle(x, y, 40f, ink)
                ink.color = background
                drawCircle(x, y, 34f, ink)
            }
            else -> drawActivitySymbol(icon, x, y, min(width, height), white)
        }
    }

    // Canvas primitives own bitmap bounds, lettering, angles and pen state.
    private fun Canvas.picture(bitmap: Bitmap, sourceWidth: Int, x: Float, y: Float, width: Float, height: Float) {
        val scale = min(width / sourceWidth, height / bitmap.height)
        val halfWidth = scale * sourceWidth / 2
        val halfHeight = scale * bitmap.height / 2
        val source = Rect(0, 0, sourceWidth, bitmap.height)
        val destination = RectF(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
        ink.color = white
        drawBitmap(bitmap, source, destination, ink)
    }

    private fun Canvas.television(x: Float, y: Float) {
        line(x - 40f, y + 27f, x - 50f, y + 43f, grey, 6f)
        line(x + 40f, y + 27f, x + 50f, y + 43f, grey, 6f)
        ink.color = white
        drawRoundRect(x - 64f, y - 43f, x + 64f, y + 31f, 8f, 8f, ink)
        ink.color = background
        drawRoundRect(x - 58f, y - 37f, x + 58f, y + 25f, 3f, 3f, ink)
        line(x - 42f, y - 7f, x - 27f, y - 22f, grey, 4f)
        line(x - 41f, y + 9f, x - 11f, y - 21f, grey, 4f)
    }

    private fun Canvas.toothbrush(x: Float, y: Float) {
        save()
        translate(x, y)
        rotate(45f)
        line(0f, 67f, 0f, 6f, white, 19f)
        line(0f, 61f, 0f, 26f, grey, 8f)
        line(0f, 10f, 0f, -63f, white, 10f)
        line(0f, -34f, 0f, -64f, white, 14f)
        for (bristle in -64..-34 step 5) {
            line(-6f, bristle.toFloat(), -24f, bristle.toFloat(), grey, 4f)
        }
        restore()
    }

    private fun Canvas.radial(angle: Float, from: Float, to: Float, color: Int, width: Float) {
        save()
        rotate(angle, CX, CY)
        line(CX, CY - from, CX, CY - to, color, width)
        restore()
    }

    private fun Canvas.radialLabel(value: String, angle: Float, radius: Float, size: Float, color: Int) {
        val radians = Math.toRadians(angle.toDouble())
        label(value, CX + radius * sin(radians).toFloat(), CY - radius * cos(radians).toFloat(), size, color)
    }

    private fun Canvas.label(
        value: String, x: Float, y: Float, size: Float, color: Int,
        maxWidth: Float = WIDTH, regular: Boolean = false
    ) {
        text.typeface = if (regular) Typeface.DEFAULT else medium
        text.textSize = size
        text.color = color
        val width = text.measureText(value)
        if (width > maxWidth) text.textSize = (size * maxWidth / width).coerceAtLeast(24f)
        val fitted = TextUtils.ellipsize(value, text, maxWidth, TextUtils.TruncateAt.END)
        drawText(fitted.toString(), x, y + text.textSize * 0.375f, text)
    }

    private fun Canvas.line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        ink.color = color
        ink.strokeWidth = width
        drawLine(x1, y1, x2, y2, ink)
    }
}
