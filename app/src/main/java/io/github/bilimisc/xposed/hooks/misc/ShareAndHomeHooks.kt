package io.github.bilimisc.xposed.hooks.misc

import android.net.Uri
import android.os.Looper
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
                if (responseBody.contains("\"code\":0")) return responseBody
                val vmid = Uri.parse(url).getQueryParameter("vmid")?.toLongOrNull() ?: return responseBody
                val reconstructed = fetchPublicSpaceData(vmid) ?: return responseBody
                return JSONObject().apply {
                    put("code", 0)
                    put("message", "0")
                    put("data", reconstructed)
                }.toString()
            }
        })
    }

    private fun fetchPublicSpaceData(mid: Long): JSONObject? = runCatching {
        val cardUrl = "https://api.bilibili.com/x/web-interface/card?mid=$mid&photo=true"
        val conn = (URL(cardUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val cardResp = JSONObject(text)
        if (cardResp.optInt("code", -1) != 0) return null
        val cardData = cardResp.optJSONObject("data") ?: return null
        val card = cardData.optJSONObject("card") ?: return null

        JSONObject().apply {
            put("card", JSONObject().apply {
                put("mid", card.optString("mid", mid.toString()))
                put("name", card.optString("name", "UP主 $mid"))
                put("sex", card.optString("sex", "保密"))
                put("face", card.optString("face", ""))
                put("sign", card.optString("sign", ""))
                put("fans", card.optInt("fans", 0))
                put("attention", card.optInt("attention", 0))
                put("level_info", card.optJSONObject("level_info") ?: JSONObject().put("current_level", 0))
                put("official_verify", card.optJSONObject("official_verify") ?: JSONObject().put("type", -1))
                put("vip", card.optJSONObject("vip") ?: JSONObject())
            })
            put("space", cardData.optJSONObject("space") ?: JSONObject())
            put("tab", JSONObject().apply {
                put("home", true)
                put("archive", true)
                put("dynamic", true)
                put("favorite", false)
            })
            put("archive", JSONObject().apply {
                put("order", JSONArray())
                put("count", cardData.optInt("archive_count", 0))
                put("item", JSONArray())
            })
        }
    }.getOrNull()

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
