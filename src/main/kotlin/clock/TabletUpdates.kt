package clock.probe

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.SystemClock
import android.os.Build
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
    private val idleScreen: () -> Boolean,
    private val parentPresent: () -> Boolean
) {
    private val manager = activity.packageManager
    private val inbox by lazy {
        UpdateInbox(File(activity.cacheDir, "tablet-updates"),
            manager.getPackageInfo(activity.packageName, PackageManager.GET_SIGNING_CERTIFICATES).identity(),
            { manager.getPackageArchiveInfo(it.path, PackageManager.GET_SIGNING_CERTIFICATES)?.identity()
                ?: throw IOException("Unreadable package") }, session.api::downloadUpdate)
    }
    private val settings = activity.updateSettings()
    val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var automatic by mutableStateOf(settings.getBoolean("automatic", false))
        private set
    val needsPermission get() = !manager.canRequestPackageInstalls()
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf<TabletUpdate?>(null)
        private set
    var message by mutableStateOf("Checking for updates…")
        private set

    val home get() = activity.isClockHome()

    fun chooseHome() {
        if (!parentPresent()) return
        try {
            activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: android.content.ActivityNotFoundException) {
            message = "Choose your Home app in Android settings."
        }
    }

    fun chooseAutomatic(enabled: Boolean) {
        if (!parentPresent() || !supported) return
        settings.edit().putBoolean("automatic", enabled).apply()
        automatic = enabled
        if (enabled && needsPermission) requestPermission()
    }

    fun requestPermission() {
        if (!parentPresent()) return
        try {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${activity.packageName}".toUri()))
        } catch (_: android.content.ActivityNotFoundException) {
            message = "Allow installs for Routine Clock in Android settings."
        }
    }

    suspend fun watch() {
        while (true) {
            check()
            repeat(15) {
                tryAutomatic()
                delay(MINUTE)
            }
        }
    }

    private fun attempted() = settings.getInt("attempted", 0)
    private fun blocked() = session.pending != null || session.busy || session.storageFailed

    private suspend fun tryAutomatic() = runAction {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !automatic || needsPermission) return@runAction
        val update = ready ?: return@runAction
        if (update.versionCode <= attempted() || !idleScreen() || blocked()) return@runAction
        if (!home || SystemClock.uptimeMillis() < MINUTE) return@runAction
        if (session.childClock()?.countdownAt(SystemClock.elapsedRealtime()) != null) return@runAction
        val file = withContext(Dispatchers.IO) {
            if (session.api.updateInfo() == update) inbox.prepare(update) else null
        } ?: return@runAction
        val installer = AutomaticUpdate(activity)
        var staged: android.content.pm.PackageInstaller.Session? = null
        var committed = false
        try {
            withContext(Dispatchers.IO) { staged = installer.stage(file) }
            val (mirror, review) = withContext(Dispatchers.IO) {
                session.api.readOffline(SystemClock::elapsedRealtime) to session.api.review()
            }
            if (allowAutomaticInstall(home, SystemClock.uptimeMillis(), automatic, !needsPermission, idleScreen(), update.versionCode,
                    attempted(), mirror, SystemClock.elapsedRealtime(), blocked(), review)) {
                installer.commit(checkNotNull(staged), update.versionCode)
                committed = true
                message = "Installing. If Android needs confirmation, use Update clock."
            }
        } finally {
            staged?.use { if (!committed) it.abandon() }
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
        if (!canInstallUpdate(parentPresent(), blocked(), review, countdown) || file == null) {
            message = "Wait for an idle, connected clock before updating."
            return@runAction
        }
        if (needsPermission) {
            message = "Allow installs for Routine Clock, then unlock and tap Update again."
            requestPermission()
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
    if (updates.supported) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = updates.automatic, onCheckedChange = updates::chooseAutomatic)
            Text("Install updates automatically")
        }
        if (updates.automatic || updates.home) {
            Text(if (updates.home) "Home opens Routine Clock." else "Choose Routine Clock as Home so it reopens after updates.")
            OutlinedButton(onClick = updates::chooseHome) { Text("Choose Home app") }
        }
        if (updates.automatic && updates.needsPermission) {
            OutlinedButton(onClick = updates::requestPermission) { Text("Allow installs in Android") }
        } else if (updates.automatic && updates.home) {
            Text("Checks every 15 minutes and installs when the clock is idle.")
        }
    }
    if (updates.ready != null && updates.needsPermission && !updates.automatic) {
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
