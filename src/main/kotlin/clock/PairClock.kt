package clock.probe

import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PairClock(enabled: Boolean, onLinked: (TabletLink) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = enabled) { Text("Link to NAS") }
    if (open) PairClockDialog(onDismiss = { open = false }, onLinked = {
        open = false
        onLinked(it)
    })
}

@Composable
private fun PairClockDialog(onDismiss: () -> Unit, onLinked: (TabletLink) -> Unit) {
    var configuration by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var request by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val dismiss = {
        request?.cancel()
        onDismiss()
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Link to NAS") }, text = {
        OutlinedTextField(configuration, { configuration = it; error = "" },
            modifier = Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
            label = { Text("Configuration") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            isError = error.isNotEmpty(), supportingText = { if (error.isNotEmpty()) Text(error) })
    }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }, confirmButton = {
        Button(enabled = !busy && configuration.isNotBlank(), onClick = {
            busy = true
            request = scope.launch {
                try {
                    val link = TabletLink.parse(configuration)
                    val connected = withContext(Dispatchers.IO) { checkPairing(link) }
                    if (connected) onLinked(link) else error = "Could not verify both credentials with the same NAS."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = "Check the configuration and try again."
                } finally {
                    busy = false
                }
            }
        }) { Text(if (busy) "Checking…" else "Link") }
    })
}

private fun checkPairing(link: TabletLink): Boolean {
    val api = ParentApi.https(link.origin, link.readToken, link.commandToken)
    return pairingMatches(api.review(), api.readOffline { SystemClock.elapsedRealtime() })
}

internal fun pairingMatches(review: Review?, offline: Mirror?): Boolean =
    review != null && review.instance.isNotBlank() && review.instance == offline?.week?.instance
