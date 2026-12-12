package io.github.bilimisc.xposed

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.R
import io.github.bilimisc.config.CatalogProvider
import io.github.bilimisc.config.HostConfigStore
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.xposed.core.BLConfigInterceptor
import io.github.bilimisc.xposed.core.BLRouteInterceptor
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.core.OkHttpInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.hooks.comment.CommentCopyImageHooks
import io.github.bilimisc.xposed.hooks.live.LiveRoomHooks
import io.github.bilimisc.xposed.hooks.misc.ShareAndHomeHooks
import io.github.bilimisc.xposed.hooks.misc.SystemMiscHooks
import io.github.bilimisc.xposed.hooks.player.AutoLikeAndAvHook
import io.github.bilimisc.xposed.hooks.player.DanmakuSubtitleHook
import io.github.bilimisc.xposed.hooks.player.PlayArcConfHook
import io.github.bilimisc.xposed.hooks.player.PlaybackSpeedHook
import io.github.bilimisc.xposed.hooks.player.VideoQualityHook
import io.github.bilimisc.xposed.hooks.purify.HomeAndLayoutHooks
import io.github.bilimisc.xposed.hooks.purify.SplashAndAdHooks
import io.github.bilimisc.xposed.hooks.purify.VideoAndContentPurifyHooks
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findMethodOrNull
import io.github.nightstars1.hookbridge.activity.ModuleActivities
import io.github.nightstars1.hookbridge.activity.registerModuleAppActivities
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared hook orchestrator used by both LSPosed ([BiliMiscModule]) and Zygisk ([ZygiskEntry]).
 *
 * - Keeps zero direct references to `io.github.libxposed.*` so Zygisk loads cleanly.
 * - Registers `hookbridge-activity` in the main host process so BiliCraft's settings UI runs
 *   directly inside Bilibili and manages host-private JSON config (`HostConfigStore`).
 */
object BiliHooks {
    private const val MODULE_PACKAGE = "io.github.bilimisc"
    private const val HOST_COPIED_MODULE_APK = "bilicraft_module.apk"

    private val packageHooked = AtomicBoolean(false)
    private val appInitialized = AtomicBoolean(false)
    private val deferredInstalled = AtomicBoolean(false)

    @Volatile
    private var legacyRemotePrefsProvider: (() -> SharedPreferences?)? = null

    fun onPackageReady(
        packageName: String,
        classLoader: ClassLoader,
        hostApkPath: String = "",
        processName: String = "",
        remotePrefsProvider: (() -> SharedPreferences?)? = null,
    ) {
        val isBili = packageName in MiscPrefs.TARGET_PACKAGES ||
            "tv.danmaku.bili.MainActivityV2".findClassOrNull(classLoader) != null
        if (!isBili) return

        // LoadedApk.createOrUpdateClassLoaderLocked may fire multiple times per process.
        if (!packageHooked.compareAndSet(false, true)) return

        HookEnv.hostClassLoader = classLoader
        HookEnv.hostPackageName = packageName
        if (hostApkPath.isNotEmpty()) {
            HookEnv.hostApkPath = hostApkPath
        }
        if (processName.isNotEmpty()) {
            HookEnv.hostProcessName = processName
        } else if (HookEnv.hostProcessName.isEmpty()) {
            HookEnv.hostProcessName = resolveCurrentProcessName(packageName)
        }
        legacyRemotePrefsProvider = remotePrefsProvider

        initModuleActivitiesConfig()

        val callAppOnCreate = Instrumentation::class.java
            .findMethodOrNull("callApplicationOnCreate", Application::class.java)
            ?: return

        HookEnv.hook(callAppOnCreate, id = "bili_app_on_create") { chain ->
            val app = chain.args.getOrNull(0) as? Application
            if (app != null && appInitialized.compareAndSet(false, true)) {
                onHostApplicationCreated(app, deferNonStartup = true)
            }
            chain.proceed()
        }
    }

    fun onHotReloadReset() {
        packageHooked.set(false)
        appInitialized.set(false)
        deferredInstalled.set(false)
        MossInterceptor.clearHandlers()
        OkHttpInterceptor.clearHooks()
        BLConfigInterceptor.clearOverrides()
        HookEnv.releaseForHotReload()
    }

    fun onHotReloaded(app: Application, processName: String) {
        packageHooked.set(true)
        appInitialized.set(true)
        HookEnv.hostClassLoader = app.classLoader
        HookEnv.hostProcessName = processName
        initModuleActivitiesConfig()
        onHostApplicationCreated(app, deferNonStartup = false)
    }

    fun ensureModuleActivitiesRegistered(context: Context): Boolean {
        val app = context.applicationContext ?: context
        initModuleActivitiesConfig()
        val proxy = findStandardProxyActivity(app)
        val ok = app.registerModuleAppActivities(proxy)
        if (ok) {
            runCatching { ModuleActivities.installInstrumentation() }
        }
        return ok
    }

    private fun onHostApplicationCreated(app: Application, deferNonStartup: Boolean) {
        HookEnv.attachApplication(app)
        if (HookEnv.hostApkPath.isEmpty()) {
            HookEnv.hostApkPath = app.applicationInfo.sourceDir.orEmpty()
        }
        val procName = HookEnv.hostProcessName.ifEmpty {
            resolveCurrentProcessName(app.packageName).also { HookEnv.hostProcessName = it }
        }
        val isMainProcess = !procName.contains(":")
        val isWebProcess = procName.endsWith(":web")
        val isDownloadProcess = procName.endsWith(":download")
        if (!isMainProcess && !isWebProcess && !isDownloadProcess) return

        // Initialize host-private JSON config store (auto-migrates legacy RemotePreferences once on main process).
        val legacyPrefs = if (isMainProcess) {
            runCatching { legacyRemotePrefsProvider?.invoke() }.getOrNull()
        } else null
        HostConfigStore.init(
            context = app,
            subprocess = !isMainProcess,
            legacyRemotePrefs = legacyPrefs,
        )

        if (isMainProcess) {
            val registered = ensureModuleActivitiesRegistered(app)
            HookEnv.logI("ModuleActivities registered in ${app.packageName}: $registered")
        }

        initBilibiliHooks(app, procName, deferNonStartup)
    }

    private fun initModuleActivitiesConfig() {
        ModuleActivities.init(
            ModuleActivities.Config(
                moduleApkPath = { resolveReadableModuleApkPath() },
                isResourcesReady = { res ->
                    runCatching { res.getResourceName(R.style.Theme_BiliMisc) }.isSuccess
                },
            ),
        )
    }

    private fun resolveReadableModuleApkPath(): String {
        val direct = HookEnv.moduleApkPath
        if (direct.isNotEmpty() && File(direct).canRead()) return direct

        val ctx = HookEnv.hostContext
        if (ctx != null) {
            val hostCopied = File(ctx.filesDir, HOST_COPIED_MODULE_APK)
            if (hostCopied.canRead()) return hostCopied.absolutePath

            val installedApk = runCatching {
                ctx.packageManager.getApplicationInfo(MODULE_PACKAGE, 0).sourceDir
            }.getOrNull()
            if (!installedApk.isNullOrEmpty() && File(installedApk).canRead()) {
                return installedApk
            }
        }

        val moduleDir = HookEnv.zygiskModuleDir
        if (moduleDir.isNotEmpty()) {
            val zygiskApk = File(moduleDir, "module.apk")
            if (zygiskApk.canRead()) return zygiskApk.absolutePath
        }
        return direct
    }

    /**
     * Picks a manifest-declared standard (`LAUNCH_MULTIPLE`) main-process Activity inside Bilibili
     * as the proxy Activity so opening BiliCraft settings never interferes with MainActivityV2's
     * singleTask stack. Falls back to `null` (host launcher Activity) if none matches.
     */
    private fun findStandardProxyActivity(context: Context): Class<*>? {
        val preferred = listOf(
            "com.bilibili.app.preferences.BiliPreferencesActivity",
            "tv.danmaku.bili.ui.webview.MWebActivity",
            "com.bilibili.app.comm.webview.WebViewActivity",
        )
        for (name in preferred) {
            val cls = name.findClassOrNull(context.classLoader)
            if (cls != null && Activity::class.java.isAssignableFrom(cls)) {
                return cls
            }
        }
        return runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES)
            }
            val candidate = pkgInfo.activities?.firstOrNull { info ->
                info.enabled &&
                    info.launchMode == ActivityInfo.LAUNCH_MULTIPLE &&
                    (info.processName.isNullOrEmpty() || info.processName == context.packageName) &&
                    !info.name.endsWith("MainActivityV2")
            }
            candidate?.name?.findClassOrNull(context.classLoader)
                ?.takeIf { Activity::class.java.isAssignableFrom(it) }
        }.getOrNull()
    }

    private fun resolveCurrentProcessName(fallback: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Application.getProcessName() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return runCatching {
            val at = Class.forName("android.app.ActivityThread")
            at.getDeclaredMethod("currentProcessName").invoke(null) as? String
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: fallback
    }

    private fun initBilibiliHooks(
        app: Application,
        processName: String,
        deferNonStartup: Boolean = true,
    ) {
        val isMainProcess = !processName.contains(":")
        val isWebProcess = processName.endsWith(":web")
        val isDownloadProcess = processName.endsWith(":download")
        if (!isMainProcess && !isWebProcess && !isDownloadProcess) return

        DexFinder.resolveOrLoadCache(app, HookEnv.hostApkPath)

        if (isDownloadProcess) {
            installSafe("SystemMiscHooks(download)") { SystemMiscHooks.installDownloadProcess() }
            HookEnv.logI("Download BiliMisc hooks initialized for $processName (${HookEnv.frameworkName})")
            return
        }

        // Register shared interceptors first
        BLConfigInterceptor.install()
        OkHttpInterceptor.install()

        if (isMainProcess) {
            MossInterceptor.install()
            BLRouteInterceptor.install()

            // Phase 1 (startup-critical): splash skip, home/tabs/mine layout, feed/content purification
            installSafe("SplashAndAdHooks(startup)") { SplashAndAdHooks.installStartup() }
            installSafe("HomeAndLayoutHooks") { HomeAndLayoutHooks.install() }
            installSafe("VideoAndContentPurifyHooks") { VideoAndContentPurifyHooks.install() }
            installSafe("ShareAndHomeHooks(startup)") { ShareAndHomeHooks.installStartup() }
            installSafe("SystemMiscHooks(startup)") { SystemMiscHooks.installStartup() }

            HookEnv.logI(
                "Startup BiliMisc v${BuildConfig.VERSION_NAME} hooks initialized for $processName " +
                    "(${HookEnv.frameworkName} ${HookEnv.frameworkVersion})",
            )

            // Phase 2 (deferred): player, live, comment, share/update reflection & reward ad hooks
            if (!deferNonStartup) {
                installDeferredMainHooks()
            } else {
                deferredInstalled.set(false)
                // If user cold-launched directly into a non-home activity (deep link), install immediately
                HookEnv.setOnNonMainActivityCreated { installDeferredMainHooks() }
                HookEnv.runOnMain(delayMs = 600L) { installDeferredMainHooks() }
            }
        } else if (isWebProcess) {
            // Web process: share purification, note image saving, external browser, reward ad web skip
            installSafe("ShareAndHomeHooks(web)") { ShareAndHomeHooks.install() }
            installSafe("CommentCopyImageHooks(web)") { CommentCopyImageHooks.install() }
            installSafe("SystemMiscHooks(web)") { SystemMiscHooks.install() }
            installSafe("SplashAndAdHooks(web)") { SplashAndAdHooks.install() }
            HookEnv.logI("Web BiliMisc hooks initialized for $processName (${HookEnv.frameworkName})")
        }
    }

    private fun installDeferredMainHooks() {
        if (!deferredInstalled.compareAndSet(false, true)) return
        HookEnv.setOnNonMainActivityCreated(null)

        // Group 1: Playback, Quality, Danmaku & Subtitle (12)
        installSafe("PlayArcConfHook") { PlayArcConfHook.install() }
        installSafe("VideoQualityHook") { VideoQualityHook.install() }
        installSafe("PlaybackSpeedHook") { PlaybackSpeedHook.install() }
        installSafe("DanmakuSubtitleHook") { DanmakuSubtitleHook.install() }
        installSafe("AutoLikeAndAvHook") { AutoLikeAndAvHook.install() }

        // Group 2: Live Room (4)
        installSafe("LiveRoomHooks") { LiveRoomHooks.install() }

        // Group 3: Comment, Dynamic & Images (5)
        installSafe("CommentCopyImageHooks") { CommentCopyImageHooks.install() }

        // Deferred parts of Group 4 & 5
        installSafe("ShareAndHomeHooks(deferred)") { ShareAndHomeHooks.installDeferred() }
        installSafe("SystemMiscHooks(deferred)") { SystemMiscHooks.installDeferred() }
        installSafe("SplashAndAdHooks(deferred)") { SplashAndAdHooks.installDeferred() }

        HookEnv.logI("Deferred BiliMisc hooks initialized for ${HookEnv.hostProcessName}")
        reportFeatureHealthAsync()
    }

    private fun reportFeatureHealthAsync() {
        val ctx = HookEnv.hostContext ?: return
        HookEnv.runAsync {
            runCatching {
                val pkgInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                val hostVer = pkgInfo.versionName.orEmpty()
                val mossOk = HookEnv.hasHookPrefix("moss_")
                val okHttpOk = HookEnv.hasHook("okhttp_realcall")
                val blConfigOk = HookEnv.hasHookPrefix("blconfig_")
                val blRouteOk = HookEnv.hasHookPrefix("blroute_")
                val startActivityOk = HookEnv.hasHookPrefix("start_activity_")
                val issues = LinkedHashMap<String, CatalogProvider.Companion.FeatureCompatIssue>()

                fun unmatched(
                    key: String,
                    reason: String,
                    effect: String = "该功能在当前客户端版本暂无法生效，开启后不会产生效果。",
                    missing: String = "",
                ) {
                    issues[key] = CatalogProvider.Companion.FeatureCompatIssue(
                        level = 2,
                        reason = reason,
                        effect = effect,
                        missingTargets = missing,
                    )
                }

                fun partial(
                    key: String,
                    reason: String,
                    effect: String,
                    active: String = "",
                    missing: String = "",
                ) {
                    issues[key] = CatalogProvider.Companion.FeatureCompatIssue(
                        level = 1,
                        reason = reason,
                        effect = effect,
                        activeHooks = active,
                        missingTargets = missing,
                    )
                }

                if (!HookEnv.hasHookPrefix("download_thread_")) {
                    unmatched(
                        key = MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD,
                        reason = "当前版本未匹配缓存并发方法",
                        effect = "新版客户端重构了缓存设置页与并发上报逻辑，开启后无法解锁或修改同时缓存任务数。",
                        missing = "DownloadThreadListener / DownloadThreadViewHost / reportDownloadThread",
                    )
                }
                if (!HookEnv.hasHook("video_quality_auto_supremum") &&
                    !HookEnv.hasHook("video_quality_strategy") &&
                    !HookEnv.hasHook("video_quality_auto_ranges") &&
                    !HookEnv.hasHook("video_quality_range_resolve")
                ) {
                    if (mossOk) {
                        partial(
                            key = MiscPrefs.KEY_HALF_SCREEN_QUALITY,
                            reason = "仅改初始清晰度",
                            effect = "刚点开视频起播时会按所选半屏清晰度请求；但开启自动画质、网络波动或从全屏切回半屏时，客户端可能按默认策略切回其他画质，无法全程锁死。",
                            active = "PlayViewUniteReq / PlayViewReq 起播请求",
                            missing = "AutoSupremumQuality / QualityStrategyProvider（本地半屏策略）",
                        )
                    } else {
                        unmatched(
                            key = MiscPrefs.KEY_HALF_SCREEN_QUALITY,
                            reason = "当前版本未匹配清晰度方法",
                            missing = "Moss gRPC / AutoSupremumQuality / QualityStrategyProvider",
                        )
                    }
                }
                if (!HookEnv.hasHookPrefix("video_quality_") && !mossOk) {
                    unmatched(
                        key = MiscPrefs.KEY_FULL_SCREEN_QUALITY,
                        reason = "当前版本未匹配清晰度方法",
                        missing = "PlayerSettingHelper / Moss gRPC",
                    )
                }
                if (!HookEnv.hasHookPrefix("default_speed_")) {
                    unmatched(
                        key = MiscPrefs.KEY_DEFAULT_SPEED,
                        reason = "当前版本未匹配默认倍速方法",
                        missing = "PlayerSpeedManager / onPrepared",
                    )
                }
                if (!HookEnv.hasHookPrefix("long_press_speed_")) {
                    unmatched(
                        key = MiscPrefs.KEY_LONG_PRESS_SPEED,
                        reason = "当前版本未匹配长按倍速方法",
                        missing = "LongPressSpeed / Theseus2 播放器手势",
                    )
                }
                if (!HookEnv.hasHookPrefix("player_disable_long_press_") &&
                    !HookEnv.hasHookPrefix("long_press_speed_theseus2_")
                ) {
                    unmatched(
                        key = MiscPrefs.KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE,
                        reason = "当前版本未匹配长按加速方法",
                        missing = "PlayerLongPressGesture / Theseus2 手势处理",
                    )
                }
                if (!blConfigOk && !HookEnv.hasHook("enable_av_sp_getstring")) {
                    unmatched(
                        key = MiscPrefs.KEY_ENABLE_AV,
                        reason = "当前版本未匹配配置接口",
                        missing = "BLConfig / SharedPreferences",
                    )
                } else if ("com.bilibili.droid.BVCompat".findClassOrNull() == null) {
                    partial(
                        key = MiscPrefs.KEY_ENABLE_AV,
                        reason = "新版可能已弃用 AV 显示",
                        effect = "已注入底层配置开关，但未找到 BVCompat 类，部分页面可能仍只显示 BV 号。",
                        active = "BLConfig 配置覆盖",
                        missing = "com.bilibili.droid.BVCompat",
                    )
                }
                if (!HookEnv.hasHookPrefix("live_revert_feed_") && !blConfigOk) {
                    unmatched(
                        key = MiscPrefs.KEY_REVERT_LIVE_ROOM_FEED,
                        reason = "当前版本未匹配直播样式方法",
                        missing = "LiveRoomActivity / BLConfig",
                    )
                }
                if (!HookEnv.hasHook("live_forbid_switch_room")) {
                    unmatched(
                        key = MiscPrefs.KEY_FORBID_SWITCH_LIVE_ROOM,
                        reason = "当前版本未匹配直播滑动控件",
                        missing = "LiveVerticalPager / 滑动拦截方法",
                    )
                }
                if (!HookEnv.hasHookPrefix("live_disable_double_click_")) {
                    unmatched(
                        key = MiscPrefs.KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK,
                        reason = "当前版本未匹配直播双击方法",
                        missing = "LiveDoubleTap / 触摸监听",
                    )
                }
                if (!HookEnv.hasHookPrefix("teenagers_mode_")) {
                    unmatched(
                        key = MiscPrefs.KEY_TEENAGERS_MODE_DIALOG,
                        reason = "当前版本未匹配青少年弹窗方法",
                        missing = "TeenagersModeDialog",
                    )
                }
                if (!HookEnv.hasHookPrefix("share_") && !okHttpOk) {
                    unmatched(
                        key = MiscPrefs.KEY_PURIFY_SHARE,
                        reason = "当前版本未匹配分享拦截方法",
                        missing = "ShareTrack / OkHttp RealCall",
                    )
                    unmatched(
                        key = MiscPrefs.KEY_MINI_PROGRAM,
                        reason = "当前版本未匹配分享拦截方法",
                        missing = "ShareTrack / OkHttp RealCall",
                    )
                }
                if (!HookEnv.hasHookPrefix("block_update_") && !okHttpOk) {
                    unmatched(
                        key = MiscPrefs.KEY_BLOCK_UPDATE,
                        reason = "当前版本未匹配更新检查方法",
                        missing = "UpdateCheck / OkHttp RealCall",
                    )
                }
                if (!okHttpOk && !HookEnv.hasHook("pegasus_legacy_parser")) {
                    unmatched(
                        key = MiscPrefs.KEY_DISABLE_AUTO_REFRESH,
                        reason = "当前版本未匹配首页推荐接口",
                        missing = "OkHttp RealCall / PegasusParser",
                    )
                    unmatched(
                        key = MiscPrefs.KEY_PEGASUS_COVER_RATIO,
                        reason = "当前版本未匹配首页推荐接口",
                        missing = "OkHttp RealCall / PegasusParser",
                    )
                }
                if (!HookEnv.hasHookPrefix("skip_reward_ad_")) {
                    unmatched(
                        key = MiscPrefs.KEY_SKIP_REWARD_AD,
                        reason = "当前版本未匹配激励广告方法",
                        missing = "RewardAdImpl / WebView 激励回调",
                    )
                }
                if (!HookEnv.hasHookPrefix("purify_entrypoint_") &&
                    !HookEnv.hasHookPrefix("purify_splash_manager_") &&
                    !HookEnv.hasHook("purify_hot_splash_activity") &&
                    !okHttpOk
                ) {
                    unmatched(
                        key = MiscPrefs.KEY_PURIFY_SPLASH,
                        reason = "当前版本未匹配开屏广告方法",
                        missing = "SplashManager / OkHttp RealCall",
                    )
                }
                if (!HookEnv.hasHook("custom_splash_bitmap") || !HookEnv.hasHook("custom_splash_fragment")) {
                    unmatched(
                        key = MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED,
                        reason = "当前版本未匹配品牌启动图渲染方法",
                        missing = "BrandSplashBitmapLoader / BaseBrandSplashFragment",
                    )
                }
                if (!HookEnv.hasHook("free_copy_clipboard") && !HookEnv.hasHook("copy_conversation")) {
                    unmatched(
                        key = MiscPrefs.KEY_COPY_COMMENT,
                        reason = "当前版本未匹配剪贴板方法",
                        missing = "ClipboardManager#setPrimaryClip",
                    )
                }
                if (!HookEnv.hasHookPrefix("save_comment_image_") && !HookEnv.hasHookPrefix("save_note_image_")) {
                    unmatched(
                        key = MiscPrefs.KEY_SAVE_COMMENT_IMAGE,
                        reason = "当前版本未匹配图片预览方法",
                        missing = "CommentImageFragment / NoteWebView",
                    )
                }
                if (!HookEnv.hasHookPrefix("fake_non_multiwindow_")) {
                    unmatched(
                        key = MiscPrefs.KEY_FAKE_NON_MULTIWINDOW,
                        reason = "当前版本未匹配多窗口检测方法",
                        missing = "Activity#isInMultiWindowMode / onMultiWindowModeChanged",
                    )
                }
                if (!startActivityOk && !blRouteOk) {
                    unmatched(
                        key = MiscPrefs.KEY_FORCE_BROWSER,
                        reason = "当前版本未匹配路由与跳转拦截",
                        missing = "Activity#startActivity / BLRoute RouteRequest",
                    )
                }
                if (!blRouteOk && !startActivityOk && !mossOk) {
                    unmatched(
                        key = MiscPrefs.KEY_REPLACE_STORY_VIDEO,
                        reason = "当前版本未匹配竖屏视频跳转拦截",
                        missing = "BLRoute / startActivity / PlayViewUnite",
                    )
                }
                if (!okHttpOk && !mossOk) {
                    unmatched(
                        key = MiscPrefs.KEY_PURIFY_STORY_AD,
                        reason = "当前版本未匹配竖屏流拦截接口",
                        missing = "OkHttp RealCall / Moss gRPC",
                    )
                }
                if (!okHttpOk && !mossOk && !blConfigOk &&
                    !HookEnv.hasHookPrefix("account_mine_v2_") &&
                    !HookEnv.hasHook("main_tab_bottom_builder") &&
                    !HookEnv.hasHook("main_tab_top_builder") &&
                    !HookEnv.hasHook("main_tab_menu_builder") &&
                    !HookEnv.hasHookPrefix("cached_tab_") &&
                    !HookEnv.hasHookPrefix("kntr_home_tab_data_")
                ) {
                    unmatched(
                        key = MiscPrefs.KEY_PURIFY_GAME_CENTER,
                        reason = "当前版本未匹配游戏中心入口拦截",
                        missing = "OkHttp / Moss gRPC / BLConfig / MainResourceManager",
                    )
                }

                // Bottom bar & Home tab require native tab model hooks so local disk cache
                // (home_tab_v2.data) and fallback defaults cannot bypass customization.
                val hasNativeBottomTabHook = HookEnv.hasHook("main_tab_bottom_builder") ||
                    HookEnv.hasHook("default_bottom_tabs") ||
                    HookEnv.hasHookPrefix("kntr_home_tab_data_")
                if (!hasNativeBottomTabHook && !okHttpOk) {
                    unmatched(
                        key = MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR,
                        reason = "当前版本未匹配底栏构建与网络接口",
                        missing = "MainResourceManager 底栏转换 / OkHttp RealCall",
                    )
                } else if (!HookEnv.hasHook("main_tab_bottom_builder")) {
                    partial(
                        key = MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR,
                        reason = "未匹配本地底栏构建方法",
                        effect = "仅拦截网络回包，本地缓存或默认底栏回退时可能短暂失效，需等待刷新后重启生效。",
                        active = if (okHttpOk) "OkHttp /x/resource/show/tab" else "KMP HomeTabData",
                        missing = "MainResourceManager 底栏转换方法",
                    )
                }

                val hasNativeHomeTabHook = HookEnv.hasHook("main_tab_top_builder") ||
                    HookEnv.hasHook("main_tab_menu_builder") ||
                    HookEnv.hasHookPrefix("kntr_home_tab_data_")
                if (!hasNativeHomeTabHook && !okHttpOk) {
                    unmatched(
                        key = MiscPrefs.KEY_PURIFY_HOME_TAB,
                        reason = "当前版本未匹配首页标签构建与网络接口",
                        missing = "MainResourceManager 顶栏转换 / OkHttp RealCall",
                    )
                } else if (!HookEnv.hasHook("main_tab_top_builder") && !HookEnv.hasHook("main_tab_menu_builder")) {
                    partial(
                        key = MiscPrefs.KEY_PURIFY_HOME_TAB,
                        reason = "未匹配本地顶栏构建方法",
                        effect = "仅拦截网络回包，本地缓存标签可能需等待刷新后重启才生效。",
                        active = if (okHttpOk) "OkHttp /x/resource/show/tab" else "KMP HomeTabData",
                        missing = "MainResourceManager 顶栏/右上角转换方法",
                    )
                }
                val kmpPause = VideoAndContentPurifyHooks.hasKmpPauseAds()
                videoDetailAdIssue(
                    detail = mossOk && VideoAndContentPurifyHooks.hasVideoDetailAdMethods(),
                    kmp = kmpPause,
                    legacy = !kmpPause && HookEnv.hasHookPrefix("moss_blocking_") &&
                        VideoAndContentPurifyHooks.hasLegacyPauseAds(),
                    request = HookEnv.hasHook("pause_ad_request"),
                    endPage = HookEnv.hasHook("pause_ad_end_page"),
                )?.let { issues[MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD] = it }

                if (!mossOk) {
                    listOf(
                        MiscPrefs.KEY_PLAY_ARC_CONF,
                        MiscPrefs.KEY_AUTO_LIKE,
                        MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT,
                        MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL,
                        MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE,
                        MiscPrefs.KEY_BLOCK_UP_AD,
                        MiscPrefs.KEY_BLOCK_VIDEO_MENTIONS,
                        MiscPrefs.KEY_REMOVE_VIDEO_OVERLAY,
                        MiscPrefs.KEY_BLOCK_VIDEO_RELATED,
                        MiscPrefs.KEY_BLOCK_COMMENT_GUIDE,
                        MiscPrefs.KEY_FILTER_COMMENT,
                        MiscPrefs.KEY_PURIFY_DYNAMIC,
                        MiscPrefs.KEY_PURIFY_SEARCH,
                        MiscPrefs.KEY_FILTER_SEARCH,
                    ).forEach {
                        unmatched(
                            key = it,
                            reason = "当前版本未匹配 Moss gRPC 接口",
                            missing = "MossService (blockingUnaryCall / asyncUnaryCall)",
                        )
                    }
                }
                if (!okHttpOk) {
                    listOf(
                        MiscPrefs.KEY_PURIFY_HOME_FEED,
                        MiscPrefs.KEY_HOME_FILTER,
                        MiscPrefs.KEY_CUSTOMIZE_MINE,
                        MiscPrefs.KEY_PURIFY_MINE_RED_DOT,
                        MiscPrefs.KEY_PURIFY_SPACE,
                        MiscPrefs.KEY_LIVE_QUALITY,
                        MiscPrefs.KEY_FIX_SPACE,
                    ).forEach {
                        unmatched(
                            key = it,
                            reason = "当前版本未匹配 OkHttp 接口",
                            missing = "OkHttp RealCall#getResponseWithInterceptorChain",
                        )
                    }
                }

                val totalChecked = ALL_CHECKED_FEATURE_KEYS.size
                val json = CatalogProvider.encodeFeatureHealth(hostVer, totalChecked, issues)
                CatalogProvider.updateFromHost(ctx, CatalogProvider.KEY_FEATURE_HEALTH, json)
                HookEnv.logI(
                    "Reported feature health for Bilibili $hostVer (${totalChecked - issues.size}/$totalChecked full, ${issues.size} notices)",
                )
            }.onFailure {
                HookEnv.logW("Failed to report feature health", it)
            }
        }
    }

    private inline fun installSafe(name: String, block: () -> Unit) {
        runCatching(block).onFailure { HookEnv.logE("Failed to install $name", it) }
    }

    private val ALL_CHECKED_FEATURE_KEYS = setOf(
        // 净化与去广告 (11)
        MiscPrefs.KEY_PURIFY_SPLASH,
        MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED,
        MiscPrefs.KEY_SKIP_REWARD_AD,
        MiscPrefs.KEY_PURIFY_STORY_AD,
        MiscPrefs.KEY_PURIFY_HOME_FEED,
        MiscPrefs.KEY_PURIFY_GAME_CENTER,
        MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD,
        MiscPrefs.KEY_BLOCK_UP_AD,
        MiscPrefs.KEY_BLOCK_VIDEO_MENTIONS,
        MiscPrefs.KEY_REMOVE_VIDEO_OVERLAY,
        MiscPrefs.KEY_BLOCK_VIDEO_RELATED,
        // 首页与布局 (6)
        MiscPrefs.KEY_HOME_FILTER,
        MiscPrefs.KEY_PURIFY_HOME_TAB,
        MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR,
        MiscPrefs.KEY_CUSTOMIZE_MINE,
        MiscPrefs.KEY_PURIFY_MINE_RED_DOT,
        MiscPrefs.KEY_PURIFY_SPACE,
        // 搜索、动态与评论 (7)
        MiscPrefs.KEY_PURIFY_SEARCH,
        MiscPrefs.KEY_FILTER_SEARCH,
        MiscPrefs.KEY_PURIFY_DYNAMIC,
        MiscPrefs.KEY_FILTER_COMMENT,
        MiscPrefs.KEY_BLOCK_COMMENT_GUIDE,
        MiscPrefs.KEY_COPY_COMMENT,
        MiscPrefs.KEY_SAVE_COMMENT_IMAGE,
        // 播放与倍速 (7)
        MiscPrefs.KEY_PLAY_ARC_CONF,
        MiscPrefs.KEY_REPLACE_STORY_VIDEO,
        MiscPrefs.KEY_AUTO_LIKE,
        MiscPrefs.KEY_ENABLE_AV,
        MiscPrefs.KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE,
        MiscPrefs.KEY_DEFAULT_SPEED,
        MiscPrefs.KEY_LONG_PRESS_SPEED,
        // 画质与弹幕 (5)
        MiscPrefs.KEY_HALF_SCREEN_QUALITY,
        MiscPrefs.KEY_FULL_SCREEN_QUALITY,
        MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT,
        MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL,
        MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE,
        // 直播间 (4)
        MiscPrefs.KEY_REVERT_LIVE_ROOM_FEED,
        MiscPrefs.KEY_FORBID_SWITCH_LIVE_ROOM,
        MiscPrefs.KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK,
        MiscPrefs.KEY_LIVE_QUALITY,
        // 分享与系统 (10)
        MiscPrefs.KEY_MINI_PROGRAM,
        MiscPrefs.KEY_PURIFY_SHARE,
        MiscPrefs.KEY_FORCE_BROWSER,
        MiscPrefs.KEY_DISABLE_AUTO_REFRESH,
        MiscPrefs.KEY_PEGASUS_COVER_RATIO,
        MiscPrefs.KEY_FAKE_NON_MULTIWINDOW,
        MiscPrefs.KEY_TEENAGERS_MODE_DIALOG,
        MiscPrefs.KEY_FIX_SPACE,
        MiscPrefs.KEY_BLOCK_UPDATE,
        MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD,
    )
}

// New clients still ship the legacy PlayPause RPC. It cannot cover either KMP path.
internal fun videoDetailAdIssue(
    detail: Boolean,
    kmp: Boolean,
    legacy: Boolean,
    request: Boolean,
    endPage: Boolean,
): CatalogProvider.Companion.FeatureCompatIssue? {
    val pause = if (kmp) request else legacy
    val preload = !kmp || endPage
    if (detail && pause && preload) return null

    val active = mutableListOf<String>()
    val missing = mutableListOf<String>()
    val affected = mutableListOf<String>()
    fun checkTarget(matched: Boolean, target: String, scene: String) {
        if (matched) {
            active += target
        } else {
            missing += target
            affected += scene
        }
    }
    checkTarget(detail, "Moss ViewReply", "视频详情页")
    checkTarget(pause, if (kmp) "KViewMoss#playPause" else "ViewMoss#executePlayPause", "手动暂停")
    if (kmp) checkTarget(preload, "AdPausedPageApi (byte[] → AdPausedPageData)", "片尾预加载")
    return CatalogProvider.Companion.FeatureCompatIssue(
        level = if (active.isEmpty()) 2 else 1,
        reason = "未匹配${affected.joinToString("、")}广告拦截方法",
        effect = when {
            !detail && (!pause || !preload) -> "视频详情页和暂停画面仍可能显示广告。"
            !detail -> "视频详情页仍可能显示广告。"
            !pause -> "手动暂停视频时仍可能显示广告。"
            else -> "暂停时仍可能显示从片尾预加载的广告。"
        },
        activeHooks = active.joinToString(" / "),
        missingTargets = missing.joinToString(" / "),
    )
}
