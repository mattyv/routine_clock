package clock.probe

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
internal fun linkedDeadline(plan: Plan, now: Long): Long? =
    plan.duration?.let { now + it } ?: plan.deadline?.takeIf { it > now }

private data class Proposal(val plan: Plan, val seen: Review?)

private fun reviewLabel(plan: Plan): String {
    val end = plan.deadline ?: return "Start ${plan.name} for ${requireNotNull(plan.duration) / MINUTE} minutes?"
    val finish = Instant.ofEpochMilli(end).atZone(zone)
    return "${plan.name} by ${finish.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.US))}?"
}

@Composable
internal fun EditPanel(session: PreviewSession, unlink: (() -> Unit)? = null, admin: (() -> Unit)? = null,
                       updates: TabletUpdates?, sound: Boolean = false, onSound: ((Boolean) -> Unit)? = null,
                       timerMusic: Boolean = false, onTune: ((Boolean) -> Unit)? = null, close: () -> Unit) {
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
                    ParentHeading()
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
                        if (onSound != null) {
                            Row(Modifier.toggleable(value = sound, role = Role.Switch, onValueChange = onSound),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Sound on this tablet", fontSize = 20.sp)
                                    Text("Timer sounds and spoken replies · Silent during quiet hours", color = muted)
                                }
                                Switch(checked = sound, onCheckedChange = null)
                            }
                        }
                        if (onTune != null) TimerSoundChoice(sound, timerMusic, onTune)
                        if (admin != null) Button(onClick = admin) { Text("Open admin page") }
                        if (updates != null) TabletUpdateControls(updates)
                        if (unlink != null) DisconnectClock(session, unlink)
                        if (session.notice.isNotBlank()) Text(session.notice, color = accent)
                    }
                    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val draft = proposed
                        when {
                            session.storageFailed -> Text("Cannot read or save pending edits. Check storage.")
                            pending != null -> PendingPanel(session, pending)
                            draft != null -> {
                                Text(reviewLabel(draft.plan), fontSize = 24.sp)
                                if (linkedDeadline(draft.plan, session.now()) == null) {
                                    Text("That time has passed.")
                                    OutlinedButton({ proposed = null }) { Text("Choose another time") }
                                } else if (!sameRoutine(draft.seen, state)) {
                                    Text("The routine changed. Review it again.")
                                    OutlinedButton({ proposed = null }) { Text("Review again") }
                                } else {
                                    Choices(state, session.online, { proposed = null }) { choice ->
                                        val deadline = linkedDeadline(draft.plan, session.now()) ?: return@Choices
                                        session.newEdit(draft.plan.name, deadline, choice, draft.seen)
                                        proposed = null
                                        if (!session.online && !session.storageFailed) close()
                                    }
                                }
                            }
                            else -> NewTimer(session.now()) { proposed = Proposal(it, state) }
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
    Text(if (active.untimed) "No timer" else "Ends ${stamp(active.endsMs)} · $remaining min left", color = muted)
}

@Composable
private fun NewTimer(now: Long, submit: (Plan) -> Unit) {
    val moment = Moment(now, 0, -1, zone)
    var leaveAt by remember { mutableStateOf(false) }
    var end by remember { mutableIntStateOf(0) }
    fun suggestDeparture() {
        val suggested = moment.local.plusMinutes(15)
        end = suggested.hour * 60 + suggested.minute
        leaveAt = true
    }
    var name by remember { mutableStateOf("Brush teeth") }
    var minutes by remember { mutableStateOf("2") }
    Text("New timer", fontSize = 25.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((title, length) in linkedTimers) {
            FilterChip(name == title, {
                name = title
                minutes = length
                if (title == LEAVE_HOME) suggestDeparture() else leaveAt = false
            }, label = { Text(title) })
        }
    }
    OutlinedTextField(name, { name = it.take(48) }, label = { Text("Activity") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    if (leaveAt || name == LEAVE_HOME) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(leaveAt, { suggestDeparture() }, label = { Text("Leave at") })
            FilterChip(!leaveAt, { leaveAt = false }, label = { Text("Minutes") })
        }
    }
    if (leaveAt) {
        val deadline = nextDeadline(moment, end / 60, end % 60)
        val today = Instant.ofEpochMilli(deadline).atZone(zone).toLocalDate() == moment.local.toLocalDate()
        TimeButton(if (today) "Today" else "Tomorrow", end) { end = it }
        Button({ submit(Plan(name.trim(), deadline = deadline)) }, enabled = name.isNotBlank()) {
            Text("Review timer")
        }
        return
    }
    DurationEditor(minutes) { minutes = it }
    val duration = minutes.toIntOrNull()
    Button({ submit(Plan(name.trim(), duration = requireNotNull(duration) * MINUTE)) },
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

@Composable
internal fun TimerSoundChoice(enabled: Boolean, music: Boolean, select: (Boolean) -> Unit) {
    Column {
        Text("Timer starts and finishes", fontSize = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilterChip(selected = !music, onClick = { select(false) }, enabled = enabled,
                label = { Text("Chime") })
            FilterChip(selected = music, onClick = { select(true) }, enabled = enabled,
                label = { Text("Music") })
        }

        val context = androidx.compose.ui.platform.LocalContext.current
        var testing by remember(enabled, music) { mutableStateOf(false) }
        OutlinedButton(onClick = { testing = true }, enabled = enabled && !testing) {
            Text(if (testing) "Playing…" else "Test sound")
        }
        SoundHistoryButton()
        if (testing) {
            LaunchedEffect(enabled, music) {
                for (cue in soundPreview(enabled, music)) playLoggedSound(context, music, cue, 0, preview = true)
                testing = false
            }
        }
    }
}
