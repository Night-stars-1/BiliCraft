package io.github.bilimisc.xposed.hooks.purify

import android.app.Activity
import android.os.Bundle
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
        // 0. Bilibili 9.x official splash/brand-splash disable switches (skips Compose SplashContainerFragment)
        "com.bilibili.lib.performance.EntryPointKt".findClassOrNull()?.let { cls ->
            cls.findMethodOrNull("getSplashDisable")?.let { method ->
                HookEnv.hook(method, id = "purify_entrypoint_splash_disable") { chain ->
                    if (HookEnv.config.purifySplash) return@hook true
                    chain.proceed()
                }
            }
            cls.findMethodOrNull("getBrandSplashDisable")?.let { method ->
                HookEnv.hook(method, id = "purify_entrypoint_brand_splash_disable") { chain ->
                    if (HookEnv.config.purifySplash) return@hook true
                    chain.proceed()
                }
            }
            HookEnv.logI("SplashAndAdHooks: hooked EntryPointKt splash disable flags")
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

        // 1. Intercept all splash HTTP endpoints (/x/v2/splash/list, brand/list, event/list2, show)
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || !HookEnv.config.purifySplash) return false
                return url.contains("/x/v2/splash/")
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
