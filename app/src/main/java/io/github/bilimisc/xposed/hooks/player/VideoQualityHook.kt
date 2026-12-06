package io.github.bilimisc.xposed.hooks.player

import io.github.bilimisc.xposed.core.MossHandler
import io.github.bilimisc.xposed.core.MossInterceptor
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findMethodOrNull

/**
 * Handles:
 * - half_screen_quality (视频半屏清晰度)
 * - full_screen_quality (视频全屏清晰度)
 *
 * Works independently without requiring area-limit unlock (`main_func`).
 * Adapted to Bilibili 8.91.1+ & 9.x (`PlayerSettingHelper` and PlayViewUnite).
 */
object VideoQualityHook {
    fun install() {
        val sym = DexFinder.symbols

        // 1a. Direct PlayerSettingHelper#getDefaultQuality / getSettingsQuality (Bilibili 9.x)
        "com.bilibili.playerbizcommon.utils.PlayerSettingHelper".findClassOrNull()?.let { helperCls ->
            listOf("getDefaultQuality", "getSettingsQuality").forEach { mName ->
                helperCls.findMethodOrNull(mName)?.let { method ->
                    HookEnv.hook(method, id = "video_quality_psh_$mName") { chain ->
                        val fullQn = HookEnv.config.fullScreenQualityInt
                        if (fullQn > 0) {
                            return@hook fullQn
                        }
                        chain.proceed()
                    }
                    HookEnv.logI("VideoQualityHook: hooked PlayerSettingHelper#$mName")
                }
            }
        }

        // 1b. DexKit-resolved PlayerSettingHelper helper method fallback
        DexFinder.loadMethod(sym.playerSettingHelperDefaultQnMethod)?.let { method ->
            HookEnv.hook(method, id = "video_quality_default_qn") { chain ->
                val fullQn = HookEnv.config.fullScreenQualityInt
                if (fullQn > 0) {
                    return@hook fullQn
                }
                chain.proceed()
            }
            HookEnv.logI("VideoQualityHook: hooked ${method.declaringClass.simpleName}#${method.name}")
        }

        // 2. AutoSupremumQuality (6-int ctor: loginHalf, loginFull, loginMobileFull, unloginHalf, unloginFull, unloginMobileFull)
        DexFinder.loadClass(sym.autoSupremumQualityClass)?.let { cls ->
            cls.declaredConstructors
                .firstOrNull { c -> c.parameterCount == 6 && c.parameterTypes.all { it == Int::class.javaPrimitiveType } }
                ?.let { ctor ->
                    HookEnv.hook(ctor, id = "video_quality_auto_supremum") { chain ->
                        val cfg = HookEnv.config
                        val halfQn = resolveHalfQn(cfg.halfScreenQualityInt, cfg.fullScreenQualityInt)
                        val fullQn = cfg.fullScreenQualityInt
                        if (halfQn == 0 && fullQn == 0) {
                            return@hook chain.proceed()
                        }
                        val args = chain.args.toTypedArray()
                        if (halfQn > 0) {
                            args[0] = halfQn
                            args[3] = halfQn
                            args[4] = halfQn
                            args[5] = halfQn
                        }
                        if (fullQn > 0) {
                            args[1] = fullQn
                            args[2] = fullQn
                        }
                        chain.proceed(args)
                    }
                }
        }

        // 3. QualityStrategyProvider#selectQuality(AutoSupremumQuality, isFullscreen, isVideoPortrait) (8.x)
        DexFinder.loadMethod(sym.qualityStrategyProviderMethod)?.let { method ->
            HookEnv.hook(method, id = "video_quality_strategy") { chain ->
                val cfg = HookEnv.config
                if (cfg.halfScreenQualityInt != 0 || cfg.fullScreenQualityInt != 0) {
                    val args = chain.args.toTypedArray()
                    if (args.size >= 3 && args[2] is Boolean) {
                        args[2] = true
                        return@hook chain.proceed(args)
                    }
                }
                chain.proceed()
            }
        }

        // 3b. Bilibili 9.x Theseus2 AutoQualityRanges(lowRatio: ClosedRange, highRatio: ClosedRange, ratioThreshold: Float)
        val hostClosedRangeCls = "kotlin.ranges.ClosedRange".findClassOrNull()
        DexFinder.loadClass(sym.autoQualityRangesClass)?.let { cls ->
            cls.declaredConstructors
                .firstOrNull { c ->
                    c.parameterCount == 3 &&
                        c.parameterTypes[2] == Float::class.javaPrimitiveType &&
                        (hostClosedRangeCls == null ||
                            (hostClosedRangeCls.isAssignableFrom(c.parameterTypes[0]) &&
                                hostClosedRangeCls.isAssignableFrom(c.parameterTypes[1])))
                }
                ?.let { ctor ->
                    HookEnv.hook(ctor, id = "video_quality_auto_ranges") { chain ->
                        val cfg = HookEnv.config
                        val halfQn = resolveHalfQn(cfg.halfScreenQualityInt, cfg.fullScreenQualityInt)
                        val fullQn = cfg.fullScreenQualityInt
                        if (halfQn == 0 && fullQn == 0) {
                            return@hook chain.proceed()
                        }
                        val args = chain.args.toTypedArray()
                        val sampleRange = args[0] ?: args[1]
                        val startObj = sampleRange?.callMethodOrNull("getStart")
                        val qnValueCls = startObj?.javaClass
                        if (qnValueCls != null) {
                            if (halfQn > 0) {
                                buildQnSingletonRange(qnValueCls, halfQn)?.let { args[0] = it }
                            }
                            if (fullQn > 0) {
                                buildQnSingletonRange(qnValueCls, fullQn)?.let { args[1] = it }
                            }
                        }
                        chain.proceed(args)
                    }
                    HookEnv.logI("VideoQualityHook: hooked 9.x AutoQualityRanges ctor (${cls.name})")
                }
        }

        // 3c. Bilibili 9.x AutoQualityRanges range resolver (prevent local ML prediction downgrading our locked qn)
        DexFinder.loadMethod(sym.qualityRangeResolveMethod)?.let { method ->
            HookEnv.hook(method, id = "video_quality_range_resolve") { chain ->
                val cfg = HookEnv.config
                val halfQn = resolveHalfQn(cfg.halfScreenQualityInt, cfg.fullScreenQualityInt)
                val fullQn = cfg.fullScreenQualityInt
                val res = chain.proceed()
                if ((halfQn == 0 && fullQn == 0) || res == null) return@hook res
                val startObj = res.callMethodOrNull("getStart") ?: return@hook res
                val endObj = res.callMethodOrNull("getEndInclusive") ?: return@hook res
                val startQn = extractQnInt(startObj)
                val endQn = extractQnInt(endObj)
                // If we locked start == targetQn (halfQn or fullQn) via AutoQualityRanges ctor,
                // keep endInclusive == start so ML prediction cannot downgrade it.
                if (startQn > 0 && (startQn == halfQn || startQn == fullQn) && endQn != startQn) {
                    buildQnSingletonRange(startObj.javaClass, startQn) ?: res
                } else {
                    res
                }
            }
            HookEnv.logI("VideoQualityHook: hooked 9.x qualityRangeResolveMethod (${method.declaringClass.name}#${method.name})")
        }

        // 4. Moss PlayViewUnite / PlayView request qn override (when qn is default/0 or half-screen initial request)
        MossInterceptor.register(object : MossHandler {
            override fun matchesRequest(reqClassName: String): Boolean {
                return reqClassName == "com.bapis.bilibili.app.playerunite.v1.PlayViewUniteReq" ||
                    reqClassName == "com.bapis.bilibili.app.playurl.v1.PlayViewReq" ||
                    reqClassName == "com.bapis.bilibili.pgc.gateway.player.v2.PlayViewReq"
            }

            override fun onBefore(req: Any): Boolean {
                val cfg = HookEnv.config
                val halfQn = resolveHalfQn(cfg.halfScreenQualityInt, cfg.fullScreenQualityInt)
                val fullQn = cfg.fullScreenQualityInt
                val targetQn = if (halfQn > 0) halfQn else fullQn
                if (targetQn <= 0) return false

                // Only override initial/auto requests (qn == 0 or default <= 64 when user hasn't forced another qn)
                val reqName = req.javaClass.name
                if (reqName == "com.bapis.bilibili.app.playerunite.v1.PlayViewUniteReq") {
                    val vod = req.callMethodOrNull("getVod") ?: return false
                    val curQn = (vod.callMethodOrNull("getQn") as? Number)?.toLong() ?: 0L
                    val preferCodec = (vod.callMethodOrNull("getForceHost") as? Number)?.toInt() ?: 0
                    if (curQn == 0L || (halfQn > 0 && curQn <= 64L && preferCodec == 0)) {
                        vod.callMethodOrNull("setQn", targetQn.toLong())
                    }
                } else {
                    val curQn = (req.callMethodOrNull("getQn") as? Number)?.toLong() ?: 0L
                    if (curQn == 0L || (halfQn > 0 && curQn <= 64L)) {
                        req.callMethodOrNull("setQn", targetQn.toLong())
                    }
                }
                return false
            }
        })
    }

    private fun resolveHalfQn(halfSetting: Int, fullSetting: Int): Int {
        return if (halfSetting == 1) fullSetting else halfSetting
    }

    private fun buildQnSingletonRange(qnValueCls: Class<*>, qn: Int): Any? = runCatching {
        val ctor = qnValueCls.getDeclaredConstructor(Int::class.javaPrimitiveType).apply {
            isAccessible = true
        }
        val qnObj = ctor.newInstance(qn)
        val rangesKt = "kotlin.ranges.RangesKt".findClassOrNull() ?: return null
        val rangeTo = rangesKt.getMethod("rangeTo", Comparable::class.java, Comparable::class.java)
        rangeTo.invoke(null, qnObj, qnObj)
    }.getOrNull()

    private fun extractQnInt(qnObj: Any): Int = runCatching {
        val f = qnObj.javaClass.declaredFields.firstOrNull { it.type == Int::class.javaPrimitiveType }
            ?: return -1
        f.isAccessible = true
        f.getInt(qnObj)
    }.getOrDefault(-1)
}
