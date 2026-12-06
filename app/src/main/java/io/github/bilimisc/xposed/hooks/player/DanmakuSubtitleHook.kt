package io.github.bilimisc.xposed.hooks.player

import android.icu.text.Transliterator
import android.os.Build
import io.github.bilimisc.xposed.core.MossHandler
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.core.OkHttpHook
import io.github.bilimisc.xposed.core.OkHttpInterceptor
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.callStaticMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.newInstanceOrNull
import org.json.JSONObject

/**
 * Handles:
 * - danmaku_filter_weight (弹幕屏蔽等级 0..10)
 * - disable_vip_dm_colorful (过滤渐变色弹幕)
 * - auto_generate_subtitle (根据繁体字幕自动生成简体中文字幕)
 */
object DanmakuSubtitleHook {
    private const val VIP_GRADUAL_COLOR_TYPE = 60001
    private const val CONVERTER_PARAM = "zh_converter=t2cn"

    fun install() {
        // 1. Danmaku filter + disable VIP gradual colorful danmaku
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.community.service.dm.v1.DmSegMobileReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                val cfg = HookEnv.config
                val blockWeight = cfg.danmakuFilterWeight
                val disableColorful = cfg.disableVipDmColorful
                if (blockWeight <= 0 && !disableColorful) return reply

                if (blockWeight > 0) {
                    val elems = reply.callMethodOrNull("getElemsList") as? List<*>
                    if (elems != null) {
                        val filtered = elems.filter { elem ->
                            val w = (elem?.callMethodOrNull("getWeight") as? Number)?.toInt() ?: 10
                            w >= blockWeight
                        }
                        if (filtered.size != elems.size) {
                            reply.callMethodOrNull("clearElems")
                            reply.callMethodOrNull("addAllElems", filtered)
                        }
                    }
                }

                if (disableColorful) {
                    // Path A: Clear per-element colorful enum (8.x DmColorfulType.NoneType / value 0)
                    val elems = reply.callMethodOrNull("getElemsList") as? List<*>
                    val noneEnum = "com.bapis.bilibili.community.service.dm.v1.DmColorfulType"
                        .findClassOrNull()
                        ?.callStaticMethodOrNull("forNumber", 0)
                    elems?.forEach { elem ->
                        if (elem != null) {
                            if (noneEnum != null) {
                                elem.callMethodOrNull("setColorful", noneEnum)
                            }
                            elem.callMethodOrNull("setColorfulValue", 0)
                        }
                    }

                    // Path B: Remove VipGradualColor (60001) from colorfulSrcList
                    val srcList = reply.callMethodOrNull("getColorfulSrcList") as? List<*>
                    if (srcList != null && srcList.isNotEmpty()) {
                        val filtered = srcList.filter { item ->
                            val typeVal = (item?.callMethodOrNull("getTypeValue") as? Number)?.toInt()
                            typeVal != VIP_GRADUAL_COLOR_TYPE
                        }
                        if (filtered.size != srcList.size) {
                            reply.callMethodOrNull("clearColorfulSrc")
                            reply.callMethodOrNull("addAllColorfulSrc", filtered)
                        }
                    }
                }
                return reply
            }
        })

        // 2. Inject generated Simplified Chinese subtitle entry into DmViewReply
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.community.service.dm.v1.DmViewReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                if (!HookEnv.config.autoGenerateSubtitle) return reply
                val subtitle = reply.callMethodOrNull("getSubtitle") ?: return reply
                val list = subtitle.callMethodOrNull("getSubtitlesList") as? List<*> ?: return reply
                if (list.isEmpty()) return reply

                val hasSimplified = list.any { item ->
                    val lan = item?.callMethodOrNull("getLan") as? String ?: ""
                    lan.equals("zh-Hans", true) || lan.equals("zh-CN", true) || lan.equals("ai-zh", true)
                }
                if (hasSimplified) return reply

                val tradItem = list.firstOrNull { item ->
                    val lan = item?.callMethodOrNull("getLan") as? String ?: ""
                    lan.equals("zh-Hant", true) || lan.equals("zh-HK", true) || lan.equals("zh-TW", true)
                } ?: return reply

                val origUrl = tradItem.callMethodOrNull("getSubtitleUrl") as? String
                if (origUrl.isNullOrEmpty()) return reply

                val newUrl = if (origUrl.contains('?')) {
                    "$origUrl&$CONVERTER_PARAM"
                } else {
                    "$origUrl?$CONVERTER_PARAM"
                }

                val itemClass = tradItem.javaClass
                val newItem = itemClass.newInstanceOrNull() ?: return reply
                val origId = (tradItem.callMethodOrNull("getId") as? Number)?.toLong() ?: 1L
                val newId = origId + 100000L
                newItem.callMethodOrNull("setId", newId)
                newItem.callMethodOrNull("setIdStr", newId.toString())
                newItem.callMethodOrNull("setLan", "zh-CN")
                newItem.callMethodOrNull("setLanDoc", "中文（简体·杂项生成）")
                newItem.callMethodOrNull("setSubtitleUrl", newUrl)
                tradItem.callMethodOrNull("getType")?.let { newItem.callMethodOrNull("setType", it) }

                subtitle.callMethodOrNull("addSubtitles", 0, newItem)
                    ?: subtitle.callMethodOrNull("addSubtitles", newItem)
                HookEnv.logD("Injected generated zh-CN subtitle from $origUrl")
                return reply
            }
        })

        // 3. Intercept subtitle JSON response when zh_converter=t2cn is requested
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                return statusCode in 200..299 && url.contains(CONVERTER_PARAM)
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                return convertBccSubtitleToSimplified(responseBody)
            }
        })
    }

    private fun convertBccSubtitleToSimplified(rawJson: String): String {
        return runCatching {
            val jo = JSONObject(rawJson)
            val body = jo.optJSONArray("body") ?: return rawJson
            for (i in 0 until body.length()) {
                val item = body.optJSONObject(i) ?: continue
                val content = item.optString("content", "")
                if (content.isNotEmpty()) {
                    item.put("content", TraditionalToSimplified.convert(content))
                }
            }
            jo.toString()
        }.getOrDefault(rawJson)
    }
}

/**
 * Offline Traditional-to-Simplified converter combining Android ICU Transliterator (API 29+)
 * with curated TW/HK -> CN mainland phrase refinements (zero external network dependency).
 */
private object TraditionalToSimplified {
    private val phraseMap = listOf(
        "軟體" to "软件",
        "硬體" to "硬件",
        "網路" to "网络",
        "資訊" to "信息",
        "預設" to "默认",
        "螢幕" to "屏幕",
        "影片" to "视频",
        "記憶體" to "内存",
        "硬碟" to "硬盘",
        "滑鼠" to "鼠标",
        "檔案" to "文件",
        "資料夾" to "文件夹",
        "程式" to "程序",
        "伺服器" to "服务器",
        "資料庫" to "数据库",
        "介面" to "界面",
        "解析度" to "分辨率",
        "畫質" to "画质",
        "音訊" to "音频",
        "視訊" to "视频",
        "帳號" to "账号",
        "連結" to "链接",
        "留言" to "评论",
        "掰掰" to "拜拜",
        "妳" to "你",
    )

    private val icuTransliterator: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { Transliterator.getInstance("Traditional-Simplified") }.getOrNull()
        } else {
            null
        }
    }

    fun convert(input: String): String {
        var text = input
        for ((trad, simp) in phraseMap) {
            if (text.contains(trad)) {
                text = text.replace(trad, simp)
            }
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val trans = icuTransliterator
            if (trans != null) {
                runCatching { trans.transliterate(text) }.getOrDefault(text)
            } else {
                text
            }
        } else {
            text
        }
    }
}
