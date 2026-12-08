package io.github.bilimisc.xposed.hooks.purify

import android.app.Activity
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import io.github.bilimisc.config.CustomSplashStorage
import java.lang.reflect.Modifier
import io.github.bilimisc.xposed.core.BLConfigInterceptor
import io.github.bilimisc.xposed.core.MossHandler
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.core.OkHttpHook
import io.github.bilimisc.xposed.core.OkHttpInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findMethodOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Handles:
 * - purify_splash (去除开屏广告)
 * - skip_reward_ad (跳过激励广告)
 * - purify_story_ad (净化竖屏模式广告/推广)
 * - purify_game_center (净化游戏中心 — splash/route/ad layer)
 */
object SplashAndAdHooks {
    private val STORY_AD_GOTOS = setOf(
        "ad_av",
        "ad_web",
        "ad_web_s",
        "ad_web_gif",
        "ad_player",
        "ad_inline_av",
        "ad_inline_ogv",
        "ad_inline_live",
        "ad_live",
        "ad_ogv",
        "ad_large",
        "ad_inline_3d",
        "game",
        "shopping",
        "mall",
        "cm",
    )

    fun install() {
        installStartup()
        installDeferred()
    }

    /**
     * Startup-critical hooks: instant splash skip (EntryPointKt + SplashManager + HotSplashActivity)
     * and pure listener registrations (OkHttp / Moss / BLConfig) with near-zero main-thread cost.
     */
    fun installStartup() {
        installPurifySplash()
        installCustomSplash()
        installPurifyStoryAd()
        installGameCenterOverrides()
    }

    /**
     * Non-startup hooks deferred past cold-launch first frame.
     */
    fun installDeferred() {
        installSkipRewardAd()
    }

    private fun installPurifySplash() {
        // 0. Bilibili 9.x official ad-splash disable switch (skips business ad splash while preserving BrandSplash)
        "com.bilibili.lib.performance.EntryPointKt".findClassOrNull()?.let { cls ->
            cls.findMethodOrNull("getSplashDisable")?.let { method ->
                HookEnv.hook(method, id = "purify_entrypoint_splash_disable") { chain ->
                    if (HookEnv.config.purifySplash) return@hook true
                    chain.proceed()
                }
            }
            HookEnv.logI("SplashAndAdHooks: hooked EntryPointKt ad-splash disable flag")
        }

        // 0b. Skip cached splash order loading & background splash preload/update I/O on startup
        "tv.danmaku.bili.splash.ad.core.SplashManager".findClassOrNull()?.let { cls ->
            cls.declaredMethods.forEachIndexed { idx, method ->
                val retName = method.returnType.name
                when {
                    retName.endsWith("SplashOrder") -> {
                        HookEnv.hook(method, id = "purify_splash_manager_order_$idx") { chain ->
                            if (HookEnv.config.purifySplash) {
                                HookEnv.logD("Blocked cached SplashOrder load (${method.name})")
                                return@hook null
                            }
                            chain.proceed()
                        }
                    }
                    method.returnType == Void.TYPE && method.parameterCount == 0 && method.name in setOf("b", "c") -> {
                        HookEnv.hook(method, id = "purify_splash_manager_preload_$idx") { chain ->
                            if (HookEnv.config.purifySplash) return@hook null
                            chain.proceed()
                        }
                    }
                }
            }
            HookEnv.logI("SplashAndAdHooks: hooked SplashManager")
        }

        // 1. Intercept ad/event splash HTTP endpoints (/x/v2/splash/list, show, event/list2)
        //    while preserving /x/v2/splash/brand/ so default & user-chosen launch screens still work.
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || !HookEnv.config.purifySplash) return false
                return url.contains("/x/v2/splash/") && !url.contains("/x/v2/splash/brand/")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody
                    val data = jo.optJSONObject("data") ?: return responseBody
                    data.put("max_time", 0)
                    data.put("min_interval", 31536000)
                    data.put("pull_interval", 31536000)
                    data.put("show", JSONArray())
                    data.put("list", JSONArray())
                    data.put("event_list", JSONArray())
                    data.put("preloads", JSONArray())
                    HookEnv.logD("Purified splash API: ${url.substringBefore('?')}")
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })

        // 2. Finish HotSplashActivity immediately when resuming from background
        "tv.danmaku.bili.splash.ad.page.HotSplashActivity"
            .findClassOrNull()
            ?.findMethodOrNull("onCreate", Bundle::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "purify_hot_splash_activity") { chain ->
                    val res = chain.proceed()
                    if (HookEnv.config.purifySplash) {
                        (chain.thisObject as? Activity)?.finish()
                        HookEnv.logD("Finished HotSplashActivity")
                    }
                    res
                }
                HookEnv.logI("SplashAndAdHooks: hooked HotSplashActivity")
            }

        // 3. Disable splash ad helper / brand splash triggers via BLConfig
        BLConfigInterceptor.overrideAb("splash.enable_hot_splash") {
            if (HookEnv.config.purifySplash) false else null
        }
        BLConfigInterceptor.overrideConfig("splash.hot_splash_interval") {
            if (HookEnv.config.purifySplash) "31536000" else null
        }
    }

    private fun installCustomSplash() {
        // 1. Replace BrandSplash Bitmap loader with user-selected local image
        DexFinder.loadMethod(DexFinder.symbols.brandSplashBitmapMethod)?.let { method ->
            HookEnv.hook(method, id = "custom_splash_bitmap") { chain ->
                val cfg = HookEnv.config
                val ctx = HookEnv.hostContext
                if (cfg.customSplashEnabled && ctx != null) {
                    val bmp = CustomSplashStorage.decodeForSplash(ctx)
                    if (bmp != null) {
                        HookEnv.logD("Loaded custom launch splash bitmap (${bmp.width}x${bmp.height})")
                        return@hook bmp
                    }
                }
                chain.proceed()
            }
            HookEnv.logI("SplashAndAdHooks: hooked BrandSplash bitmap loader (${method.declaringClass.simpleName}#${method.name})")
        }

        // 2. Patch BrandShowInfo in BaseBrandSplashFragment#onCreateView for full/half mode, logo, and duration
        "tv.danmaku.bili.ui.splash.brand.ui.BaseBrandSplashFragment".findClassOrNull()?.let { cls ->
            cls.findMethodOrNull(
                "onCreateView",
                LayoutInflater::class.java,
                ViewGroup::class.java,
                Bundle::class.java,
            )?.let { method ->
                HookEnv.hook(method, id = "custom_splash_fragment") { chain ->
                    val cfg = HookEnv.config
                    val ctx = HookEnv.hostContext
                    val fragment = chain.thisObject
                    if (cfg.customSplashEnabled && ctx != null && fragment != null && CustomSplashStorage.exists(ctx)) {
                        runCatching {
                            val customBmp = CustomSplashStorage.decodeForSplash(ctx)
                            if (customBmp != null) {
                                overrideFragmentBitmapFields(fragment, customBmp)
                            }
                            val args = fragment.callMethodOrNull("getArguments") as? Bundle
                            val extra = args?.getBundle("KEY_DEFAULT_EXTRA_BUNDLE")
                            @Suppress("DEPRECATION")
                            val info = args?.getParcelable<android.os.Parcelable>("arg_brand_info")
                                ?: extra?.getParcelable("arg_brand_info")
                            if (info != null) {
                                patchCustomBrandShowInfo(
                                    info = info,
                                    customBitmap = customBmp,
                                    fullScreen = cfg.customSplashFullScreen,
                                    durationMs = cfg.customSplashDurationMs,
                                )
                            }
                        }
                    }
                    chain.proceed()
                }
                HookEnv.logI("SplashAndAdHooks: hooked BaseBrandSplashFragment#onCreateView")
            }
        }
    }

    private fun overrideFragmentBitmapFields(fragment: Any, bitmap: Bitmap) {
        var cls: Class<*>? = fragment.javaClass
        var count = 0
        while (cls != null && cls != Any::class.java) {
            for (field in cls.declaredFields) {
                if (field.type == Bitmap::class.java && !Modifier.isStatic(field.modifiers)) {
                    runCatching {
                        field.isAccessible = true
                        field.set(fragment, bitmap)
                        count++
                    }
                }
            }
            cls = cls.superclass
        }
        HookEnv.logD("Injected custom splash bitmap (${bitmap.width}x${bitmap.height}) into $count fragment field(s)")
    }

    private fun patchCustomBrandShowInfo(
        info: Any,
        customBitmap: Bitmap?,
        fullScreen: Boolean,
        durationMs: Int,
    ) {
        info.callMethodOrNull("setDefault", false)
        info.callMethodOrNull("setCustom", true)
        info.callMethodOrNull("setMode", if (fullScreen) "full" else "half")
        info.callMethodOrNull("setShowLogo", !fullScreen)
        info.callMethodOrNull("setLogoUrl", "")
        info.callMethodOrNull("setDuration", durationMs.coerceIn(300, 10000).toLong())
        if (customBitmap != null) {
            info.callMethodOrNull("setLocalBitmap", customBitmap)
        }
        HookEnv.logD("Patched BrandShowInfo (fullScreen=$fullScreen, durationMs=$durationMs, hasBitmap=${customBitmap != null})")
    }

    private fun installSkipRewardAd() {
        // 1. Hook concrete IRewardAd implementations discovered by DexKit
        DexFinder.symbols.rewardAdImplClasses.forEachIndexed { idx, desc ->
            val cls = DexFinder.loadClass(desc) ?: return@forEachIndexed
            cls.declaredMethods.filter { it.name == "show" }.forEachIndexed { mIdx, method ->
                HookEnv.hook(method, id = "skip_reward_ad_impl_${idx}_$mIdx") { chain ->
                    if (!HookEnv.config.skipRewardAd) return@hook chain.proceed()
                    // Try to immediately grant reward via any callback/listener argument or field
                    val listener = chain.args.lastOrNull { arg ->
                        arg != null && arg.javaClass.name.contains("Listener", ignoreCase = true)
                    }
                    if (listener != null) {
                        dispatchRewardCallbacks(listener)
                        HookEnv.logD("Skipped IRewardAd#show on ${cls.simpleName}")
                        return@hook null
                    }
                    chain.proceed()
                }
            }
        }

        // 2. Hook RewardAdWebActivity to auto-complete/close if a web reward ad launches
        "kntr.app.ad.func.reward.RewardAdWebActivity"
            .findClassOrNull()
            ?.findMethodOrNull("onCreate", Bundle::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "skip_reward_ad_web") { chain ->
                    val res = chain.proceed()
                    if (HookEnv.config.skipRewardAd) {
                        (chain.thisObject as? Activity)?.let { act ->
                            act.setResult(Activity.RESULT_OK)
                            HookEnv.runOnMain(delayMs = 150L) {
                                if (!act.isFinishing) act.finish()
                            }
                            HookEnv.logD("Auto-finished RewardAdWebActivity")
                        }
                    }
                    res
                }
            }

        // 3. Intercept reward ad HTTP responses to zero countdown / unlock instant skip
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || !HookEnv.config.skipRewardAd) return false
                val lower = url.lowercase()
                return lower.contains("/ad/reward") ||
                    lower.contains("reward_ad") ||
                    lower.contains("incentive") ||
                    (lower.contains("cm.bilibili.com") && lower.contains("reward"))
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                return runCatching {
                    val jo = JSONObject(responseBody)
                    val data = jo.optJSONObject("data") ?: return responseBody
                    zeroRewardCountdown(data)
                    HookEnv.logD("Zeroed reward ad countdown: ${url.substringBefore('?')}")
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })
    }

    private fun dispatchRewardCallbacks(listener: Any) {
        val methods = listener.javaClass.methods
        val priorityNames = listOf("onAdShow", "onShow", "onReward", "onAdReward", "onRewarded", "onComplete", "onAdClose", "onClose")
        for (target in priorityNames) {
            val m = methods.firstOrNull {
                it.name.contains(target, ignoreCase = true) && it.parameterCount <= 1
            } ?: continue
            runCatching {
                m.isAccessible = true
                if (m.parameterCount == 0) {
                    m.invoke(listener)
                } else {
                    val pType = m.parameterTypes[0]
                    val arg: Any? = when (pType) {
                        Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> true
                        Int::class.javaPrimitiveType, Int::class.javaObjectType -> 0
                        else -> null
                    }
                    m.invoke(listener, arg)
                }
            }
        }
    }

    private fun zeroRewardCountdown(obj: JSONObject) {
        val zeroKeys = setOf("countdown", "count_down", "skip_time", "watch_time", "duration", "reward_time", "min_watch_time")
        val keys = obj.keys()
        val keyList = mutableListOf<String>()
        while (keys.hasNext()) keyList.add(keys.next())
        for (k in keyList) {
            val v = obj.opt(k)
            when {
                k.lowercase() in zeroKeys && v is Number -> obj.put(k, 0)
                k.equals("can_skip", true) || k.equals("skipable", true) -> obj.put(k, true)
                v is JSONObject -> zeroRewardCountdown(v)
                v is JSONArray -> {
                    for (i in 0 until v.length()) {
                        v.optJSONObject(i)?.let { zeroRewardCountdown(it) }
                    }
                }
            }
        }
    }

    private fun installPurifyStoryAd() {
        // 1. OkHttp /x/v2/feed/index/story
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || !HookEnv.config.purifyStoryAd) return false
                return url.contains("/x/v2/feed/index/story")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody
                    val data = jo.optJSONObject("data") ?: return responseBody
                    val items = data.optJSONArray("items") ?: return responseBody
                    val kept = JSONArray()
                    var removed = 0
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        if (isStoryAdItem(item)) {
                            removed++
                        } else {
                            // Also strip embedded shop/goods/cm overlays on normal story videos
                            item.remove("ad_info")
                            item.remove("cm")
                            item.remove("shopping_card")
                            kept.put(item)
                        }
                    }
                    if (removed > 0) {
                        data.put("items", kept)
                        HookEnv.logD("Purified $removed story ad/promo items")
                    }
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })

        // 2. Moss gRPC StoryReply (viewunite v1)
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.viewunite.v1.StoryReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                if (!HookEnv.config.purifyStoryAd) return reply
                val items = reply.callMethodOrNull("getItemsList") as? List<*> ?: return reply
                val filtered = items.filter { item ->
                    if (item == null) return@filter false
                    val s = item.toString()
                    val hasAd = (item.callMethodOrNull("hasAdInfo") as? Boolean == true) ||
                        (item.callMethodOrNull("getIsAd") as? Boolean == true) ||
                        s.contains("ad_info", ignoreCase = true) ||
                        s.contains("card_goto: \"ad", ignoreCase = true) ||
                        s.contains("bilibili://mall", ignoreCase = true) ||
                        s.contains("game_center", ignoreCase = true)
                    !hasAd
                }
                if (filtered.size != items.size) {
                    reply.callMethodOrNull("clearItems")
                    reply.callMethodOrNull("addAllItems", filtered)
                    HookEnv.logD("Purified ${items.size - filtered.size} gRPC Story ad items")
                }
                return reply
            }
        })
    }

    private fun isStoryAdItem(item: JSONObject): Boolean {
        if (item.optBoolean("is_ad", false) || item.optBoolean("is_ad_loc", false)) return true
        if (item.has("ad_info") && !item.isNull("ad_info")) return true
        if (item.optString("ad_cb").isNotEmpty()) return true
        val gotoType = item.optString("goto").lowercase()
        val cardGoto = item.optString("card_goto").lowercase()
        val cardType = item.optString("card_type").lowercase()
        if (gotoType in STORY_AD_GOTOS || cardGoto in STORY_AD_GOTOS) return true
        if (gotoType.startsWith("ad_") || cardGoto.startsWith("ad_") || cardType.contains("cm") || cardType.contains("ad_")) return true
        val uri = item.optString("uri").lowercase()
        if (uri.contains("cm.bilibili") || uri.contains("bilibili://mall") || uri.contains("game_center")) return true
        val rcmdReason = item.optString("rcmd_reason")
        if (rcmdReason.contains("推广") || rcmdReason.contains("广告") || rcmdReason.contains("带货")) return true
        return false
    }

    private fun installGameCenterOverrides() {
        BLConfigInterceptor.overrideAb("game.enable_game_center_entry") {
            if (HookEnv.config.purifyGameCenter) false else null
        }
        BLConfigInterceptor.overrideAb("game.game_center_red_dot") {
            if (HookEnv.config.purifyGameCenter || HookEnv.config.purifyMineRedDot) false else null
        }
    }
}
