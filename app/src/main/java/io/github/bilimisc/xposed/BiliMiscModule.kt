package io.github.bilimisc.xposed

import android.app.Application
import android.app.Instrumentation
import android.os.Bundle
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.config.CatalogProvider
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
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure libxposed API 102 entry class for BiliMisc.
 *
 * - Supports live RemotePreferences updates via API 102 `getRemotePreferences`.
 * - Supports API 102 native hot reload (`onHotReloading` / `onHotReloaded`) with clean teardown
 *   and hook IDs (`setId`) for atomic replacement.
 * - Uses DexKit 2.3.1 with version-keyed disk caching to stay compatible with latest Bilibili 8.x.
 */
class BiliMiscModule : XposedModule() {
    private val deferredInstalled = AtomicBoolean(false)

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        HookEnv.module = this
        HookEnv.hostProcessName = param.processName
        HookEnv.logI(
            "BiliMisc v${BuildConfig.VERSION_NAME} loaded in ${param.processName} " +
                "($frameworkName $frameworkVersion, API $apiVersion)",
        )
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (!param.isFirstPackage) return

        val pkg = param.packageName
        val isBili = pkg in MiscPrefs.TARGET_PACKAGES ||
            "tv.danmaku.bili.MainActivityV2".findClassOrNull(param.classLoader) != null
        if (!isBili) return

        HookEnv.module = this
        HookEnv.hostClassLoader = param.classLoader
        HookEnv.hostPackageName = pkg
        HookEnv.hostApkPath = param.applicationInfo.sourceDir

        runCatching {
            HookEnv.attachRemotePreferences(getRemotePreferences(MiscPrefs.PREFS_GROUP))
        }.onFailure {
            HookEnv.logW("RemotePreferences unavailable, using defaults", it)
        }

        // Wait for Application creation so we have Context for DexKit cache & lifecycle tracking
        val callAppOnCreate = Instrumentation::class.java
            .findMethodOrNull("callApplicationOnCreate", Application::class.java)
            ?: return

        HookEnv.hook(callAppOnCreate, id = "bili_app_on_create") { chain ->
            val app = chain.args.getOrNull(0) as? Application
            if (app != null) {
                HookEnv.attachApplication(app)
                initBilibiliHooks(app, HookEnv.hostProcessName)
            }
            chain.proceed()
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        HookEnv.logI("Preparing BiliMisc for API 102 hot reload...")
        val state = Bundle().apply {
            putString("pkg", HookEnv.hostPackageName)
            putString("proc", HookEnv.hostProcessName)
            putString("apk", HookEnv.hostApkPath)
        }
        param.setSavedInstanceState(state)

        // Release all callbacks, threads, and references owned by old module generation
        deferredInstalled.set(false)
        MossInterceptor.clearHandlers()
        OkHttpInterceptor.clearHooks()
        BLConfigInterceptor.clearOverrides()
        HookEnv.releaseForHotReload()
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        HookEnv.module = this
        HookEnv.hostProcessName = param.processName
        HookEnv.logI(
            "BiliMisc hot reloaded in ${param.processName}, retiring ${param.oldHookHandles.size} old hooks",
        )
        // Unhook previous generation hooks cleanly before installing new ones
        param.oldHookHandles.forEach { runCatching { it.unhook() } }

        val state = param.savedInstanceState as? Bundle
        val pkg = state?.getString("pkg").orEmpty()
        val apk = state?.getString("apk").orEmpty()
        if (pkg.isEmpty() || apk.isEmpty()) return

        HookEnv.hostPackageName = pkg
        HookEnv.hostApkPath = apk

        val app = currentApplicationOrNull() ?: return
        HookEnv.hostClassLoader = app.classLoader
        HookEnv.attachApplication(app)
        runCatching {
            HookEnv.attachRemotePreferences(getRemotePreferences(MiscPrefs.PREFS_GROUP))
        }
        initBilibiliHooks(app, param.processName, deferNonStartup = false)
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
            HookEnv.logI("Download BiliMisc hooks initialized for $processName")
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

            HookEnv.logI("Startup BiliMisc hooks initialized for $processName")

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
            HookEnv.logI("All BiliMisc hooks initialized for $processName")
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
                    !HookEnv.hasHookPrefix("cached_tab_resolver_") &&
                    !HookEnv.hasHookPrefix("kntr_home_tab_data_")
                ) {
                    unmatched(
                        key = MiscPrefs.KEY_PURIFY_GAME_CENTER,
                        reason = "当前版本未匹配游戏中心入口拦截",
                        missing = "OkHttp / Moss gRPC / BLConfig / TabResolver",
                    )
                }
                if (!mossOk) {
                    listOf(
                        MiscPrefs.KEY_PLAY_ARC_CONF,
                        MiscPrefs.KEY_AUTO_LIKE,
                        MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT,
                        MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL,
                        MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE,
                        MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD,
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
                        MiscPrefs.KEY_PURIFY_HOME_TAB,
                        MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR,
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
                val extras = Bundle().apply { putString(CatalogProvider.EXTRA_JSON, json) }
                ctx.contentResolver.call(
                    CatalogProvider.URI,
                    CatalogProvider.METHOD_UPDATE,
                    CatalogProvider.KEY_FEATURE_HEALTH,
                    extras,
                )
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

    private fun currentApplicationOrNull(): Application? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        at.getDeclaredMethod("currentApplication").invoke(null) as? Application
    }.getOrNull()

    companion object {
        private val ALL_CHECKED_FEATURE_KEYS = setOf(
            // 净化与去广告 (10)
            MiscPrefs.KEY_PURIFY_SPLASH,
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
}
