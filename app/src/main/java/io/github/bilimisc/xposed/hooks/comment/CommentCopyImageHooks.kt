package io.github.bilimisc.xposed.hooks.comment

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.github.bilimisc.xposed.core.MossHandler
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findFirstFieldAssignableTo
import io.github.bilimisc.xposed.util.findFirstFieldByType
import io.github.bilimisc.xposed.util.findMethodOrNull
import io.github.bilimisc.xposed.util.findViewByName
import io.github.bilimisc.xposed.util.getFieldOrNull
import io.github.bilimisc.xposed.util.newInstanceOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Handles Comment, Dynamic & Image miscellaneous features:
 * - copy_comment (自由复制：评论、动态、简介、私信点击复制时弹出可自由划词选字窗口)
 * - block_comment_guide (屏蔽评论引导)
 * - save_comment_image (笔记/评论图片长按预览保存)
 */
object CommentCopyImageHooks {
    private const val INTERNAL_CLIP_LABEL = "BiliCraftFreeCopy"

    @Volatile
    private var isFreeCopyDialogShowing = false

    @Volatile
    private var suppressClipboardUntilMs = 0L

    @Volatile
    private var suppressCopyToastUntilMs = 0L

    @Volatile
    private var lastDialogAtMs = 0L

    private val PURE_ID_REGEX = Regex("^(?:BV[0-9A-Za-z]+|av\\d+|UID[:：\\s]*\\d+|\\d{4,})$", RegexOption.IGNORE_CASE)

    fun install() {
        installUnifiedFreeCopyHook()
        installBlockCommentGuideHook()
        installSaveCommentImageHook()
    }

    private fun installUnifiedFreeCopyHook() {
        // 1. Universal ClipboardManager#setPrimaryClip hook (version-proof for Bilibili 9.22.0+):
        // Works seamlessly for Comment3「复制」, Dynamic/Opus「复制」, Video Description copy, and IM copy.
        ClipboardManager::class.java
            .findMethodOrNull("setPrimaryClip", ClipData::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "free_copy_clipboard") { chain ->
                    if (!HookEnv.config.copyComment) return@hook chain.proceed()
                    val now = SystemClock.elapsedRealtime()
                    if (isFreeCopyDialogShowing || now < suppressClipboardUntilMs || now - lastDialogAtMs < 500L) {
                        return@hook chain.proceed()
                    }
                    val clip = chain.args.getOrNull(0) as? ClipData ?: return@hook chain.proceed()
                    if (clip.description?.label?.toString() == INTERNAL_CLIP_LABEL) {
                        return@hook chain.proceed()
                    }
                    if (clip.itemCount <= 0) return@hook chain.proceed()
                    val text = clip.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                    if (!shouldTriggerFreeCopy(text)) return@hook chain.proceed()

                    val activity = HookEnv.getTopActivity() ?: return@hook chain.proceed()
                    if (activity.isFinishing || activity.isDestroyed) return@hook chain.proceed()

                    // Intercept the original clipboard write so only the user's selection or "复制全部" writes to clipboard
                    lastDialogAtMs = now
                    suppressCopyToastUntilMs = now + 350L
                    HookEnv.logD("Intercepted copy -> free-copy dialog (${text.length} chars)")
                    showFreeCopyDialog(activity, text)
                    null
                }
            }

        // 1b. Suppress Bilibili's immediate fake "已复制..." toast right after we intercept setPrimaryClip
        Toast::class.java
            .findMethodOrNull("show")
            ?.let { method ->
                HookEnv.hook(method, id = "free_copy_suppress_toast") { chain ->
                    if (HookEnv.config.copyComment &&
                        SystemClock.elapsedRealtime() < suppressCopyToastUntilMs
                    ) {
                        return@hook null
                    }
                    chain.proceed()
                }
            }
        listOf(
            "com.bilibili.droid.ToastHelper",
            "com.bilibili.droid.toast.ToastV3",
        ).forEachIndexed { clsIdx, clsName ->
            clsName.findClassOrNull()?.declaredMethods
                ?.filter {
                    it.name.contains("showToast", ignoreCase = true) ||
                        it.name == "show"
                }
                ?.forEachIndexed { idx, method ->
                    HookEnv.hook(method, id = "free_copy_suppress_bili_toast_${clsIdx}_$idx") { chain ->
                        if (HookEnv.config.copyComment &&
                            SystemClock.elapsedRealtime() < suppressCopyToastUntilMs
                        ) {
                            return@hook null
                        }
                        chain.proceed()
                    }
                }
        }

        // 2. IM Conversation message copy (direct hook when available)
        DexFinder.loadMethod(DexFinder.symbols.conversationCopyMethod)?.let { method ->
            HookEnv.hook(method, id = "copy_conversation") { chain ->
                if (!HookEnv.config.copyComment) {
                    return@hook chain.proceed()
                }
                val args = chain.args
                if (args.size >= 2 && args.last() != args.first()) {
                    return@hook chain.proceed()
                }
                val self = chain.thisObject
                val activity = (self as? Activity)
                    ?: self?.javaClass?.findFirstFieldAssignableTo(Activity::class.java)?.get(self) as? Activity
                    ?: HookEnv.getTopActivity()
                    ?: return@hook chain.proceed()

                val typedMsg = args.getOrNull(1)
                    ?: self?.javaClass?.declaredFields?.firstNotNullOfOrNull { f ->
                        runCatching {
                            f.isAccessible = true
                            val v = f.get(self)
                            if (v != null && v.javaClass.methods.any { it.name == "getContentString" }) v else null
                        }.getOrNull()
                    }
                    ?: return@hook chain.proceed()

                val json = typedMsg.callMethodOrNull("getContentString") as? String
                    ?: return@hook chain.proceed()
                val parsedText = parseImMessageJson(json) ?: return@hook chain.proceed()

                lastDialogAtMs = SystemClock.elapsedRealtime()
                showFreeCopyDialog(activity, parsedText)

                val popup = (args.getOrNull(6) as? PopupWindow)
                    ?: self?.javaClass?.findFirstFieldAssignableTo(PopupWindow::class.java)?.get(self) as? PopupWindow
                runCatching { popup?.dismiss() }
                null
            }
        }
    }

    private fun shouldTriggerFreeCopy(text: String): Boolean {
        if (text.length < 2) return false
        val lower = text.lowercase()
        // Ignore pure URLs, share links, and short IDs (BV / AV / UID)
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("bilibili://")) {
            return false
        }
        if (lower.contains("https://b23.tv/") ||
            lower.contains("http://b23.tv/") ||
            lower.contains("bilibili.com/video/") ||
            lower.contains("m.bilibili.com/")
        ) {
            return false
        }
        if (PURE_ID_REGEX.matches(text)) return false

        // Ignore native EditText/TextView selection copy & Bilibili share-link copy call stacks (fast top-20 scan)
        val frames = Throwable().stackTrace
        val limit = minOf(frames.size, 20)
        for (i in 0 until limit) {
            val frame = frames[i]
            val cls = frame.className.lowercase()
            val mtd = frame.methodName.lowercase()
            if (cls.startsWith("android.widget.editor") ||
                (cls.startsWith("android.widget.textview") && mtd.contains("textcontextmenu"))
            ) {
                return false
            }
            if (cls.contains("sharewrapper") ||
                cls.contains("socialize") ||
                cls.contains(".share.") ||
                cls.contains("sharedialog") ||
                cls.contains("shareservice")
            ) {
                return false
            }
        }
        return true
    }

    private fun installBlockCommentGuideHook() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.main.community.reply.v1.MainListReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                if (!HookEnv.config.blockCommentGuide) return reply
                val subjectControl = reply.callMethodOrNull("getSubjectControl") ?: return reply
                subjectControl.callMethodOrNull("clearEmptyBackgroundTextPlain")
                subjectControl.callMethodOrNull("clearEmptyBackgroundTextHighlight")
                subjectControl.callMethodOrNull("clearEmptyBackgroundUri")

                val emptyPage = subjectControl.callMethodOrNull("getEmptyPage")
                if (emptyPage != null) {
                    emptyPage.callMethodOrNull("clearLeftButton")
                    emptyPage.callMethodOrNull("clearRightButton")
                    val texts = emptyPage.callMethodOrNull("getTextsList") as? List<*>
                    if (texts != null && texts.size > 1) {
                        val first = texts.firstOrNull()
                        if (first != null) {
                            first.callMethodOrNull("setRaw", "还没有评论哦")
                            emptyPage.callMethodOrNull("clearTexts")
                            emptyPage.callMethodOrNull("addTexts", first)
                        }
                    }
                }
                return reply
            }
        })
    }

    private fun installSaveCommentImageHook() {
        // 1. Hook ImageFragment#onViewCreated to allow long-press saving original image
        "com.bilibili.lib.imageviewer.fragment.ImageFragment"
            .findClassOrNull()
            ?.findMethodOrNull("onViewCreated", View::class.java, Bundle::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "save_comment_image_fragment") { chain ->
                    val res = chain.proceed()
                    if (!HookEnv.config.saveCommentImage) return@hook res
                    val fragment = chain.thisObject ?: return@hook res
                    val rootView = chain.args.getOrNull(0) as? View ?: return@hook res
                    val imageUrl = extractImageUrlFromFragment(fragment) ?: return@hook res
                    val targetView = rootView.findViewByName<View>("image_view") ?: rootView
                    targetView.setOnLongClickListener { v ->
                        if (!HookEnv.config.saveCommentImage) return@setOnLongClickListener false
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        saveImageToGallery(v.context, imageUrl)
                        true
                    }
                    res
                }
            }

        // 2. Hook CommentImageSetLayoutBindView (fallback if host click didn't open ImageViewer)
        DexFinder.loadMethod(DexFinder.symbols.commentImageBindMethod)?.let { method ->
            HookEnv.hook(method, id = "save_comment_image_bind") { chain ->
                val beforeAct = HookEnv.getTopActivity()
                val res = chain.proceed()
                if (!HookEnv.config.saveCommentImage) return@hook res
                val pictures = chain.args.getOrNull(0) as? List<*> ?: return@hook res
                val index = (chain.args.getOrNull(1) as? Int) ?: 0
                if (pictures.isNotEmpty()) {
                    HookEnv.runOnMain(delayMs = 180L) {
                        val afterAct = HookEnv.getTopActivity()
                        val alreadyInViewer = afterAct != null &&
                            (afterAct !== beforeAct || afterAct.javaClass.name.contains("Image", ignoreCase = true))
                        if (!alreadyInViewer) {
                            openImageViewer(pictures, index)
                        }
                    }
                }
                res
            }
        }

        // 3. Hook WebView long click for note/article images
        WebView::class.java.declaredConstructors.forEachIndexed { idx, ctor ->
            HookEnv.hook(ctor, id = "save_note_image_webview_$idx") { chain ->
                val res = chain.proceed()
                val webView = chain.thisObject as? WebView ?: return@hook res
                webView.setOnLongClickListener { v ->
                    if (!HookEnv.config.saveCommentImage) return@setOnLongClickListener false
                    val hit = (v as? WebView)?.hitTestResult ?: return@setOnLongClickListener false
                    val url = hit.extra
                    val isImg = hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                        hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                    if (isImg && !url.isNullOrEmpty() && url.startsWith("http")) {
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        val cleanUrl = url.substringBefore('@')
                        AlertDialog.Builder(v.context)
                            .setTitle("保存笔记图片")
                            .setMessage("是否保存该原图到相册？")
                            .setPositiveButton("保存") { _, _ -> saveImageToGallery(v.context, cleanUrl) }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                        true
                    } else {
                        false
                    }
                }
                res
            }
        }
    }

    private fun openImageViewer(pictures: List<*>, index: Int) {
        val activity = HookEnv.getTopActivity() ?: return
        val viewerClass = "com.bilibili.lib.imageviewer.ImageViewerModel".findClassOrNull() ?: return
        runCatching {
            val model = viewerClass.newInstanceOrNull(activity) ?: return
            viewerClass.findFirstFieldByType(List::class.java)?.set(model, pictures)
            viewerClass.findFirstFieldByType(Int::class.javaPrimitiveType!!)?.set(model, index)
            viewerClass.declaredFields
                .filter { it.type == Boolean::class.javaPrimitiveType }
                .take(2)
                .forEach { it.isAccessible = true; it.setBoolean(model, true) }
            viewerClass.declaredMethods
                .firstOrNull { it.returnType == Void.TYPE && it.parameterCount == 0 }
                ?.apply { isAccessible = true }
                ?.invoke(model)
        }
    }

    private fun extractImageUrlFromFragment(fragment: Any): String? {
        // 1. Check ImageItem field directly on ImageFragment (Bilibili 9.x: field O of type ImageItem)
        val imageItemClass = "com.bilibili.lib.imageviewer.data.ImageItem".findClassOrNull()
        if (imageItemClass != null) {
            val item = fragment.javaClass.findFirstFieldAssignableTo(imageItemClass)?.get(fragment)
            if (item != null) {
                for (f in item.javaClass.declaredFields) {
                    if (f.type == String::class.java) {
                        val s = runCatching { f.isAccessible = true; f.get(item) as? String }.getOrNull()
                        if (!s.isNullOrEmpty() && s.startsWith("http")) {
                            return s.substringBefore('@')
                        }
                    }
                }
            }
        }

        // 2. Fallback: inspect Fragment arguments Bundle
        val args = fragment.callMethodOrNull("getArguments") as? Bundle
        if (args != null) {
            for (k in args.keySet()) {
                @Suppress("DEPRECATION")
                val v = args.get(k)
                val url = when (v) {
                    is String -> v
                    else -> v?.callMethodOrNull("getUrl") as? String
                        ?: v?.getFieldOrNull<String>("url")
                        ?: v?.getFieldOrNull<String>("src")
                        ?: v?.javaClass?.declaredFields
                            ?.firstOrNull { it.type == String::class.java }
                            ?.let { f -> runCatching { f.isAccessible = true; f.get(v) as? String }.getOrNull() }
                }
                if (!url.isNullOrEmpty() && url.startsWith("http")) {
                    return url.substringBefore('@')
                }
            }
        }
        return null
    }

    private fun saveImageToGallery(context: Context, imageUrl: String) {
        HookEnv.toast("正在保存图片...")
        HookEnv.runAsync {
            runCatching {
                val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Referer", "https://www.bilibili.com/")
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                val ext = imageUrl.substringAfterLast('.', "jpg")
                    .substringBefore('?')
                    .lowercase()
                    .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
                val mime = when (ext) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    else -> "image/jpeg"
                }
                val fileName = "BiliCraft_${System.currentTimeMillis()}.$ext"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BiliCraft")
                    }
                    val uri = context.contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        values,
                    ) ?: error("MediaStore insert failed")
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "BiliCraft",
                    ).apply { mkdirs() }
                    FileOutputStream(File(dir, fileName)).use { it.write(bytes) }
                }
                HookEnv.toast("图片已保存至相册 Pictures/BiliCraft")
            }.onFailure {
                HookEnv.logE("Save image failed: $imageUrl", it)
                HookEnv.toast("图片保存失败")
            }
        }
    }

    private fun parseImMessageJson(json: String): String? = runCatching {
        val jo = JSONObject(json)
        val content = jo.optString("content")
        if (content.isNotEmpty()) return@runCatching content
        buildString {
            val title = jo.optString("title").trim()
            val text = jo.optString("text").trim()
            if (title.isNotEmpty()) appendLine(title)
            if (text.isNotEmpty()) appendLine(text)
            val modules = jo.optJSONArray("modules")
            if (modules != null) {
                for (i in 0 until modules.length()) {
                    val m = modules.optJSONObject(i) ?: continue
                    appendLine("${m.optString("title")}：${m.optString("detail")}")
                }
            }
        }.trim().ifEmpty { null }
    }.getOrNull()

    private fun isNightMode(context: Context): Boolean {
        // Check Bilibili's own canonical surface color (Wh0: #FFFFFF in light, #17181A in dark)
        val wh0Id = context.resources.getIdentifier("Wh0", "color", context.packageName)
        if (wh0Id != 0) {
            val c = runCatching { context.getColor(wh0Id) }.getOrNull()
            if (c != null) {
                val lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
                return lum < 0.5
            }
        }
        return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun roundedBg(fillColor: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokeColor != 0 && strokePx > 0) {
                setStroke(strokePx, strokeColor)
            }
        }
    }

    private fun showFreeCopyDialog(context: Context, text: CharSequence) {
        HookEnv.runOnMain {
            if (isFreeCopyDialogShowing) return@runOnMain
            isFreeCopyDialogShowing = true
            runCatching {
                val dark = isNightMode(context)
                val d = context.resources.displayMetrics.density
                fun dp(v: Float): Int = (v * d + 0.5f).toInt()

                val cardBg = if (dark) 0xFF222328.toInt() else 0xFFFFFFFF.toInt()
                val cardBorder = if (dark) 0x22FFFFFF else 0x12000000
                val innerBg = if (dark) 0xFF17181C.toInt() else 0xFFF5F3F5.toInt()
                val titleColor = if (dark) 0xFFF2F3F6.toInt() else 0xFF18191C.toInt()
                val bodyColor = if (dark) 0xFFE6E8EC.toInt() else 0xFF222429.toInt()
                val secondaryBg = if (dark) 0xFF31333B.toInt() else 0xFFF0ECEF.toInt()
                val secondaryText = if (dark) 0xFFE6E8EC.toInt() else 0xFF222429.toInt()
                val primaryBg = 0xFFFB7299.toInt()
                val primaryText = 0xFFFFFFFF.toInt()

                val dialog = Dialog(context)
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                dialog.setCancelable(true)
                dialog.setCanceledOnTouchOutside(true)

                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBg(cardBg, dp(28f).toFloat(), cardBorder, dp(0.8f))
                    setPadding(dp(22f), dp(22f), dp(22f), dp(20f))
                    elevation = dp(12f).toFloat()
                }

                // Centered Miuix WindowDialog Title
                val titleView = TextView(context).apply {
                    this.text = "自由复制"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(titleColor)
                    gravity = Gravity.CENTER
                }
                card.addView(
                    titleView,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(16f)
                    },
                )

                // Rounded inner Miuix surface container with selectable TextView
                val maxScrollHeight = dp(260f)
                val scrollView = object : ScrollView(context) {
                    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                        val capped = MeasureSpec.makeMeasureSpec(maxScrollHeight, MeasureSpec.AT_MOST)
                        super.onMeasure(widthMeasureSpec, capped)
                    }
                }.apply {
                    background = roundedBg(innerBg, dp(16f).toFloat())
                    isVerticalScrollBarEnabled = true
                    overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                }

                val selectableView = TextView(context).apply {
                    this.text = text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(bodyColor)
                    highlightColor = 0x55FB7299
                    setLineSpacing(0f, 1.42f)
                    setTextIsSelectable(true)
                    setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
                }
                scrollView.addView(
                    selectableView,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                )
                card.addView(
                    scrollView,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                )

                // Miuix-style rounded pill action buttons row
                fun makeMiuixButton(label: String, bg: Int, fg: Int, onClick: () -> Unit): TextView {
                    return TextView(context).apply {
                        this.text = label
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(fg)
                        gravity = Gravity.CENTER
                        background = roundedBg(bg, dp(14f).toFloat())
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onClick() }
                    }
                }

                val btnRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val btnHeight = dp(46f)
                val btnGap = dp(10f)

                val closeBtn = makeMiuixButton("关闭", secondaryBg, secondaryText) {
                    dialog.dismiss()
                }
                val shareBtn = makeMiuixButton("分享", secondaryBg, secondaryText) {
                    dialog.dismiss()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text.toString())
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "分享内容"))
                }
                val copyAllBtn = makeMiuixButton("复制全部", primaryBg, primaryText) {
                    suppressClipboardUntilMs = SystemClock.elapsedRealtime() + 800L
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText(INTERNAL_CLIP_LABEL, text))
                    HookEnv.toast("已复制全部内容")
                    dialog.dismiss()
                }

                btnRow.addView(
                    closeBtn,
                    LinearLayout.LayoutParams(0, btnHeight, 1f).apply { rightMargin = btnGap },
                )
                btnRow.addView(
                    shareBtn,
                    LinearLayout.LayoutParams(0, btnHeight, 1f).apply { rightMargin = btnGap },
                )
                btnRow.addView(
                    copyAllBtn,
                    LinearLayout.LayoutParams(0, btnHeight, 1.35f),
                )
                card.addView(
                    btnRow,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(18f)
                    },
                )

                // Outer wrapper provides clean horizontal margins for centered Miuix dialog
                val outerWrapper = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20f), 0, dp(20f), 0)
                    addView(
                        card,
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                    )
                }

                dialog.setContentView(outerWrapper)
                dialog.setOnDismissListener {
                    isFreeCopyDialogShowing = false
                }

                dialog.window?.apply {
                    setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                    setGravity(Gravity.CENTER)
                    setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    setDimAmount(0.45f)
                    clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                }
                dialog.show()
            }.onFailure {
                isFreeCopyDialogShowing = false
                HookEnv.logE("Failed to show free-copy dialog", it)
            }
        }
    }
}
