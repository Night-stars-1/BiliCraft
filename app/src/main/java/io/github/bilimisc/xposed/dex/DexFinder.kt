package io.github.bilimisc.xposed.dex

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.xposed.util.HookEnv
import org.json.JSONArray
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.wrap.DexClass
import org.luckypray.dexkit.wrap.DexMethod
import java.io.File
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier

data class ResolvedSymbols(
    val hostVersionCode: Long = 0L,
    val hostLastUpdateTime: Long = 0L,
    val moduleVersionCode: Int = 0,
    val cacheGeneration: Int = 0,
    val schemaVersion: Int = SCHEMA_VERSION,
    // Core engines
    val mossServiceClass: String = "",
    val okHttpHttpUrlClass: String = "",
    val okHttpRequestClass: String = "",
    val okHttpResponseClass: String = "",
    val okHttpResponseBodyClass: String = "",
    val okHttpHeadersClass: String = "",
    val okHttpBufferClass: String = "",
    val okHttpMediaTypeGetMethod: String = "",
    val okHttpRealCallMethod: String = "",
    val okHttpBodyWrapperClasses: List<String> = emptyList(),
    val blRouteRequestClass: String = "",
    val blRouteBuilderClass: String = "",
    val abSourceClass: String = "",
    val configSourceClass: String = "",
    // Feature hooks
    val teenagersModeMethod: String = "",
    val descCopyMethods: List<String> = emptyList(),
    val commentCopyOldMethod: String = "",
    val commentCopyNewMethod: String = "",
    val comment3CopyMethod: String = "",
    val comment3DialogCopyMethod: String = "",
    val commentMoreMenuBindMethod: String = "",
    val conversationCopyMethod: String = "",
    val dynamicLongClickClasses: List<String> = emptyList(),
    val appendTrackingInfoMethod: String = "",
    val playerSettingHelperDefaultQnMethod: String = "",
    val autoSupremumQualityClass: String = "",
    val qualityStrategyProviderMethod: String = "",
    val playSpeedManagerImplCtor: String = "",
    val playerOnPreparedMethod: String = "",
    val tripleSpeedMethods: List<String> = emptyList(),
    val tripleSpeedUniteCtor: String = "",
    val playerGestureOnLongPressMethods: List<String> = emptyList(),
    val livePagerRecyclerViewClass: String = "",
    val liveKvConfigHelperClass: String = "",
    val commentImageBindMethod: String = "",
    val downloadThreadListenerClass: String = "",
    val downloadThreadViewHostClass: String = "",
    val reportDownloadThreadMethod: String = "",
    val pegasusParserMethod: String = "",
    val fastJsonClass: String = "",
    val updateCheckMethods: List<String> = emptyList(),
    val kntrShareClickResultClass: String = "",
    val rewardAdImplClasses: List<String> = emptyList(),
    val kntrHomeTabDataClass: String = "",
    // Bilibili 9.x AutoQualityRanges & Offline Download Concurrency
    val autoQualityRangesClass: String = "",
    val qualityRangeResolveMethod: String = "",
    val offlineMaxConcurrentGetMethod: String = "",
    val offlineMaxConcurrentSetMethod: String = "",
    val brandSplashBitmapMethod: String = "",
    // MainResourceManager tab converters & fallback default bottom tabs
    val mainTabBottomConvertMethod: String = "",
    val mainTabTopConvertMethod: String = "",
    val mainTabMenuConvertMethod: String = "",
    val defaultBottomTabsMethod: String = "",
    val pauseAdRequestMethod: String = "",
    val pauseAdEndPageMethod: String = "",
) {
    companion object {
        const val SCHEMA_VERSION = 9

        fun fromJson(raw: String): ResolvedSymbols? = runCatching {
            val jo = JSONObject(raw)
            fun str(k: String) = jo.optString(k, "")
            fun strList(k: String): List<String> {
                val arr = jo.optJSONArray(k) ?: return emptyList()
                return List(arr.length()) { arr.optString(it) }.filter { it.isNotEmpty() }
            }
            ResolvedSymbols(
                hostVersionCode = jo.optLong("hostVersionCode", 0L),
                hostLastUpdateTime = jo.optLong("hostLastUpdateTime", 0L),
                moduleVersionCode = jo.optInt("moduleVersionCode", 0),
                cacheGeneration = jo.optInt("cacheGeneration", 0),
                schemaVersion = jo.optInt("schemaVersion", 0),
                mossServiceClass = str("mossServiceClass"),
                okHttpHttpUrlClass = str("okHttpHttpUrlClass"),
                okHttpRequestClass = str("okHttpRequestClass"),
                okHttpResponseClass = str("okHttpResponseClass"),
                okHttpResponseBodyClass = str("okHttpResponseBodyClass"),
                okHttpHeadersClass = str("okHttpHeadersClass"),
                okHttpBufferClass = str("okHttpBufferClass"),
                okHttpMediaTypeGetMethod = str("okHttpMediaTypeGetMethod"),
                okHttpRealCallMethod = str("okHttpRealCallMethod"),
                okHttpBodyWrapperClasses = strList("okHttpBodyWrapperClasses"),
                blRouteRequestClass = str("blRouteRequestClass"),
                blRouteBuilderClass = str("blRouteBuilderClass"),
                abSourceClass = str("abSourceClass"),
                configSourceClass = str("configSourceClass"),
                teenagersModeMethod = str("teenagersModeMethod"),
                descCopyMethods = strList("descCopyMethods"),
                commentCopyOldMethod = str("commentCopyOldMethod"),
                commentCopyNewMethod = str("commentCopyNewMethod"),
                comment3CopyMethod = str("comment3CopyMethod"),
                comment3DialogCopyMethod = str("comment3DialogCopyMethod"),
                commentMoreMenuBindMethod = str("commentMoreMenuBindMethod"),
                conversationCopyMethod = str("conversationCopyMethod"),
                dynamicLongClickClasses = strList("dynamicLongClickClasses"),
                appendTrackingInfoMethod = str("appendTrackingInfoMethod"),
                playerSettingHelperDefaultQnMethod = str("playerSettingHelperDefaultQnMethod"),
                autoSupremumQualityClass = str("autoSupremumQualityClass"),
                qualityStrategyProviderMethod = str("qualityStrategyProviderMethod"),
                playSpeedManagerImplCtor = str("playSpeedManagerImplCtor"),
                playerOnPreparedMethod = str("playerOnPreparedMethod"),
                tripleSpeedMethods = strList("tripleSpeedMethods"),
                tripleSpeedUniteCtor = str("tripleSpeedUniteCtor"),
                playerGestureOnLongPressMethods = strList("playerGestureOnLongPressMethods"),
                livePagerRecyclerViewClass = str("livePagerRecyclerViewClass"),
                liveKvConfigHelperClass = str("liveKvConfigHelperClass"),
                commentImageBindMethod = str("commentImageBindMethod"),
                downloadThreadListenerClass = str("downloadThreadListenerClass"),
                downloadThreadViewHostClass = str("downloadThreadViewHostClass"),
                reportDownloadThreadMethod = str("reportDownloadThreadMethod"),
                pegasusParserMethod = str("pegasusParserMethod"),
                fastJsonClass = str("fastJsonClass"),
                updateCheckMethods = strList("updateCheckMethods"),
                kntrShareClickResultClass = str("kntrShareClickResultClass"),
                rewardAdImplClasses = strList("rewardAdImplClasses"),
                kntrHomeTabDataClass = str("kntrHomeTabDataClass"),
                autoQualityRangesClass = str("autoQualityRangesClass"),
                qualityRangeResolveMethod = str("qualityRangeResolveMethod"),
                offlineMaxConcurrentGetMethod = str("offlineMaxConcurrentGetMethod"),
                offlineMaxConcurrentSetMethod = str("offlineMaxConcurrentSetMethod"),
                brandSplashBitmapMethod = str("brandSplashBitmapMethod"),
                mainTabBottomConvertMethod = str("mainTabBottomConvertMethod"),
                mainTabTopConvertMethod = str("mainTabTopConvertMethod"),
                mainTabMenuConvertMethod = str("mainTabMenuConvertMethod"),
                defaultBottomTabsMethod = str("defaultBottomTabsMethod"),
                pauseAdRequestMethod = str("pauseAdRequestMethod"),
                pauseAdEndPageMethod = str("pauseAdEndPageMethod"),
            )
        }.getOrNull()
    }

    fun toJson(): String = JSONObject().apply {
        put("hostVersionCode", hostVersionCode)
        put("hostLastUpdateTime", hostLastUpdateTime)
        put("moduleVersionCode", moduleVersionCode)
        put("cacheGeneration", cacheGeneration)
        put("schemaVersion", schemaVersion)
        put("mossServiceClass", mossServiceClass)
        put("okHttpHttpUrlClass", okHttpHttpUrlClass)
        put("okHttpRequestClass", okHttpRequestClass)
        put("okHttpResponseClass", okHttpResponseClass)
        put("okHttpResponseBodyClass", okHttpResponseBodyClass)
        put("okHttpHeadersClass", okHttpHeadersClass)
        put("okHttpBufferClass", okHttpBufferClass)
        put("okHttpMediaTypeGetMethod", okHttpMediaTypeGetMethod)
        put("okHttpRealCallMethod", okHttpRealCallMethod)
        put("okHttpBodyWrapperClasses", JSONArray(okHttpBodyWrapperClasses))
        put("blRouteRequestClass", blRouteRequestClass)
        put("blRouteBuilderClass", blRouteBuilderClass)
        put("abSourceClass", abSourceClass)
        put("configSourceClass", configSourceClass)
        put("teenagersModeMethod", teenagersModeMethod)
        put("descCopyMethods", JSONArray(descCopyMethods))
        put("commentCopyOldMethod", commentCopyOldMethod)
        put("commentCopyNewMethod", commentCopyNewMethod)
        put("comment3CopyMethod", comment3CopyMethod)
        put("comment3DialogCopyMethod", comment3DialogCopyMethod)
        put("commentMoreMenuBindMethod", commentMoreMenuBindMethod)
        put("conversationCopyMethod", conversationCopyMethod)
        put("dynamicLongClickClasses", JSONArray(dynamicLongClickClasses))
        put("appendTrackingInfoMethod", appendTrackingInfoMethod)
        put("playerSettingHelperDefaultQnMethod", playerSettingHelperDefaultQnMethod)
        put("autoSupremumQualityClass", autoSupremumQualityClass)
        put("qualityStrategyProviderMethod", qualityStrategyProviderMethod)
        put("playSpeedManagerImplCtor", playSpeedManagerImplCtor)
        put("playerOnPreparedMethod", playerOnPreparedMethod)
        put("tripleSpeedMethods", JSONArray(tripleSpeedMethods))
        put("tripleSpeedUniteCtor", tripleSpeedUniteCtor)
        put("playerGestureOnLongPressMethods", JSONArray(playerGestureOnLongPressMethods))
        put("livePagerRecyclerViewClass", livePagerRecyclerViewClass)
        put("liveKvConfigHelperClass", liveKvConfigHelperClass)
        put("commentImageBindMethod", commentImageBindMethod)
        put("downloadThreadListenerClass", downloadThreadListenerClass)
        put("downloadThreadViewHostClass", downloadThreadViewHostClass)
        put("reportDownloadThreadMethod", reportDownloadThreadMethod)
        put("pegasusParserMethod", pegasusParserMethod)
        put("fastJsonClass", fastJsonClass)
        put("updateCheckMethods", JSONArray(updateCheckMethods))
        put("kntrShareClickResultClass", kntrShareClickResultClass)
        put("rewardAdImplClasses", JSONArray(rewardAdImplClasses))
        put("kntrHomeTabDataClass", kntrHomeTabDataClass)
        put("autoQualityRangesClass", autoQualityRangesClass)
        put("qualityRangeResolveMethod", qualityRangeResolveMethod)
        put("offlineMaxConcurrentGetMethod", offlineMaxConcurrentGetMethod)
        put("offlineMaxConcurrentSetMethod", offlineMaxConcurrentSetMethod)
        put("brandSplashBitmapMethod", brandSplashBitmapMethod)
        put("mainTabBottomConvertMethod", mainTabBottomConvertMethod)
        put("mainTabTopConvertMethod", mainTabTopConvertMethod)
        put("mainTabMenuConvertMethod", mainTabMenuConvertMethod)
        put("defaultBottomTabsMethod", defaultBottomTabsMethod)
        put("pauseAdRequestMethod", pauseAdRequestMethod)
        put("pauseAdEndPageMethod", pauseAdEndPageMethod)
    }.toString()
}

/**
 * Runtime DexKit 2.3.1 resolver with host-version-aware disk caching.
 */
object DexFinder {
    private const val CACHE_FILE_NAME = "bilimisc_dexkit_cache.json"

    @Volatile
    var symbols: ResolvedSymbols = ResolvedSymbols()
        private set

    @Volatile
    private var nativeLoaded: Boolean = false

    fun markNativeLoaded() {
        nativeLoaded = true
    }

    fun resolveOrLoadCache(context: Context, apkPath: String): ResolvedSymbols {
        val (versionCode, lastUpdateTime) = getHostPackageMeta(context)
        val generation = HookEnv.config.dexCacheGeneration
        val cacheFile = File(context.cacheDir, CACHE_FILE_NAME)

        if (cacheFile.isFile) {
            val cached = runCatching { ResolvedSymbols.fromJson(cacheFile.readText()) }.getOrNull()
            if (cached != null &&
                (cached.okHttpRealCallMethod.isNotEmpty() || cached.mossServiceClass.isNotEmpty()) &&
                cached.schemaVersion == ResolvedSymbols.SCHEMA_VERSION &&
                cached.hostVersionCode == versionCode &&
                cached.hostLastUpdateTime == lastUpdateTime &&
                cached.moduleVersionCode == BuildConfig.VERSION_CODE &&
                cached.cacheGeneration == generation
            ) {
                HookEnv.logI("Loaded DexKit cache (host=$versionCode, gen=$generation)")
                symbols = cached
                return cached
            }
        }

        HookEnv.logI("Scanning Bilibili APK with DexKit (host=$versionCode, gen=$generation)...")
        val start = System.currentTimeMillis()
        val resolved = scanApk(apkPath, versionCode, lastUpdateTime, generation)
        val elapsed = System.currentTimeMillis() - start
        HookEnv.logI("DexKit scan finished in ${elapsed}ms")
        symbols = resolved
        if (resolved.okHttpRealCallMethod.isNotEmpty() || resolved.mossServiceClass.isNotEmpty()) {
            runCatching { cacheFile.writeText(resolved.toJson()) }
        }
        return resolved
    }

    private fun getHostPackageMeta(context: Context): Pair<Long, Long> {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val vc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            vc to info.lastUpdateTime
        }.getOrDefault(0L to 0L)
    }

    private fun scanApk(
        apkPath: String,
        hostVersionCode: Long,
        hostLastUpdateTime: Long,
        cacheGeneration: Int,
    ): ResolvedSymbols {
        if (!nativeLoaded) {
            try {
                System.loadLibrary("dexkit")
                nativeLoaded = true
            } catch (t: Throwable) {
                HookEnv.logE("Failed to load libdexkit.so", t)
                return ResolvedSymbols(hostVersionCode, hostLastUpdateTime, BuildConfig.VERSION_CODE, cacheGeneration)
            }
        }

        return DexKitBridge.create(apkPath).use { bridge ->
            // 1. Moss gRPC service
            val mossServiceClass = runCatching {
                bridge.findMethod {
                    matcher {
                        usingStrings("moss.service", "MossService start to build engine.")
                    }
                }.firstOrNull()?.declaredClass?.descriptor.orEmpty()
            }.getOrDefault("")

            // 2. OkHttp core classes (prefer real okhttp3/okio packages; never match shaded Tencent SDK or IgHttp)
            val okHttpHttpUrlClass = findClassExactOrInPackage(
                bridge,
                exactName = "okhttp3.HttpUrl",
                pkgPrefix = "okhttp3",
                strings = listOf("Expected URL scheme 'http' or 'https' but no scheme was found"),
            ).ifEmpty {
                findClassExactOrInPackage(bridge, "okhttp3.HttpUrl", "okhttp3", listOf("Invalid URL host: "))
            }

            val okHttpRequestClass = findClassExactOrInPackage(
                bridge,
                exactName = "okhttp3.Request",
                pkgPrefix = "okhttp3",
                strings = listOf("Request{method="),
            )
            val okHttpResponseClass = findClassExactOrInPackage(
                bridge,
                exactName = "okhttp3.Response",
                pkgPrefix = "okhttp3",
                strings = listOf("Response{protocol="),
            )
            val okHttpResponseBodyClass = findClassExactOrInPackage(
                bridge,
                exactName = "okhttp3.ResponseBody",
                pkgPrefix = "okhttp3",
                strings = listOf("Cannot buffer entire body for content length: "),
            )
            val okHttpHeadersClass = findClassExactOrInPackage(
                bridge,
                exactName = "okhttp3.Headers",
                pkgPrefix = "okhttp3",
                strings = listOf("Expected alternating header names and values"),
            )
            val okHttpBufferClass = runCatching {
                bridge.getClassData("okio.Buffer")?.descriptor
                    ?: bridge.findClass {
                        searchPackages("okio")
                        matcher {
                            usingStrings("size == 0", "source == null")
                            methods {
                                add {
                                    returnType = "java.io.InputStream"
                                    paramCount = 0
                                }
                            }
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val okHttpMediaTypeGetMethod = runCatching {
                val mtCls = bridge.getClassData("okhttp3.MediaType")
                mtCls?.methods?.firstOrNull { m ->
                    Modifier.isStatic(m.modifiers) &&
                        m.paramTypeNames == listOf("java.lang.String") &&
                        (m.name == "get" || m.name == "parse")
                }?.descriptor ?: bridge.findMethod {
                    searchPackages("okhttp3")
                    matcher {
                        modifiers = Modifier.STATIC
                        paramTypes("java.lang.String")
                        usingStrings("No subtype found for: \"")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val okHttpRealCallMethod = runCatching {
                val respTypeName = okHttpResponseClass.toTypeNameOrNull()
                val reqTypeName = okHttpRequestClass.toTypeNameOrNull()
                if (respTypeName != null) {
                    // Strategy A: Class in okhttp3 implementing okhttp3.Call with non-execute ()Response method
                    val callCandidates = bridge.findClass {
                        searchPackages("okhttp3")
                        matcher {
                            interfaces { add("okhttp3.Call") }
                            if (reqTypeName != null) {
                                fields { add { type = reqTypeName } }
                            }
                        }
                    }
                    val fromCall = callCandidates.firstNotNullOfOrNull { cls ->
                        cls.methods.firstOrNull { m ->
                            !Modifier.isStatic(m.modifiers) &&
                                m.paramCount == 0 &&
                                m.returnTypeName == respTypeName &&
                                m.name != "execute"
                        } ?: cls.methods.firstOrNull { m ->
                            !Modifier.isStatic(m.modifiers) &&
                                m.paramCount == 0 &&
                                m.returnTypeName == respTypeName &&
                                m.name == "execute"
                        }
                    }?.descriptor
                    fromCall ?: bridge.findMethod {
                        searchPackages("okhttp3")
                        matcher {
                            paramCount = 0
                            returnType = respTypeName
                            usingStrings("Canceled")
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
                } else ""
            }.getOrDefault("")

            val okHttpBodyWrapperClasses = runCatching {
                val bodyTypeName = okHttpResponseBodyClass.toTypeNameOrNull()
                if (bodyTypeName != null) {
                    bridge.findClass {
                        matcher {
                            superClass = bodyTypeName
                            fields {
                                add { type = bodyTypeName }
                            }
                        }
                    }.map { it.descriptor }
                } else emptyList()
            }.getOrDefault(emptyList())

            // 3. BLRoute (8.91.1+ merged Builder into RouteRequest; keep fallback for pre-8.91)
            val blRouteRequestClass = findClassByStrings(bridge, listOf("RouteRequest(targetUri="))
            val blRouteBuilderClass = findClassByStrings(bridge, listOf("Builder(targetUri="))

            // 4. BLConfig AB & Config sources
            val abSourceClass = runCatching {
                bridge.findMethod {
                    matcher {
                        name = "<clinit>"
                        usingStrings("getMBean()Lcom/bilibili/lib/blconfig/internal/ABBean;")
                    }
                }.firstOrNull()?.declaredClass?.descriptor.orEmpty()
            }.getOrDefault("")

            val configSourceClass = runCatching {
                bridge.findMethod {
                    matcher {
                        name = "<clinit>"
                        usingStrings("AES/CBC/PKCS7Padding")
                        declaredClass {
                            interfaceCount(1..8)
                        }
                    }
                }.firstOrNull()?.declaredClass?.descriptor.orEmpty()
            }.getOrDefault("")

            // 5. Teenagers mode dialog
            val teenagersModeMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "boolean"
                        usingStrings(
                            "restrictedmode.teenagers_alert_api_config",
                            "teenagers_mode_show_dialog_interval",
                        )
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 6. Copy enhance & comment copy
            val descCopyMethods = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "void"
                        paramTypes("boolean", "java.lang.String")
                        usingStrings("clipboard", "text")
                    }
                }.map { it.descriptor }
            }.getOrDefault(emptyList())

            fun findCommentCopyListener(identityClass: String): String = runCatching {
                bridge.findMethod {
                    matcher {
                        name = "onLongClick"
                        returnType = "boolean"
                        paramTypes("android.view.View")
                        declaredClass {
                            interfaces { add("android.view.View\$OnLongClickListener") }
                            fieldCount(2)
                            fields {
                                add { type = identityClass }
                            }
                        }
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val commentCopyOldMethod = findCommentCopyListener("android.view.View")
            val commentCopyNewMethod = findCommentCopyListener(
                "com.bilibili.app.comm.comment2.phoenix.view.CommentMessageWidget",
            )
            val comment3CopyMethod = findCommentCopyListener(
                "com.bilibili.app.comment3.data.model.CommentItem",
            )

            val comment3DialogCopyMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "void"
                        paramTypes("com.bilibili.app.comment3.data.model.CommentItem\$MenuItem\$Action")
                        declaredClass {
                            fields {
                                add { type = "android.content.Context" }
                                add { type = "java.lang.String" }
                            }
                        }
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val commentMoreMenuBindMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        declaredClass = "com.bilibili.app.comment3.ui.widget.menu.CommentMoreMenuItemHolder"
                        paramTypes(
                            "kotlin.jvm.functions.Function1",
                            "com.bilibili.app.comment3.data.model.CommentItem\$MenuItem",
                            "android.view.View",
                        )
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val conversationCopyMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "void"
                        usingStrings("clipboard", "im.chat-group.msg.repost.click")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val dynamicLongClickClasses = runCatching {
                bridge.findClass {
                    searchPackages("com.bilibili.bplus.followinglist.module.item")
                    matcher {
                        interfaces { add("android.view.View\$OnLongClickListener") }
                    }
                }.map { it.descriptor }
            }.getOrDefault(emptyList())

            // 7. Share tracking info
            val appendTrackingInfoMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "java.lang.String"
                        paramTypes("java.lang.String")
                        usingStrings("share_source", "bbid")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 8. Video quality (8.91.1+ fingerprint + pre-8.91 fallback)
            val playerSettingHelperDefaultQnMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "int"
                        usingStrings("PlayerSettingHelper", "quality settings:")
                    }
                }.firstOrNull()?.descriptor
                    ?: bridge.findMethod {
                        matcher {
                            returnType = "int"
                            usingStrings("PlayerSettingHelper", "get free data failed")
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val autoSupremumQualityClass = runCatching {
                bridge.findClass {
                    matcher {
                        usingStrings("AutoSupremumQuality")
                        methods {
                            add {
                                name = "<init>"
                                paramTypes("int", "int", "int", "int", "int", "int")
                            }
                        }
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val qualityStrategyProviderMethod = runCatching {
                val asqType = autoSupremumQualityClass.toTypeNameOrNull()
                if (asqType != null) {
                    bridge.findMethod {
                        matcher {
                            paramTypes(asqType, "boolean", "boolean")
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
                } else ""
            }.getOrDefault("")

            // 9. Playback speed & Long press speed & Disable long press
            val playSpeedManagerImplCtor = runCatching {
                bridge.getClassData("com.bilibili.player.tangram.basic.PlaySpeedManagerImpl")
                    ?.methods?.firstOrNull { it.name == "<init>" && it.paramCount == 0 }?.descriptor
                    ?: bridge.findMethod {
                        searchPackages("com.bilibili.player", "tv.danmaku.biliplayer")
                        matcher {
                            name = "<init>"
                            paramCount = 0
                            usingNumbers(1.0f)
                            declaredClass {
                                superClass = "java.lang.Object"
                                interfaceCount(1)
                                methods {
                                    add {
                                        returnType = "float"
                                        paramCount = 0
                                    }
                                }
                            }
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val playerOnPreparedMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        usingStrings("PlayerCoreServiceV2", "[ijk][callback]player onPrepared")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val tripleSpeedMethods = runCatching {
                val callers = bridge.findMethod {
                    matcher {
                        returnType = "void"
                        paramCount = 0
                        usingStrings("player.player.gesture.speedup.player")
                    }
                }
                callers.mapNotNull { m ->
                    m.invokes.firstOrNull { inv ->
                        inv.declaredClassName == m.declaredClassName &&
                            inv.returnTypeName == "void" &&
                            inv.paramTypeNames == listOf("float")
                    }?.descriptor
                }.distinct()
            }.getOrDefault(emptyList())

            val tripleSpeedUniteCtor = runCatching {
                val uniteMethod = bridge.findMethod {
                    matcher {
                        returnType = "java.lang.Object"
                        paramTypes("java.lang.Object")
                        usingStrings("player.player.gesture.speedup.player")
                    }
                }.firstOrNull()
                uniteMethod?.declaredClass?.methods?.firstOrNull { m ->
                    m.name == "<init>" && m.paramCount == 4 && m.paramTypeNames.getOrNull(1) == "float"
                }?.descriptor.orEmpty()
            }.getOrDefault("")

            val playerGestureOnLongPressMethods = runCatching {
                bridge.findMethod {
                    matcher {
                        name = "onLongPress"
                        returnType = "void"
                        paramTypes("android.view.MotionEvent")
                        declaredClass {
                            superClass = "android.view.GestureDetector\$SimpleOnGestureListener"
                        }
                    }
                }.filter { m ->
                    val cls = m.declaredClassName
                    cls.contains("player", ignoreCase = true) ||
                        cls.contains("gesture", ignoreCase = true) ||
                        cls.startsWith("tv.danmaku.biliplayer") ||
                        cls.startsWith("com.bilibili.player")
                }.map { it.descriptor }
            }.getOrDefault(emptyList())

            // 10. Live room
            val livePagerRecyclerViewClass = runCatching {
                val pager = bridge.getClassData(
                    "com.bilibili.bililive.room.ui.roomv3.vertical.widget.LiveVerticalPagerView",
                )
                pager?.fields?.firstNotNullOfOrNull { f ->
                    val fc = bridge.getClassData(f.typeName)
                    if (fc?.superClass?.name == "androidx.recyclerview.widget.RecyclerView") fc.descriptor else null
                }.orEmpty()
            }.getOrDefault("")

            val liveKvConfigHelperClass = runCatching {
                bridge.findMethod {
                    matcher {
                        name = "getLocalValue"
                        paramTypes("java.lang.String")
                        returnType = "java.lang.String"
                    }
                }.firstOrNull { it.declaredClassName.contains("live", ignoreCase = true) }
                    ?.declaredClass?.descriptor.orEmpty()
            }.getOrDefault("")

            // 11. Comment image save
            val commentImageBindMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "void"
                        paramTypes("java.util.List", "int")
                        usingStrings("pic_scale")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 12. Download thread settings
            val downloadThreadViewHostClass = findClassByStrings(
                bridge,
                listOf("download_max_count"),
            ).ifEmpty {
                findClassByStrings(bridge, listOf("pref_key_download_max_count"))
            }

            val downloadThreadListenerClass = runCatching {
                val hostType = downloadThreadViewHostClass.toTypeNameOrNull()
                if (hostType != null) {
                    bridge.findClass {
                        matcher {
                            interfaces { add("android.view.View\$OnClickListener") }
                            fields {
                                add { type = hostType }
                                add { type = "android.widget.TextView" }
                            }
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
                } else ""
            }.getOrDefault("")

            val reportDownloadThreadMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        paramTypes("android.content.Context", "int")
                        returnType = "void"
                        usingStrings("download_max_count")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 13. Legacy Pegasus parser & FastJson (fallback when new Pegasus AB is off)
            val pegasusParserMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        usingStrings("small_cover_wh_ratio")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val fastJsonClass = runCatching {
                bridge.findClass {
                    matcher {
                        className("com.alibaba.fastjson.JSON", StringMatchType.Equals)
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 14. Update check helpers (exclude <clinit>)
            val updateCheckMethods = runCatching {
                bridge.findMethod {
                    matcher {
                        usingStrings("/x/v2/version/fawkes/upgrade")
                    }
                }.filter { it.name != "<clinit>" && it.name != "<init>" }
                    .map { it.descriptor }
            }.getOrDefault(emptyList())

            // 15. Bilibili 9.x Ktor ShareClickResult model (bypasses OkHttp via ktor-ignet)
            val kntrShareClickResultClass = findClassByStrings(
                bridge,
                listOf("ShareClickResult(count=", ", content=", ", link=", ", shareMode="),
            )

            // 16. Reward ad implementations (IRewardAd)
            val rewardAdImplClasses = runCatching {
                bridge.findClass {
                    matcher {
                        interfaces { add("com.bilibili.gripper.api.ad.reward.IRewardAd") }
                    }
                }.map { it.descriptor }
            }.getOrDefault(emptyList())

            // 17. Bilibili 9.x KMP HomeTabData model (topRight, topTab, bottomTab, topMore)
            val kntrHomeTabDataClass = findClassByStrings(
                bridge,
                listOf("HomeTabData(topRight=", ", topTab=", ", bottomTab="),
            )

            // 18. Bilibili 9.x Theseus2 AutoQualityRanges (half-screen lowRatio / full-screen highRatio)
            val autoQualityRangesClass = findClassByStrings(
                bridge,
                listOf("AutoQualityRanges(lowRatio=", ", highRatio="),
            )
            val qualityRangeResolveMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "kotlin.ranges.ClosedRange"
                        usingStrings("quality prediction failed: ", "AutoQualityRanges")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 19. Bilibili 9.x Offline KMP Download Concurrency (c_max_concurrent)
            val offlineMaxConcurrentGetMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "int"
                        paramCount = 0
                        usingStrings("c_max_concurrent")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")
            val offlineMaxConcurrentSetMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        paramCount = 3
                        usingStrings("c_max_concurrent")
                    }
                }.firstOrNull { m ->
                    m.paramTypeNames.firstOrNull() == "int"
                }?.descriptor.orEmpty()
            }.getOrDefault("")

            // 20. BrandSplash Bitmap loader (t9l#a(BrandShowInfo): Bitmap)
            val brandSplashBitmapMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        returnType = "android.graphics.Bitmap"
                        paramTypes("tv.danmaku.bili.ui.splash.brand.model.BrandShowInfo")
                        usingStrings("get getBitmap url")
                    }
                }.firstOrNull()?.descriptor
                    ?: bridge.findMethod {
                        matcher {
                            returnType = "android.graphics.Bitmap"
                            paramTypes("tv.danmaku.bili.ui.splash.brand.model.BrandShowInfo")
                            usingStrings("StartupOptimize")
                        }
                    }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // 21. MainResourceManager tab converters (bottom / top / top-right menu) & fallback defaults
            val mainTabBottomConvertMethod = runCatching {
                bridge.findMethod {
                    searchPackages("tv.danmaku.bili.ui.main2.resource")
                    matcher {
                        declaredClass = "tv.danmaku.bili.ui.main2.resource.MainResourceManager"
                        modifiers = Modifier.STATIC
                        returnType = "java.util.List"
                        paramTypes("int", "java.util.List")
                        usingStrings("bilibili://mall/home", "bilibili://following/home")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val mainTabTopConvertMethod = runCatching {
                bridge.findMethod {
                    searchPackages("tv.danmaku.bili.ui.main2.resource")
                    matcher {
                        declaredClass = "tv.danmaku.bili.ui.main2.resource.MainResourceManager"
                        modifiers = Modifier.STATIC
                        returnType = "java.util.List"
                        paramTypes("int", "java.util.List")
                        usingStrings("bilibili://pegasus/promo")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val mainTabMenuConvertMethod = runCatching {
                bridge.findMethod {
                    searchPackages("tv.danmaku.bili.ui.main2.resource")
                    matcher {
                        declaredClass = "tv.danmaku.bili.ui.main2.resource.MainResourceManager"
                        modifiers = Modifier.STATIC
                        returnType = "java.util.List"
                        paramTypes("int", "java.util.List")
                        usingStrings("bilibili://game_center/home")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            val defaultBottomTabsMethod = runCatching {
                bridge.findMethod {
                    searchPackages("tv.danmaku.bili.ui.main2.resource")
                    matcher {
                        modifiers = Modifier.STATIC
                        returnType = "java.util.List"
                        paramCount = 0
                        usingStrings("bilibili://main/home", "bilibili://user_center/mine", "bilibili://uper/center_plus")
                    }
                }.firstOrNull()?.descriptor.orEmpty()
            }.getOrDefault("")

            // Both VDPausedPage and Theseus2 share the KMP RPC and the optional end-page decoder.
            val pausePage = "kntr.app.ad.biz.videodetail.pausedpage"
            val viewUnite = "com.bapis.bilibili.app.viewunite.v1"
            val pauseAdRequestMethod = runCatching {
                bridge.findMethod {
                    matcher {
                        declaredClass = "$viewUnite.KViewMoss"
                        paramTypes("$viewUnite.KPlayPauseReq", "kotlin.coroutines.Continuation")
                        returnType = "java.lang.Object"
                    }
                }.singleOrNull { method ->
                    method.callers.any { it.declaredClassName.startsWith("$pausePage.") }
                }?.descriptor.orEmpty()
            }.onFailure { HookEnv.logW("Failed to resolve pause ad request", it) }.getOrDefault("")
            val pauseAdEndPageMethod = runCatching {
                bridge.findMethod {
                    searchPackages(pausePage)
                    matcher {
                        modifiers = Modifier.STATIC
                        paramTypes("byte[]")
                        returnType = "$pausePage.AdPausedPageData"
                        usingEqStrings("AdPausedPageApi")
                    }
                }.singleOrNull { method ->
                    method.callers.any { it.name == "decodeViewEndPagePausedPage" || it.name == "fromViewEndPage" }
                }?.descriptor.orEmpty()
            }.onFailure { HookEnv.logW("Failed to resolve pause ad decoder", it) }.getOrDefault("")

            ResolvedSymbols(
                hostVersionCode = hostVersionCode,
                hostLastUpdateTime = hostLastUpdateTime,
                moduleVersionCode = BuildConfig.VERSION_CODE,
                cacheGeneration = cacheGeneration,
                schemaVersion = ResolvedSymbols.SCHEMA_VERSION,
                mossServiceClass = mossServiceClass,
                okHttpHttpUrlClass = okHttpHttpUrlClass,
                okHttpRequestClass = okHttpRequestClass,
                okHttpResponseClass = okHttpResponseClass,
                okHttpResponseBodyClass = okHttpResponseBodyClass,
                okHttpHeadersClass = okHttpHeadersClass,
                okHttpBufferClass = okHttpBufferClass,
                okHttpMediaTypeGetMethod = okHttpMediaTypeGetMethod,
                okHttpRealCallMethod = okHttpRealCallMethod,
                okHttpBodyWrapperClasses = okHttpBodyWrapperClasses,
                blRouteRequestClass = blRouteRequestClass,
                blRouteBuilderClass = blRouteBuilderClass,
                abSourceClass = abSourceClass,
                configSourceClass = configSourceClass,
                teenagersModeMethod = teenagersModeMethod,
                descCopyMethods = descCopyMethods,
                commentCopyOldMethod = commentCopyOldMethod,
                commentCopyNewMethod = commentCopyNewMethod,
                comment3CopyMethod = comment3CopyMethod,
                comment3DialogCopyMethod = comment3DialogCopyMethod,
                commentMoreMenuBindMethod = commentMoreMenuBindMethod,
                conversationCopyMethod = conversationCopyMethod,
                dynamicLongClickClasses = dynamicLongClickClasses,
                appendTrackingInfoMethod = appendTrackingInfoMethod,
                playerSettingHelperDefaultQnMethod = playerSettingHelperDefaultQnMethod,
                autoSupremumQualityClass = autoSupremumQualityClass,
                qualityStrategyProviderMethod = qualityStrategyProviderMethod,
                playSpeedManagerImplCtor = playSpeedManagerImplCtor,
                playerOnPreparedMethod = playerOnPreparedMethod,
                tripleSpeedMethods = tripleSpeedMethods,
                tripleSpeedUniteCtor = tripleSpeedUniteCtor,
                playerGestureOnLongPressMethods = playerGestureOnLongPressMethods,
                livePagerRecyclerViewClass = livePagerRecyclerViewClass,
                liveKvConfigHelperClass = liveKvConfigHelperClass,
                commentImageBindMethod = commentImageBindMethod,
                downloadThreadListenerClass = downloadThreadListenerClass,
                downloadThreadViewHostClass = downloadThreadViewHostClass,
                reportDownloadThreadMethod = reportDownloadThreadMethod,
                pegasusParserMethod = pegasusParserMethod,
                fastJsonClass = fastJsonClass,
                updateCheckMethods = updateCheckMethods,
                kntrShareClickResultClass = kntrShareClickResultClass,
                rewardAdImplClasses = rewardAdImplClasses,
                kntrHomeTabDataClass = kntrHomeTabDataClass,
                autoQualityRangesClass = autoQualityRangesClass,
                qualityRangeResolveMethod = qualityRangeResolveMethod,
                offlineMaxConcurrentGetMethod = offlineMaxConcurrentGetMethod,
                offlineMaxConcurrentSetMethod = offlineMaxConcurrentSetMethod,
                brandSplashBitmapMethod = brandSplashBitmapMethod,
                mainTabBottomConvertMethod = mainTabBottomConvertMethod,
                mainTabTopConvertMethod = mainTabTopConvertMethod,
                mainTabMenuConvertMethod = mainTabMenuConvertMethod,
                defaultBottomTabsMethod = defaultBottomTabsMethod,
                pauseAdRequestMethod = pauseAdRequestMethod,
                pauseAdEndPageMethod = pauseAdEndPageMethod,
            )
        }
    }

    private fun findClassExactOrInPackage(
        bridge: DexKitBridge,
        exactName: String,
        pkgPrefix: String,
        strings: List<String>,
    ): String = runCatching {
        bridge.getClassData(exactName)?.descriptor
            ?: bridge.findClass {
                searchPackages(pkgPrefix)
                matcher { usingStrings(strings) }
            }.firstOrNull()?.descriptor
            ?: bridge.findClass {
                matcher { usingStrings(strings) }
            }.firstOrNull { cls ->
                val n = cls.name
                !n.startsWith("com.tencent.") && !n.startsWith("com.bilibili.lib.ighttp.")
            }?.descriptor.orEmpty()
    }.getOrDefault("")

    private fun findClassByStrings(bridge: DexKitBridge, strings: List<String>): String =
        runCatching {
            bridge.findClass {
                matcher {
                    usingStrings(strings)
                }
            }.firstOrNull()?.descriptor.orEmpty()
        }.getOrDefault("")

    private fun String.toTypeNameOrNull(): String? {
        if (isEmpty()) return null
        return runCatching { DexClass(this).typeName }.getOrNull()
    }

    fun loadClass(descriptor: String, cl: ClassLoader = HookEnv.hostClassLoader): Class<*>? {
        if (descriptor.isEmpty()) return null
        return runCatching { DexClass(descriptor).getInstance(cl) }.getOrNull()
    }

    fun loadMethod(descriptor: String, cl: ClassLoader = HookEnv.hostClassLoader): Method? {
        if (descriptor.isEmpty()) return null
        return runCatching { DexMethod(descriptor).getMethodInstance(cl) }.getOrNull()
    }

    fun loadConstructor(descriptor: String, cl: ClassLoader = HookEnv.hostClassLoader): Constructor<*>? {
        if (descriptor.isEmpty()) return null
        return runCatching { DexMethod(descriptor).getConstructorInstance(cl) }.getOrNull()
    }
}
