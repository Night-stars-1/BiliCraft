package io.github.bilimisc.xposed.hooks.misc

import android.app.Activity
import android.app.AlertDialog
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.NumberPicker
import android.widget.TextView
import io.github.bilimisc.xposed.core.BLRouteInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.findAllMethods
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findFirstFieldByType
import io.github.bilimisc.xposed.util.findMethodOrNull
import io.github.bilimisc.xposed.util.getFieldOrNull

/**
 * Handles system & activity miscellaneous features:
 * - teenagers_mode_dialog (关闭青少年模式弹窗)
 * - force_browser (在外部浏览器打开链接) + replace_story_video Intent fallback
 * - custom_download_thread (自定义同时缓存数)
 * - fake_non_multiwindow (伪装处于非多窗口模式)
 */
object SystemMiscHooks {
    private val INTERNAL_WEB_ACTIVITIES = setOf(
        "tv.danmaku.bili.ui.webview.MWebActivity",
        "com.bilibili.app.comm.webview.WebViewActivity",
        "com.bilibili.lib.ui.webview.BiliWebViewActivity",
    )

    // Auth / verification URLs that must stay in-app (all *.bilibili.com hosts are already kept in-app)
    private val IN_APP_REQUIRED_URL_KEYWORDS = listOf(
        "geetest",
        "captcha",
        "oauth",
        "verify",
        "bilibili://",
    )

    private val MULTIWINDOW_TARGET_ACTIVITIES = setOf(
        "com.bilibili.ship.theseus.playlist.UnitedPlaylistActivity",
        "com.bilibili.ship.theseus.detail.UnitedBizDetailsActivity",
        "com.bilibili.bangumi.ui.page.detail.BangumiDetailActivityV3",
        "com.bilibili.video.videodetail.VideoDetailsActivity",
        "com.bilibili.multitypeplayerV2.MultiTypeVideoContentActivity",
        "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3",
    )

    fun install() {
        installStartup()
        installDeferred()
    }

    fun installDownloadProcess() {
        installDownloadThreadHook()
    }

    /**
     * Startup-critical hook: prevent teenagers mode popup on home screen.
     */
    fun installStartup() {
        installTeenagersModeHook()
    }

    /**
     * Non-startup hooks deferred past cold-launch first frame.
     */
    fun installDeferred() {
        installStartActivityHook()
        installDownloadThreadHook()
        installFakeNonMultiWindowHook()
    }

    private fun installTeenagersModeHook() {
        // 1. Primary 8.x fingerprint hook (method returning boolean)
        DexFinder.loadMethod(DexFinder.symbols.teenagersModeMethod)?.let { method ->
            HookEnv.hook(method, id = "teenagers_mode_check") { chain ->
                if (HookEnv.config.teenagersModeDialog) {
                    return@hook false
                }
                chain.proceed()
            }
            HookEnv.logI("SystemMiscHooks: hooked teenagers mode check")
        }

        // 2. Fallback: immediately finish TeenagersModeDialogActivity if ever launched
        "com.bilibili.teenagersmode.ui.TeenagersModeDialogActivity"
            .findClassOrNull()
            ?.findMethodOrNull("onCreate", Bundle::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "teenagers_mode_activity") { chain ->
                    val res = chain.proceed()
                    if (HookEnv.config.teenagersModeDialog) {
                        (chain.thisObject as? Activity)?.finish()
                    }
                    res
                }
            }
    }

    private fun installStartActivityHook() {
        Instrumentation::class.java.findAllMethods("execStartActivity").forEachIndexed { idx, method ->
            val intentParamIndex = method.parameterTypes.indexOfFirst { it == Intent::class.java }
            if (intentParamIndex < 0) return@forEachIndexed

            HookEnv.hook(method, id = "start_activity_$idx") { chain ->
                val cfg = HookEnv.config
                if (!cfg.forceBrowser && !cfg.replaceStoryVideo) {
                    return@hook chain.proceed()
                }
                val args = chain.args.toTypedArray()
                val intent = args[intentParamIndex] as? Intent ?: return@hook chain.proceed()

                // 1. Fallback URI rewrite for replace_story_video
                if (cfg.replaceStoryVideo && intent.data != null) {
                    val origUri = intent.data!!
                    val newUri = BLRouteInterceptor.interceptUri(origUri)
                    if (newUri != origUri) {
                        intent.data = newUri
                    }
                }

                // 2. Redirect external web links from Bilibili's in-app WebView to system browser
                if (cfg.forceBrowser) {
                    val targetClass = intent.component?.className.orEmpty()
                    val isInternalWeb = targetClass in INTERNAL_WEB_ACTIVITIES ||
                        targetClass.endsWith("MWebActivity") ||
                        targetClass.endsWith("WebViewActivity")
                    if (isInternalWeb) {
                        val url = extractWebUrl(intent)
                        if (url != null && shouldOpenInExternalBrowser(url)) {
                            val externalIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            args[intentParamIndex] = externalIntent
                            HookEnv.logD("Redirected to external browser: $url")
                            return@hook chain.proceed(args)
                        }
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun extractWebUrl(intent: Intent): String? {
        val dataStr = intent.dataString
        if (!dataStr.isNullOrEmpty() && (dataStr.startsWith("http://") || dataStr.startsWith("https://"))) {
            return dataStr
        }
        val extras = intent.extras ?: return null
        for (key in listOf("url", "target_url", "web_url", "extra_url")) {
            val v = extras.getString(key)
            if (!v.isNullOrEmpty() && (v.startsWith("http://") || v.startsWith("https://"))) {
                return v
            }
        }
        return null
    }

    private fun shouldOpenInExternalBrowser(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        if (host == "bilibili.com" || host.endsWith(".bilibili.com")) return false
        if (IN_APP_REQUIRED_URL_KEYWORDS.any { lower.contains(it) }) return false
        return true
    }

    private fun installDownloadThreadHook() {
        val sym = DexFinder.symbols

        // 1. Bilibili 9.x Offline KMP concurrency getter (c_max_concurrent -> OperationPool max concurrent)
        DexFinder.loadMethod(sym.offlineMaxConcurrentGetMethod)?.let { method ->
            HookEnv.hook(method, id = "download_thread_kntr_get") { chain ->
                if (HookEnv.config.customDownloadThread) {
                    return@hook HookEnv.config.customDownloadThreadCount.coerceIn(1, 64)
                }
                chain.proceed()
            }
            HookEnv.logI("SystemMiscHooks: hooked 9.x offline maxConcurrent getter (${method.declaringClass.name}#${method.name})")
        }

        // 2. Bilibili 9.x Offline KMP concurrency setter (OperationDispatcher#updateMaxConcurrent)
        DexFinder.loadMethod(sym.offlineMaxConcurrentSetMethod)?.let { method ->
            HookEnv.hook(method, id = "download_thread_kntr_set") { chain ->
                if (HookEnv.config.customDownloadThread) {
                    val args = chain.args.toTypedArray()
                    if (args.isNotEmpty() && args[0] is Int) {
                        args[0] = HookEnv.config.customDownloadThreadCount.coerceIn(1, 64)
                        return@hook chain.proceed(args)
                    }
                }
                chain.proceed()
            }
            HookEnv.logI("SystemMiscHooks: hooked 9.x offline maxConcurrent setter (${method.declaringClass.name}#${method.name})")
        }

        // 3. Bilibili 9.x KConfig#config("downloader.max_concurrent", ...) -> lift KDownloaderImpl cap (default 5)
        "kntr.base.config.KConfig".findClassOrNull()
            ?.findMethodOrNull("config", String::class.java, String::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "download_thread_kconfig") { chain ->
                    if (HookEnv.config.customDownloadThread && chain.args.firstOrNull() == "downloader.max_concurrent") {
                        return@hook HookEnv.config.customDownloadThreadCount.coerceIn(1, 64).toString()
                    }
                    chain.proceed()
                }
                HookEnv.logI("SystemMiscHooks: hooked KConfig#config for downloader.max_concurrent")
            }

        // 4. Legacy 8.x DownloadThreadListener / reportDownloadThread fallback
        val listenerClass = DexFinder.loadClass(sym.downloadThreadListenerClass)
        val viewHostClass = DexFinder.loadClass(sym.downloadThreadViewHostClass)

        if (listenerClass != null) {
            listenerClass.declaredConstructors.forEachIndexed { idx, ctor ->
                HookEnv.hook(ctor, id = "download_thread_ctor_$idx") { chain ->
                    val res = chain.proceed()
                    if (!HookEnv.config.customDownloadThread) return@hook res
                    val tv = chain.args.firstOrNull { it is TextView } as? TextView ?: return@hook res
                    val tagVal = tv.tag as? Int ?: return@hook res
                    if (tagVal == 1) {
                        tv.text = "自定义"
                        (tv.parent as? ViewGroup)?.getChildAt(1)?.visibility = View.VISIBLE
                    }
                    res
                }
            }

            listenerClass.findMethodOrNull("onClick", View::class.java)?.let { onClickMethod ->
                HookEnv.hook(onClickMethod, id = "download_thread_onclick") { chain ->
                    if (!HookEnv.config.customDownloadThread) return@hook chain.proceed()
                    val self = chain.thisObject ?: return@hook chain.proceed()
                    val tvField = listenerClass.findFirstFieldByType(TextView::class.java)
                    val tv = tvField?.get(self) as? TextView ?: return@hook chain.proceed()
                    if ((tv.tag as? Int) != 1) return@hook chain.proceed()

                    val hostField = viewHostClass?.let { listenerClass.findFirstFieldByType(it) }
                    val host = hostField?.get(self)
                    val currentVal = host?.getFieldOrNull<Int>("downloadingThread")
                        ?: HookEnv.config.customDownloadThreadCount

                    HookEnv.runOnMain {
                        val picker = NumberPicker(tv.context).apply {
                            minValue = 1
                            maxValue = 64
                            wrapSelectorWheel = false
                            value = currentVal.coerceIn(1, 64)
                        }
                        AlertDialog.Builder(tv.context)
                            .setTitle("自定义同时缓存数")
                            .setView(picker)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                tv.tag = picker.value
                                runCatching {
                                    HookEnv.invokeOrigin(onClickMethod, self, chain.args[0])
                                }
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                    null
                }
            }
        }

        DexFinder.loadMethod(sym.reportDownloadThreadMethod)?.let { method ->
            HookEnv.hook(method, id = "download_thread_report") { chain ->
                if (HookEnv.config.customDownloadThread) return@hook null
                chain.proceed()
            }
        }
    }

    private fun installFakeNonMultiWindowHook() {
        Activity::class.java.findMethodOrNull("isInMultiWindowMode")?.let { method ->
            HookEnv.hook(method, id = "fake_non_multiwindow_check") { chain ->
                if (HookEnv.config.fakeNonMultiWindow) {
                    val actName = chain.thisObject?.javaClass?.name.orEmpty()
                    if (actName in MULTIWINDOW_TARGET_ACTIVITIES ||
                        actName.contains("Video", ignoreCase = true) ||
                        actName.contains("Player", ignoreCase = true) ||
                        actName.contains("LiveRoom", ignoreCase = true) ||
                        actName.contains("Bangumi", ignoreCase = true)
                    ) {
                        return@hook false
                    }
                }
                chain.proceed()
            }
        }

        Activity::class.java.findMethodOrNull("onMultiWindowModeChanged", Boolean::class.javaPrimitiveType!!)?.let { m ->
            HookEnv.hook(m, id = "fake_non_multiwindow_changed_1") { chain ->
                if (HookEnv.config.fakeNonMultiWindow) {
                    val actName = chain.thisObject?.javaClass?.name.orEmpty()
                    if (actName in MULTIWINDOW_TARGET_ACTIVITIES) return@hook null
                }
                chain.proceed()
            }
        }

        Activity::class.java.findMethodOrNull(
            "onMultiWindowModeChanged",
            Boolean::class.javaPrimitiveType!!,
            Configuration::class.java,
        )?.let { m ->
            HookEnv.hook(m, id = "fake_non_multiwindow_changed_2") { chain ->
                if (HookEnv.config.fakeNonMultiWindow) {
                    val actName = chain.thisObject?.javaClass?.name.orEmpty()
                    if (actName in MULTIWINDOW_TARGET_ACTIVITIES) return@hook null
                }
                chain.proceed()
            }
        }
    }
}
