package io.github.bilimisc.xposed.hooks.player

import android.view.View
import io.github.bilimisc.xposed.core.BLConfigInterceptor
import io.github.bilimisc.xposed.core.MossHandler
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findViewByName
import java.util.Collections
import java.util.regex.Pattern

/**
 * Handles:
 * - auto_like (自动点赞视频: adapted for Bilibili 8.91.1+ ViewUnite -> frame_like path)
 * - enable_av (显示 AV 号: adapted for Bilibili 8.x ~ 8.97.0+ BLConfig + BVCompat)
 */
object AutoLikeAndAvHook {
    private const val ENCRYPTED_ZERO = "Irb5O7Q8Ka0ojD4qqScgqg=="
    private const val ENCRYPTED_ONE = "Y260Cyvp6HZEboaGO+YGMw=="

    private val likedAids = Collections.synchronizedSet(
        object : LinkedHashSet<Long>() {
            override fun add(element: Long): Boolean {
                if (size > 200) {
                    iterator().let { if (it.hasNext()) { it.next(); it.remove() } }
                }
                return super.add(element)
            }
        },
    )

    fun install() {
        installAutoLike()
        installEnableAv()
    }

    private fun installAutoLike() {
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.viewunite.v1.ViewReq" ||
                    reqClassName == "com.bapis.bilibili.app.view.v1.ViewReq"
            }

            override fun onAfter(req: Any, reply: Any): Any {
                if (!HookEnv.config.autoLike) return reply

                val replyName = reply.javaClass.name
                val aid = (reply.callMethodOrNull("getArc")?.callMethodOrNull("getAid") as? Number)?.toLong()
                    ?: return reply
                val like = (reply.callMethodOrNull("getReqUser")?.callMethodOrNull("getLike") as? Number)?.toInt()
                    ?: 1
                if (aid <= 0L || like != 0) return reply

                if (replyName == "com.bapis.bilibili.app.viewunite.v1.ViewReply") {
                    val bizType = reply.callMethodOrNull("getViewBase")
                        ?.callMethodOrNull("getBizType")
                        ?.toString()
                        .orEmpty()
                    // Only auto-like UGC videos (BIZ_TYPE_UGC), skip PGC bangumi where frame_like differs
                    if (bizType.isNotEmpty() && !bizType.contains("UGC", ignoreCase = true)) {
                        return reply
                    }
                }

                if (!likedAids.add(aid)) return reply

                HookEnv.runOnMain(delayMs = 550L) {
                    val activity = HookEnv.getTopActivity() ?: return@runOnMain
                    val likeView: View? = activity.findViewByName<View>("frame_like")
                        ?: activity.findViewByName<View>("like_frame")
                        ?: activity.findViewByName<View>("like_icon")
                    if (likeView != null && likeView.isShown && !likeView.isSelected) {
                        likeView.callOnClick()
                        HookEnv.logD("Auto-liked av$aid via ${likeView.javaClass.simpleName}")
                    }
                }
                return reply
            }
        })
    }

    private fun installEnableAv() {
        // 1. BLConfig override for bv.enable_bv (works on 8.x ~ 8.97.0+)
        BLConfigInterceptor.overrideConfig("bv.enable_bv") {
            if (HookEnv.config.enableAv) "0" else null
        }
        BLConfigInterceptor.overrideAb("bv.enable_bv") {
            if (HookEnv.config.enableAv) false else null
        }

        // 2. Patch com.bilibili.droid.BVCompat static flags & regex pattern
        applyBvCompatPatch()

        // 3. Also guard SharedPreferences reads of bv.enable_bv (encrypted config fallback)
        "android.app.SharedPreferencesImpl".findClassOrNull()?.let { spClass ->
            spClass.declaredMethods
                .firstOrNull { it.name == "getString" && it.parameterCount == 2 }
                ?.let { method ->
                    HookEnv.hook(method, id = "enable_av_sp_getstring") { chain ->
                        val key = chain.args.getOrNull(0) as? String
                        if (key == "bv.enable_bv" && HookEnv.config.enableAv) {
                            val orig = chain.proceed() as? String
                            // If stored value looks Base64 encrypted (Bilibili BLConfig SP), return encrypted "0"
                            return@hook if (orig == ENCRYPTED_ONE || orig?.endsWith("==") == true) {
                                ENCRYPTED_ZERO
                            } else {
                                "0"
                            }
                        }
                        chain.proceed()
                    }
                }
        }
    }

    fun applyBvCompatPatch() {
        if (!HookEnv.config.enableAv) return
        val compatClass = "com.bilibili.droid.BVCompat".findClassOrNull() ?: return
        compatClass.declaredFields.forEach { field ->
            runCatching {
                field.isAccessible = true
                when {
                    field.type == Boolean::class.javaPrimitiveType -> {
                        field.setBoolean(null, false)
                    }
                    field.type == Pattern::class.java -> {
                        val pat = field.get(null) as? Pattern
                        if (pat != null && pat.pattern() == "av[1-9]\\d*") {
                            field.set(
                                null,
                                Pattern.compile("(av[1-9]\\d*)|(BV1[1-9A-NP-Za-km-z]{9})", pat.flags()),
                            )
                        }
                    }
                }
            }
        }
    }
}
