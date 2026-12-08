package io.github.bilimisc.config

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Stores and decodes the user-selected local launch splash image in the host-private
 * `<filesDir>/bilimisc/custom_splash.jpg` location so both LSPosed and Zygisk modes
 * can read it reliably during cold start without external storage permissions.
 */
object CustomSplashStorage {
    private const val DIR_NAME = "bilimisc"
    private const val FILE_NAME = "custom_splash.png"
    private const val LEGACY_JPG_NAME = "custom_splash.jpg"
    private const val MAX_EDGE_PX = 2160

    private val cacheLock = Any()

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedMtime: Long = -1L

    fun imageFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        val png = File(dir, FILE_NAME)
        if (png.isFile && png.length() > 0L) return png
        val legacy = File(dir, LEGACY_JPG_NAME)
        if (legacy.isFile && legacy.length() > 0L) return legacy
        return png
    }

    private fun targetPngFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        return File(dir, FILE_NAME)
    }

    fun exists(context: Context): Boolean {
        val f = imageFile(context)
        return f.isFile && f.length() > 0L
    }

    fun imageInfoSummary(context: Context): String? {
        val f = imageFile(context)
        if (!f.isFile || f.length() <= 0L) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, opts)
        val w = opts.outWidth
        val h = opts.outHeight
        val kb = (f.length() / 1024L).coerceAtLeast(1L)
        return if (w > 0 && h > 0) "${w}×${h} · ${kb} KB" else "${kb} KB"
    }

    /**
     * Copies, auto-orients (EXIF), and scales an image from a content [Uri] into host-private storage.
     * Reads the content [Uri] in a single stream pass into a temporary file so providers that only
     * allow one-shot streams (e.g. cloud galleries / PhotoPicker) work reliably.
     */
    fun saveFromUri(context: Context, uri: Uri): Result<File> = runCatching {
        val target = targetPngFile(context)
        val dir = target.parentFile ?: File(context.applicationContext.filesDir, DIR_NAME)
        dir.mkdirs()

        val pid = android.os.Process.myPid()
        val srcTmp = File(dir, "$FILE_NAME.src.$pid")
        val outTmp = File(dir, "$FILE_NAME.tmp.$pid")

        try {
            val cr = context.contentResolver
            val input = cr.openInputStream(uri) ?: error("无法读取所选图片")
            input.use { ins ->
                FileOutputStream(srcTmp).use { outs ->
                    ins.copyTo(outs)
                    outs.flush()
                }
            }
            if (!srcTmp.isFile || srcTmp.length() <= 0L) {
                error("所选图片为空")
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(srcTmp.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                error("所选文件不是有效图片")
            }

            val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE_PX)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(srcTmp.absolutePath, decodeOpts)
                ?: error("图片解码失败")

            val orientation = runCatching {
                ExifInterface(srcTmp.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val oriented = applyExifOrientation(raw, orientation)
            val finalBitmap = scaleDownIfNeeded(oriented, MAX_EDGE_PX)

            try {
                FileOutputStream(outTmp).use { out ->
                    check(finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        "图片写入失败"
                    }
                    out.flush()
                }
                if (!outTmp.renameTo(target)) {
                    outTmp.copyTo(target, overwrite = true)
                    outTmp.delete()
                }
                val legacy = File(dir, LEGACY_JPG_NAME)
                if (legacy.exists()) legacy.delete()
            } finally {
                if (finalBitmap !== oriented) finalBitmap.recycle()
                if (oriented !== raw) oriented.recycle()
                raw.recycle()
            }
        } finally {
            if (srcTmp.exists()) srcTmp.delete()
            if (outTmp.exists()) outTmp.delete()
        }

        invalidateCache()
        target
    }

    fun clear(context: Context): Boolean {
        invalidateCache()
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        val pngOk = File(dir, FILE_NAME).let { !it.exists() || it.delete() }
        val jpgOk = File(dir, LEGACY_JPG_NAME).let { !it.exists() || it.delete() }
        return pngOk && jpgOk
    }

    /**
     * Decodes the saved splash image for Bilibili's BrandSplash renderer.
     * Reuses the same non-recycled Bitmap within a single splash cycle because
     * `BaseBrandSplashFragment` queries the loader multiple times before recycling on exit.
     */
    fun decodeForSplash(context: Context): Bitmap? {
        val f = imageFile(context)
        if (!f.isFile || f.length() <= 0L) return null
        val mtime = f.lastModified()
        synchronized(cacheLock) {
            val existing = cachedBitmap
            if (existing != null && !existing.isRecycled && cachedMtime == mtime) {
                return existing
            }
            val decoded = runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
                ?: return null
            cachedBitmap = decoded
            cachedMtime = mtime
            return decoded
        }
    }

    /**
     * Decodes a compact preview bitmap for the settings screen.
     */
    fun decodePreview(context: Context, maxEdgePx: Int = 720): Bitmap? {
        val f = imageFile(context)
        if (!f.isFile || f.length() <= 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
            }
            BitmapFactory.decodeFile(f.absolutePath, opts)
        }.getOrNull()
    }

    private fun invalidateCache() {
        synchronized(cacheLock) {
            cachedBitmap = null
            cachedMtime = -1L
        }
    }

    private fun computeSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        var curW = width
        var curH = height
        while (curW / 2 >= maxEdge || curH / 2 >= maxEdge) {
            curW /= 2
            curH /= 2
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / maxDim.toFloat()
        val dstW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val dstH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return runCatching {
            Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
        }.getOrDefault(bitmap)
    }
}
