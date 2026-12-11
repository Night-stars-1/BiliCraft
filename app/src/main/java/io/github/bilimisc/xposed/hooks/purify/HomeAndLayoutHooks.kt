package io.github.bilimisc.xposed.hooks.purify

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.R
import io.github.bilimisc.config.CatalogProvider
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.xposed.core.BLRouteInterceptor
import io.github.bilimisc.xposed.core.OkHttpHook
import io.github.bilimisc.xposed.core.OkHttpInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.getFieldOrNull
import io.github.bilimisc.xposed.util.setFieldOrNull
import io.github.nightstars1.hookbridge.activity.ModuleActivities
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles:
 * - purify_home_feed (净化首页推荐内容)
 * - home_filter (首页过滤器: keywords/regex, UP name, UID, duration, play count)
 * - purify_home_tab (净化首页标签)
 * - customize_bottom_bar (自定义底栏)
 * - customize_mine (自定义我的页面)
 * - purify_mine_red_dot (净化我的页面红点)
 * - purify_game_center (净化游戏中心 — tabs/mine/feed layer)
 * - purify_space (净化用户空间)
 */
object HomeAndLayoutHooks {
    private val feedIndexPathRegex = Regex("""/x/v2/feed/index/?$""")
    private const val MODULE_SETTINGS_ITEM_ID = 11451499L
    private const val MODULE_SETTINGS_TITLE = "哔哩工坊设置"
    private const val MODULE_SETTINGS_ICON_FALLBACK =
        "https://i0.hdslb.com/bfs/archive/d3aad2d07538d2d43805f1fa14a412d7a45cc861.png"
    private val lastCatalogSent = ConcurrentHashMap<String, String>()

    @Volatile
    private var cachedModuleIconUri: String? = null

    /**
     * Renders BiliCraft's monochrome outline app icon (`R.drawable.ic_launcher_monochrome` under
     * custom package-id `0x15`) tinted in Bilibili's sakura-pink on a transparent 192x192 PNG
     * so it blends natively with Bilibili's Mine page "更多服务" icons.
     */
    private fun resolveModuleSettingsIconUri(): String {
        cachedModuleIconUri?.let { return it }
        val ctx = HookEnv.hostContext ?: return MODULE_SETTINGS_ICON_FALLBACK
        val uri = runCatching {
            val dir = File(ctx.filesDir, "bilimisc").apply { mkdirs() }
            val iconFile = File(dir, "ic_bilicraft_mono2_v${BuildConfig.VERSION_CODE}.png")
            if (!iconFile.isFile || iconFile.length() == 0L) {
                ModuleActivities.ensureResources(ctx.resources)
                val drawable = ctx.resources.getDrawable(R.drawable.ic_launcher_monochrome, null).mutate()
                drawable.setTint(0xFFFF6699.toInt())
                val size = 192
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                // Monochrome glyph spans x=[27.9..80.1], y=[30..75.6] in 108dp viewport; scale to match sibling Mine icons
                val bleed = (size * 0.52f).toInt()
                val offsetY = (size * 0.02f).toInt()
                drawable.setBounds(-bleed, -bleed + offsetY, size + bleed, size + bleed + offsetY)
                drawable.draw(canvas)

                val tmp = File(dir, "${iconFile.name}.tmp")
                FileOutputStream(tmp).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                bmp.recycle()
                if (!tmp.renameTo(iconFile)) {
                    tmp.copyTo(iconFile, overwrite = true)
                    tmp.delete()
                }
            }
            Uri.fromFile(iconFile).toString()
        }.onFailure {
            HookEnv.logW("Failed to render BiliCraft app icon for Mine menu", it)
        }.getOrNull()
        if (!uri.isNullOrEmpty()) {
            cachedModuleIconUri = uri
            return uri
        }
        return MODULE_SETTINGS_ICON_FALLBACK
    }

    private fun reportCatalog(key: String, json: String) {
        if (json.isEmpty() || lastCatalogSent[key] == json) return
        lastCatalogSent[key] = json
        val ctx = HookEnv.hostContext ?: return
        HookEnv.runAsync {
            CatalogProvider.updateFromHost(ctx, key, json)
        }
    }

    private val HOME_AD_CARD_GOTOS = setOf(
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
        "banner",
        "live",
        "bangumi",
        "pgc",
        "game",
        "cm",
        "shopping",
        "mall",
        "vertical_av",
        "story",
        "cheese",
        "special",
        "special_s",
        "article_s",
        "picture",
    )

    fun install() {
        installHomeFeedHook()
        installTabAndBottomBarHook()
        installMinePageHook()
        installSpacePurifyHook()
    }

    private fun installHomeFeedHook() {
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299) return false
                val cfg = HookEnv.config
                if (!cfg.purifyHomeFeed && !cfg.homeFilter && !cfg.purifyGameCenter) return false
                val path = url.substringBefore('?')
                return feedIndexPathRegex.containsMatchIn(path)
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                val cfg = HookEnv.config
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody
                    val data = jo.optJSONObject("data") ?: return responseBody
                    val items = data.optJSONArray("items") ?: return responseBody

                    val kwMatchers = if (cfg.homeFilter) compileMatchers(cfg.homeFilterKeywords) else emptyList()
                    val upTokens = if (cfg.homeFilter) MiscPrefs.parseTokens(cfg.homeFilterUps) else emptyList()
                    val uidSet = if (cfg.homeFilter) MiscPrefs.parseCsvSet(cfg.homeFilterUids) else emptySet()

                    val kept = JSONArray()
                    var removed = 0
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val shouldDrop =
                            (cfg.purifyHomeFeed && isUnwantedHomeFeedItem(item)) ||
                                (cfg.purifyGameCenter && isGameCenterJson(item)) ||
                                (cfg.homeFilter && matchesHomeFilter(item, cfg, kwMatchers, upTokens, uidSet))
                        if (shouldDrop) {
                            removed++
                        } else {
                            if (cfg.purifyHomeFeed) {
                                item.remove("ad_info")
                                item.remove("banner_item")
                            }
                            kept.put(item)
                        }
                    }
                    if (removed > 0) {
                        data.put("items", kept)
                        HookEnv.logD("Home feed filtered $removed/${items.length()} items")
                        jo.toString()
                    } else {
                        responseBody
                    }
                }.getOrDefault(responseBody)
            }
        })
    }

    private fun isUnwantedHomeFeedItem(item: JSONObject): Boolean {
        if (item.optBoolean("is_ad", false) || item.optBoolean("is_ad_loc", false)) return true
        if (item.has("ad_info") && !item.isNull("ad_info")) return true
        if (item.optString("ad_cb").isNotEmpty()) return true
        if (item.has("banner_item") && !item.isNull("banner_item")) return true
        val cardGoto = item.optString("card_goto").lowercase()
        val gotoVal = item.optString("goto").lowercase()
        val cardType = item.optString("card_type").lowercase()
        if (cardGoto in HOME_AD_CARD_GOTOS || gotoVal in HOME_AD_CARD_GOTOS) return true
        if (cardGoto.startsWith("ad_") || gotoVal.startsWith("ad_") ||
            cardType.contains("cm_") || cardType.contains("_ad") || cardType == "banner_v8"
        ) {
            return true
        }
        val uri = item.optString("uri").lowercase()
        if (uri.contains("cm.bilibili") || uri.contains("bilibili://mall") || uri.contains("game_center")) return true
        val badge = item.optString("badge")
        if (badge == "广告" || badge == "推广" || badge == "商业推广" || badge == "课堂" || badge == "直播") return true
        return false
    }

    private fun matchesHomeFilter(
        item: JSONObject,
        cfg: MiscConfigState,
        kwMatchers: List<TextMatcher>,
        upTokens: List<String>,
        uidSet: Set<String>,
    ): Boolean {
        val title = item.optString("title")
        val args = item.optJSONObject("args")
        val upName = args?.optString("up_name").orEmpty()
            .ifEmpty { item.optString("desc") }
            .ifEmpty { item.optJSONObject("desc_button")?.optString("text").orEmpty() }
        val upId = args?.optLong("up_id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
        val rname = args?.optString("rname").orEmpty()
        val tname = args?.optString("tname").orEmpty()
        val rcmdReason = item.optJSONObject("rcmd_reason_style")?.optString("text").orEmpty()

        if (uidSet.isNotEmpty() && upId.isNotEmpty() && upId in uidSet) return true
        if (upTokens.isNotEmpty() && upName.isNotEmpty() &&
            upTokens.any { upName.contains(it, ignoreCase = true) }
        ) {
            return true
        }
        if (kwMatchers.isNotEmpty()) {
            val haystack = "$title $upName $rname $tname $rcmdReason"
            if (kwMatchers.any { it.matches(haystack) }) return true
        }

        // Duration filter (seconds)
        if (cfg.homeFilterMinDuration > 0 || cfg.homeFilterMaxDuration > 0) {
            val durSec = parseDurationSeconds(item)
            if (durSec > 0) {
                if (cfg.homeFilterMinDuration > 0 && durSec < cfg.homeFilterMinDuration) return true
                if (cfg.homeFilterMaxDuration > 0 && durSec > cfg.homeFilterMaxDuration) return true
            }
        }

        // Min play count filter
        if (cfg.homeFilterMinPlay > 0) {
            val playCount = parsePlayCount(item.optString("cover_left_text_1"))
            if (playCount in 0 until cfg.homeFilterMinPlay) return true
        }
        return false
    }

    private fun parseDurationSeconds(item: JSONObject): Int {
        val fromArgs = item.optJSONObject("player_args")?.optInt("duration", 0) ?: 0
        if (fromArgs > 0) return fromArgs
        val text = item.optString("cover_right_text").trim()
        if (text.isEmpty() || !text.contains(':')) return 0
        val parts = text.split(':').mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private fun parsePlayCount(raw: String): Int {
        val s = raw.trim()
        if (s.isEmpty()) return -1
        return runCatching {
            when {
                s.endsWith("万") -> (s.removeSuffix("万").toFloat() * 10_000f).toInt()
                s.endsWith("亿") -> (s.removeSuffix("亿").toFloat() * 100_000_000f).toInt()
                s.all { it.isDigit() } -> s.toInt()
                else -> -1
            }
        }.getOrDefault(-1)
    }

    private fun installTabAndBottomBarHook() {
        val sym = DexFinder.symbols

        // 1. Hook MainResourceManager static converters (bottom / top / top-right menu).
        //    These run for BOTH network (/x/resource/show/tab/v2) AND local disk cache (home_tab_v2.data),
        //    so filtering here works immediately on every launch without corrupting home_tab_v2.data
        //    (allowing both hiding AND un-hiding tabs immediately on restart).
        DexFinder.loadMethod(sym.mainTabBottomConvertMethod)?.let { method ->
            HookEnv.hook(method, id = "main_tab_bottom_builder") { chain ->
                val raw = chain.args.getOrNull(1) as? List<*>
                if (!raw.isNullOrEmpty()) {
                    reportTabModelCatalog(CatalogProvider.KEY_BOTTOM_TABS, raw)
                    val cfg = HookEnv.config
                    if (cfg.customizeBottomBar || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                        val filtered = filterTabModelObjects(
                            raw = raw,
                            hidden = cfg.hiddenBottomTabSet,
                            enableCustom = cfg.customizeBottomBar,
                            purifyGame = cfg.purifyGameCenter,
                            protectRecommend = false,
                            isBottom = true,
                            stripRedDots = cfg.purifyMineRedDot,
                        )
                        if (filtered !== raw) {
                            return@hook chain.proceed(arrayOf(chain.args[0], filtered))
                        }
                    }
                }
                chain.proceed()
            }
            HookEnv.logI("HomeAndLayoutHooks: hooked MainResourceManager bottom converter (${method.name})")
        }

        DexFinder.loadMethod(sym.mainTabTopConvertMethod)?.let { method ->
            HookEnv.hook(method, id = "main_tab_top_builder") { chain ->
                val raw = chain.args.getOrNull(1) as? List<*>
                if (!raw.isNullOrEmpty()) {
                    reportTabModelCatalog(CatalogProvider.KEY_HOME_TABS, raw)
                    val cfg = HookEnv.config
                    if (cfg.purifyHomeTab || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                        val filtered = filterTabModelObjects(
                            raw = raw,
                            hidden = cfg.hiddenHomeTabSet,
                            enableCustom = cfg.purifyHomeTab,
                            purifyGame = cfg.purifyGameCenter,
                            protectRecommend = true,
                            isBottom = false,
                            stripRedDots = cfg.purifyMineRedDot,
                        )
                        if (filtered !== raw) {
                            return@hook chain.proceed(arrayOf(chain.args[0], filtered))
                        }
                    }
                }
                chain.proceed()
            }
            HookEnv.logI("HomeAndLayoutHooks: hooked MainResourceManager top converter (${method.name})")
        }

        DexFinder.loadMethod(sym.mainTabMenuConvertMethod)?.let { method ->
            HookEnv.hook(method, id = "main_tab_menu_builder") { chain ->
                val raw = chain.args.getOrNull(1) as? List<*>
                if (!raw.isNullOrEmpty()) {
                    reportTabModelCatalog(CatalogProvider.KEY_HOME_TOP_RIGHT, raw)
                    val cfg = HookEnv.config
                    if (cfg.purifyHomeTab || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                        val filtered = filterTabModelObjects(
                            raw = raw,
                            hidden = cfg.hiddenHomeTabSet,
                            enableCustom = cfg.purifyHomeTab,
                            purifyGame = cfg.purifyGameCenter,
                            protectRecommend = false,
                            isBottom = false,
                            stripRedDots = cfg.purifyMineRedDot,
                        )
                        if (filtered !== raw) {
                            return@hook chain.proceed(arrayOf(chain.args[0], filtered))
                        }
                    }
                }
                chain.proceed()
            }
            HookEnv.logI("HomeAndLayoutHooks: hooked MainResourceManager menu converter (${method.name})")
        }

        // 2. Hook fallback hardcoded default bottom tabs (used when home_tab_v2.data is absent/cleared).
        DexFinder.loadMethod(sym.defaultBottomTabsMethod)?.let { method ->
            HookEnv.hook(method, id = "default_bottom_tabs") { chain ->
                val raw = chain.proceed() as? List<*> ?: return@hook null
                val cfg = HookEnv.config
                if (raw.isEmpty() || (!cfg.customizeBottomBar && !cfg.purifyGameCenter)) {
                    return@hook raw
                }
                filterConvertedBottomItems(raw, cfg.hiddenBottomTabSet, cfg.customizeBottomBar, cfg.purifyGameCenter)
            }
            HookEnv.logI("HomeAndLayoutHooks: hooked fallback default bottom tabs (${method.declaringClass.simpleName}#${method.name})")
        }

        // 3. OkHttp fallback / catalog capture on /x/resource/show/tab.
        //    When native MainResourceManager converters are hooked, preserve the full server tab list
        //    in home_tab_v2.data so toggling tabs back ON works immediately on the next restart.
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299) return false
                return url.contains("/x/resource/show/tab")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                val cfg = HookEnv.config
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody
                    val data = jo.optJSONObject("data") ?: return responseBody

                    // Report unfiltered real server catalogs to settings UI
                    reportJsonTabCatalog(CatalogProvider.KEY_HOME_TABS, data.optJSONArray("tab"))
                    reportJsonTabCatalog(CatalogProvider.KEY_HOME_TOP_RIGHT, data.optJSONArray("top"))
                    reportJsonTabCatalog(CatalogProvider.KEY_BOTTOM_TABS, data.optJSONArray("bottom"))

                    val hasNativeBottom = HookEnv.hasHook("main_tab_bottom_builder")
                    val hasNativeTop = HookEnv.hasHook("main_tab_top_builder")
                    val hasNativeMenu = HookEnv.hasHook("main_tab_menu_builder")

                    var modified = false

                    // 1. Purify top home tabs (only destructively filter JSON if native converter isn't hooked)
                    if (cfg.purifyHomeTab || cfg.purifyGameCenter) {
                        val hiddenTabs = cfg.hiddenHomeTabSet
                        if (!hasNativeTop) {
                            data.optJSONArray("tab")?.let { arr ->
                                data.put("tab", filterTabArray(arr, hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = true))
                                modified = true
                            }
                        }
                        if (!hasNativeMenu) {
                            data.optJSONArray("top")?.let { arr ->
                                data.put("top", filterTabArray(arr, hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = false))
                                modified = true
                            }
                        }
                        data.optJSONArray("top_more")?.let { arr ->
                            val filtered = filterTabArray(arr, hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = false)
                            if (filtered.length() != arr.length()) {
                                data.put("top_more", filtered)
                                modified = true
                            }
                        }
                    }

                    // 2. Customize bottom bar (only destructively filter JSON if native converter isn't hooked)
                    if (!hasNativeBottom && (cfg.customizeBottomBar || cfg.purifyGameCenter)) {
                        val hiddenBottom = cfg.hiddenBottomTabSet
                        data.optJSONArray("bottom")?.let { arr ->
                            data.put("bottom", filterBottomArray(arr, hiddenBottom, cfg.customizeBottomBar, cfg.purifyGameCenter))
                            modified = true
                        }
                    }

                    // 3. Strip red dots on tabs/bottom bar
                    if (cfg.purifyMineRedDot) {
                        stripRedDots(data)
                        modified = true
                    }

                    if (modified) {
                        HookEnv.logD("Customized /x/resource/show/tab (nativeBottom=$hasNativeBottom)")
                        jo.toString()
                    } else {
                        responseBody
                    }
                }.getOrDefault(responseBody)
            }
        })

        // 4. Hook CachedResourceResolver & Companion disk reader (fallback when native converters are absent,
        //    and also filters top_more / red dots on cached TabResponse).
        val resolverCls = "tv.danmaku.bili.ui.main2.resource.CachedResourceResolver".findClassOrNull()
        val tabRespName = "tv.danmaku.bili.ui.main2.resource.MainResourceManager\$TabResponse"
        val resolverCompanionCls = "tv.danmaku.bili.ui.main2.resource.CachedResourceResolver\$Companion".findClassOrNull()
        resolverCls?.declaredMethods
            ?.filter { it.returnType.name == tabRespName }
            ?.forEachIndexed { idx, method ->
                HookEnv.hook(method, id = "cached_tab_resolver_$idx") { chain ->
                    val resp = chain.proceed() ?: return@hook null
                    val cfg = HookEnv.config
                    if (cfg.purifyHomeTab || cfg.customizeBottomBar || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                        filterTabResponseObject(
                            resp = resp,
                            cfg = cfg,
                            filterBottom = !HookEnv.hasHook("main_tab_bottom_builder"),
                            filterTop = !HookEnv.hasHook("main_tab_top_builder"),
                            filterMenu = !HookEnv.hasHook("main_tab_menu_builder"),
                        )
                    }
                    resp
                }
                HookEnv.logI("HomeAndLayoutHooks: hooked CachedResourceResolver#${method.name}")
            }
        resolverCompanionCls?.declaredMethods
            ?.filter { it.returnType.name == tabRespName }
            ?.forEachIndexed { idx, method ->
                HookEnv.hook(method, id = "cached_tab_disk_$idx") { chain ->
                    val resp = chain.proceed() ?: return@hook null
                    val cfg = HookEnv.config
                    if (cfg.purifyHomeTab || cfg.customizeBottomBar || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                        filterTabResponseObject(
                            resp = resp,
                            cfg = cfg,
                            filterBottom = !HookEnv.hasHook("main_tab_bottom_builder"),
                            filterTop = !HookEnv.hasHook("main_tab_top_builder"),
                            filterMenu = !HookEnv.hasHook("main_tab_menu_builder"),
                        )
                    }
                    resp
                }
                HookEnv.logI("HomeAndLayoutHooks: hooked CachedResourceResolver\$Companion#${method.name}")
            }

        // If early preload or a slow first-launch DexKit scan already populated MainResourceManager's
        // cached list holders before hooks were installed, clear them so MainFragment rebuilds through
        // our freshly installed converter hooks.
        invalidateEarlyMainResourceHolders(resolverCls, tabRespName)

        // 5. Also hook Bilibili 9.22+ KMP HomeTabData (topRight, topTab, bottomTab, topMore)
        val homeTabDataCls = DexFinder.loadClass(sym.kntrHomeTabDataClass)
        if (homeTabDataCls != null) {
            homeTabDataCls.declaredConstructors.forEachIndexed { idx, ctor ->
                HookEnv.hook(ctor, id = "kntr_home_tab_data_$idx") { chain ->
                    val res = chain.proceed()
                    val obj = chain.thisObject ?: return@hook res
                    reportKntrHomeTabCatalog(obj)
                    val cfg = HookEnv.config
                    if (cfg.purifyHomeTab || cfg.customizeBottomBar || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                        filterKntrHomeTabData(obj, cfg)
                    }
                    res
                }
            }
            HookEnv.logI("HomeAndLayoutHooks: hooked KMP HomeTabData (${homeTabDataCls.simpleName})")
        }
    }

    private fun invalidateEarlyMainResourceHolders(resolverCls: Class<*>?, tabRespName: String) {
        runCatching {
            val mgrCls = "tv.danmaku.bili.ui.main2.resource.MainResourceManager".findClassOrNull()
            if (mgrCls != null) {
                val singletonField = mgrCls.declaredFields.firstOrNull {
                    Modifier.isStatic(it.modifiers) && it.type == mgrCls
                }
                singletonField?.isAccessible = true
                val singleton = singletonField?.get(null)
                if (singleton != null) {
                    val holderClsName = "tv.danmaku.bili.ui.main2.resource.MainResourceManager\$a"
                    var cleared = 0
                    for (f in mgrCls.declaredFields) {
                        if (Modifier.isStatic(f.modifiers) || f.type.name != holderClsName) continue
                        f.isAccessible = true
                        val holder = f.get(singleton) ?: continue
                        val payloadField = holder.javaClass.declaredFields.firstOrNull {
                            !Modifier.isStatic(it.modifiers) && it.type == Any::class.java
                        }
                        payloadField?.isAccessible = true
                        if (payloadField?.get(holder) is List<*>) {
                            f.set(singleton, null)
                            cleared++
                        }
                    }
                    if (cleared > 0) {
                        HookEnv.logI("HomeAndLayoutHooks: invalidated $cleared early MainResourceManager tab holder(s)")
                    }
                }
            }

            // If native converters didn't hook, also filter any already-preloaded static TabResponse immediately.
            if (resolverCls != null && !HookEnv.hasHook("main_tab_bottom_builder")) {
                val cfg = HookEnv.config
                if (cfg.purifyHomeTab || cfg.customizeBottomBar || cfg.purifyGameCenter || cfg.purifyMineRedDot) {
                    resolverCls.declaredFields
                        .filter { Modifier.isStatic(it.modifiers) && it.type.name == tabRespName }
                        .forEach { f ->
                            f.isAccessible = true
                            val preloaded = f.get(null) ?: return@forEach
                            filterTabResponseObject(preloaded, cfg)
                        }
                }
            }
        }.onFailure {
            HookEnv.logW("HomeAndLayoutHooks: failed to invalidate early tab holders", it)
        }
    }

    private fun reportJsonTabCatalog(key: String, arr: JSONArray?) {
        if (arr == null || arr.length() == 0) return
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val tabId = item.optString("tab_id").lowercase()
            val uri = item.optString("uri").lowercase()
            val label = resolveTabDisplayName(name, tabId, uri, item.optInt("type", 0))
            if (label != null && label !in names) names.add(label)
        }
        if (names.isNotEmpty()) {
            reportCatalog(key, JSONArray(names).toString())
        }
    }

    private fun reportTabModelCatalog(key: String, raw: List<*>) {
        val names = ArrayList<String>(raw.size)
        for (item in raw) {
            if (item == null) continue
            val name = (item.getFieldOrNull("name") as? String).orEmpty()
            val tabId = extractTabModelId(item)
            val uri = (item.getFieldOrNull("uri") as? String).orEmpty().lowercase()
            val type = (item.getFieldOrNull("type") as? Int) ?: 0
            val label = resolveTabDisplayName(name, tabId, uri, type)
            if (label != null && label !in names) names.add(label)
        }
        if (names.isNotEmpty()) {
            reportCatalog(key, JSONArray(names).toString())
        }
    }

    private fun resolveTabDisplayName(name: String, tabId: String, uri: String, type: Int = 0): String? = when {
        name.isNotEmpty() -> name
        type == 3 || tabId.contains("publish") || uri.contains("publish") || uri.contains("center_plus") -> "发布"
        isGameCenterEntry(name, tabId, uri) -> "游戏中心"
        tabId.contains("message") || uri.contains("message") || uri.contains("im_home") -> "消息"
        else -> null
    }

    private fun extractTabModelId(item: Any): String {
        // In MainResourceManager$Tab: JSON "tab_id" is Java field `reportId`, while `tabId` is numeric JSON "id".
        val reportId = (item.getFieldOrNull("reportId") as? String).orEmpty()
        val id = (item.getFieldOrNull("tabId") as? String).orEmpty()
        return when {
            reportId.isNotEmpty() && id.isNotEmpty() -> "$reportId $id".lowercase()
            reportId.isNotEmpty() -> reportId.lowercase()
            else -> id.lowercase()
        }
    }

    private fun filterTabModelObjects(
        raw: List<*>,
        hidden: Set<String>,
        enableCustom: Boolean,
        purifyGame: Boolean,
        protectRecommend: Boolean,
        isBottom: Boolean,
        stripRedDots: Boolean,
    ): List<*> {
        val kept = ArrayList<Any?>(raw.size)
        for (item in raw) {
            if (item == null) continue
            val name = (item.getFieldOrNull("name") as? String).orEmpty()
            val tabId = extractTabModelId(item)
            val uri = (item.getFieldOrNull("uri") as? String).orEmpty().lowercase()
            val type = (item.getFieldOrNull("type") as? Int) ?: 0
            if (isBottom) {
                if (name == "首页" || name == "我的" ||
                    tabId.contains("home") || tabId.contains("mine") ||
                    uri.contains("://main/home") || uri.contains("://user_center/mine")
                ) {
                    if (stripRedDots) stripTabModelRedDot(item)
                    kept.add(item)
                    continue
                }
                if (purifyGame && isGameCenterEntry(name, tabId, uri)) continue
                if (enableCustom && matchesBottomRule(name, tabId, uri, hidden, isPublishType = type == 3)) continue
            } else {
                if (protectRecommend && (name == "推荐" || tabId.contains("recommend") || uri.contains("pegasus/promo"))) {
                    if (stripRedDots) stripTabModelRedDot(item)
                    kept.add(item)
                    continue
                }
                if (purifyGame && isGameCenterEntry(name, tabId, uri)) continue
                if (enableCustom && matchesTabRule(name, tabId, uri, hidden)) continue
            }
            if (stripRedDots) stripTabModelRedDot(item)
            kept.add(item)
        }
        return if (kept.isNotEmpty() && kept.size != raw.size) {
            HookEnv.logD("Filtered MainResourceManager tab list (isBottom=$isBottom, ${raw.size} -> ${kept.size})")
            kept
        } else {
            raw
        }
    }

    private fun stripTabModelRedDot(item: Any) {
        item.setFieldOrNull("redDot", null)
        item.setFieldOrNull("showRedDotOnTab", false)
        item.setFieldOrNull("topTabBubble", null)
    }

    private fun filterConvertedBottomItems(
        raw: List<*>,
        hidden: Set<String>,
        enableCustom: Boolean,
        purifyGame: Boolean,
    ): List<*> {
        val kept = ArrayList<Any?>(raw.size)
        for (item in raw) {
            if (item == null) continue
            val strValues = item.javaClass.declaredFields
                .filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
                .mapNotNull { f ->
                    runCatching {
                        f.isAccessible = true
                        f.get(item) as? String
                    }.getOrNull()?.takeIf { it.isNotEmpty() }
                }
            val isPublishFlag = item.javaClass.declaredFields
                .filter { !Modifier.isStatic(it.modifiers) && (it.type == Boolean::class.javaPrimitiveType || it.type == Boolean::class.javaObjectType) }
                .any { f ->
                    runCatching {
                        f.isAccessible = true
                        f.get(item) == true
                    }.getOrDefault(false)
                }
            val uri = strValues.firstOrNull { it.contains("://") }.orEmpty().lowercase()
            val combined = strValues.joinToString(" ").lowercase()
            val name = strValues.firstOrNull { !it.contains("://") && !it.all(Char::isDigit) && !it.endsWith("Bottom") && it != "home" && it != "dynamic" }.orEmpty()

            if (name == "首页" || name == "我的" ||
                uri.contains("://main/home") || uri.contains("://user_center/mine") ||
                combined.contains("我的bottom")
            ) {
                kept.add(item)
                continue
            }
            if (purifyGame && isGameCenterEntry(name, combined, uri)) continue
            if (enableCustom && matchesBottomRule(name, combined, uri, hidden, isPublishType = isPublishFlag)) continue
            kept.add(item)
        }
        if (kept.isNotEmpty() && kept.size != raw.size) {
            HookEnv.logD("Filtered fallback default bottom tabs (${raw.size} -> ${kept.size})")
            return kept
        }
        return raw
    }

    private fun reportKntrHomeTabCatalog(obj: Any) {
        runCatching {
            val listFields = obj.javaClass.declaredFields
                .filter { !Modifier.isStatic(it.modifiers) && List::class.java.isAssignableFrom(it.type) }
                .sortedBy { it.name }
            if (listFields.size < 3) return
            fun extractNames(idx: Int, fallbackBlank: String = ""): List<String> {
                val f = listFields.getOrNull(idx) ?: return emptyList()
                f.isAccessible = true
                val raw = f.get(obj) as? List<*> ?: return emptyList()
                return raw.mapNotNull { item ->
                    val nonNull = item ?: return@mapNotNull null
                    val (tabId, name, uri) = extractKntrTabItemMeta(nonNull)
                    when {
                        name.isNotEmpty() -> name
                        tabId.contains("publish") || uri.contains("publish") -> "发布"
                        isGameCenterEntry(name, tabId, uri) -> "游戏中心"
                        tabId.contains("message") || uri.contains("message") || uri.contains("im") -> "消息"
                        fallbackBlank.isNotEmpty() -> fallbackBlank
                        else -> null
                    }
                }.distinct()
            }
            val topRight = extractNames(0)
            val topTabs = extractNames(1)
            val bottomTabs = extractNames(2)
            if (topTabs.isNotEmpty()) reportCatalog(CatalogProvider.KEY_HOME_TABS, JSONArray(topTabs).toString())
            if (topRight.isNotEmpty()) reportCatalog(CatalogProvider.KEY_HOME_TOP_RIGHT, JSONArray(topRight).toString())
            if (bottomTabs.isNotEmpty()) reportCatalog(CatalogProvider.KEY_BOTTOM_TABS, JSONArray(bottomTabs).toString())
        }
    }

    private fun filterKntrHomeTabData(obj: Any, cfg: MiscConfigState) {
        val listFields = obj.javaClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && List::class.java.isAssignableFrom(it.type) }
            .sortedBy { it.name }
        // Declaration order in HomeTabData: [0]=topRight, [1]=topTab, [2]=bottomTab, [3]=topMore
        if (listFields.size < 3) return
        val topRightF = listFields[0]
        val topTabF = listFields[1]
        val bottomTabF = listFields[2]
        val topMoreF = listFields.getOrNull(3)

        fun filterField(
            field: java.lang.reflect.Field,
            hidden: Set<String>,
            enableCustom: Boolean,
            purifyGame: Boolean,
            protectRecommend: Boolean,
            isBottom: Boolean,
        ) {
            field.isAccessible = true
            val raw = field.get(obj) as? List<*> ?: return
            if (raw.isEmpty()) return
            val kept = ArrayList<Any?>(raw.size)
            for (item in raw) {
                val nonNull = item ?: continue
                val (tabId, name, uri) = extractKntrTabItemMeta(nonNull)
                if (isBottom) {
                    if (name == "首页" || name == "我的" || tabId.contains("home") || tabId.contains("mine")) {
                        kept.add(nonNull)
                        continue
                    }
                    if (purifyGame && isGameCenterEntry(name, tabId, uri)) continue
                    if (enableCustom && matchesBottomRule(name, tabId, uri, hidden)) continue
                } else {
                    if (protectRecommend && (name == "推荐" || tabId.contains("recommend"))) {
                        kept.add(nonNull)
                        continue
                    }
                    if (purifyGame && isGameCenterEntry(name, tabId, uri)) continue
                    if (enableCustom && matchesTabRule(name, tabId, uri, hidden)) continue
                }
                kept.add(nonNull)
            }
            if (kept.isNotEmpty() && kept.size != raw.size) {
                field.set(obj, kept)
                HookEnv.logD("Filtered KMP HomeTabData.${field.name} (${raw.size} -> ${kept.size})")
            }
        }

        if (cfg.purifyHomeTab || cfg.purifyGameCenter) {
            val hiddenTabs = cfg.hiddenHomeTabSet
            filterField(topTabF, hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = true, isBottom = false)
            filterField(topRightF, hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = false, isBottom = false)
            if (topMoreF != null) {
                filterField(topMoreF, hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = false, isBottom = false)
            }
        }
        if (cfg.customizeBottomBar || cfg.purifyGameCenter) {
            val hiddenBottom = cfg.hiddenBottomTabSet
            filterField(bottomTabF, hiddenBottom, cfg.customizeBottomBar, cfg.purifyGameCenter, protectRecommend = false, isBottom = true)
        }
        if (cfg.purifyMineRedDot) {
            for (f in listFields) {
                f.isAccessible = true
                val list = f.get(obj) as? List<*> ?: continue
                for (item in list) {
                    val nonNull = item ?: continue
                    // HomeTabItemData: i = redDot, n = topTabBubble
                    nonNull.setFieldOrNull("i", null)
                    nonNull.setFieldOrNull("n", null)
                }
            }
        }
    }

    private fun extractKntrTabItemMeta(item: Any): Triple<String, String, String> {
        // HomeTabItemData declaration order: a=tabId, b=name, c=uri
        val strFields = item.javaClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .sortedBy { it.name }
        if (strFields.size < 3) return Triple("", "", "")
        fun read(idx: Int): String {
            val f = strFields[idx]
            f.isAccessible = true
            return (f.get(item) as? String).orEmpty()
        }
        return Triple(read(0).lowercase(), read(1), read(2).lowercase())
    }

    private fun filterTabResponseObject(
        resp: Any,
        cfg: MiscConfigState,
        filterBottom: Boolean = true,
        filterTop: Boolean = true,
        filterMenu: Boolean = true,
    ) {
        val tabData = resp.getFieldOrNull("tabData") ?: return
        if (cfg.purifyHomeTab || cfg.purifyGameCenter) {
            val hiddenTabs = cfg.hiddenHomeTabSet
            if (filterTop) {
                filterTabModelList(tabData, "tab", hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = true, isBottom = false)
            }
            if (filterMenu) {
                filterTabModelList(tabData, "top", hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = false, isBottom = false)
            }
            filterTabModelList(tabData, "moreCategory", hiddenTabs, cfg.purifyHomeTab, cfg.purifyGameCenter, protectRecommend = false, isBottom = false)
        }
        if (filterBottom && (cfg.customizeBottomBar || cfg.purifyGameCenter)) {
            val hiddenBottom = cfg.hiddenBottomTabSet
            filterTabModelList(tabData, "bottom", hiddenBottom, cfg.customizeBottomBar, cfg.purifyGameCenter, protectRecommend = false, isBottom = true)
        }
        if (cfg.purifyMineRedDot) {
            for (field in listOf("tab", "top", "bottom", "moreCategory")) {
                val list = tabData.getFieldOrNull(field) as? List<*> ?: continue
                for (item in list) {
                    val nonNull = item ?: continue
                    stripTabModelRedDot(nonNull)
                }
            }
        }
        HookEnv.logD("Filtered cached TabResponse")
    }

    private fun filterTabModelList(
        tabData: Any,
        fieldName: String,
        hidden: Set<String>,
        enableCustom: Boolean,
        purifyGame: Boolean,
        protectRecommend: Boolean,
        isBottom: Boolean,
    ) {
        val raw = tabData.getFieldOrNull(fieldName) as? List<*> ?: return
        if (raw.isEmpty()) return
        val kept = filterTabModelObjects(
            raw = raw,
            hidden = hidden,
            enableCustom = enableCustom,
            purifyGame = purifyGame,
            protectRecommend = protectRecommend,
            isBottom = isBottom,
            stripRedDots = false,
        )
        if (kept !== raw) {
            tabData.setFieldOrNull(fieldName, kept)
            HookEnv.logD("Filtered TabData.$fieldName (${raw.size} -> ${kept.size})")
        }
    }

    private fun filterTabArray(
        arr: JSONArray,
        hidden: Set<String>,
        enablePurifyTab: Boolean,
        purifyGame: Boolean,
        protectRecommend: Boolean,
    ): JSONArray {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val tabId = item.optString("tab_id").lowercase()
            val uri = item.optString("uri").lowercase()
            if (protectRecommend && (name == "推荐" || tabId.contains("recommend"))) {
                out.put(item)
                continue
            }
            if (purifyGame && isGameCenterEntry(name, tabId, uri)) continue
            if (enablePurifyTab && matchesTabRule(name, tabId, uri, hidden)) continue
            out.put(item)
        }
        return if (out.length() > 0) out else arr
    }

    private fun filterBottomArray(
        arr: JSONArray,
        hidden: Set<String>,
        enableCustomBottom: Boolean,
        purifyGame: Boolean,
    ): JSONArray {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val tabId = item.optString("tab_id").lowercase()
            val uri = item.optString("uri").lowercase()
            // Never hide 首页 or 我的 so the app always remains navigable
            if (name == "首页" || name == "我的" || tabId.contains("home") || tabId.contains("mine")) {
                out.put(item)
                continue
            }
            if (purifyGame && isGameCenterEntry(name, tabId, uri)) continue
            if (enableCustomBottom && matchesBottomRule(name, tabId, uri, hidden)) continue
            out.put(item)
        }
        return if (out.length() > 0) out else arr
    }

    private fun matchesTabRule(name: String, tabId: String, uri: String, hidden: Set<String>): Boolean {
        for (rule in hidden) {
            if (name.contains(rule, ignoreCase = true)) return true
            when (rule) {
                "直播" -> if (tabId.contains("live") || uri.contains("live")) return true
                "热门" -> if (tabId.contains("hot") || tabId.contains("popular")) return true
                "追番" -> if (tabId.contains("bangumi") || tabId.contains("anime") || name.contains("番剧") || name == "动画") return true
                "影视" -> if (tabId.contains("cinema") || tabId.contains("film") || name.contains("放映厅")) return true
                "新征程" -> if (tabId.contains("campaign") || name.contains("征程") || name.contains("共青团")) return true
                "活动" -> if (tabId.contains("activity") || uri.contains("activity") || uri.contains("http")) return true
                "游戏中心" -> if (isGameCenterEntry(name, tabId, uri)) return true
                "消息" -> if (tabId.contains("message") || uri.contains("message") || uri.contains("im")) return true
            }
        }
        return false
    }

    private fun matchesBottomRule(
        name: String,
        tabId: String,
        uri: String,
        hidden: Set<String>,
        isPublishType: Boolean = false,
    ): Boolean {
        for (rule in hidden) {
            if (name.isNotEmpty() && name.contains(rule, ignoreCase = true)) return true
            when (rule) {
                "发布" -> if (isPublishType || tabId.contains("publish") || uri.contains("publish") || uri.contains("center_plus") || name.isEmpty()) return true
                "会员购" -> if (tabId.contains("mall") || tabId.contains("vip") || uri.contains("mall")) return true
                "动态", "关注" -> if (tabId.contains("dynamic") || uri.contains("following") || name == "关注" || name == "动态") return true
                "频道" -> if (tabId.contains("channel") || tabId.contains("category")) return true
                "节目" -> if (tabId.contains("ogv") || tabId.contains("program") || name.contains("节目")) return true
                "直播" -> if (tabId.contains("live") || uri.contains("live")) return true
            }
        }
        return false
    }

    private fun installMinePageHook() {
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299) return false
                return url.contains("/x/v2/account/mine")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                val cfg = HookEnv.config
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody
                    val data = jo.optJSONObject("data") ?: return responseBody

                    // Report raw pre-filtered mine sections to standalone UI catalog
                    reportMineJsonCatalog(data)

                    val isCreatorAccount = data.optInt("show_creative", 0) == 1

                    if (cfg.customizeMine) {
                        val hidden = cfg.hiddenMineSectionSet
                        if ("会员横幅" in hidden) {
                            data.remove("vip_section_v2")
                            data.remove("vip_section_revision")
                            data.remove("vip_section_right")
                            data.remove("modular_vip_section")
                            data.remove("vip_section")
                            data.put("use_modular_vip_section", false)
                        }
                        if ("创作发布横幅" in hidden) {
                            data.remove("creative_entrance")
                        }
                        if ("活动与答题横幅" in hidden || "活动横幅" in hidden) {
                            data.remove("live_tip")
                            data.remove("answer")
                            data.remove("senior_gate")
                            data.remove("rework_banner")
                        }
                        for (secKey in listOf("sections_v2", "ipad_sections", "ipad_upper_sections", "ipad_recommend_sections", "ipad_more_sections")) {
                            data.optJSONArray(secKey)?.let { arr ->
                                data.put(secKey, filterMineSections(arr, hidden, cfg.purifyGameCenter, cfg.mineMenuStyle, isCreatorAccount))
                            }
                        }
                    } else if (cfg.purifyGameCenter || cfg.mineMenuStyle != 0) {
                        for (secKey in listOf("sections_v2", "ipad_sections", "ipad_upper_sections", "ipad_recommend_sections", "ipad_more_sections")) {
                            data.optJSONArray(secKey)?.let { arr ->
                                data.put(secKey, filterMineSections(arr, emptySet(), cfg.purifyGameCenter, cfg.mineMenuStyle, isCreatorAccount))
                            }
                        }
                    }

                    if (cfg.purifyMineRedDot) {
                        stripRedDots(data)
                    }

                    injectModuleSettingsJson(data, cfg.mineMenuStyle)

                    HookEnv.logD("Customized /x/v2/account/mine")
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })

        // Also hook Bilibili 9.22+ Compose AccountMineV2 model (covers Ktor & local AccountMineStorageV2 cache)
        val mineV2Cls = "tv.danmaku.bili.ui.main2.api.AccountMineV2".findClassOrNull()
        if (mineV2Cls != null) {
            mineV2Cls.declaredConstructors.forEachIndexed { idx, ctor ->
                HookEnv.hook(ctor, id = "account_mine_v2_ctor_$idx") { chain ->
                    val res = chain.proceed()
                    val obj = chain.thisObject ?: return@hook res
                    val cfg = HookEnv.config
                    if (cfg.customizeMine || cfg.mineMenuStyle != 0 || cfg.purifyMineRedDot || cfg.purifyGameCenter) {
                        customizeAccountMineV2(obj, cfg)
                    }
                    injectModuleSettingsAccountMineV2(obj)
                    res
                }
            }
            HookEnv.logI("HomeAndLayoutHooks: hooked AccountMineV2")
        }
    }

    private fun injectModuleSettingsJson(data: JSONObject, mineMenuStyle: Int) {
        val secKey = listOf("sections_v2", "ipad_more_sections", "ipad_sections")
            .firstOrNull { data.optJSONArray(it) != null }
            ?: return
        val sections = data.optJSONArray(secKey) ?: return

        // Avoid duplicates across sections
        for (i in 0 until sections.length()) {
            val items = sections.optJSONObject(i)?.optJSONArray("items") ?: continue
            for (j in 0 until items.length()) {
                val it = items.optJSONObject(j) ?: continue
                if (it.optString("uri") == BLRouteInterceptor.MODULE_SETTINGS_URI ||
                    it.optLong("id", 0L) == MODULE_SETTINGS_ITEM_ID
                ) {
                    return
                }
            }
        }

        val entry = JSONObject().apply {
            put("id", MODULE_SETTINGS_ITEM_ID)
            put("title", MODULE_SETTINGS_TITLE)
            put("uri", BLRouteInterceptor.MODULE_SETTINGS_URI)
            put("icon", resolveModuleSettingsIconUri())
            put("need_login", 0)
            put("red_dot", 0)
            put("global_red_dot", 0)
            put("red_dot_for_new", false)
            put("display", 0)
            put("corner_pixel", 0)
            put("isSelected", false)
            put("common_op_item", JSONObject().put("link_type", 0))
        }

        // Prefer "更多服务", else last section with items, else create a clean "更多服务" section
        var targetSection: JSONObject? = null
        var fallbackSection: JSONObject? = null
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            if (sec.optString("title") == "更多服务" && sec.optJSONArray("items") != null) {
                targetSection = sec
                break
            }
            if (sec.optJSONArray("items") != null) {
                fallbackSection = sec
            }
        }
        val chosen = targetSection ?: fallbackSection
        if (chosen != null) {
            chosen.optJSONArray("items")?.put(entry)
        } else {
            val newSec = JSONObject().apply {
                put("title", "更多服务")
                put("style", resolveMineSectionStyle("更多服务", 2, mineMenuStyle))
                put("type", 0)
                put("gw_type", 0)
                put("button", JSONObject().put("style", 0))
                put("items", JSONArray().put(entry))
            }
            sections.put(newSec)
        }
    }

    private fun injectModuleSettingsAccountMineV2(obj: Any) {
        val raw = obj.getFieldOrNull<Any>("D") as? List<*> ?: return
        if (raw.isEmpty()) return

        // Deduplicate across all groups
        for (group in raw) {
            val items = group?.getFieldOrNull<Any>("itemList") as? List<*> ?: continue
            for (it in items) {
                val uri = (it?.getFieldOrNull<Any>("uri") as? String).orEmpty()
                val id = (it?.getFieldOrNull<Any>("id") as? Number)?.toLong() ?: 0L
                if (uri == BLRouteInterceptor.MODULE_SETTINGS_URI || id == MODULE_SETTINGS_ITEM_ID) {
                    return
                }
            }
        }

        val itemCls = "com.bilibili.lib.homepage.mine.MenuGroupV2\$Item".findClassOrNull() ?: return
        val newItem = runCatching {
            val ctor = itemCls.getDeclaredConstructor().apply { isAccessible = true }
            ctor.newInstance().apply {
                setFieldOrNull("id", MODULE_SETTINGS_ITEM_ID)
                setFieldOrNull("title", MODULE_SETTINGS_TITLE)
                setFieldOrNull("uri", BLRouteInterceptor.MODULE_SETTINGS_URI)
                setFieldOrNull("icon", resolveModuleSettingsIconUri())
                setFieldOrNull("needLogin", 0)
                setFieldOrNull("redDot", 0)
                setFieldOrNull("globalRedDot", 0)
                setFieldOrNull("redDotRorNew", false)
            }
        }.getOrNull() ?: return

        var targetGroup: Any? = null
        var fallbackGroup: Any? = null
        for (group in raw) {
            val g = group ?: continue
            val title = (g.getFieldOrNull<Any>("title") as? String).orEmpty()
            val items = g.getFieldOrNull<Any>("itemList") as? List<*>
            if (title == "更多服务" && items != null) {
                targetGroup = g
                break
            }
            if (items != null) {
                fallbackGroup = g
            }
        }
        val chosen = targetGroup ?: fallbackGroup ?: return
        val existing = chosen.getFieldOrNull<Any>("itemList") as? List<*> ?: return
        val updated = ArrayList<Any?>(existing.size + 1).apply {
            addAll(existing)
            add(newItem)
        }
        chosen.setFieldOrNull("itemList", updated)
        HookEnv.logD("Injected BiliMisc settings entry into AccountMineV2")
    }

    private fun customizeAccountMineV2(obj: Any, cfg: MiscConfigState) {
        val hidden = if (cfg.customizeMine) cfg.hiddenMineSectionSet else emptySet()
        if (cfg.customizeMine) {
            if ("会员横幅" in hidden) {
                // y=vipSectionV2, z=useModularVipSection, A=modularVipSection, B=vipSectionRight
                obj.setFieldOrNull("y", null)
                obj.setFieldOrNull("z", false)
                obj.setFieldOrNull("A", null)
                obj.setFieldOrNull("B", null)
            }
            if ("活动与答题横幅" in hidden || "活动横幅" in hidden) {
                // F=answer, N=liveTip
                obj.setFieldOrNull("F", null)
                obj.setFieldOrNull("N", null)
            }
        }
        if (cfg.purifyGameCenter || cfg.purifyMineRedDot) {
            // O=gameTips
            obj.setFieldOrNull("O", emptyList<Any>())
        }
        if (cfg.purifyMineRedDot) {
            // K=biliLinkBubble, R=bubbles
            obj.setFieldOrNull("K", null)
            obj.setFieldOrNull("R", emptyList<Any>())
        }

        // n=show_creative (1=UP creator center, 0=non-UP "发布你的第一个视频" banner)
        val isCreatorAccount = ((obj.getFieldOrNull<Any>("n") as? Number)?.toInt() ?: 0) == 1

        // C=sectionList, D=sectionListV2 (List<MenuGroupV2>)
        for (secField in listOf("C", "D")) {
            val raw = obj.getFieldOrNull(secField) as? List<*> ?: continue
            if (raw.isEmpty()) continue
            val keptGroups = ArrayList<Any?>(raw.size)
            for (group in raw) {
                val g = group ?: continue
                val title = (g.getFieldOrNull<Any>("title") as? String).orEmpty()
                val upTitle = (g.getFieldOrNull<Any>("upTitle") as? String).orEmpty()
                val beUpTitle = (g.getFieldOrNull<Any>("beUpTitle") as? String).orEmpty()
                val moduleType = (g.getFieldOrNull<Any>("moduleType") as? Number)?.toInt() ?: 0
                val viewType = (g.getFieldOrNull<Any>("viewType") as? Number)?.toInt() ?: -1
                val items = g.getFieldOrNull<Any>("itemList") as? List<*>
                val button: Any? = g.getFieldOrNull<Any>("button")
                val btnText = (button?.getFieldOrNull<Any>("text") as? String).orEmpty()
                // Bilibili sends both upTitle="创作中心" and beUpTitle="发布你的第一个视频" on the same moduleType==1 group:
                // - isCreatorAccount (show_creative/show_videoup == 1) renders as Uper ("创作中心")
                // - non-creator renders as NoUper ("发布你的第一个视频" promo banner)
                val isCreatorModule = moduleType == 1 || title == "创作中心" || upTitle == "创作中心" || beUpTitle.isNotEmpty()
                val isUperSection = viewType == 2 || (isCreatorModule && isCreatorAccount)
                val isCreatorPromoBanner = viewType == 3 ||
                    (isCreatorModule && !isCreatorAccount) ||
                    (!isCreatorModule && title.isEmpty() && btnText.isNotEmpty())
                val effectiveTitle = when {
                    title.isNotEmpty() -> title
                    isUperSection -> "创作中心"
                    else -> ""
                }
                val dropGroup = cfg.customizeMine && (
                    matchesMineSectionHidden(effectiveTitle, hidden) ||
                        (("创作中心" in hidden) && isUperSection) ||
                        (("创作发布横幅" in hidden) && isCreatorPromoBanner)
                    )
                if (dropGroup) continue

                if (cfg.mineMenuStyle != 0) {
                    val curStyle = (g.getFieldOrNull<Any>("style") as? Number)?.toInt() ?: 1
                    val nextStyle = resolveMineSectionStyle(effectiveTitle, curStyle, cfg.mineMenuStyle)
                    if (nextStyle != curStyle) {
                        g.setFieldOrNull("style", nextStyle)
                    }
                }

                if (cfg.purifyMineRedDot) {
                    g.setFieldOrNull("menuItemTips", emptyList<Any>())
                    g.setFieldOrNull("tipTitle", "")
                    g.setFieldOrNull("tipIcon", "")
                    // Clear red dot on MenuGroupV2$MineButton if present
                    button?.let { btn -> clearObjectRedDots(btn) }
                }

                if (items != null) {
                    val keptItems = ArrayList<Any?>(items.size)
                    for (it in items) {
                        val item = it ?: continue
                        val itTitle = (item.getFieldOrNull("title") as? String).orEmpty()
                        val itUri = (item.getFieldOrNull("uri") as? String).orEmpty().lowercase()
                        if ((cfg.purifyGameCenter || "游戏中心" in hidden) && isGameCenterEntry(itTitle, "", itUri)) {
                            continue
                        }
                        if (cfg.customizeMine && matchesMineItemHidden(itTitle, hidden)) {
                            continue
                        }
                        if (cfg.purifyMineRedDot) {
                            clearObjectRedDots(item)
                        }
                        keptItems.add(item)
                    }
                    if (keptItems.isEmpty() && title.isNotEmpty()) continue
                    if (keptItems.size != items.size) {
                        g.setFieldOrNull("itemList", keptItems)
                    }
                }
                keptGroups.add(g)
            }
            if (keptGroups.size != raw.size) {
                obj.setFieldOrNull(secField, keptGroups)
                HookEnv.logD("Customized AccountMineV2.$secField (${raw.size} -> ${keptGroups.size})")
            }
        }
    }

    private fun clearObjectRedDots(target: Any) {
        var cls: Class<*>? = target.javaClass
        while (cls != null && cls != Any::class.java) {
            for (f in cls.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                val n = f.name.lowercase()
                if (!n.contains("reddot") && !n.contains("red_dot") && !n.contains("badge") && !n.contains("unread")) {
                    continue
                }
                runCatching {
                    f.isAccessible = true
                    when (f.type) {
                        Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> f.set(target, false)
                        Int::class.javaPrimitiveType, Int::class.javaObjectType -> f.set(target, 0)
                        String::class.java -> f.set(target, "")
                        List::class.java -> f.set(target, emptyList<Any>())
                    }
                }
            }
            cls = cls.superclass
        }
    }

    private fun reportMineJsonCatalog(data: JSONObject) {
        runCatching {
            val arr = data.optJSONArray("sections_v2") ?: return
            val sections = mutableListOf<Pair<String, List<String>>>()
            for (i in 0 until arr.length()) {
                val sec = arr.optJSONObject(i) ?: continue
                val title = sec.optString("title").ifEmpty { sec.optString("up_title") }.ifEmpty { "常用功能" }
                val itemsArr = sec.optJSONArray("items") ?: continue
                val names = mutableListOf<String>()
                for (j in 0 until itemsArr.length()) {
                    val it = itemsArr.optJSONObject(j) ?: continue
                    val t = it.optString("title").trim()
                    if (t.isNotEmpty() && t != MODULE_SETTINGS_TITLE) names.add(t)
                }
                if (names.isNotEmpty()) sections.add(title to names)
            }
            if (sections.isNotEmpty()) {
                reportCatalog(CatalogProvider.KEY_MINE_SECTIONS, CatalogProvider.encodeMineSections(sections))
            }
        }
    }

    private fun matchesMineSectionHidden(secTitle: String, hidden: Set<String>): Boolean {
        if (secTitle.isEmpty()) return false
        return hidden.any { rule ->
            secTitle.equals(rule, ignoreCase = true) ||
                (rule == "推荐服务" && secTitle == "我的服务") ||
                (rule == "我的服务" && secTitle == "推荐服务") ||
                (rule == "游戏中心" && secTitle.contains("游戏中心"))
        }
    }

    private fun matchesMineItemHidden(itemTitle: String, hidden: Set<String>): Boolean {
        if (itemTitle.isEmpty() || itemTitle == MODULE_SETTINGS_TITLE) return false
        return hidden.any { rule ->
            itemTitle.equals(rule, ignoreCase = true) ||
                (rule.length >= 2 && itemTitle.contains(rule, ignoreCase = true) &&
                    rule !in setOf("会员横幅", "创作发布横幅", "活动与答题横幅", "活动横幅", "推荐服务", "我的服务", "更多服务"))
        }
    }

    private fun resolveMineSectionStyle(secTitle: String, currentStyle: Int, mode: Int): Int {
        if (secTitle.isEmpty()) return currentStyle
        return when (mode) {
            1 -> 1 // 全部图标网格
            2 -> 2 // 全部纵向列表
            3 -> if (secTitle == "更多服务") 1 else currentStyle // 更多服务改网格
            4 -> if (secTitle == "我的服务" || secTitle == "推荐服务") 2 else currentStyle // 我的服务改列表
            else -> currentStyle
        }
    }

    private fun filterMineSections(
        sections: JSONArray,
        hidden: Set<String>,
        purifyGame: Boolean,
        mineMenuStyle: Int,
        isCreatorAccount: Boolean,
    ): JSONArray {
        val out = JSONArray()
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            val secTitle = sec.optString("title")
            val upTitle = sec.optString("up_title")
            val beUpTitle = sec.optString("be_up_title")
            val secType = sec.optInt("type", 0)
            val items = sec.optJSONArray("items")
            val btnText = sec.optJSONObject("button")?.optString("text").orEmpty()
            val isCreatorModule = secType == 1 || secTitle == "创作中心" || upTitle == "创作中心" || beUpTitle.isNotEmpty()
            val isUperSection = isCreatorModule && isCreatorAccount
            val isCreatorPromoBanner = (isCreatorModule && !isCreatorAccount) ||
                (!isCreatorModule && secTitle.isEmpty() && btnText.isNotEmpty())
            val effectiveTitle = secTitle.ifEmpty { if (isUperSection) "创作中心" else "" }

            if (matchesMineSectionHidden(effectiveTitle, hidden)) {
                continue
            }
            if ("创作中心" in hidden && isUperSection) continue
            if ("创作发布横幅" in hidden && isCreatorPromoBanner) continue
            if (("活动与答题横幅" in hidden || "活动横幅" in hidden) && sec.optInt("type", 0) == 2) continue

            if (mineMenuStyle != 0) {
                val curStyle = sec.optInt("style", 1)
                val nextStyle = resolveMineSectionStyle(effectiveTitle, curStyle, mineMenuStyle)
                if (nextStyle != curStyle) {
                    sec.put("style", nextStyle)
                }
            }

            if (items != null) {
                val keptItems = JSONArray()
                for (j in 0 until items.length()) {
                    val item = items.optJSONObject(j) ?: continue
                    val title = item.optString("title")
                    val uri = item.optString("uri").lowercase()
                    if ((purifyGame || "游戏中心" in hidden) && isGameCenterEntry(title, "", uri)) continue
                    if (matchesMineItemHidden(title, hidden)) continue
                    keptItems.put(item)
                }
                if (keptItems.length() == 0 && secTitle.isNotEmpty()) continue
                sec.put("items", keptItems)
            }
            out.put(sec)
        }
        return out
    }

    private fun stripRedDots(node: Any?) {
        when (node) {
            is JSONObject -> {
                val keys = mutableListOf<String>()
                val it = node.keys()
                while (it.hasNext()) keys.add(it.next())
                for (k in keys) {
                    val lower = k.lowercase()
                    val v = node.opt(k)
                    when {
                        lower == "red_dot" || lower == "global_red_dot" || lower == "red_dot_for_new" || lower == "show_red_dot" -> {
                            when (v) {
                                is Boolean -> node.put(k, false)
                                is Number -> node.put(k, 0)
                            }
                        }
                        lower == "red_dot_rids" -> node.put(k, JSONArray())
                        lower == "red_dot_url" || lower == "badge" || lower == "badge_text" || lower == "red_dot_text" -> node.remove(k)
                        lower == "unread_count" || lower == "dot_type" -> {
                            if (v is Number) node.put(k, 0)
                        }
                        else -> stripRedDots(v)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    stripRedDots(node.opt(i))
                }
            }
        }
    }

    private fun installSpacePurifyHook() {
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || !HookEnv.config.purifySpace) return false
                return url.contains("/x/v2/space?") || url.contains("/x/v2/space/")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                val hidden = HookEnv.config.hiddenSpaceTabSet
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody
                    val data = jo.optJSONObject("data") ?: return responseBody

                    // Always strip space ads
                    data.remove("ad_source_content")
                    data.remove("ad_source_content_v2")
                    if ("商品" in hidden || "店铺" in hidden) {
                        data.remove("shop")
                        data.remove("mall")
                        data.optJSONObject("tab")?.put("shop", false)
                        data.optJSONObject("tab")?.put("mall", false)
                    }
                    if ("充电" in hidden) {
                        data.remove("elec")
                        data.remove("guard")
                        data.optJSONObject("tab")?.put("elec", false)
                    }
                    if ("装扮" in hidden) {
                        data.remove("garb")
                        data.remove("digital")
                        data.optJSONObject("tab")?.put("garb", false)
                    }
                    if ("活动" in hidden) {
                        data.remove("activity")
                        data.remove("reserve")
                    }
                    if ("直播" in hidden) {
                        data.remove("live")
                        data.optJSONObject("tab")?.put("live", false)
                    }

                    // Report raw space tabs to catalog
                    data.optJSONArray("tab2")?.let { tab2 ->
                        val tabNames = mutableListOf<String>()
                        for (i in 0 until tab2.length()) {
                            val title = tab2.optJSONObject(i)?.optString("title")?.trim().orEmpty()
                            if (title.isNotEmpty()) tabNames.add(title)
                        }
                        if (tabNames.isNotEmpty()) {
                            reportCatalog(CatalogProvider.KEY_SPACE_TABS, JSONArray(tabNames).toString())
                        }
                    }

                    // Filter tab2 array
                    data.optJSONArray("tab2")?.let { tab2 ->
                        val kept = JSONArray()
                        for (i in 0 until tab2.length()) {
                            val t = tab2.optJSONObject(i) ?: continue
                            val title = t.optString("title")
                            val param = t.optString("param").lowercase()
                            val drop = hidden.any { rule ->
                                title.contains(rule, ignoreCase = true) || when (rule) {
                                    "商品", "店铺" -> param.contains("shop") || param.contains("mall") || param.contains("goods")
                                    "充电" -> param.contains("elec") || param.contains("upower")
                                    "装扮" -> param.contains("garb") || param.contains("nft")
                                    "活动" -> param.contains("activity")
                                    "直播" -> param.contains("live")
                                    "番剧" -> param.contains("bangumi")
                                    "课程" -> param.contains("cheese") || param.contains("pugv")
                                    else -> false
                                }
                            }
                            if (!drop) kept.put(t)
                        }
                        data.put("tab2", kept)
                    }

                    HookEnv.logD("Purified /x/v2/space")
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })
    }

    internal fun isGameCenterEntry(title: String, id: String, uri: String): Boolean {
        val lowerTitle = title.lowercase()
        val lowerId = id.lowercase()
        val lowerUri = uri.lowercase()
        return lowerTitle.contains("游戏中心") ||
            lowerTitle == "游戏" ||
            lowerId.contains("game_center") ||
            lowerId == "game" ||
            lowerUri.contains("game_center") ||
            lowerUri.contains("biligame.com") ||
            lowerUri.contains("game.bilibili.com")
    }

    private fun isGameCenterJson(item: JSONObject): Boolean {
        return isGameCenterEntry(
            item.optString("title"),
            item.optString("card_goto"),
            item.optString("uri"),
        )
    }
}

internal class TextMatcher(private val literal: String?, private val regex: Regex?) {
    fun matches(text: String): Boolean {
        if (regex != null) return regex.containsMatchIn(text)
        return literal != null && text.contains(literal, ignoreCase = true)
    }
}

internal fun compileMatchers(raw: String): List<TextMatcher> {
    return MiscPrefs.parseTokens(raw).mapNotNull { token ->
        if (token.length >= 2 && token.startsWith("/") && token.endsWith("/")) {
            val pattern = token.substring(1, token.length - 1)
            runCatching { TextMatcher(null, Regex(pattern, RegexOption.IGNORE_CASE)) }.getOrNull()
        } else {
            TextMatcher(token, null)
        }
    }
}
