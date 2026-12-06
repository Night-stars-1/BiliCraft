package io.github.bilimisc.xposed.hooks.player

import io.github.bilimisc.xposed.core.MossHandler
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.callStaticMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.newInstanceOrNull

/**
 * Handles:
 * 1. play_arc_conf (解除播放限制: background play, PiP/small window, cast, listen)
 * 2. replace_story_video (替换竖版视频: disable story entrance on video detail responses)
 */
object PlayArcConfHook {
    // PlayArcConf map keys in com.bapis.bilibili.playershared.ConfType:
    // CASTCONF = 2, BACKGROUNDPLAY = 9, SMALLWINDOW = 23, LISTEN = 36
    private val UNLOCK_CONF_KEYS = intArrayOf(2, 9, 23, 36)

    fun install() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.playerunite.v1.PlayViewUniteReq" ||
                    reqClassName == "com.bapis.bilibili.app.playurl.v1.PlayViewReq" ||
                    reqClassName == "com.bapis.bilibili.pgc.gateway.player.v2.PlayViewReq" ||
                    reqClassName == "com.bapis.bilibili.app.viewunite.v1.ViewReq" ||
                    reqClassName == "com.bapis.bilibili.app.view.v1.ViewReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                val cfg = HookEnv.config
                val replyName = reply.javaClass.name

                if (cfg.playArcConf) {
                    when (replyName) {
                        "com.bapis.bilibili.app.playerunite.v1.PlayViewUniteReply" -> {
                            unlockPlayViewUnite(reply)
                        }
                        "com.bapis.bilibili.app.playurl.v1.PlayViewReply",
                        "com.bapis.bilibili.pgc.gateway.player.v2.PlayViewReply",
                        -> {
                            unlockLegacyPlayView(reply)
                        }
                        "com.bapis.bilibili.app.viewunite.v1.ViewReply" -> {
                            reply.callMethodOrNull("getArc")?.callMethodOrNull("getRight")?.let { right ->
                                right.callMethodOrNull("setNoBackground", 0)
                                right.callMethodOrNull("setNoShare", 0)
                            }
                            reply.callMethodOrNull("getPlayArcConf")?.let { unlockSharedPlayArcConf(it) }
                        }
                        "com.bapis.bilibili.app.view.v1.ViewReply" -> {
                            reply.callMethodOrNull("getArc")?.callMethodOrNull("getRights")?.let { rights ->
                                rights.callMethodOrNull("setNoBackground", 0)
                                rights.callMethodOrNull("setNoShare", 0)
                            }
                        }
                    }
                }

                if (cfg.replaceStoryVideo) {
                    when (replyName) {
                        "com.bapis.bilibili.app.viewunite.v1.ViewReply" -> {
                            reply.callMethodOrNull("getViewBase")
                                ?.callMethodOrNull("getConfig")
                                ?.callMethodOrNull("getStoryEntrance")
                                ?.callMethodOrNull("setArcPlayStory", false)
                        }
                        "com.bapis.bilibili.app.view.v1.ViewReply" -> {
                            reply.callMethodOrNull("getConfig")
                                ?.callMethodOrNull("setArcPlayStory", false)
                        }
                    }
                }
                return reply
            }
        })
    }

    private fun unlockPlayViewUnite(reply: Any) {
        val playArcConf = reply.callMethodOrNull("getPlayArcConf")
        if (playArcConf != null) {
            unlockSharedPlayArcConf(playArcConf)
        } else {
            // Build and merge a PlayArcConf instance if missing
            val arcConfClass = "com.bapis.bilibili.playershared.ArcConf".findClassOrNull() ?: return
            val playArcConfClass = "com.bapis.bilibili.playershared.PlayArcConf".findClassOrNull() ?: return
            val supported = arcConfClass.newInstanceOrNull()?.apply {
                callMethodOrNull("setDisabled", false)
                callMethodOrNull("setIsSupport", true)
            } ?: return
            val conf = playArcConfClass.callStaticMethodOrNull("getDefaultInstance")
                ?: playArcConfClass.newInstanceOrNull()
                ?: return
            @Suppress("UNCHECKED_CAST")
            val map = conf.callMethodOrNull("internalGetMutableArcConfs") as? MutableMap<Int, Any?>
            if (map != null) {
                for (key in UNLOCK_CONF_KEYS) map[key] = supported
                reply.callMethodOrNull("mergePlayArcConf", conf)
            }
        }
    }

    private fun unlockSharedPlayArcConf(playArcConf: Any) {
        val arcConfClass = "com.bapis.bilibili.playershared.ArcConf".findClassOrNull()
        val supported = arcConfClass?.newInstanceOrNull()?.apply {
            callMethodOrNull("setDisabled", false)
            callMethodOrNull("setIsSupport", true)
        }

        @Suppress("UNCHECKED_CAST")
        val map = playArcConf.callMethodOrNull("internalGetMutableArcConfs") as? MutableMap<Int, Any?>
        if (map != null && supported != null) {
            for (key in UNLOCK_CONF_KEYS) {
                val existing = map[key]
                if (existing != null) {
                    existing.callMethodOrNull("setDisabled", false)
                    existing.callMethodOrNull("setIsSupport", true)
                } else {
                    map[key] = supported
                }
            }
        }

        // Also unlock direct getter fields if present on older playershared versions
        arrayOf(
            "getCastConf",
            "getBackgroundPlayConf",
            "getSmallWindowConf",
            "getListenConf",
        ).forEach { getter ->
            playArcConf.callMethodOrNull(getter)?.let { conf ->
                conf.callMethodOrNull("setDisabled", false)
                conf.callMethodOrNull("setIsSupport", true)
            }
        }
    }

    private fun unlockLegacyPlayView(reply: Any) {
        val playArc = reply.callMethodOrNull("getPlayArc") ?: return
        arrayOf(
            "getCastConf",
            "getBackgroundPlayConf",
            "getSmallWindowConf",
        ).forEach { getter ->
            playArc.callMethodOrNull(getter)?.let { conf ->
                conf.callMethodOrNull("setDisabled", false)
                conf.callMethodOrNull("setIsSupport", true)
            }
        }
    }
}
