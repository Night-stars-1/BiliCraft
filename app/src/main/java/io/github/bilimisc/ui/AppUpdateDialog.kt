package io.github.bilimisc.ui

import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.bilimisc.ui.adaptive.ButtonDefaults
import io.github.bilimisc.ui.adaptive.TextButton
import io.github.bilimisc.ui.adaptive.WindowDialog
import io.github.bilimisc.ui.adaptive.appOnSurfaceColor
import io.github.bilimisc.ui.adaptive.appOnSurfaceVariantColor
import io.github.bilimisc.ui.adaptive.appPrimaryColor
import io.github.bilimisc.update.AppUpdate
import io.github.bilimisc.update.AppUpdateDownloader
import io.github.bilimisc.update.AppUpdateInstaller
import io.github.bilimisc.update.UpdateDownloadState
import io.github.bilimisc.update.ZIP_MIME_TYPE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val KERNEL_SU_PACKAGE = "me.weishu.kernelsu"

@Composable
internal fun AppUpdateDialog(
    update: AppUpdate,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val url = update.downloadUrl
    val isApk = url?.endsWith(".apk") == true
    var lookingUpDownload by remember(url) { mutableStateOf(url != null) }
    var downloadRequest by remember(url) { mutableIntStateOf(0) }
    var download by remember(url) { mutableStateOf<UpdateDownloadState?>(null) }
    var preparingInstall by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url, downloadRequest) {
        if (url == null) return@LaunchedEffect

        val startDownload = downloadRequest > 0
        val request = withContext(Dispatchers.IO) {
            runCatching {
                if (startDownload) {
                    AppUpdateDownloader.enqueue(context, url)
                } else {
                    AppUpdateDownloader.findExistingDownload(context, url)
                }
            }
        }
        val id = request.getOrNull()
        download = when {
            request.isFailure -> UpdateDownloadState.Failed
            id != null -> UpdateDownloadState.Progress()
            else -> null
        }
        lookingUpDownload = false
        if (id == null) return@LaunchedEffect

        while (true) {
            val state = withContext(Dispatchers.IO) {
                runCatching { AppUpdateDownloader.readState(context, id) }.getOrDefault(UpdateDownloadState.Failed)
            }
            download = state
            if (state !is UpdateDownloadState.Progress) break
            delay(400)
        }
    }

    val state = download
    WindowDialog(
        show = true,
        title = "发现新版本 ${update.version}",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (update.releaseNotes.isNotEmpty()) {
                UpdateReleaseNotes(update.releaseNotes, Modifier.weight(1f, fill = false))
            }
            when (state) {
                is UpdateDownloadState.Progress -> UpdateDownloadProgress(
                    downloadedBytes = state.downloadedBytes,
                    totalBytes = state.totalBytes ?: update.downloadSizeBytes,
                    paused = state.paused,
                )
                is UpdateDownloadState.Ready -> UpdateDownloadProgress(
                    downloadedBytes = state.sizeBytes ?: update.downloadSizeBytes,
                    totalBytes = state.sizeBytes ?: update.downloadSizeBytes,
                    completed = true,
                )
                UpdateDownloadState.Failed -> Text(
                    text = "下载失败，请重试",
                    style = MiuixTheme.textStyles.body2,
                    color = appOnSurfaceVariantColor(),
                )
                else -> Unit
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "稍后",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = when {
                        url == null -> "查看发布页"
                        state is UpdateDownloadState.Progress -> "下载中"
                        preparingInstall -> if (isApk) "准备安装" else "正在打开"
                        state is UpdateDownloadState.Ready -> if (isApk) "安装" else "安装模块"
                        state == UpdateDownloadState.Failed -> "重新下载"
                        else -> "下载更新"
                    },
                    onClick = {
                        if (url == null) {
                            onDismiss()
                            onOpenUrl(update.releaseUrl)
                        } else if (!lookingUpDownload && !preparingInstall) {
                            when (val current = download) {
                                is UpdateDownloadState.Progress -> Unit
                                is UpdateDownloadState.Ready -> {
                                    preparingInstall = true
                                    scope.launch {
                                        try {
                                            if (isApk) {
                                                AppUpdateInstaller.requestInstall(context, current.id)
                                            } else {
                                                openDownloadedModule(context, current.id, onToast)
                                            }
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (_: Exception) {
                                            onToast("无法打开安装界面，请在系统下载中打开更新包")
                                        } finally {
                                            preparingInstall = false
                                        }
                                    }
                                }
                                else -> {
                                    download = UpdateDownloadState.Progress()
                                    downloadRequest++
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    enabled = !lookingUpDownload && !preparingInstall && state !is UpdateDownloadState.Progress,
                )
            }
        }
    }
}

private suspend fun openDownloadedModule(context: Context, id: Long, onToast: (String) -> Unit) {
    val zipFile = withContext(Dispatchers.IO) {
        runCatching { AppUpdateDownloader.completedZipFile(context, id) }.getOrNull()
    }
    if (zipFile != null) {
        val openZip = Intent(Intent.ACTION_VIEW)
            .setDataAndType(zipFile.uri, ZIP_MIME_TYPE)
            .apply {
                clipData = ClipData.newRawUri(zipFile.fileName, zipFile.uri)
                putExtra(Intent.EXTRA_TITLE, zipFile.fileName)
            }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val openInKernelSu = Intent(openZip).setPackage(KERNEL_SU_PACKAGE)
        if (runCatching { context.startActivity(openInKernelSu) }.isSuccess) return
        if (runCatching { context.startActivity(openZip) }.isSuccess) return
    }

    val downloads = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(downloads) }
    onToast("请在 Magisk 或 KernelSU 中选择已下载的 ZIP")
}

@Composable
private fun UpdateDownloadProgress(
    downloadedBytes: Long?,
    totalBytes: Long?,
    paused: Boolean = false,
    completed: Boolean = false,
) {
    val context = LocalContext.current
    val fraction = when {
        completed -> 1f
        totalBytes != null && downloadedBytes != null -> (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
        else -> null
    }
    val percent = fraction?.let { "${(it * 100).toInt()}%" }
    val progressLabel = when {
        paused && percent != null -> "等待下载 · $percent"
        paused -> "等待下载"
        percent != null -> percent
        else -> "下载进度"
    }
    val downloadedSize = downloadedBytes?.let { Formatter.formatShortFileSize(context, it) }
    val totalSize = totalBytes?.let { Formatter.formatShortFileSize(context, it) }
    val sizeLabel = if (!completed && downloadedSize != null && totalSize != null) {
        "$downloadedSize / $totalSize"
    } else {
        downloadedSize
    }
    val color = appPrimaryColor()
    val trackColor = appOnSurfaceColor().copy(alpha = 0.16f)
    val progressModifier = Modifier.fillMaxWidth().height(6.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = progressLabel,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = appOnSurfaceColor(),
            )
            if (sizeLabel != null) {
                Text(text = sizeLabel, style = MiuixTheme.textStyles.body2, color = appOnSurfaceVariantColor())
            }
        }
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = progressModifier,
                color = color,
                trackColor = trackColor,
            )
        } else {
            LinearProgressIndicator(
                modifier = progressModifier,
                color = color,
                trackColor = trackColor,
            )
        }
    }
}

@Composable
private fun UpdateReleaseNotes(notes: String, modifier: Modifier = Modifier) {
    val formattedNotes = remember(notes) {
        val heading = Regex("""^#{1,6}[ \t]+""")
        val bullet = Regex("""^([ \t]*)[-+*][ \t]+""")
        val bold = Regex("""\*\*([^*]+)\*\*""")
        val boldStyle = SpanStyle(fontWeight = FontWeight.Bold)
        val contentLines = notes.lineSequence().dropWhile { line ->
            line.isBlank() || heading.replaceFirst(line.trim(), "") == "更新内容"
        }

        buildAnnotatedString {
            contentLines.forEachIndexed { index, line ->
                if (index > 0) append('\n')
                val headingPrefix = heading.find(line)
                val content = if (headingPrefix != null) {
                    line.drop(headingPrefix.value.length)
                } else {
                    line.replaceFirst(bullet, "$1• ")
                }

                val lineStart = length
                var offset = 0
                for (match in bold.findAll(content)) {
                    append(content.substring(offset, match.range.first))
                    withStyle(boldStyle) { append(match.groupValues[1]) }
                    offset = match.range.last + 1
                }
                append(content.substring(offset))
                if (headingPrefix != null) addStyle(boldStyle, lineStart, length)
            }
        }
    }
    if (formattedNotes.isEmpty()) return

    val textColor = appOnSurfaceColor()
    val scrollState = rememberScrollState()
    val isScrolling = scrollState.isScrollInProgress
    val scrollbarAlpha by animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = tween(durationMillis = 180, delayMillis = if (isScrolling) 0 else 450),
        label = "ReleaseNotesScrollbar",
    )
    Text(
        text = formattedNotes,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp)
            .background(textColor.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(vertical = 12.dp)
            .drawWithContent {
                drawContent()

                val alpha = scrollbarAlpha
                val maxScroll = scrollState.maxValue
                if (alpha <= 0f || maxScroll !in 1 until Int.MAX_VALUE) return@drawWithContent

                val trackHeight = size.height
                val barWidth = 3.dp.toPx()
                val barLeft = size.width - 6.dp.toPx() - barWidth
                val corners = CornerRadius(barWidth / 2f)
                val thumbHeight = (trackHeight * trackHeight / (trackHeight + maxScroll))
                    .coerceIn(minOf(18.dp.toPx(), trackHeight), trackHeight)
                val scrollFraction = scrollState.value.toFloat() / maxScroll
                val thumbTop = (trackHeight - thumbHeight) * scrollFraction

                drawRoundRect(
                    color = textColor.copy(alpha = 0.10f * alpha),
                    topLeft = Offset(barLeft, 0f),
                    size = Size(barWidth, trackHeight),
                    cornerRadius = corners,
                )
                drawRoundRect(
                    color = textColor.copy(alpha = 0.34f * alpha),
                    topLeft = Offset(barLeft, thumbTop),
                    size = Size(barWidth, thumbHeight),
                    cornerRadius = corners,
                )
            }
            .padding(horizontal = 12.dp)
            .verticalScroll(scrollState),
        style = MiuixTheme.textStyles.body2,
        color = textColor,
    )
}
