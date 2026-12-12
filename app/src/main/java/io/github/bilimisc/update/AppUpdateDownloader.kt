package io.github.bilimisc.update

import android.app.DownloadManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import java.io.FileNotFoundException

internal const val APK_MIME_TYPE = "application/vnd.android.package-archive"
internal const val ZIP_MIME_TYPE = "application/zip"

internal data class DownloadedUpdateFile(
    val uri: Uri,
    val fallbackUri: Uri?,
    val fileName: String,
    val sizeBytes: Long?,
)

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

    fun completedZipUri(context: Context, id: Long): Uri? =
        completedFile(context, id, ZIP_MIME_TYPE)?.uri

    fun completedApkFile(context: Context, id: Long): DownloadedUpdateFile? =
        completedFile(context, id, APK_MIME_TYPE)

    fun completedZipFile(context: Context, id: Long): DownloadedUpdateFile? =
        completedFile(context, id, ZIP_MIME_TYPE)

    private fun completedFile(context: Context, id: Long, expectedMimeType: String): DownloadedUpdateFile? {
        val downloads = checkNotNull(context.getSystemService(DownloadManager::class.java))
        return downloads.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE))
            if (status != DownloadManager.STATUS_SUCCESSFUL) return@use null

            val titleCol = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_URI)
            val sizeCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val mediaCol = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIAPROVIDER_URI)

            val expectedExt = if (expectedMimeType == APK_MIME_TYPE) ".apk" else ".zip"
            val fallbackName = if (expectedMimeType == APK_MIME_TYPE) "BiliCraft-update.apk" else "BiliCraft-update.zip"
            val fileName = (if (titleCol >= 0) cursor.getString(titleCol) else null)
                ?.takeIf { it.isNotBlank() }
                ?: (if (uriCol >= 0) cursor.getString(uriCol)?.toUri()?.lastPathSegment else null)
                    ?.takeIf { it.isNotBlank() }
                ?: fallbackName
            // GitHub Releases CDN serves assets with application/octet-stream, which DownloadManager may
            // record in COLUMN_MEDIA_TYPE instead of the requested MIME type; accept matching extension too.
            if (mimeType != expectedMimeType && !fileName.endsWith(expectedExt, ignoreCase = true)) {
                return@use null
            }
            val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).takeIf { it > 0L } else null

            val mediaUri = (if (mediaCol >= 0) cursor.getString(mediaCol)?.toUri() else null)
                ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            val downloadUri = downloads.getUriForDownloadedFile(id)
                ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            val primaryUri = if (expectedMimeType == APK_MIME_TYPE) {
                downloadUri ?: mediaUri
            } else {
                mediaUri ?: downloadUri
            } ?: return@use null
            val secondaryUri = listOfNotNull(downloadUri, mediaUri).firstOrNull { it != primaryUri }
            DownloadedUpdateFile(
                uri = primaryUri,
                fallbackUri = secondaryUri,
                fileName = fileName,
                sizeBytes = sizeBytes,
            )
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
