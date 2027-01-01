package clock.probe

import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File

internal fun Context.updateSettings() = getSharedPreferences("clock-updates", Context.MODE_PRIVATE)

internal fun Context.isClockHome() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
    getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

@RequiresApi(Build.VERSION_CODES.S)
internal class AutomaticUpdate(private val context: Context) {
    private val installer = context.packageManager.packageInstaller

    fun stage(file: File): PackageInstaller.Session {
        val options = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            setSize(file.length())
        }
        val id = installer.createSession(options)
        try {
            val session = installer.openSession(id)
            session.openWrite("base.apk", 0, file.length()).use { target ->
                file.inputStream().use { it.copyTo(target) }
                session.fsync(target)
            }
            return session
        } catch (failure: Exception) {
            installer.abandonSession(id)
            throw failure
        }
    }

    fun commit(session: PackageInstaller.Session, version: Int) {
        val result = Intent(context, UpdateResult::class.java)
        val callback = PendingIntent.getBroadcast(context, version, result,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        check(context.updateSettings().edit().putInt("attempted", version).commit())
        session.commit(callback.intentSender)
    }
}

// Leave any required confirmation in Parent controls. Android returns to its chosen Home app.
class UpdateResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_SUCCESS && context.isClockHome()) {
            context.startActivity(Intent(context, ClockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (id >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        }
    }
}
