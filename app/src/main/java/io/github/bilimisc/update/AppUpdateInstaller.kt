package io.github.bilimisc.update

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.bilimisc.BuildConfig
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object AppUpdateInstaller {
    suspend fun requestInstall(context: Context, downloadId: Long) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(BuildConfig.APPLICATION_ID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)

        try {
            installer.openSession(sessionId).use { session ->
                val downloads = checkNotNull(context.getSystemService(DownloadManager::class.java))
                val file = downloads.openDownloadedFile(downloadId) ?: throw IOException("Downloaded APK is unavailable")
                ParcelFileDescriptor.AutoCloseInputStream(file).use { source ->
                    session.openWrite("base.apk", 0, -1).use { destination ->
                        source.copyTo(destination)
                        session.fsync(destination)
                    }
                }

                val confirmation = commitForConfirmation(context, session, sessionId)
                withContext(Dispatchers.Main) {
                    context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        } catch (error: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
    }

    private suspend fun commitForConfirmation(
        context: Context,
        session: PackageInstaller.Session,
        sessionId: Int,
    ): Intent {
        val action = "${context.packageName}.INSTALL_UPDATE.$sessionId"
        val confirmation = CompletableDeferred<Intent>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                val prompt = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && prompt != null) {
                    confirmation.complete(prompt)
                } else {
                    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    confirmation.completeExceptionally(IOException("Installer status $status: $message"))
                }
            }
        }
        val callback = PendingIntent.getBroadcast(
            context,
            sessionId,
            Intent(action).setPackage(context.packageName),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        )
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            session.commit(callback.intentSender)
            return withTimeoutOrNull(30_000) { confirmation.await() } ?: throw IOException("Installer did not respond")
        } finally {
            context.unregisterReceiver(receiver)
            callback.cancel()
        }
    }
}
