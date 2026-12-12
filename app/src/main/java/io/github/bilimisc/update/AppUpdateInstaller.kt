package io.github.bilimisc.update

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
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
    private const val FALLBACK_APP_LABEL = "哔哩工坊"

    suspend fun requestInstall(context: Context, downloadId: Long) = withContext(Dispatchers.IO) {
        val downloaded = runCatching { AppUpdateDownloader.completedApkFile(context, downloadId) }.getOrNull()

        // Prefer launching ACTION_VIEW with the real downloaded APK content URI so both the system
        // PackageInstaller and third-party installers receive the real DISPLAY_NAME (e.g. BiliCraft-v1.2.3.apk)
        // and parse the APK directly.
        if (downloaded != null) {
            for (candidateUri in listOfNotNull(downloaded.uri, downloaded.fallbackUri)) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(candidateUri, APK_MIME_TYPE)
                    clipData = ClipData.newRawUri(downloaded.fileName, candidateUri)
                    putExtra(Intent.EXTRA_TITLE, downloaded.fileName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val started = withContext(Dispatchers.Main) {
                    runCatching { context.startActivity(viewIntent) }.isSuccess
                }
                if (started) return@withContext
            }
        }

        requestInstallViaSession(context, downloadId, downloaded)
    }

    private suspend fun requestInstallViaSession(
        context: Context,
        downloadId: Long,
        downloaded: DownloadedUpdateFile?,
    ) {
        val installer = context.packageManager.packageInstaller
        val downloads = checkNotNull(context.getSystemService(DownloadManager::class.java))
        val file = downloads.openDownloadedFile(downloadId) ?: throw IOException("Downloaded APK is unavailable")

        val sizeBytes = downloaded?.sizeBytes ?: file.statSize.takeIf { it > 0L } ?: -1L
        val apkEntryName = downloaded?.fileName?.takeIf { it.endsWith(".apk", ignoreCase = true) } ?: "base.apk"
        val (appLabel, appIcon) = resolveAppLabelAndIcon(context)

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(BuildConfig.APPLICATION_ID)
            setAppLabel(appLabel)
            if (appIcon != null) {
                setAppIcon(appIcon)
            }
            if (sizeBytes > 0L) {
                setSize(sizeBytes)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)

        try {
            installer.openSession(sessionId).use { session ->
                ParcelFileDescriptor.AutoCloseInputStream(file).use { source ->
                    session.openWrite(apkEntryName, 0, sizeBytes).use { destination ->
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
            runCatching { file.close() }
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
    }

    private fun resolveAppLabelAndIcon(context: Context): Pair<CharSequence, Bitmap?> {
        val pm = context.packageManager
        val appInfo = runCatching { pm.getApplicationInfo(BuildConfig.APPLICATION_ID, 0) }.getOrNull()
        val label = appInfo?.let { runCatching { pm.getApplicationLabel(it) }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_APP_LABEL
        val icon = appInfo?.let { info ->
            runCatching {
                val drawable = pm.getApplicationIcon(info)
                val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
                val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, w, h)
                    drawable.draw(canvas)
                }
            }.getOrNull()
        }
        return label to icon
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
