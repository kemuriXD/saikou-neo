package ani.saikou.neo.shared.update

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import ani.saikou.neo.shared.log.AppLog
import okio.Path
import java.io.File
import java.io.IOException

/**
 * Whether an APK of [archive] at [archiveCode] installs as [own], which is at [ownCode] or, for the stable app beside a
 * preview one, null when it isn't installed yet: the same app, and a newer build.
 */
internal fun isUpdateOf(
    archive: String?,
    archiveCode: Long?,
    own: String,
    ownCode: Long?,
): Boolean = archive == own && archiveCode != null && (ownCode == null || archiveCode > ownCode)

/**
 * Installs updates through a PackageInstaller session, so Android shows its own confirm screen. Before that, the APK
 * must be a newer build of this app, or of the [stablePackage] a preview build installs beside itself (#638): Android
 * checks the signature itself.
 */
public class SessionInstaller(
    context: Context,
    private val stablePackage: String?,
) : UpdateInstaller {
    private val context = context.applicationContext

    override fun canInstall(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            @Suppress("DEPRECATION")
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1
        }

    override fun openPermissionScreen(): Boolean {
        val intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            }
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            // Fire TV has no such screen on some versions; the app shows the steps instead.
            AppLog.w(LOG_TAG, "No screen to allow installs", e)
            false
        }
    }

    override fun otherAppVersion(): String? = stablePackage?.let(::installed)?.versionName

    override suspend fun install(
        apk: Path,
        separateApp: Boolean,
    ): Boolean {
        val file = apk.toFile()
        val target = if (separateApp) stablePackage ?: return false else context.packageName
        val archive = context.packageManager.getPackageArchiveInfo(file.path, 0)
        if (!isUpdateOf(archive?.packageName, archive?.code(), target, installed(target)?.code())) {
            AppLog.w(LOG_TAG, "The download isn't a newer build of $target")
            return false
        }
        return try {
            commit(file, target)
            true
        } catch (e: IOException) {
            AppLog.w(LOG_TAG, "Couldn't start the install", e)
            false
        } catch (e: SecurityException) {
            AppLog.w(LOG_TAG, "Couldn't start the install", e)
            false
        }
    }

    private fun installed(name: String): PackageInfo? =
        try {
            context.packageManager.getPackageInfo(name, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }

    private fun commit(
        file: File,
        target: String,
    ) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(target)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("update.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Android fills in the status, so the intent has to be mutable from Android 12.
            val flags =
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val status = PendingIntent.getBroadcast(context, id, Intent(context, UpdateStatusReceiver::class.java), flags)
            session.commit(status.intentSender)
        }
    }

    private companion object {
        const val LOG_TAG = "Updates"
    }
}

/** Opens Android's confirm screen when the session asks for it, and logs how the install ended. */
public class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Only Android's own confirm screen, should anything else ever reach this receiver.
                val screen = intent.confirmScreen()
                if (screen != null && isInstallConfirm(screen.action)) {
                    context.startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    AppLog.w("Updates", "Not opening ${screen?.action} as the install screen")
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                AppLog.i("Updates", "Update installed")
            }

            else -> {
                AppLog.w("Updates", "Update didn't install: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
            }
        }
    }
}

/** Whether [action] is the confirm screen's: CONFIRM_PERMISSIONS up to Android 9, CONFIRM_INSTALL since 10, both hidden. */
internal fun isInstallConfirm(action: String?): Boolean =
    action == "android.content.pm.action.CONFIRM_INSTALL" || action == "android.content.pm.action.CONFIRM_PERMISSIONS"

private fun Intent.confirmScreen(): Intent? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(Intent.EXTRA_INTENT)
    }

private fun PackageInfo.code(): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        @Suppress("DEPRECATION")
        versionCode.toLong()
    }
