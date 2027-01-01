package clock.probe

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import RoutineClock.__default as Rules

private val mint = Color(0xff78d4bf)
private val white = Color(0xffededed)
private val grey = Color(0xffa8b4b1)
private val dark = Color(0xff0b1010)
private val palette = darkColorScheme(primary = mint, onPrimary = dark, surface = dark,
    onSurface = white, surfaceVariant = Color(0xff192322), onSurfaceVariant = grey,
    secondaryContainer = Color(0xff23433c), onSecondaryContainer = white)
private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private fun Long.at(now: Moment) = Instant.ofEpochMilli(this).atZone(now.zone).format(clockFormat)
private fun Int.label() = LocalTime.ofSecondOfDay(toLong() * 60).format(clockFormat)
private fun Long.wholeMinutes() = Rules.DisplayMinutes(toBigInteger()).toLong()
private val durations = listOf(5, 10, 15, 20, 30, 45, 60)

private enum class Mode(val title: String) { Duration("Minutes"), Deadline("End time"), Untimed("Untimed") }
private data class Pending(val plan: Plan, val revision: Long)
private data class Action(val operation: Control, val revision: Long)
private fun Change.reason() = when (message) {
    "stale" -> "The timer changed. Review it and try again."
    "invalid" -> "Check the time and leave room for the queued steps."
    "full" -> "This queue is full."
    "save" -> "The timer couldn't be saved. Check device storage."
    "offer" -> if (offer == 0L) "No extra time fits before the deadline." else "Timer unchanged."
    else -> ""
}

@Composable
internal fun ParentHeading() {
    Column {
        Text("Parent controls", fontSize = 30.sp, fontWeight = FontWeight.Medium)
        Text("Version ${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}",
            color = grey, fontSize = 14.sp)
    }
}

@Composable
internal fun ParentPanel(
    preferences: Preferences, now: Moment, failed: Boolean,
    submit: (Plan, Long, Choice) -> Change,
    adjust: (Control, Long, Long) -> Change,
    configure: (Options, Map<String, Int>) -> Unit,
    close: () -> Unit, changePin: () -> Unit, exit: () -> Unit, link: (TabletLink) -> Unit
) {
    val session = preferences.session
    var settings by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var action by remember { mutableStateOf<Action?>(null) }
    var error by remember { mutableStateOf("") }
    MaterialTheme(colorScheme = palette) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 38.dp, vertical = 20.dp).imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ParentHeading()
                    Spacer(Modifier.weight(1f))
                    Text("Local only · Remote state unknown", color = grey)
                    Spacer(Modifier.width(18.dp))
                    TextButton(onClick = { settings = !settings }) { Text(if (settings) "Timers" else "Settings") }
                    Button(onClick = close) { Text("Back to clock") }
                }
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                if (failed || error.isNotBlank()) Text(
                    if (failed) "Cannot read or save the local timer. Check storage." else error,
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 10.dp))
                if (settings) {
                    SettingsPanel(preferences.options, changePin, exit, canLink(session, true, failed), link) {
                        configure(it, preferences.defaults)
                        settings = false
                    }
                } else {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(44.dp)) {
                        Column(Modifier.weight(0.86f).verticalScroll(rememberScrollState())) {
                            Current(session, now) { op ->
                                when (op) {
                                    Control.Cancel, Control.Extend, Control.Wait -> action = Action(op, session.revision)
                                    else -> error = adjust(op, 0, session.revision).reason()
                                }
                            }
                        }
                        Column(Modifier.weight(1.14f).verticalScroll(rememberScrollState())) {
                            TimerForm(preferences, now, { name, minutes ->
                                val saved = preferences.defaults.filterKeys { it != name }.toList().takeLast(63).toMap()
                                configure(preferences.options, saved + (name to minutes))
                            }) { plan ->
                                val result = submit(plan, session.revision, Choice.Ask)
                                if (result.message == "conflict") pending = Pending(plan, session.revision)
                                error = result.reason()
                            }
                        }
                    }
                }
            }
        }
        pending?.let { request ->
            Conflict(session, request, now, { pending = null }) { choice ->
                pending = null
                error = submit(request.plan, request.revision, choice).reason()
            }
        }
        action?.let { selected ->
            ActionDialog(selected.operation, session, { action = null }) { operation, amount ->
                val result = adjust(operation, amount, selected.revision)
                if (result.message != "offer" || result.offer <= 0) {
                    action = null
                    error = result.reason()
                }
                result
            }
        }
    }
}

@Composable
private fun Current(s: Session, now: Moment, run: (Control) -> Unit) {
    val active = s.current
    Text("ON THIS TABLET", color = mint, letterSpacing = 2.sp, fontSize = 13.sp)
    if (active == null) {
        Text("No activity", fontSize = 32.sp, modifier = Modifier.padding(vertical = 12.dp))
        Text("Choose an activity to start. Hold the clock for three seconds to return here.", color = grey)
        return
    }
    Text(active.plan.name, fontSize = 32.sp, lineHeight = 38.sp, modifier = Modifier.padding(vertical = 10.dp))
    Text(details(s, now), lineHeight = 26.sp, color = grey)
    Spacer(Modifier.height(14.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (active.plan.duration != null && !s.waiting) {
            val paused = active.paused != null
            Button(onClick = { run(if (paused) Control.Resume else Control.Pause) }) {
                Text(if (paused) "Resume" else "Pause")
            }
            OutlinedButton(onClick = { run(Control.Extend) }) { Text("Extend") }
        }
        if (!s.waiting) OutlinedButton(onClick = { run(Control.Wait) }) { Text("Finish early") }
        if (s.queue.isNotEmpty()) OutlinedButton(onClick = { run(Control.Skip) }) { Text("Skip to next") }
        TextButton(onClick = { run(Control.Cancel) }) { Text("Cancel routine") }
    }
    if (s.queue.isNotEmpty()) {
        HorizontalDivider(Modifier.padding(vertical = 18.dp))
        Text("Up next", color = mint)
        s.queue.forEach { plan ->
            val time = plan.duration?.let { "${it.wholeMinutes()} min" } ?: plan.deadline?.at(now) ?: "Untimed"
            Text("${plan.name}  ·  $time", modifier = Modifier.padding(top = 10.dp))
        }
    }
}

private fun details(s: Session, now: Moment): String {
    val active = s.current ?: return "Activity ended"
    val left = remaining(s, now)
    val status = when {
        s.waiting -> "Waiting for the next step"
        left == null -> "Untimed"
        active.paused != null -> "Paused · ${left.wholeMinutes()} min left"
        else -> "Ends ${active.endAt(now)?.at(now)} · ${left.wholeMinutes()} min left"
    }
    return "Local parent · Started ${active.start.wall.at(now)}\n$status"
}

@Composable
private fun TimerForm(prefs: Preferences, now: Moment, save: (String, Int) -> Unit, submit: (Plan) -> Unit) {
    var name by remember { mutableStateOf(prefs.recent.firstOrNull() ?: "Get dressed") }
    var minutes by remember(name) { mutableStateOf((prefs.defaults[name] ?: 15).toString()) }
    var mode by remember(name) { mutableStateOf(if (name == LEAVE_HOME) Mode.Deadline else Mode.Duration) }
    val suggested = now.local.plusMinutes(15)
    var end by remember { mutableIntStateOf(suggested.hour * 60 + suggested.minute) }
    val length = minutes.toIntOrNull()?.takeIf { it in 1..1440 }
    val title = name.trim()
    Text("New activity", fontSize = 24.sp, fontWeight = FontWeight.Medium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (prefs.recent + activities).distinct().forEach { option ->
            FilterChip(name == option, onClick = { name = option }, label = { Text(option, maxLines = 1) })
        }
    }
    OutlinedTextField(name, { name = it.take(48) }, singleLine = true, label = { Text("Activity") },
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Mode.entries.forEach { item ->
            FilterChip(item == mode, { mode = item }, label = { Text(item.title) })
        }
    }
    when (mode) {
        Mode.Duration -> {
            DurationEditor(minutes) { minutes = it }
            TextButton(enabled = length != null && title.isNotEmpty() && prefs.defaults[title] != length,
                onClick = { length?.let { save(title, it) } }) {
                Text(if (length != null && prefs.defaults[title] == length) "Saved default · $length min"
                else "Save this duration as the default")
            }
        }
        Mode.Deadline -> {
            val next = nextDeadline(now, end / 60, end % 60)
            val tomorrow = Instant.ofEpochMilli(next).atZone(now.zone).toLocalDate() != now.local.toLocalDate()
            TimeButton(if (tomorrow) "Tomorrow" else "Today", end) { end = it }
        }
        Mode.Untimed -> Text("Visible on tap until a parent advances.", color = grey)
    }
    Button(onClick = {
        val plan = when (mode) {
            Mode.Duration -> Plan(title, requireNotNull(length) * MINUTE)
            Mode.Deadline -> Plan(title, deadline = nextDeadline(now, end / 60, end % 60))
            Mode.Untimed -> Plan(title)
        }
        submit(plan)
    }, enabled = title.isNotEmpty() && (mode != Mode.Duration || length != null),
        modifier = Modifier.padding(top = 12.dp).height(54.dp).fillMaxWidth()) {
        Text(if (prefs.session.current == null) "Start" else "Review new activity", fontSize = 17.sp)
    }
}

@Composable
internal fun DurationEditor(minutes: String, set: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        durations.forEach { n -> FilterChip(minutes == n.toString(), { set(n.toString()) }, label = { Text("$n") }) }
    }
    OutlinedTextField(minutes, { value -> if (value.length <= 4 && value.all { it in '0'..'9' }) set(value) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
        label = { Text("Minutes (1–1440)") }, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun TimeButton(title: String, minute: Int, change: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, h, m -> change(h * 60 + m) }, minute / 60, minute % 60, false).show()
    }) { Text("$title  ·  ${minute.label()}") }
}

@Composable
private fun SettingsPanel(initial: Options, changePin: () -> Unit, exit: () -> Unit, enabled: Boolean, link: (TabletLink) -> Unit, save: (Options) -> Unit) {
    var options by remember { mutableStateOf(initial) }
    Column(Modifier.verticalScroll(rememberScrollState()).widthIn(max = 700.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Quiet hours", fontSize = 24.sp)
        Text("Dim the clock and suppress sound and completion prompts. Matching times turn quiet hours off.", color = grey)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TimeButton("Start", options.quietStart) { options = options.copy(quietStart = it) }
            TimeButton("End", options.quietEnd) { options = options.copy(quietEnd = it) }
        }
        Text("Brightness limit · ${options.brightness}%")
        Slider(options.brightness.toFloat(), { options = options.copy(brightness = it.toInt()) }, valueRange = 10f..100f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(options.sound, { options = options.copy(sound = it) })
            Spacer(Modifier.width(14.dp))
            Text("Chime when timers start and finish")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(options.leavingTune, { options = options.copy(leavingTune = it) }, enabled = options.sound)
            Spacer(Modifier.width(14.dp))
            Text("Leaving tune on this tablet")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ save(options) }) { Text("Save settings") }
            OutlinedButton(changePin) { Text("Change PIN") }
            PairClock(enabled, link)
            TextButton(exit) { Text("Exit clock") }
        }
    }
}

@Composable
private fun Conflict(s: Session, request: Pending, now: Moment, keep: () -> Unit, select: (Choice) -> Unit) {
    AlertDialog(onDismissRequest = keep, title = { Text(s.current?.plan?.name ?: "Activity changed") },
        text = { Text("${details(s, now)}\n\nNew activity · ${request.plan.name}\nLocal only · Remote state unknown") },
        confirmButton = {
            Row {
                TextButton(keep) { Text("Keep") }
                TextButton({ select(Choice.Replace) }) { Text("Replace") }
                Button({ select(Choice.Queue) }) { Text("Queue") }
            }
        })
}

@Composable
private fun ActionDialog(op: Control, s: Session, dismiss: () -> Unit, run: (Control, Long) -> Change) {
    var minutes by remember { mutableStateOf("5") }
    var offer by remember { mutableLongStateOf(0) }
    val requested = minutes.toIntOrNull()?.takeIf { it in 1..1440 }
    val extending = op == Control.Extend
    val finishing = op == Control.Wait
    val title = when {
        extending -> "Extend ${s.current?.plan?.name.orEmpty()}"
        finishing -> "Finish early?"
        else -> "Cancel this routine?"
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = {
        when {
            offer > 0 -> Text("Only ${offer / MINUTE} min ${offer / 1000 % 60} sec fit. The timer is unchanged.")
            extending -> DurationEditor(minutes) { minutes = it }
            finishing -> Text("Move on now or wait until the original deadline.")
            else -> Text("This clears the current activity and the queue.")
        }
    }, dismissButton = { TextButton(dismiss) { Text("Keep") } }, confirmButton = {
        Row {
            if (finishing && s.current?.end != null && s.current.paused == null) {
                TextButton({ run(Control.Wait, 0) }) { Text("Wait") }
            }
            Button(enabled = !extending || requested != null, onClick = {
                val operation = if (finishing) Control.Skip else op
                val amount = if (offer > 0) offer else (requested ?: 0) * MINUTE
                offer = run(operation, amount).offer
            }) { Text(when {
                offer > 0 -> "Use maximum"
                extending -> "Extend"
                finishing -> "Finish now"
                else -> "Cancel routine"
            }) }
        }
    })
}
