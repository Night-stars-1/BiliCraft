package io.github.bilimisc.xposed.hooks.purify

import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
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
 * - block_video_detail_ad (屏蔽视频详情页广告)
 * - block_up_ad (屏蔽 UP 主推荐广告)
 * - block_video_related (屏蔽视频下方推荐)
 * - remove_video_overlay (移除视频浮窗)
 * - purify_search (净化搜索页面)
 * - filter_search (过滤搜索)
 * - filter_comment (过滤评论)
 * - purify_dynamic (净化动态)
 */
object VideoAndContentPurifyHooks {
    private const val PAUSE_PAGE = "kntr.app.ad.biz.videodetail.pausedpage"
    private const val VIEW_UNITE = "com.bapis.bilibili.app.viewunite.v1"

    private val GOODS_KEYWORDS = listOf(
        "bilibili://mall",
        "b23.tv/mall",
        "cm.bilibili.com",
        "taobao.com",
        "tb.cn",
        "jd.com",
        "u.jd.com",
        "pinduoduo",
        "yangkeduo",
        "high_energy_goods",
        "带货",
        "领券",
        "下单链接",
        "商品链接",
        "好物推荐",
    )

    // Exact com.bapis.bilibili.app.viewunite.common.ModuleType enum names (never substring-match "AD" which hits UGC_HEADLINE!)
    private val DETAIL_AD_MODULE_TYPES = setOf(
        "ACTIVITY",
        "ACTIVITY_ENTRANCE",
        "ACTIVITY_GUIDANCE_BAR",
        "ACTIVITY_IFRAME",
        "ACTIVITY_RESERVE",
        "ACTIVITY_STAR_RAIL",
        "BANNER",
        "LIVE_ORDER",
        "OGV_LIVE_RESERVE",
        "OGV_RESERVE_REMINDER",
        "QUESTIONAIRE",
        "SPECIALTAG",
        "THEATRE_HOT_TOPIC",
        "ATTENTION_RECOMMEND",
        "LIKE_COMMENT",
        "AGG_CARD",
    )

    private val UP_AD_MODULE_TYPES = setOf(
        "MERCHANDISE",
        "SPONSOR",
        "PAY_BAR",
        "UP_RESERVE_MANAGE_BAR",
        "ACTIVITY_RESERVE",
        "LIVE_ORDER",
        "PUGV_SHOPPING_NOTICE",
        "PUGV_ACTIVITY",
        "COVENANTER",
    )

    private val RELATED_MODULE_TYPES = setOf(
        "RELATE",
        "RELATED_RECOMMEND",
    )

    // Exact com.bapis.bilibili.app.viewunite.common.RelateCardType enum names
    private val AD_RELATE_CARD_TYPES = setOf(
        "CM",
        "GAME",
        "SPECIAL",
        "MINI_PROGRAM",
        "RESOURCE",
    )

    fun install() {
        installVideoDetailHooks()
        installVideoOverlayHook()
        installSearchHooks()
        installCommentFilterHook()
        installDynamicPurifyHook()
        installPauseAdHooks()
    }

    private fun installPauseAdHooks() {
        val symbols = DexFinder.symbols
        val request = DexFinder.loadMethod(symbols.pauseAdRequestMethod)
        if (request?.parameterTypes?.firstOrNull()?.name == "$VIEW_UNITE.KPlayPauseReq") {
            // The suspend RPC expects a reply. Its default type is mapped to NO_AD by the host.
            val noAd = runCatching {
                val reply = "$VIEW_UNITE.KPlayPauseReply".findClassOrNull()?.getConstructor()?.newInstance()
                reply?.takeIf {
                    it.callMethodOrNull("getType")?.javaClass?.name == "$VIEW_UNITE.KPauseType\$PAUSE_TYPE_DEFAULT"
                }
            }.onFailure { HookEnv.logW("Cannot create the empty KPlayPauseReply", it) }.getOrNull()
            if (noAd != null) {
                HookEnv.hook(request, id = "pause_ad_request") { chain ->
                    if (!HookEnv.config.blockVideoDetailAd) {
                        HookEnv.logD("Forwarding KMP pause ad request")
                        return@hook chain.proceed()
                    }
                    HookEnv.logD("Blocked KMP pause ad request")
                    noAd
                }
            }
        }

        val decoder = DexFinder.loadMethod(symbols.pauseAdEndPageMethod)
        if (decoder?.returnType?.name == "$PAUSE_PAGE.AdPausedPageData") {
            HookEnv.hook(decoder, id = "pause_ad_end_page") { chain ->
                if (!HookEnv.config.blockVideoDetailAd) return@hook chain.proceed()
                HookEnv.logD("Blocked KMP pause ad from end page")
                null // Only the optional ad payload, not the end page itself.
            }
        }
    }

    fun hasKmpPauseAds(): Boolean =
        "$VIEW_UNITE.KPlayPauseReq".findClassOrNull() != null ||
            "$PAUSE_PAGE.api.PausedPageAdFlow".findClassOrNull() != null ||
            "$PAUSE_PAGE.AdPausedPageData".findClassOrNull() != null ||
            "com.bilibili.ad.adview.videodetail.pausedpage.VDPausedPage".findClassOrNull() != null

    fun hasLegacyPauseAds(): Boolean {
        val request = "$VIEW_UNITE.PlayPauseReq".findClassOrNull() ?: return false
        val reply = "$VIEW_UNITE.PlayPauseReply".findClassOrNull() ?: return false
        return "$VIEW_UNITE.ViewMoss".findClassOrNull()
            ?.findMethodOrNull("executePlayPause", request)?.returnType == reply
    }

    fun hasVideoDetailAdMethods(): Boolean {
        val viewUnite = "$VIEW_UNITE.ViewReply".findClassOrNull()
        if (viewUnite != null) return viewUnite.findMethodOrNull("clearCm") != null
        return "com.bapis.bilibili.app.view.v1.ViewReply".findClassOrNull()?.findMethodOrNull("clearCms") != null
    }

    private fun installVideoDetailHooks() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.viewunite.v1.ViewReq" ||
                    reqClassName == "com.bapis.bilibili.app.viewunite.v1.RelatesFeedReq" ||
                    reqClassName == "com.bapis.bilibili.app.viewunite.v1.FloorAdSearchReq" ||
                    reqClassName == "com.bapis.bilibili.app.viewunite.v1.VideoMentionsReq" ||
                    reqClassName == "com.bapis.bilibili.app.viewunite.v1.PlayPauseReq" ||
                    reqClassName == "com.bapis.bilibili.app.viewunite.v1.ViewEndPageReq" ||
                    reqClassName == "com.bapis.bilibili.app.view.v1.ViewReq" ||
                    reqClassName == "com.bapis.bilibili.app.view.v1.RelatesFeedReq"
            }

            override fun onBefore(req: Any): Boolean {
                val cfg = HookEnv.config
                val name = req.javaClass.name
                if (name == "com.bapis.bilibili.app.viewunite.v1.FloorAdSearchReq" && cfg.blockVideoDetailAd) {
                    return true
                }
                if (name == "com.bapis.bilibili.app.viewunite.v1.PlayPauseReq" && cfg.blockVideoDetailAd) {
                    return true
                }
                if (name == "com.bapis.bilibili.app.viewunite.v1.VideoMentionsReq" && cfg.blockVideoMentions) {
                    return true
                }
                return false
            }

            override fun onAfter(req: Any, reply: Any): Any {
                val cfg = HookEnv.config
                if (!cfg.blockVideoDetailAd && !cfg.blockUpAd && !cfg.blockVideoMentions &&
                    !cfg.blockVideoRelated && !cfg.removeVideoOverlay
                ) {
                    return reply
                }
                when (reply.javaClass.name) {
                    "com.bapis.bilibili.app.viewunite.v1.ViewReply" -> purifyViewUniteReply(reply, cfg)
                    "com.bapis.bilibili.app.viewunite.v1.RelatesFeedReply" -> purifyRelatesFeedReply(reply, cfg)
                    "com.bapis.bilibili.app.viewunite.v1.PlayPauseReply" -> purifyPlayPauseReply(reply, cfg)
                    "com.bapis.bilibili.app.viewunite.v1.ViewEndPageReply" -> purifyViewEndPageReply(reply, cfg)
                    "com.bapis.bilibili.app.view.v1.ViewReply" -> purifyLegacyViewReply(reply, cfg)
                }
                return reply
            }
        })
    }

    private fun purifyViewUniteReply(reply: Any, cfg: MiscConfigState) {
        if (cfg.blockVideoDetailAd) {
            reply.callMethodOrNull("getCm")?.let { cm ->
                cm.callMethodOrNull("clearSourceContent")
                cm.callMethodOrNull("clearSourceContentItem")
                cm.callMethodOrNull("clearCmUnderPlayer")
                cm.callMethodOrNull("clearCmHalfPanel")
                cm.callMethodOrNull("clearPadRelateCm")
                cm.callMethodOrNull("clearAdsControl")
                cm.callMethodOrNull("clearOverseasAdInfo")
            }
            reply.callMethodOrNull("clearCm")
            HookEnv.logD("Cleared ViewUnite CM")
        }
        val tab = reply.callMethodOrNull("getTab") ?: return
        val tabModules = tab.callMethodOrNull("getTabModuleList") as? List<*> ?: return
        for (tm in tabModules) {
            val intro = tm?.callMethodOrNull("getIntroduction") ?: continue
            val modules = intro.callMethodOrNull("getModulesList") as? List<*> ?: continue
            val kept = ArrayList<Any>(modules.size)
            var changed = false
            for (mod in modules) {
                if (mod == null) continue
                val typeName = mod.callMethodOrNull("getType")?.toString().orEmpty().uppercase()
                val dropForDetailAd = cfg.blockVideoDetailAd && (
                    typeName in DETAIL_AD_MODULE_TYPES ||
                        mod.callMethodOrNull("hasBanner") as? Boolean == true ||
                        mod.callMethodOrNull("hasActivityEntranceModule") as? Boolean == true ||
                        mod.callMethodOrNull("hasActivityGuidanceBar") as? Boolean == true ||
                        mod.callMethodOrNull("hasActivityIframe") as? Boolean == true ||
                        mod.callMethodOrNull("hasActivityReserve") as? Boolean == true ||
                        mod.callMethodOrNull("hasActivityStarRail") as? Boolean == true
                    )
                val dropForUpAd = cfg.blockUpAd && (
                    typeName in UP_AD_MODULE_TYPES ||
                        mod.callMethodOrNull("hasUpReserveManageBar") as? Boolean == true
                    )
                val dropForMentions = cfg.blockVideoMentions && typeName == "VIDEO_MENTIONS"
                val dropForRelated = cfg.blockVideoRelated && typeName in RELATED_MODULE_TYPES
                if (dropForDetailAd || dropForUpAd || dropForMentions || dropForRelated) {
                    changed = true
                    continue
                }
                // Filter ad/promo cards inside RELATE / RELATED_RECOMMEND module while keeping normal videos
                if ((cfg.blockVideoDetailAd || cfg.blockUpAd) &&
                    (typeName in RELATED_MODULE_TYPES || mod.callMethodOrNull("hasRelates") as? Boolean == true)
                ) {
                    val relatesObj = mod.callMethodOrNull("getRelates")
                    if (relatesObj != null && filterRelateCardContainer(relatesObj, cfg)) {
                        changed = true
                    }
                }
                kept.add(mod)
            }
            if (changed) {
                intro.callMethodOrNull("clearModules")
                intro.callMethodOrNull("addAllModules", kept)
                HookEnv.logD("Purified ViewUnite modules (${modules.size} -> ${kept.size})")
            }
        }
    }

    private fun purifyPlayPauseReply(reply: Any, cfg: MiscConfigState) {
        if (!cfg.blockVideoDetailAd) return
        reply.callMethodOrNull("clearAds")
        reply.callMethodOrNull("clearData")
        reply.callMethodOrNull("clearBar")
        reply.callMethodOrNull("clearType")
        HookEnv.logD("Cleared PlayPauseReply pause ads & bar")
    }

    private fun purifyViewEndPageReply(reply: Any, cfg: MiscConfigState) {
        if (cfg.blockVideoRelated) {
            reply.callMethodOrNull("clearRelates")
            return
        }
        if (cfg.blockVideoDetailAd || cfg.blockUpAd) {
            val list = reply.callMethodOrNull("getRelatesList") as? List<*> ?: return
            val kept = list.filter { card -> card != null && !isAdRelateCard(card, cfg) }
            if (kept.size != list.size) {
                reply.callMethodOrNull("clearRelates")
                reply.callMethodOrNull("addAllRelates", kept)
                HookEnv.logD("Filtered ${list.size - kept.size} ad cards from ViewEndPageReply")
            }
        }
    }

    private fun purifyRelatesFeedReply(reply: Any, cfg: MiscConfigState) {
        if (cfg.blockVideoRelated) {
            reply.callMethodOrNull("clearRelates")
            HookEnv.logD("Cleared RelatesFeedReply")
            return
        }
        if (cfg.blockVideoDetailAd || cfg.blockUpAd) {
            val list = reply.callMethodOrNull("getRelatesList") as? List<*> ?: return
            val kept = list.filter { card -> card != null && !isAdRelateCard(card, cfg) }
            if (kept.size != list.size) {
                reply.callMethodOrNull("clearRelates")
                reply.callMethodOrNull("addAllRelates", kept)
                HookEnv.logD("Filtered ${list.size - kept.size} ad cards from RelatesFeedReply")
            }
        }
    }

    private fun filterRelateCardContainer(container: Any, cfg: MiscConfigState): Boolean {
        val list = container.callMethodOrNull("getCardsList") as? List<*>
            ?: container.callMethodOrNull("getRelatesList") as? List<*>
            ?: return false
        val kept = list.filter { card -> card != null && !isAdRelateCard(card, cfg) }
        if (kept.size == list.size) return false
        // Note: clearCards()/clearRelates() return void (null on reflection invoke), so check method existence!
        if (container.javaClass.findMethodOrNull("clearCards") != null) {
            container.callMethodOrNull("clearCards")
            container.callMethodOrNull("addAllCards", kept)
        } else if (container.javaClass.findMethodOrNull("clearRelates") != null) {
            container.callMethodOrNull("clearRelates")
            container.callMethodOrNull("addAllRelates", kept)
        }
        HookEnv.logD("Filtered ${list.size - kept.size} ad cards from ViewUnite Relates")
        return true
    }

    private fun isAdRelateCard(card: Any, cfg: MiscConfigState): Boolean {
        val cardType = card.callMethodOrNull("getRelateCardType")?.toString().orEmpty().uppercase()
        if (cfg.blockVideoDetailAd && (
                cardType in AD_RELATE_CARD_TYPES ||
                    card.callMethodOrNull("hasCm") as? Boolean == true ||
                    card.callMethodOrNull("hasCmStock") as? Boolean == true ||
                    card.callMethodOrNull("hasGame") as? Boolean == true ||
                    card.callMethodOrNull("hasSpecial") as? Boolean == true ||
                    card.callMethodOrNull("getIsAd") as? Boolean == true
                )
        ) {
            return true
        }
        if (cfg.blockUpAd && (
                cardType == "COURSE" ||
                    cardType == "SPECIAL" ||
                    cardType == "MINI_PROGRAM" ||
                    card.callMethodOrNull("hasCm") as? Boolean == true ||
                    card.callMethodOrNull("hasCmStock") as? Boolean == true
                )
        ) {
            return true
        }
        val uri = (card.callMethodOrNull("getBasicInfo")?.callMethodOrNull("getUri") as? String).orEmpty().lowercase()
        if (uri.isNotEmpty() && (cfg.blockVideoDetailAd || cfg.blockUpAd)) {
            if (uri.contains("cm.bilibili") || uri.contains("bilibili://mall") || uri.contains("game_center")) {
                return true
            }
        }
        return false
    }

    private fun purifyLegacyViewReply(reply: Any, cfg: MiscConfigState) {
        if (cfg.blockVideoDetailAd) {
            reply.callMethodOrNull("clearCms")
            reply.callMethodOrNull("clearCmConfig")
            reply.callMethodOrNull("clearCmIpad")
            reply.callMethodOrNull("clearActivityResource")
        }
        if (cfg.blockUpAd) {
            reply.callMethodOrNull("clearElecRank")
            reply.callMethodOrNull("clearSpecialCellNew")
        }
        if (cfg.removeVideoOverlay) {
            reply.callMethodOrNull("clearPlayToast")
            reply.callMethodOrNull("clearSticker")
            reply.callMethodOrNull("clearInteraction")
        }
        if (cfg.blockVideoRelated) {
            reply.callMethodOrNull("clearRelates")
            reply.callMethodOrNull("clearRelateTab")
        } else if (cfg.blockVideoDetailAd || cfg.blockUpAd) {
            val relates = reply.callMethodOrNull("getRelatesList") as? List<*> ?: return
            val kept = relates.filter { rel ->
                if (rel == null) return@filter false
                val isAd = (rel.callMethodOrNull("getIsAd") as? Boolean == true) ||
                    (rel.callMethodOrNull("hasCm") as? Boolean == true) ||
                    (rel.callMethodOrNull("getGoto") as? String).orEmpty().startsWith("ad_", ignoreCase = true)
                !isAd
            }
            if (kept.size != relates.size) {
                reply.callMethodOrNull("clearRelates")
                reply.callMethodOrNull("addAllRelates", kept)
            }
        }
    }

    private fun installVideoOverlayHook() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.community.service.dm.v1.DmViewReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                if (!HookEnv.config.removeVideoOverlay) return reply
                reply.callMethodOrNull("clearCommand")
                reply.callMethodOrNull("clearDmMaskWall")
                reply.callMethodOrNull("clearActivityMeta")
                reply.callMethodOrNull("clearSpecialDms")
                reply.callMethodOrNull("clearPostPanel")
                reply.callMethodOrNull("clearPostPanel2")
                reply.callMethodOrNull("clearBuzzwordConfig")
                HookEnv.logD("Removed video overlays from DmViewReply")
                return reply
            }
        })
    }

    private fun installSearchHooks() {
        // 1. Moss gRPC DefaultWords + SearchAll + SearchByType
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.interfaces.v1.DefaultWordsReq" ||
                    reqClassName == "com.bapis.bilibili.polymer.app.search.v1.SearchAllRequest" ||
                    reqClassName == "com.bapis.bilibili.polymer.app.search.v1.SearchByTypeRequest"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                val cfg = HookEnv.config
                val name = reply.javaClass.name
                if (name == "com.bapis.bilibili.app.interfaces.v1.DefaultWordsReply") {
                    if (cfg.purifySearch) {
                        reply.callMethodOrNull("clearShow")
                        reply.callMethodOrNull("clearWord")
                        reply.callMethodOrNull("clearGoto")
                        reply.callMethodOrNull("clearParam")
                        reply.callMethodOrNull("clearTrackid")
                        HookEnv.logD("Cleared search default word (gRPC)")
                    }
                    return reply
                }

                if (!cfg.purifySearch && !cfg.filterSearch && !cfg.purifyGameCenter) return reply

                if (name == "com.bapis.bilibili.polymer.app.search.v1.SearchAllResponse") {
                    if (cfg.purifySearch) {
                        reply.callMethodOrNull("clearEasterEgg")
                    }
                    val items = reply.callMethodOrNull("getItemList") as? List<*> ?: return reply
                    val kept = filterSearchProtoItems(items, cfg)
                    if (kept.size != items.size) {
                        reply.callMethodOrNull("clearItem")
                        reply.callMethodOrNull("addAllItem", kept)
                        HookEnv.logD("Filtered ${items.size - kept.size} SearchAll items")
                    }
                } else if (name == "com.bapis.bilibili.polymer.app.search.v1.SearchByTypeResponse") {
                    val items = reply.callMethodOrNull("getItemsList") as? List<*> ?: return reply
                    val kept = filterSearchProtoItems(items, cfg)
                    if (kept.size != items.size) {
                        reply.callMethodOrNull("clearItems")
                        reply.callMethodOrNull("addAllItems", kept)
                        HookEnv.logD("Filtered ${items.size - kept.size} SearchByType items")
                    }
                }
                return reply
            }
        })

        // 2. OkHttp search endpoints (defaultwords, square, trending, discover, legacy search)
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299) return false
                val cfg = HookEnv.config
                if (!cfg.purifySearch && !cfg.filterSearch && !cfg.purifyGameCenter) return false
                return url.contains("/x/v2/search/")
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
                    when {
                        cfg.purifySearch && url.contains("/x/v2/search/defaultwords") -> {
                            jo.put("data", JSONObject())
                            jo.toString()
                        }
                        cfg.purifySearch && (
                            url.contains("/x/v2/search/square") ||
                                url.contains("/x/v2/search/trending") ||
                                url.contains("/x/v2/search/discover") ||
                                url.contains("/x/v2/search/recommend")
                            ) -> {
                            val data = jo.opt("data")
                            if (data is JSONArray) {
                                val kept = JSONArray()
                                for (i in 0 until data.length()) {
                                    val card = data.optJSONObject(i) ?: continue
                                    val type = card.optString("type").lowercase()
                                    if (type == "history") kept.put(card)
                                }
                                jo.put("data", kept)
                            } else if (data is JSONObject) {
                                data.put("list", JSONArray())
                                data.put("top_list", JSONArray())
                                data.remove("trending")
                                data.remove("banner")
                            }
                            HookEnv.logD("Purified search square/trending: ${url.substringBefore('?')}")
                            jo.toString()
                        }
                        else -> responseBody
                    }
                }.getOrDefault(responseBody)
            }
        })
    }

    private fun filterSearchProtoItems(items: List<*>, cfg: MiscConfigState): List<Any> {
        val kwMatchers = if (cfg.filterSearch) compileMatchers(cfg.filterSearchKeywords) else emptyList()
        val upTokens = if (cfg.filterSearch) MiscPrefs.parseTokens(cfg.filterSearchUps) else emptyList()
        val blockedTypes = if (cfg.filterSearch) cfg.filterSearchTypeSet else emptySet()

        val kept = ArrayList<Any>(items.size)
        for (item in items) {
            if (item == null) continue
            val linkType = (item.callMethodOrNull("getLinktype") as? String).orEmpty().lowercase()
            val gotoVal = (item.callMethodOrNull("getGoto") as? String).orEmpty().lowercase()
            val title = (item.callMethodOrNull("getTitle") as? String).orEmpty()
            val uri = (item.callMethodOrNull("getUri") as? String).orEmpty().lowercase()
            val itemCase = item.callMethodOrNull("getCardItemCase")?.toString().orEmpty().uppercase()

            val isAd = linkType.contains("ad") || gotoVal.startsWith("ad") ||
                itemCase.contains("CM") || itemCase.contains("AD") || itemCase.contains("BANNER") ||
                uri.contains("cm.bilibili")
            val isGame = linkType.contains("game") || gotoVal.contains("game") ||
                itemCase.contains("GAME") || uri.contains("game_center")

            if (cfg.purifySearch && isAd) continue
            if (cfg.purifyGameCenter && isGame) continue

            if (cfg.filterSearch) {
                if ("广告" in blockedTypes && isAd) continue
                if ("游戏" in blockedTypes && isGame) continue
                if ("直播" in blockedTypes && (gotoVal.contains("live") || itemCase.contains("LIVE"))) continue
                if ("番剧" in blockedTypes && (gotoVal.contains("bangumi") || itemCase.contains("BANGUMI"))) continue
                if ("影视" in blockedTypes && (gotoVal.contains("movie") || gotoVal.contains("pgc") || itemCase.contains("MOVIE"))) continue
                if ("专栏" in blockedTypes && (gotoVal.contains("article") || itemCase.contains("ARTICLE"))) continue
                if ("商品" in blockedTypes && (gotoVal.contains("mall") || gotoVal.contains("shop") || itemCase.contains("GOODS") || itemCase.contains("ESPORTS"))) continue

                val rawText = "$title $uri ${extractSearchAuthor(item)}"
                if (kwMatchers.any { it.matches(rawText) }) continue
                val author = extractSearchAuthor(item)
                if (upTokens.isNotEmpty() && author.isNotEmpty() &&
                    upTokens.any { author.contains(it, ignoreCase = true) }
                ) {
                    continue
                }
            }
            kept.add(item)
        }
        return kept
    }

    private fun extractSearchAuthor(item: Any): String {
        val av = item.callMethodOrNull("getAv")
        val author = av?.callMethodOrNull("getAuthor") as? String
        if (!author.isNullOrEmpty()) return author
        val live = item.callMethodOrNull("getLive")
        val liveName = live?.callMethodOrNull("getName") as? String
        if (!liveName.isNullOrEmpty()) return liveName
        return ""
    }

    private fun installCommentFilterHook() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.main.community.reply.v1.MainListReq" ||
                    reqClassName == "com.bapis.bilibili.main.community.reply.v1.DetailListReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                val cfg = HookEnv.config
                if (!cfg.filterComment && !cfg.blockUpAd && !cfg.blockVideoDetailAd) return reply

                val name = reply.javaClass.name
                if (name == "com.bapis.bilibili.main.community.reply.v1.MainListReply") {
                    if (cfg.blockVideoDetailAd || cfg.filterComment) {
                        reply.callMethodOrNull("clearCm")
                        reply.callMethodOrNull("clearVoteCard")
                        reply.callMethodOrNull("clearQoe")
                        reply.callMethodOrNull("clearOperation")
                        reply.callMethodOrNull("clearOperationV2")
                        reply.callMethodOrNull("clearSubjectTopCards")
                    }
                    // Block UP pinned shopping/ad comment
                    if (cfg.blockUpAd || (cfg.filterComment && cfg.filterCommentBlockGoods)) {
                        reply.callMethodOrNull("getUpTop")?.let { upTop ->
                            if (isGoodsOrAdReply(upTop)) {
                                reply.callMethodOrNull("clearUpTop")
                                HookEnv.logD("Cleared UP pinned ad/goods comment")
                            }
                        }
                        val topReplies = reply.callMethodOrNull("getTopRepliesList") as? List<*>
                        if (topReplies != null && topReplies.isNotEmpty()) {
                            val keptTop = topReplies.filter { r -> r != null && !isGoodsOrAdReply(r) }
                            if (keptTop.size != topReplies.size) {
                                reply.callMethodOrNull("clearTopReplies")
                                reply.callMethodOrNull("addAllTopReplies", keptTop)
                            }
                        }
                    }

                    if (cfg.filterComment) {
                        val kwMatchers = compileMatchers(cfg.filterCommentKeywords)
                        val uidSet = MiscPrefs.parseCsvSet(cfg.filterCommentUids)
                        val replies = reply.callMethodOrNull("getRepliesList") as? List<*>
                        if (replies != null && replies.isNotEmpty()) {
                            val kept = replies.filter { r ->
                                r != null && !shouldFilterReply(r, cfg, kwMatchers, uidSet)
                            }
                            if (kept.size != replies.size) {
                                reply.callMethodOrNull("clearReplies")
                                reply.callMethodOrNull("addAllReplies", kept)
                                HookEnv.logD("Filtered ${replies.size - kept.size} comments")
                            }
                        }
                    }
                } else if (name == "com.bapis.bilibili.main.community.reply.v1.DetailListReply" && cfg.filterComment) {
                    val kwMatchers = compileMatchers(cfg.filterCommentKeywords)
                    val uidSet = MiscPrefs.parseCsvSet(cfg.filterCommentUids)
                    val root = reply.callMethodOrNull("getRoot") ?: return reply
                    val subReplies = root.callMethodOrNull("getRepliesList") as? List<*> ?: return reply
                    val kept = subReplies.filter { r ->
                        r != null && !shouldFilterReply(r, cfg, kwMatchers, uidSet)
                    }
                    if (kept.size != subReplies.size) {
                        root.callMethodOrNull("clearReplies")
                        root.callMethodOrNull("addAllReplies", kept)
                    }
                }
                return reply
            }
        })
    }

    private fun shouldFilterReply(
        replyInfo: Any,
        cfg: MiscConfigState,
        kwMatchers: List<TextMatcher>,
        uidSet: Set<String>,
    ): Boolean {
        if (cfg.filterCommentBlockGoods && isGoodsOrAdReply(replyInfo)) return true
        val mid = (replyInfo.callMethodOrNull("getMid") as? Number)?.toLong()?.toString().orEmpty()
        if (uidSet.isNotEmpty() && mid in uidSet) return true
        if (cfg.filterCommentMinLevel > 0) {
            val member = replyInfo.callMethodOrNull("getMember")
            val level = (member?.callMethodOrNull("getLevel") as? Number)?.toInt() ?: 6
            if (level < cfg.filterCommentMinLevel) return true
        }
        if (kwMatchers.isNotEmpty()) {
            val content = replyInfo.callMethodOrNull("getContent")
            val msg = (content?.callMethodOrNull("getMessage") as? String).orEmpty()
            val memberName = (replyInfo.callMethodOrNull("getMember")?.callMethodOrNull("getName") as? String).orEmpty()
            val combined = "$msg $memberName"
            if (kwMatchers.any { it.matches(combined) }) return true
        }
        return false
    }

    private fun isGoodsOrAdReply(replyInfo: Any): Boolean {
        val content = replyInfo.callMethodOrNull("getContent") ?: return false
        val urlsMap = content.callMethodOrNull("getUrlsMap") as? Map<*, *>
        if (urlsMap != null && urlsMap.isNotEmpty()) {
            for ((k, v) in urlsMap) {
                val ks = k?.toString().orEmpty().lowercase()
                val vs = v?.toString().orEmpty().lowercase()
                if (ks.contains("mall") || ks.contains("taobao") || ks.contains("jd.com") ||
                    ks.contains("cm.bilibili") || vs.contains("goods") || vs.contains("app_url_schema") &&
                    (vs.contains("mall") || vs.contains("shop") || vs.contains("taobao"))
                ) {
                    return true
                }
            }
        }
        val msg = (content.callMethodOrNull("getMessage") as? String).orEmpty().lowercase()
        if (GOODS_KEYWORDS.any { msg.contains(it) }) return true
        return false
    }

    private fun installDynamicPurifyHook() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.dynamic.v2.DynAllReq" ||
                    reqClassName == "com.bapis.bilibili.app.dynamic.v2.DynVideoReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                val cfg = HookEnv.config
                if (!cfg.purifyDynamic && !cfg.purifyGameCenter) return reply

                if (cfg.purifyDynamic) {
                    if (cfg.purifyDynamicHideUpList) {
                        reply.callMethodOrNull("clearUpList")
                        reply.callMethodOrNull("clearVideoUpList")
                    }
                    if (cfg.purifyDynamicHideTopic) {
                        reply.callMethodOrNull("clearTopicList")
                        reply.callMethodOrNull("clearRegionRcmd")
                    }
                }

                val dynList = reply.callMethodOrNull("getDynamicList") ?: return reply
                val items = dynList.callMethodOrNull("getListList") as? List<*> ?: return reply
                val kwMatchers = if (cfg.purifyDynamic) compileMatchers(cfg.purifyDynamicKeywords) else emptyList()

                val kept = items.filter { item ->
                    if (item == null) return@filter false
                    !shouldFilterDynamicItem(item, cfg, kwMatchers)
                }
                if (kept.size != items.size) {
                    dynList.callMethodOrNull("clearList")
                    dynList.callMethodOrNull("addAllList", kept)
                    HookEnv.logD("Purified ${items.size - kept.size} dynamic items")
                }
                return reply
            }
        })
    }

    private fun shouldFilterDynamicItem(
        item: Any,
        cfg: MiscConfigState,
        kwMatchers: List<TextMatcher>,
    ): Boolean {
        val cardType = item.callMethodOrNull("getCardType")?.toString().orEmpty().uppercase()
        if (cfg.purifyDynamic && (
                cardType == "AD" ||
                    cardType.endsWith("_AD") ||
                    cardType.contains("LIVE_RCMD") ||
                    cardType.contains("COURSES")
                )
        ) {
            return true
        }
        val modules = item.callMethodOrNull("getModulesList") as? List<*> ?: return false
        val textBuf = StringBuilder()
        for (mod in modules) {
            if (mod == null) continue
            val modType = mod.callMethodOrNull("getModuleType")?.toString().orEmpty().uppercase()
            if (cfg.purifyDynamic && (
                    modType == "AD" ||
                        modType.endsWith("_AD") ||
                        modType == "BANNER" ||
                        modType.endsWith("_BANNER")
                    )
            ) {
                return true
            }
            if (modType.endsWith("ADDITIONAL") || modType.contains("_ADDITIONAL")) {
                val add = mod.callMethodOrNull("getModuleAdditional")
                val addType = add?.callMethodOrNull("getType")?.toString().orEmpty().uppercase()
                if (cfg.purifyDynamic && (
                        addType.contains("GOODS") ||
                            addType.contains("UPOWER_LOTTERY") ||
                            (addType.contains("COMMON") && add.toString().contains("mall", ignoreCase = true))
                        )
                ) {
                    return true
                }
                if (cfg.purifyGameCenter && addType.contains("GAME")) return true
            }
            if (kwMatchers.isNotEmpty() && modType.contains("DESC")) {
                val desc = mod.callMethodOrNull("getModuleDesc")
                (desc?.callMethodOrNull("getText") as? String)?.let { textBuf.append(it).append(' ') }
            }
            if (kwMatchers.isNotEmpty() && modType.contains("AUTHOR")) {
                val author = mod.callMethodOrNull("getModuleAuthor")?.callMethodOrNull("getAuthor")
                (author?.callMethodOrNull("getName") as? String)?.let { textBuf.append(it).append(' ') }
            }
        }
        if (kwMatchers.isNotEmpty() && textBuf.isNotEmpty()) {
            val text = textBuf.toString()
            if (kwMatchers.any { it.matches(text) }) return true
        }
        return false
    }
}
