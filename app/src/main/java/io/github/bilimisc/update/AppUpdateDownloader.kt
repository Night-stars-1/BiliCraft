package io.github.bilimisc.update

import android.app.DownloadManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import java.io.FileNotFoundException

private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
internal const val ZIP_MIME_TYPE = "application/zip"

internal sealed interface UpdateDownloadState {
    data class Progress(
        val downloadedBytes: Long = 0L,
        val totalBytes: Long? = null,
        val paused: Boolean = false,
    ) : UpdateDownloadState
    data class Ready(val id: Long, val sizeBytes: Long?) : UpdateDownloadState
    data object Failed : UpdateDownloadState
}

internal object AppUpdateDownloader {
    @Synchronized
    fun enqueue(context: Context, url: String): Long {
        val downloads = checkNotNull(context.getSystemService(DownloadManager::class.java))
        findExistingDownload(downloads, url)?.let { return it }

        val uri = url.toUri()
        val filename = checkNotNull(uri.lastPathSegment)
        val mimeType = if (filename.endsWith(".apk")) APK_MIME_TYPE else ZIP_MIME_TYPE
        val destination = "BiliCraft/$filename"
        val request = DownloadManager.Request(uri)
            .setTitle(filename)
            .setMimeType(mimeType)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, destination)
        } else {
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, destination)
        }

        val id = downloads.enqueue(request)
        check(id > 0) { "DownloadManager did not accept the request" }
        return id
    }

    fun findExistingDownload(context: Context, url: String): Long? =
        findExistingDownload(checkNotNull(context.getSystemService(DownloadManager::class.java)), url)

    fun completedZipUri(context: Context, id: Long): Uri? {
        val downloads = checkNotNull(context.getSystemService(DownloadManager::class.java))
        return downloads.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE))
            if (status != DownloadManager.STATUS_SUCCESSFUL || mimeType != ZIP_MIME_TYPE) return@use null

            // The MediaStore entry can be shared with a ZIP viewer using a read grant.
            val mediaColumn = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIAPROVIDER_URI)
            val mediaUri = if (mediaColumn >= 0) cursor.getString(mediaColumn)?.toUri() else null
            mediaUri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
                ?: downloads.getUriForDownloadedFile(id)
        }
    }

    fun readState(context: Context, id: Long): UpdateDownloadState {
        val downloads = checkNotNull(context.getSystemService(DownloadManager::class.java))
        val query = DownloadManager.Query().setFilterById(id)
        return downloads.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use UpdateDownloadState.Failed
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                .coerceAtLeast(0L)
            val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                .takeIf { it > 0L }
            when (status) {
                DownloadManager.STATUS_PENDING,
                DownloadManager.STATUS_RUNNING,
                DownloadManager.STATUS_PAUSED,
                -> {
                    UpdateDownloadState.Progress(downloaded, total, paused = status == DownloadManager.STATUS_PAUSED)
                }
                DownloadManager.STATUS_SUCCESSFUL -> {
                    if (completedFileExists(downloads, id)) {
                        UpdateDownloadState.Ready(id, total ?: downloaded.takeIf { it > 0L })
                    } else {
                        UpdateDownloadState.Failed
                    }
                }
                else -> UpdateDownloadState.Failed
            }
        } ?: UpdateDownloadState.Failed
    }

    private fun findExistingDownload(downloads: DownloadManager, url: String): Long? {
        val query = DownloadManager.Query().setFilterByStatus(
            DownloadManager.STATUS_PENDING or DownloadManager.STATUS_RUNNING or
                DownloadManager.STATUS_PAUSED or DownloadManager.STATUS_SUCCESSFUL,
        )
        return downloads.query(query)?.use { cursor ->
            val uriColumn = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)
            val statusColumn = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val idColumn = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            while (cursor.moveToNext()) {
                if (cursor.getString(uriColumn) != url) continue
                val id = cursor.getLong(idColumn)
                if (cursor.getInt(statusColumn) != DownloadManager.STATUS_SUCCESSFUL || completedFileExists(downloads, id)) {
                    return@use id
                }
            }
            null
        }
    }

    private fun completedFileExists(downloads: DownloadManager, id: Long): Boolean {
        return try {
            downloads.openDownloadedFile(id)?.use { true } ?: false
        } catch (_: FileNotFoundException) {
            false
        }
    }
}
