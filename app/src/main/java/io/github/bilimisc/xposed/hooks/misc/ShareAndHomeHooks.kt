package io.github.bilimisc.xposed.hooks.misc

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import io.github.bilimisc.xposed.core.OkHttpHook
import io.github.bilimisc.xposed.core.OkHttpInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.BvAvUtil
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findMethodOrNull
import io.github.bilimisc.xposed.util.setFieldOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Handles network & feed miscellaneous features:
 * - mini_program (去你大爷的小程序 + BV 转 AV)
 * - purify_share (净化分享短链与追踪参数)
 * - fix_space (修复被屏蔽 UP 主空间)
 * - block_update (禁止 App 检查更新)
 * - disable_auto_refresh (禁止首页自动刷新)
 * - pegasus_cover_ratio (推荐封面比例)
 */
object ShareAndHomeHooks {
    private val contentUrlRegex = Regex("""(.*?)(https?://\S+)(.*)""")
    private val bvidRegex = Regex("""BV1[1-9A-NP-Za-km-z]{9}""")
    private val feedIndexPathRegex = Regex("""/x/v2/feed/index/?$""")

    private val shareWhitelistParams = mapOf(
        "start_progress" to emptySet(),
        "p" to setOf("1"),
        "topic_id" to emptySet(),
        "comment_on" to emptySet(),
        "comment_root_id" to emptySet(),
        "comment_secondary_id" to emptySet(),
        "type" to emptySet(),
        "itemsId" to emptySet(),
    )

    fun install() {
        installStartup()
        installDeferred()
    }

    /**
     * Startup-safe pure OkHttp listener registrations (zero extra class loading).
     */
    fun installStartup() {
        installShareOkHttpHook()
        installFixSpaceHook()
        installBlockUpdateOkHttpHook()
        installPegasusOkHttpHook()
    }

    /**
     * Reflection/DexKit hooks deferred past cold-launch first frame.
     */
    fun installDeferred() {
        installShareReflectionHooks()
        installBlockUpdateMethodHooks()
        installPegasusLegacyHook()
    }

    private fun installShareReflectionHooks() {
        // 1a. ShareTrackHelper#appendTrackParams (Bilibili 9.x)
        "com.bilibili.lib.sharewrapper.report.ShareTrackHelper".findClassOrNull()?.let { cls ->
            cls.findMethodOrNull("appendTrackParams", String::class.java, String::class.java)?.let { method ->
                HookEnv.hook(method, id = "share_track_helper_str") { chain ->
                    if (HookEnv.config.purifyShare) {
                        val url = chain.args.getOrNull(0) as? String
                        if (url != null) return@hook url
                    }
                    chain.proceed()
                }
                HookEnv.logI("ShareAndHomeHooks: hooked ShareTrackHelper#appendTrackParams")
            }
        }

        // 1b. Prevent appending share tracking query params (legacy fallback)
        DexFinder.loadMethod(DexFinder.symbols.appendTrackingInfoMethod)?.let { method ->
            HookEnv.hook(method, id = "share_disable_tracking") { chain ->
                if (HookEnv.config.purifyShare) {
                    val url = chain.args.getOrNull(0) as? String
                    if (url != null) return@hook url
                }
                chain.proceed()
            }
        }

        // 1c. Bilibili 9.x Ktor ShareClickResult model (covers ktor-ignet bypassing OkHttp)
        DexFinder.loadClass(DexFinder.symbols.kntrShareClickResultClass)?.let { cls ->
            val fields = cls.declaredFields
                .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
                .sortedBy { it.name }
            val stringFields = fields.filter { it.type == String::class.java }
            val intFields = fields.filter { it.type == Int::class.javaObjectType }
            // Field order in ShareClickResult (a..l):
            // Int[0]=count(a), Str[0]=content(b), Str[1]=link(c), Str[2]=picture(d), Str[3]=title(e),
            // Str[4]=audioLink(f), Int[1]=shareMode(g), Str[5]=programId(h), Str[6]=programPath(i)
            val contentField = stringFields.getOrNull(0)?.apply { isAccessible = true }
            val linkField = stringFields.getOrNull(1)?.apply { isAccessible = true }
            val shareModeField = intFields.getOrNull(1)?.apply { isAccessible = true }
            val programIdField = stringFields.getOrNull(5)?.apply { isAccessible = true }
            val programPathField = stringFields.getOrNull(6)?.apply { isAccessible = true }

            cls.declaredConstructors.forEachIndexed { idx, ctor ->
                if (ctor.parameterCount >= 10) {
                    HookEnv.hook(ctor, id = "share_kntr_result_ctor_$idx") { chain ->
                        val res = chain.proceed()
                        val cfg = HookEnv.config
                        if (!cfg.purifyShare && !cfg.miniProgram) return@hook res
                        val obj = chain.thisObject ?: return@hook res
                        runCatching {
                            val link = linkField?.get(obj) as? String
                            val content = contentField?.get(obj) as? String
                            if (cfg.purifyShare) {
                                if (!link.isNullOrEmpty() && link.startsWith("http")) {
                                    linkField.set(obj, purifyUrl(link, convertBvToAv = cfg.miniProgram))
                                }
                                if (!content.isNullOrEmpty()) {
                                    val cleaned = content.replace(contentUrlRegex) { m ->
                                        m.groupValues[1] +
                                            purifyUrl(m.groupValues[2], convertBvToAv = cfg.miniProgram) +
                                            m.groupValues[3]
                                    }
                                    contentField.set(obj, cleaned)
                                }
                            } else if (cfg.miniProgram) {
                                if (!link.isNullOrEmpty() && link.startsWith("http")) {
                                    linkField.set(obj, replaceBvWithAv(link))
                                }
                                if (!content.isNullOrEmpty()) {
                                    contentField.set(obj, replaceBvWithAv(content))
                                }
                            }
                            if (cfg.miniProgram) {
                                val mode = shareModeField?.get(obj) as? Int
                                if (mode == 3 || mode == 7) {
                                    shareModeField.set(obj, 4)
                                }
                                programIdField?.set(obj, null)
                                programPathField?.set(obj, null)
                            }
                            HookEnv.logD(
                                "Ktor ShareClickResult purified: content=${contentField?.get(obj)}, link=${linkField?.get(obj)}, mode=${shareModeField?.get(obj)}",
                            )
                        }.onFailure {
                            HookEnv.logE("Failed to purify Ktor ShareClickResult", it)
                        }
                        res
                    }
                }
            }
            HookEnv.logI("ShareAndHomeHooks: hooked Ktor ShareClickResult (${cls.name})")
        }
    }

    private fun installShareOkHttpHook() {
        // 2. Intercept /x/share/click OkHttp response
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || !url.contains("/x/share/click")) return false
                val cfg = HookEnv.config
                return cfg.purifyShare || cfg.miniProgram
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

                    if (cfg.purifyShare) {
                        val link = data.optString("link")
                        if (link.startsWith("http")) {
                            data.put("link", purifyUrl(link, convertBvToAv = cfg.miniProgram))
                        }
                        val content = data.optString("content")
                        if (content.isNotEmpty()) {
                            val cleaned = content.replace(contentUrlRegex) { m ->
                                val prefix = m.groupValues[1]
                                val rawUrl = m.groupValues[2]
                                val suffix = m.groupValues[3]
                                prefix + purifyUrl(rawUrl, convertBvToAv = cfg.miniProgram) + suffix
                            }
                            data.put("content", cleaned)
                        }
                    } else if (cfg.miniProgram) {
                        val link = data.optString("link")
                        if (link.startsWith("http")) {
                            data.put("link", replaceBvWithAv(link))
                        }
                        val content = data.optString("content")
                        if (content.isNotEmpty()) {
                            data.put("content", replaceBvWithAv(content))
                        }
                    }

                    if (cfg.miniProgram) {
                        val mode = data.optInt("share_mode", -1)
                        if (mode == 3 || mode == 7) {
                            data.put("share_mode", 4)
                        }
                        data.remove("program_id")
                        data.remove("program_path")
                    }
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })
    }

    private fun purifyUrl(rawUrl: String, convertBvToAv: Boolean): String {
        var expanded = rawUrl
        if (rawUrl.contains("b23.tv/") || rawUrl.contains("bili2233.cn/")) {
            expanded = resolveShortUrl(rawUrl) ?: rawUrl
        }
        val uri = runCatching { Uri.parse(expanded) }.getOrNull() ?: return expanded
        val builder = uri.buildUpon().clearQuery()
        for (name in uri.queryParameterNames) {
            val ignored = shareWhitelistParams[name] ?: continue
            val value = uri.getQueryParameter(name) ?: continue
            if (value !in ignored) {
                builder.appendQueryParameter(name, value)
            }
        }
        val clean = builder.build().toString()
        return if (convertBvToAv) replaceBvWithAv(clean) else clean
    }

    private val shortUrlExecutor by lazy {
        Executors.newCachedThreadPool { r ->
            Thread(r, "BiliMisc-ShortUrl").apply { isDaemon = true }
        }
    }

    private fun resolveShortUrl(shortUrl: String): String? {
        val task = Callable {
            runCatching {
                val conn = (URL(shortUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    requestMethod = "HEAD"
                }
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                loc?.takeIf { it.startsWith("http") }
            }.getOrNull()
        }
        return if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { shortUrlExecutor.submit(task).get(4, TimeUnit.SECONDS) }.getOrNull()
        } else {
            task.call()
        }
    }

    private fun replaceBvWithAv(input: String): String {
        return bvidRegex.replace(input) { m ->
            val aid = BvAvUtil.bv2av(m.value)
            if (aid > 0L) "av$aid" else m.value
        }
    }

    private fun installFixSpaceHook() {
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                return statusCode in 200..299 &&
                    HookEnv.config.fixSpace &&
                    url.contains("/x/v2/space?")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                val origCode = runCatching { JSONObject(responseBody).optInt("code", -1) }.getOrDefault(-1)
                if (origCode == 0) return responseBody
                val vmid = Uri.parse(url).getQueryParameter("vmid")?.toLongOrNull() ?: return responseBody
                val reconstructed = fetchPublicSpaceData(vmid) ?: return responseBody
                HookEnv.logI("ShareAndHomeHooks: reconstructed UP space for mid=$vmid (origCode=$origCode)")
                schedulePatchFixedSpaceButton(vmid)
                return JSONObject().apply {
                    put("code", 0)
                    put("message", "0")
                    put("ttl", 1)
                    put("data", reconstructed)
                }.toString()
            }
        })
    }

    private fun schedulePatchFixedSpaceButton(vmid: Long) {
        val js = """
            (function(){
              function patch(){
                var nodes = document.querySelectorAll('*');
                var done = false;
                for (var i = 0; i < nodes.length; i++) {
                  var el = nodes[i];
                  if (el.children && el.children.length > 0) continue;
                  var t = (el.textContent || '').trim();
                  if (t === '关注') {
                    var parent = el.parentElement;
                    if (!parent || (parent.textContent || '').trim() !== '关注') continue;
                    var r = el.getBoundingClientRect();
                    var pr = parent.getBoundingClientRect();
                    var gpr = parent.parentElement ? parent.parentElement.getBoundingClientRect() : pr;
                    if (r.width > 0 && r.height > 0 && r.top > 80 && r.top < 520 && Math.max(pr.width, gpr.width) >= 120) {
                      el.textContent = '已修复界面';
                      var sibs = parent.children;
                      for (var j = 0; j < sibs.length; j++) {
                        if (sibs[j] !== el) {
                          var tag = (sibs[j].tagName || '').toLowerCase();
                          if (tag === 'img' || tag === 'svg' || tag === 'i') {
                            sibs[j].style.display = 'none';
                          }
                        }
                      }
                      parent.style.pointerEvents = 'none';
                      if (parent.parentElement) {
                        parent.parentElement.style.pointerEvents = 'none';
                      }
                      done = true;
                    }
                  }
                }
                return done;
              }
              if (patch()) return;
              if (window.__bilicraftFixedSpaceObs) {
                try { window.__bilicraftFixedSpaceObs.disconnect(); } catch (e) {}
              }
              var obs = new MutationObserver(function(){
                if (patch()) {
                  try { obs.disconnect(); } catch (e) {}
                }
              });
              window.__bilicraftFixedSpaceObs = obs;
              if (document.body) {
                obs.observe(document.body, { childList: true, subtree: true, characterData: true });
                setTimeout(function(){ try { obs.disconnect(); } catch (e) {} }, 5000);
              }
            })();
        """.trimIndent()

        for (delay in longArrayOf(250L, 700L, 1400L)) {
            HookEnv.runOnMain(delayMs = delay) {
                val act = HookEnv.getTopActivity() ?: return@runOnMain
                if (!act.javaClass.name.contains("AuthorSpace", ignoreCase = true)) return@runOnMain
                val webView = findWebView(act.window?.decorView) ?: return@runOnMain
                runCatching { webView.evaluateJavascript(js, null) }
            }
        }
    }

    private fun findWebView(root: View?): WebView? {
        if (root == null) return null
        if (root is WebView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findWebView(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun fetchPublicSpaceData(mid: Long): JSONObject? = runCatching {
        val cardUrl = "https://api.bilibili.com/x/web-interface/card?mid=$mid&photo=true"
        val conn = (URL(cardUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
            )
            setRequestProperty("Referer", "https://space.bilibili.com/$mid")
        }
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val cardResp = JSONObject(text)
        if (cardResp.optInt("code", -1) != 0) return null
        val cardData = cardResp.optJSONObject("data") ?: return null
        val rawCard = cardData.optJSONObject("card") ?: return null
        val rawSpace = cardData.optJSONObject("space") ?: JSONObject()

        val defaultDayBanner = "https://i0.hdslb.com/bfs/activity-plat/static/9bdd988aed64a23976d6d5494533a450/tDojHPi2LG.jpg"
        val defaultNightBanner = "https://i0.hdslb.com/bfs/activity-plat/static/9bdd988aed64a23976d6d5494533a450/5A10HwGd3.jpg"
        val webDefaultMarker = "cb1c3ef50e22b6096fde67febe863494caefebad"
        val oldDefaultMarker = "LRjqHhi0wL"
        val rawCustomBanner = rawSpace.optString("s_img")
            .takeIf { it.isNotEmpty() && !it.contains(oldDefaultMarker) && !it.contains(webDefaultMarker) }
            ?: rawSpace.optString("l_img")
                .takeIf { it.isNotEmpty() && !it.contains(webDefaultMarker) && !it.contains(oldDefaultMarker) }
        val dayBanner = rawCustomBanner?.replace("http://", "https://") ?: defaultDayBanner
        val nightBanner = rawCustomBanner?.replace("http://", "https://") ?: defaultNightBanner
        val faceUrl = rawCard.optString("face", "").replace("http://", "https://")
        val following = cardData.optBoolean("following", false)
        val archiveCount = cardData.optInt("archive_count", 0)
        val articleCount = cardData.optInt("article_count", 0)
        val likeNum = cardData.optLong("like_num", 0L)

        val rebuiltCard = JSONObject(rawCard.toString()).apply {
            put("mid", rawCard.optString("mid", mid.toString()))
            put("name", rawCard.optString("name", "UP主 $mid"))
            put("sex", rawCard.optString("sex", "保密"))
            put("face", faceUrl)
            put("sign", rawCard.optString("sign", ""))
            put("fans", rawCard.optInt("fans", cardData.optInt("follower", 0)))
            put("attention", rawCard.optInt("attention", 0))
            if (!has("level_info") || isNull("level_info")) {
                put("level_info", JSONObject().put("current_level", 0))
            }
            if (!has("pendant") || isNull("pendant")) {
                put("pendant", JSONObject().put("pid", 0).put("name", "").put("image", ""))
            }
            if (!has("nameplate") || isNull("nameplate")) {
                put("nameplate", JSONObject().put("nid", 0).put("name", "").put("image", ""))
            }
            if (!has("official_verify") || isNull("official_verify")) {
                put("official_verify", JSONObject().put("type", -1).put("desc", ""))
            }
            if (!has("vip") || isNull("vip")) {
                put("vip", JSONObject().put("vipType", 0).put("vipStatus", 0))
            }
            put(
                "relation",
                JSONObject().apply {
                    put("status", if (following) 2 else 1)
                    put("is_follow", if (following) 1 else 0)
                },
            )
            put(
                "likes",
                JSONObject().apply {
                    put("like_num", likeNum)
                    put("skr_tip", "获赞数")
                },
            )
            put("fans_group", 0)
            put("silence", 0)
            put("end_time", 0)
            put("silence_url", "")
            put("digital_id", "")
            put("digital_type", -2)
            put("has_digital_asset", false)
            put("has_face_nft", false)
            put("face_nft_new", 0)
            put("nft_id", "")
            put("is_deleted", 0)
            put("space_tag", JSONArray())
            put("honor", JSONObject())
            put("pr_info", JSONObject())
            put("entrance", JSONObject())
            val pendantImg = optJSONObject("pendant")
                ?.optString("image", "")
                ?.replace("http://", "https://")
                .orEmpty()
            put("avatar", buildSpaceAvatarJson(mid.toString(), faceUrl, pendantImg))
        }

        val tab2 = JSONArray().apply {
            put(JSONObject().put("title", "主页").put("param", "home"))
            put(JSONObject().put("title", "动态").put("param", "dynamic"))
            put(
                JSONObject().apply {
                    put("title", "投稿")
                    put("param", "contribute")
                    put(
                        "items",
                        JSONArray().put(
                            JSONObject().put("title", "视频").put("param", "video"),
                        ),
                    )
                },
            )
        }

        fun emptySection(): JSONObject = JSONObject().apply {
            put("count", 0)
            put("item", JSONArray())
        }

        JSONObject().apply {
            put("relation", if (following) 2 else 0)
            put("medal", 0)
            put("default_tab", "home")
            put("is_params", true)
            put("card", rebuiltCard)
            put(
                "images",
                JSONObject().apply {
                    put("imgUrl", dayBanner)
                    put("night_imgurl", nightBanner)
                    put("has_garb", false)
                    put("goods_available", false)
                    put(
                        "collection_top_simple",
                        JSONObject().put("top", JSONObject().put("result", JSONArray())),
                    )
                },
            )
            put(
                "setting",
                JSONObject().apply {
                    put("channel", 0)
                    put("fav_video", 0)
                    put("coins_video", 0)
                    put("likes_video", 0)
                    put("bangumi", 0)
                    put("played_game", 0)
                    put("groups", 0)
                    put("comic", 0)
                    put("bbq", 0)
                    put("dress_up", 0)
                    put("disable_following", 0)
                    put("live_playback", 0)
                    put("close_space_medal", 0)
                    put("only_show_wearing", 0)
                    put("disable_show_school", 0)
                    put("disable_show_nft", 0)
                },
            )
            put(
                "tab",
                JSONObject().apply {
                    put("home", true)
                    put("dynamic", true)
                    put("archive", true)
                    put("contribute", true)
                    put("favorite", false)
                    put("bangumi", false)
                    put("like", false)
                    put("coin", false)
                    put("shop", false)
                    put("live", false)
                    put("cheese", false)
                },
            )
            put("tab2", tab2)
            put(
                "live",
                JSONObject().apply {
                    put("roomStatus", 0)
                    put("roundStatus", 0)
                    put("liveStatus", 0)
                    put("url", "")
                    put("title", "")
                    put("cover", "")
                    put("online", 0)
                    put("roomid", 0)
                    put("broadcast_type", 0)
                    put("online_hidden", 0)
                },
            )
            val (archiveItems, archiveOrders) = fetchSpaceArchivePreview(mid)
            put(
                "archive",
                JSONObject().apply {
                    put(
                        "order",
                        archiveOrders ?: JSONArray().apply {
                            put(JSONObject().put("title", "最新发布").put("value", "pubdate"))
                            put(JSONObject().put("title", "最多播放").put("value", "click"))
                        },
                    )
                    put("count", archiveCount)
                    put("item", archiveItems)
                },
            )
            put("series", emptySection())
            put("article", JSONObject().put("count", articleCount).put("item", JSONArray()).put("lists_count", 0).put("lists", JSONArray()))
            put("favourite2", emptySection())
            put("season", emptySection())
            put("coin_archive", emptySection())
            put("like_archive", emptySection())
            put("audios", emptySection())
            put("ugc_season", emptySection())
            put("elec", JSONObject().put("show", false))
        }
    }.getOrNull()

    private fun buildSpaceAvatarJson(mid: String, faceUrl: String, pendantUrl: String): JSONObject {
        val layers = JSONArray()

        // Layer 1: circular background ring adapting to day/night mode
        layers.put(
            JSONObject().apply {
                put("visible", true)
                put(
                    "general_spec",
                    JSONObject().apply {
                        put("pos_spec", JSONObject().put("coordinate_pos", 2).put("axis_x", 0.75).put("axis_y", 0.75))
                        put("size_spec", JSONObject().put("width", 0.837).put("height", 0.837))
                        put("render_spec", JSONObject().put("opacity", 1))
                    },
                )
                put(
                    "layer_config",
                    JSONObject().apply {
                        put("tags", JSONObject().put("AVATAR_LAYER", JSONObject()))
                        put("is_critical", true)
                    },
                )
                put(
                    "resource",
                    JSONObject().apply {
                        put("res_type", 5)
                        put(
                            "res_native_draw",
                            JSONObject().put(
                                "draw_src",
                                JSONObject().apply {
                                    put("src_type", 3)
                                    put(
                                        "draw",
                                        JSONObject().apply {
                                            put("draw_type", 1)
                                            put("fill_mode", 1)
                                            put(
                                                "color_config",
                                                JSONObject().apply {
                                                    put("is_dark_mode_aware", true)
                                                    put("day", JSONObject().put("argb", "#FFFFFFFF"))
                                                    put("night", JSONObject().put("argb", "#FF17181A"))
                                                },
                                            )
                                        },
                                    )
                                },
                            ),
                        )
                    },
                )
            },
        )

        // Layer 2: circular masked user avatar image
        layers.put(
            JSONObject().apply {
                put("visible", true)
                put(
                    "general_spec",
                    JSONObject().apply {
                        put("pos_spec", JSONObject().put("coordinate_pos", 2).put("axis_x", 0.75).put("axis_y", 0.75))
                        put("size_spec", JSONObject().put("width", 0.787).put("height", 0.787))
                        put("render_spec", JSONObject().put("opacity", 1))
                    },
                )
                put(
                    "layer_config",
                    JSONObject().apply {
                        put("tags", JSONObject().put("AVATAR_LAYER", JSONObject()))
                        put("is_critical", true)
                        put(
                            "layer_mask",
                            JSONObject().apply {
                                put(
                                    "general_spec",
                                    JSONObject().apply {
                                        put("pos_spec", JSONObject().put("coordinate_pos", 2).put("axis_x", 0.75).put("axis_y", 0.75))
                                        put("size_spec", JSONObject().put("width", 0.787).put("height", 0.787))
                                        put("render_spec", JSONObject().put("opacity", 1))
                                    },
                                )
                                put(
                                    "mask_src",
                                    JSONObject().apply {
                                        put("src_type", 3)
                                        put(
                                            "draw",
                                            JSONObject().apply {
                                                put("draw_type", 1)
                                                put("fill_mode", 1)
                                                put(
                                                    "color_config",
                                                    JSONObject().put("day", JSONObject().put("argb", "#FF000000")),
                                                )
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
                put(
                    "resource",
                    JSONObject().apply {
                        put("res_type", 3)
                        put(
                            "res_image",
                            JSONObject().put(
                                "image_src",
                                JSONObject().apply {
                                    put("src_type", 1)
                                    put("placeholder", 6)
                                    put(
                                        "remote",
                                        JSONObject().apply {
                                            put("url", faceUrl)
                                            put("bfs_style", "widget-layer-avatar")
                                        },
                                    )
                                },
                            ),
                        )
                    },
                )
            },
        )

        // Optional Layer 3: avatar pendant if present
        if (pendantUrl.isNotEmpty()) {
            layers.put(
                JSONObject().apply {
                    put("visible", true)
                    put(
                        "general_spec",
                        JSONObject().apply {
                            put("pos_spec", JSONObject().put("coordinate_pos", 2).put("axis_x", 0.75).put("axis_y", 0.75))
                            put("size_spec", JSONObject().put("width", 1.375).put("height", 1.375))
                            put("render_spec", JSONObject().put("opacity", 1))
                        },
                    )
                    put("layer_config", JSONObject().put("tags", JSONObject().put("PENDENT_LAYER", JSONObject())))
                    put(
                        "resource",
                        JSONObject().apply {
                            put("res_type", 3)
                            put(
                                "res_image",
                                JSONObject().put(
                                    "image_src",
                                    JSONObject().apply {
                                        put("src_type", 1)
                                        put(
                                            "remote",
                                            JSONObject().apply {
                                                put("url", pendantUrl)
                                                put("bfs_style", "widget-layer-avatar")
                                            },
                                        )
                                    },
                                ),
                            )
                        },
                    )
                },
            )
        }

        return JSONObject().apply {
            put("container_size", JSONObject().put("width", 1.5).put("height", 1.5))
            put(
                "fallback_layers",
                JSONObject().apply {
                    put("layers", layers)
                    put("is_critical_group", true)
                },
            )
            put("mid", mid)
        }
    }

    private fun fetchSpaceArchivePreview(mid: Long): Pair<JSONArray, JSONArray?> = runCatching {
        val appKey = "1d8b6e7d45233436"
        val appSec = "560c52ccd288fed045859ed18bffd973"
        val params = TreeMap<String, String>().apply {
            put("appkey", appKey)
            put("build", "9220300")
            put("mobi_app", "android")
            put("order", "pubdate")
            put("platform", "android")
            put("ps", "6")
            put("ts", (System.currentTimeMillis() / 1000L).toString())
            put("vmid", mid.toString())
        }
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val sign = md5Hex(query + appSec)
        val archiveUrl = "https://app.bilibili.com/x/v2/space/archive/cursor?$query&sign=$sign"
        val conn = (URL(archiveUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "Mozilla/5.0 BiliDroid/9.22.0 (bbcallen@gmail.com)")
        }
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val resp = JSONObject(text)
        if (resp.optInt("code", -1) != 0) return@runCatching JSONArray() to null
        val data = resp.optJSONObject("data") ?: return@runCatching JSONArray() to null
        val items = data.optJSONArray("item") ?: JSONArray()
        val orders = data.optJSONArray("order")?.takeIf { it.length() > 0 }
        items to orders
    }.getOrDefault(JSONArray() to null)

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    private fun installBlockUpdateOkHttpHook() {
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (!HookEnv.config.blockUpdate) return false
                return url.contains("/x/v2/version/fawkes/upgrade") ||
                    url.contains("/x/v2/version/update")
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                return """{"code":-1,"message":"已禁止 App 检查更新"}"""
            }
        })
    }

    private fun installBlockUpdateMethodHooks() {
        DexFinder.symbols.updateCheckMethods.forEachIndexed { idx, desc ->
            DexFinder.loadMethod(desc)?.let { method ->
                when (method.returnType) {
                    Void.TYPE -> {
                        HookEnv.hook(method, id = "block_update_method_$idx") { chain ->
                            if (HookEnv.config.blockUpdate) return@hook null
                            chain.proceed()
                        }
                    }
                    String::class.java -> {
                        HookEnv.hook(method, id = "block_update_url_$idx") { chain ->
                            if (HookEnv.config.blockUpdate) return@hook ""
                            chain.proceed()
                        }
                        HookEnv.logI("ShareAndHomeHooks: hooked ${method.declaringClass.simpleName}#${method.name}")
                    }
                }
            }
        }
    }

    private fun installPegasusOkHttpHook() {
        // 1. New Pegasus (Bilibili 7.76+ / 8.x OkHttp JSON path, matches with or without query string)
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299) return false
                val cfg = HookEnv.config
                if (!cfg.disableAutoRefresh && cfg.pegasusCoverRatioFloat == 0f) return false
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
                    val config = jo.optJSONObject("data")?.optJSONObject("config") ?: return responseBody

                    if (cfg.disableAutoRefresh) {
                        config.put("auto_refresh_time", 0)
                        config.put("auto_refresh_time_by_appear", -1L)
                        config.put("auto_refresh_time_by_active", -1L)
                        config.put("auto_refresh_time_by_behavior", -1)
                        config.put("auto_refresh_by_behavior", -1)
                    }
                    val ratio = cfg.pegasusCoverRatioFloat
                    if (ratio > 0f) {
                        config.put("small_cover_wh_ratio", ratio.toDouble())
                    }
                    jo.toString()
                }.getOrDefault(responseBody)
            }
        })
    }

    private fun installPegasusLegacyHook() {
        // 2. Legacy Pegasus object parser fallback (when ff_key_use_new_pegasus AB is off)
        DexFinder.loadMethod(DexFinder.symbols.pegasusParserMethod)?.let { method ->
            HookEnv.hook(method, id = "pegasus_legacy_parser") { chain ->
                val result = chain.proceed() ?: return@hook null
                val cfg = HookEnv.config
                if (!cfg.disableAutoRefresh && cfg.pegasusCoverRatioFloat == 0f) return@hook result
                val data = runCatching {
                    result.javaClass.getDeclaredField("data").apply { isAccessible = true }.get(result)
                }.getOrNull() ?: result
                val configObj = runCatching {
                    data.javaClass.getDeclaredField("config").apply { isAccessible = true }.get(data)
                }.getOrNull() ?: return@hook result

                if (cfg.disableAutoRefresh) {
                    configObj.setFieldOrNull("autoRefreshTimeByActive", -1L)
                    configObj.setFieldOrNull("autoRefreshTimeByAppear", -1L)
                    configObj.setFieldOrNull("autoRefreshTimeByBehavior", -1)
                    configObj.setFieldOrNull("autoRefreshByBehavior", -1)
                    configObj.setFieldOrNull("auto_refresh_time", 0)
                }
                val ratio = cfg.pegasusCoverRatioFloat
                if (ratio > 0f) {
                    configObj.setFieldOrNull("smallCoverWhRatio", ratio)
                }
                result
            }
        }
    }
}
