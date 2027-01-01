package clock.probe

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val HOLD_TO_TALK_MS = 300L
private const val MAX_LISTEN_MS = 10_000L
private const val RESULT_TIMEOUT_MS = 5_000L
private const val FEEDBACK_MS = 4_000L

@Composable
internal fun BoxScope.VoiceButton(session: PreviewSession, sound: Boolean, reveal: () -> Unit, permission: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hold = remember(session) { VoiceHold { TabletMic(context) } }
    val speaker = remember(sound) { if (sound) TabletSpeaker(context) else null }
    DisposableEffect(speaker) { onDispose { speaker?.close() } }
    VoiceOverlay(hold, reveal) {
        speaker?.stop()
        val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val target = session.voiceTarget ?: return@VoiceOverlay
        hold.press(granted, permission) { text ->
            scope.launch {
                val reply = session.voice(text, target)
                ensureActive()
                reveal()
                hold.answer(reply, sound) { speaker?.speak(it) }
            }
        }
    }
}

@Composable
internal fun BoxScope.VoiceOverlay(hold: VoiceHold, reveal: () -> Unit, press: () -> Unit) {
    DisposableEffect(hold) { onDispose { hold.cancel() } }
    LaunchedEffect(hold.phase) {
        when (hold.phase) {
            VoicePhase.Idle -> Unit
            VoicePhase.Feedback -> { delay(FEEDBACK_MS); hold.cancel() }
            VoicePhase.Sending -> {
                while (true) {
                    reveal()
                    delay(REVEAL / 2)
                }
            }
            else -> {
                reveal()
                delay(if (hold.phase == VoicePhase.Listening) MAX_LISTEN_MS else RESULT_TIMEOUT_MS)
                hold.timeout()
            }
        }
    }
    if (hold.message.isNotBlank()) {
        Text(hold.message, color = Color.White, fontSize = 18.sp, modifier = Modifier
            .align(Alignment.TopCenter).padding(top = 12.dp).fillMaxWidth(0.65f).wrapContentWidth()
            .background(Color(0xff18352f), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite })
    }
    Microphone(hold, Modifier.align(Alignment.TopEnd).padding(12.dp)) {
        reveal()
        press()
    }
}

@Composable
private fun Microphone(hold: VoiceHold, modifier: Modifier, press: () -> Unit) {
    val latestPress by rememberUpdatedState(press)
    val active = !hold.available
    val mint = Color(0xff78d4bf)
    val ink = if (active) Color.Black else mint
    Canvas(modifier.size(56.dp).background(if (active) mint else Color(0xff152621), CircleShape)
        .semantics {
            role = Role.Button
            contentDescription = "Hold to speak a timer request"
            stateDescription = hold.message
        }
        .pointerInput(hold) {
            awaitEachGesture {
                awaitFirstDown().consume()
                if (!hold.available) return@awaitEachGesture
                val tapped = withTimeoutOrNull(HOLD_TO_TALK_MS) { waitForUpOrCancellation() != null }
                if (tapped == true) hold.feedback("Hold to talk")
                if (tapped != null) return@awaitEachGesture
                latestPress()
                if (waitForUpOrCancellation() == null) hold.cancel() else hold.release()
            }
        }) {
        val u = size.minDimension / 56
        val stroke = Stroke(2.5f * u, cap = StrokeCap.Round)
        drawRoundRect(ink, Offset(23*u, 14*u), Size(10*u, 18*u), CornerRadius(5*u), stroke)
        drawArc(ink, 0f, 180f, false, Offset(18*u, 17*u), Size(20*u, 20*u), style = stroke)
        drawLine(ink, Offset(28*u, 37*u), Offset(28*u, 42*u), stroke.width, StrokeCap.Round)
        drawLine(ink, Offset(24*u, 42*u), Offset(32*u, 42*u), stroke.width, StrokeCap.Round)
    }
}
