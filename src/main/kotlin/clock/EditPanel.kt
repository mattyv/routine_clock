package clock.probe

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val accent = Color(0xff78d4bf)
private val muted = Color(0xffbec9c7)
private val zone = ZoneId.of("Asia/Hong_Kong")
private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(zone)
private fun stamp(value: Long) = timeFormat.format(Instant.ofEpochMilli(value))
private data class Proposal(val name: String, val minutes: Int, val seen: Review?)

@Composable
internal fun EditPanel(session: PreviewSession, unlink: (() -> Unit)? = null, close: () -> Unit) {
    val whenOpened = remember { session.applied }
    LaunchedEffect(session.applied) {
        if (session.applied != whenOpened) close()
    }
    val state = session.review
    val pending = session.pending
    var proposed by remember { mutableStateOf<Proposal?>(null) }
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, surface = Color(0xff0c1010))) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(36.dp).imePadding().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Parent controls", fontSize = 31.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (session.online) "Connected" else "Offline · Remote state unknown",
                        color = if (session.online) accent else Color(0xffffc58d))
                    Spacer(Modifier.width(24.dp))
                    OutlinedButton(close) { Text("Back to clock") }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(42.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        RemoteSummary(state, session.online)
                        if (unlink != null) DisconnectClock(session, unlink)
                        if (session.notice.isNotBlank()) Text(session.notice, color = accent)
                    }
                    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val draft = proposed
                        when {
                            session.storageFailed -> Text("Cannot read or save pending edits. Check storage.")
                            pending != null -> PendingPanel(session, pending)
                            draft != null -> {
                                Text("Start ${draft.name} for ${draft.minutes} minutes?", fontSize = 24.sp)
                                if (!sameRoutine(draft.seen, state)) {
                                    Text("The routine changed. Review it again.")
                                    OutlinedButton({ proposed = null }) { Text("Review again") }
                                } else {
                                    Choices(state, session.online, { proposed = null }) { choice ->
                                        session.newEdit(draft.name, session.now() + draft.minutes * MINUTE, choice, draft.seen)
                                        proposed = null
                                        if (!session.online && !session.storageFailed) close()
                                    }
                                }
                            }
                            else -> NewTimer { name, minutes -> proposed = Proposal(name, minutes, state) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteSummary(state: Review?, online: Boolean) {
    Text(if (online) "SHARED ROUTINE" else "LAST KNOWN ROUTINE", color = accent, letterSpacing = 1.sp)
    val active = state?.current
    if (active == null) {
        Text(if (state == null) "No snapshot yet" else "No activity running", fontSize = 25.sp)
        return
    }
    Text(active.name, fontSize = 31.sp)
    val remaining = RoutineClock.__default.DisplayMinutes((active.endsMs - state.now).toBigInteger())
    Text("Started by ${state.actor} at ${stamp(state.started)}", color = muted)
    Text("Ends ${stamp(active.endsMs)} · $remaining min left", color = muted)
}

@Composable
private fun NewTimer(submit: (String, Int) -> Unit) {
    var name by remember { mutableStateOf("Brush teeth") }
    var minutes by remember { mutableStateOf("2") }
    Text("New timer", fontSize = 25.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((title, length) in listOf("Brush teeth" to "2", "Get dressed" to "15", "Breakfast" to "20")) {
            FilterChip(name == title, { name = title; minutes = length }, label = { Text(title) })
        }
    }
    OutlinedTextField(name, { name = it.take(48) }, label = { Text("Activity") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(minutes, { if (it.length <= 4 && it.all(Char::isDigit)) minutes = it },
        label = { Text("Minutes") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    val duration = minutes.toIntOrNull()
    Button({ submit(name.trim(), requireNotNull(duration)) },
        enabled = name.isNotBlank() && duration != null && duration in 1..1440) { Text("Review timer") }
}

@Composable
private fun PendingPanel(session: PreviewSession, edit: Edit) {
    val state = session.review
    var seen by remember(edit.id, session.online) { mutableStateOf(state) }
    Text("Pending · ${edit.name}", fontSize = 24.sp)
    Text("Original deadline ${stamp(edit.deadline)}", color = muted)
    when {
        session.busy || (edit.attempted && edit.blocked.isEmpty() && state?.instance == edit.instance) -> Text("Waiting for confirmation…")
        !session.online -> Text("Reconnect to compare both routines.")
        !sameRoutine(seen, state) -> {
            Text("The routine changed since you opened this choice.")
            OutlinedButton({ seen = state }) { Text("Review again") }
        }
        else -> Choices(seen, true, { session.keep() }) { choice ->
            session.newEdit(edit.name, edit.deadline, choice, seen)
        }
    }
}

@Composable
private fun Choices(state: Review?, online: Boolean, keep: () -> Unit, select: (String) -> Unit) {
    if (!online) Text("Start on this tablet only. Any conflict needs review when you reconnect.")
    if (online && state?.current != null) Text("Queue keeps the original deadline. It must fit after the earlier steps.")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(keep) { Text(if (online) "Keep" else "Cancel") }
        when {
            !online -> Button({ select("start") }) { Text("Start locally") }
            state?.current == null -> Button({ select("start") }) { Text("Start") }
            else -> {
                Button({ select("replace") }) { Text("Replace") }
                Button({ select("queue") }) { Text("Queue") }
            }
        }
    }
}


@Composable
private fun DisconnectClock(session: PreviewSession, unlink: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val enabled = canUnlink(session.pending != null, session.busy, session.storageFailed)
    OutlinedButton({ confirm = true }, enabled = enabled) { Text("Disconnect tablet") }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Return to local timers?") },
        text = { Text("The shared routine will keep running on the NAS. Remove the tablet from the NAS to revoke access.") },
        confirmButton = { Button({ confirm = false; unlink() }, enabled = enabled) { Text("Disconnect") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } }
    )
}
