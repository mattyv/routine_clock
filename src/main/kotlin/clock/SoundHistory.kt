package clock.probe

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal fun skippedSound(cue: TimerCue, sound: Boolean, quiet: Boolean, late: Long) = when {
    quiet -> "$cue · Quiet hours"
    !sound -> "$cue · Sound off"
    else -> "$cue · Late by ${late / 1000}s"
}

internal fun appendSound(history: String, row: String) =
    (sequenceOf(row) + history.lineSequence().filter { it.isNotBlank() }).take(20).joinToString("\n")

private fun Context.soundStore() = getSharedPreferences("timer-sounds", Context.MODE_PRIVATE)
private fun Context.rows() = soundStore().getString("history", "").orEmpty()

internal fun Context.logSound(result: String) {
    runCatching {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMM HH:mm:ss"))
        val audio = getSystemService(AudioManager::class.java)
        val stream = AudioManager.STREAM_MUSIC
        val volume = "${audio.getStreamVolume(stream)}/${audio.getStreamMaxVolume(stream)}"
        val row = "$stamp · Build ${BuildConfig.VERSION_CODE} · $result · Volume $volume"
        soundStore().edit().putString("history", appendSound(rows(), row)).apply()
    }
}

@Composable
internal fun SoundHistoryButton() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Sound log") }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Sound log · This tablet") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Last 20 events. Playback progress shows what Android processed. It cannot confirm what you heard.")
                context.rows().ifBlank { "No sound events yet." }.lines().forEach { Text(it) }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } }
    )
}
