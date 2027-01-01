package clock.probe

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class UpdateProvider : FileProvider()

internal class TabletUpdates(
    private val activity: Activity,
    private val session: PreviewSession,
    private val parentPresent: () -> Boolean
) {
    private val manager = activity.packageManager
    private val inbox by lazy {
        UpdateInbox(File(activity.cacheDir, "tablet-updates"),
            manager.getPackageInfo(activity.packageName, PackageManager.GET_SIGNING_CERTIFICATES).identity(),
            { manager.getPackageArchiveInfo(it.path, PackageManager.GET_SIGNING_CERTIFICATES)?.identity()
                ?: throw IOException("Unreadable package") }, session.api::downloadUpdate)
    }
    val needsPermission get() = !manager.canRequestPackageInstalls()
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf<TabletUpdate?>(null)
        private set
    var message by mutableStateOf("Checking for updates…")
        private set

    suspend fun watch() {
        while (true) {
            check()
            delay(6 * 60 * MINUTE)
        }
    }

    suspend fun check() = runAction {
        val (version, available) = withContext(Dispatchers.IO) {
            val info = session.api.updateInfo()
            val file = inbox.prepare(info)
            inbox.installed.version to info?.takeIf { file != null }
        }
        ready = available
        message = when (available) {
            null -> "Build $version · No newer update on NAS"
            else -> "Build $version · Build ${available.versionCode} ready"
        }
    }

    suspend fun install() = runAction {
        val update = ready ?: return@runAction
        val (file, review) = withContext(Dispatchers.IO) {
            if (session.api.updateInfo() != update) throw IOException("Release changed")
            inbox.prepare(update) to session.api.review()
        }
        val countdown = session.childClock()?.countdownAt(SystemClock.elapsedRealtime())
        val blocked = session.pending != null || session.busy || session.storageFailed
        if (!canInstallUpdate(parentPresent(), blocked, review, countdown) || file == null) {
            message = "Wait for an idle, connected clock before updating."
            return@runAction
        }
        if (needsPermission) {
            message = "Allow installs for Routine Clock, then unlock and tap Update again."
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${activity.packageName}".toUri()))
            return@runAction
        }
        message = "Confirm the update in Android and reopen Routine Clock."
        activity.startActivity(installIntent(activity, file))
    }

    private suspend fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ready = null
            message = "Update unavailable. Check the NAS connection and try again."
        } finally {
            busy = false
        }
    }
}

@Suppress("DEPRECATION")
internal fun PackageInfo.identity(): AppIdentity {
    val cert = signingInfo?.apkContentsSigners?.singleOrNull() ?: throw IOException("Expected one signer")
    val signer = MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).toHex()
    val flags = applicationInfo?.flags ?: throw IOException("Missing app metadata")
    return AppIdentity(packageName, longVersionCode, signer, flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
}

internal fun installIntent(activity: Activity, file: File): Intent {
    val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

@Composable
internal fun TabletUpdateControls(updates: TabletUpdates) {
    val scope = rememberCoroutineScope()
    Text(if (updates.busy) "Checking update…" else updates.message)
    if (updates.ready != null && updates.needsPermission) {
        Text("First allow installs from Routine Clock, then return and tap Update clock again.")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (updates.ready != null) {
            Button(enabled = !updates.busy, onClick = { scope.launch { updates.install() } }) {
                Text("Update clock")
            }
        }
        OutlinedButton(enabled = !updates.busy, onClick = { scope.launch { updates.check() } }) {
            Text("Check for updates")
        }
    }
}
