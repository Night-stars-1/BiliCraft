package io.github.bilimisc.xposed.hooks.live

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import io.github.bilimisc.xposed.core.BLConfigInterceptor
import io.github.bilimisc.xposed.core.OkHttpHook
import io.github.bilimisc.xposed.core.OkHttpInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findFirstFieldByType
import io.github.bilimisc.xposed.util.findMethodOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Modifier
import kotlin.math.abs

/**
 * Handles all 4 Live Room miscellaneous features:
 * - revert_live_room_feed (强制旧版直播间样式)
 * - forbid_switch_live_room (禁止滑动切换直播间)
 * - disable_live_room_double_click (禁用直播间双击点赞 -> 改为暂停/播放)
 * - live_quality (直播默认清晰度)
 */
object LiveRoomHooks {
    private const val ROOM_PLAY_INFO_API = "/xlive/app-room/v2/index/getRoomPlayInfo"
    private const val LIVE_FEED_API = "/xlive/app-room/v1/index/getInfoByRoom"

    fun install() {
        installRevertLiveRoomFeed()
        installForbidSwitchLiveRoom()
        installDisableDoubleClick()
        installLiveQuality()
    }

    private fun installRevertLiveRoomFeed() {
        // 1. LiveRoomActivityV3#onCreate: force is_room_feed = "0"
        "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3"
            .findClassOrNull()
            ?.findMethodOrNull("onCreate", Bundle::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "live_revert_feed_activity") { chain ->
                    if (HookEnv.config.revertLiveRoomFeed) {
                        val activity = chain.thisObject as? Activity
                        val intent = activity?.intent
                        if (intent?.getStringExtra("is_room_feed") == "1") {
                            intent.putExtra("is_room_feed", "0")
                            HookEnv.logD("Forced legacy live room feed style")
                        }
                    }
                    chain.proceed()
                }
            }

        // 2. LiveKvConfigHelper#getLocalValue("live_new_room_setting")
        DexFinder.loadClass(DexFinder.symbols.liveKvConfigHelperClass)
            ?.findMethodOrNull("getLocalValue", String::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "live_revert_feed_kv") { chain ->
                    val res = chain.proceed()
                    if (HookEnv.config.revertLiveRoomFeed &&
                        chain.args.getOrNull(0) == "live_new_room_setting" &&
                        res is String && res.isNotEmpty()
                    ) {
                        return@hook runCatching {
                            val jo = JSONObject(res)
                            if (jo.optString("all_new_room_enable") == "2") {
                                jo.put("all_new_room_enable", "0")
                                jo.toString()
                            } else res
                        }.getOrDefault(res)
                    }
                    res
                }
            }

        // 3. BLConfig fallback for live_new_room_setting
        BLConfigInterceptor.overrideConfig("live_new_room_setting") {
            if (HookEnv.config.revertLiveRoomFeed) """{"all_new_room_enable":"0"}""" else null
        }
    }

    private fun installForbidSwitchLiveRoom() {
        val recyclerClass = DexFinder.loadClass(DexFinder.symbols.livePagerRecyclerViewClass)
            ?: run {
                // Direct runtime reflection fallback via LiveVerticalPagerView
                val pagerClass = "com.bilibili.bililive.room.ui.roomv3.vertical.widget.LiveVerticalPagerView"
                    .findClassOrNull()
                pagerClass?.declaredFields?.firstOrNull { f ->
                    f.type.superclass?.name == "androidx.recyclerview.widget.RecyclerView"
                }?.type
            }

        recyclerClass?.findMethodOrNull("onInterceptTouchEvent", MotionEvent::class.java)?.let { method ->
            HookEnv.hook(method, id = "live_forbid_switch_room") { chain ->
                if (HookEnv.config.forbidSwitchLiveRoom) {
                    return@hook false
                }
                chain.proceed()
            }
            HookEnv.logI("LiveRoomHooks: hooked forbid switch room on ${recyclerClass.name}")
        }
    }

    private fun installDisableDoubleClick() {
        val containerClass = "com.bilibili.bililive.room.ui.roomv3.player.container.LiveRoomPlayerContainerView"
            .findClassOrNull() ?: return

        // 1. Intercept onDoubleTap -> toggle pause / resume
        containerClass.declaredMethods.firstOrNull { it.name == "onDoubleTap" }?.let { method ->
            HookEnv.hook(method, id = "live_disable_double_click_tap") { chain ->
                if (!HookEnv.config.disableLiveRoomDoubleClick) {
                    return@hook chain.proceed()
                }
                val self = chain.thisObject ?: return@hook chain.proceed()
                val toggled = runCatching {
                    val bridge = self.callMethodOrNull("getPlayerCommonBridge") ?: return@runCatching false
                    val playing = bridge.callMethodOrNull("isPlaying") as? Boolean ?: return@runCatching false
                    bridge.callMethodOrNull(if (playing) "pause" else "resume")
                    true
                }.getOrDefault(false)
                if (toggled) true else chain.proceed()
            }
        }

        // 2. Clear lastTouchUpTime long field to suppress double-tap heart burst detector
        val lastTouchUpField = containerClass.findFirstFieldByType(Long::class.javaPrimitiveType!!)
        if (lastTouchUpField != null) {
            containerClass.declaredMethods.filter { m ->
                Modifier.isPublic(m.modifiers) &&
                    m.returnType == Void.TYPE &&
                    m.parameterCount == 1 &&
                    m.parameterTypes[0] == MotionEvent::class.java
            }.forEachIndexed { idx, method ->
                HookEnv.hook(method, id = "live_disable_double_click_touch_$idx") { chain ->
                    val res = chain.proceed()
                    if (HookEnv.config.disableLiveRoomDoubleClick && chain.thisObject != null) {
                        runCatching { lastTouchUpField.setLong(chain.thisObject, 0L) }
                    }
                    res
                }
            }
        }
    }

    private fun installLiveQuality() {
        OkHttpInterceptor.register(object : OkHttpHook {
            override fun shouldHookResponse(url: String, statusCode: Int): Boolean {
                if (statusCode !in 200..299 || HookEnv.config.liveQualityInt <= 0) return false
                return url.contains(ROOM_PLAY_INFO_API) || url.contains(LIVE_FEED_API)
            }

            override fun hookResponse(
                url: String,
                statusCode: Int,
                requestBody: String,
                responseBody: String,
            ): String {
                val targetQn = HookEnv.config.liveQualityInt
                if (targetQn <= 0) return responseBody
                return runCatching {
                    val jo = JSONObject(responseBody)
                    if (jo.optInt("code", -1) != 0) return responseBody

                    if (url.contains(ROOM_PLAY_INFO_API)) {
                        val reqQn = Uri.parse(url).getQueryParameter("qn")?.toIntOrNull()
                        val effectiveTarget = if (reqQn != null && reqQn > 0) targetQn else targetQn
                        preferBestLiveCodec(jo, effectiveTarget)
                        jo.toString()
                    } else if (url.contains(LIVE_FEED_API)) {
                        if (rewriteLiveFeedInfo(jo.optJSONObject("data"), targetQn)) {
                            jo.toString()
                        } else responseBody
                    } else responseBody
                }.getOrDefault(responseBody)
            }
        })
    }

    private fun preferBestLiveCodec(jo: JSONObject, targetQn: Int) {
        val streams = jo.optJSONObject("data")
            ?.optJSONObject("playurl_info")
            ?.optJSONObject("playurl")
            ?.optJSONArray("stream") ?: return

        for (i in 0 until streams.length()) {
            val formats = streams.optJSONObject(i)?.optJSONArray("format") ?: continue
            for (j in 0 until formats.length()) {
                val codecs = formats.optJSONObject(j)?.optJSONArray("codec") ?: continue
                if (codecs.length() <= 1) continue

                val list = List(codecs.length()) { codecs.optJSONObject(it) }.filterNotNull()
                val best = list.sortedWith(
                    compareBy<JSONObject> { codec ->
                        val accept = codec.optJSONArray("accept_qn")
                        val matched = findNearestQuality(accept, targetQn)
                        abs(matched - codec.optInt("current_qn", 0))
                    }.thenByDescending { codec ->
                        codec.optJSONArray("accept_qn")?.length() ?: 0
                    }.thenBy { codec ->
                        if (codec.optString("codec_name") == "hevc") 0 else 1
                    },
                ).firstOrNull() ?: continue

                val newArr = JSONArray().put(best)
                formats.optJSONObject(j)?.put("codec", newArr)
            }
        }
    }

    private fun rewriteLiveFeedInfo(data: JSONObject?, targetQn: Int): Boolean {
        val list = data?.optJSONArray("list") ?: return false
        var modified = false
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val accept = item.optJSONArray("accept_quality") ?: continue
            val nearest = findNearestQuality(accept, targetQn)
            if (nearest > 0) {
                item.put("current_qn", nearest)
                item.put("current_quality", nearest)
                item.put("play_url", "")
                item.put("play_url_h265", "")
                item.put("playurl_infos", JSONArray())
                modified = true
            }
        }
        return modified
    }

    private fun findNearestQuality(acceptQuality: JSONArray?, expectQn: Int): Int {
        if (acceptQuality == null || acceptQuality.length() == 0) return expectQn
        val values = (0 until acceptQuality.length())
            .mapNotNull { acceptQuality.optInt(it, -1).takeIf { v -> v > 0 } }
            .sorted()
        if (values.isEmpty()) return expectQn
        return when {
            expectQn >= values.last() -> values.last()
            expectQn <= values.first() -> values.first()
            else -> values.firstOrNull { it >= expectQn } ?: values.last()
        }
    }
}
