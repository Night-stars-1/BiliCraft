package io.github.bilimisc.xposed.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.bilimisc.ui.MainActivity
import io.github.bilimisc.xposed.BiliHooks
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.nightstars1.hookbridge.activity.ModuleActivities

/**
 * Intercepts Bilibili BLRoute URIs (adapted for Bilibili 8.91.1+ where RouteRequest$Builder
 * merged into RouteRequest, while retaining pre-8.91 Builder fallback).
 *
 * Powers:
 * - replace_story_video (story -> video, strip -Arouter=story / -Atype=story)
 * - half_screen_quality / full_screen_quality / default_speed (strip player_preload)
 * - live_quality (strip cached playurl / current_quality on live.bilibili.com URLs)
 */
object BLRouteInterceptor {
    const val MODULE_SETTINGS_URI = "bilibili://bilimisc/settings"
    private const val MODULE_PACKAGE = "io.github.bilimisc"
    private const val MODULE_MAIN_ACTIVITY = "io.github.bilimisc.ui.MainActivity"

    private const val STORY_ROUTER_QUERY = "&-Arouter=story"
    private const val STORY_TYPE_QUERY = "&-Atype=story"
    private val playerPreloadRegex = Regex("&?player_preload=[^&]*")

    fun install() {
        installModuleSettingsRouteHook()

        val targetClasses = listOfNotNull(
            DexFinder.loadClass(DexFinder.symbols.blRouteRequestClass),
            DexFinder.loadClass(DexFinder.symbols.blRouteBuilderClass),
        ).distinct()

        if (targetClasses.isEmpty()) {
            HookEnv.logW("BLRoute classes not resolved; BLRouteInterceptor skipped")
            return
        }

        var hookedCount = 0
        targetClasses.forEach { clazz ->
            clazz.declaredConstructors
                .filter { it.parameterCount >= 1 && it.parameterTypes[0] == Uri::class.java }
                .forEachIndexed { idx, ctor ->
                    HookEnv.hook(ctor, id = "blroute_${clazz.simpleName}_$idx") { chain ->
                        val args = chain.args.toTypedArray()
                        val uri = args.getOrNull(0) as? Uri
                        if (uri != null) {
                            val rewritten = interceptUri(uri)
                            if (rewritten != uri) {
                                args[0] = rewritten
                                return@hook chain.proceed(args)
                            }
                        }
                        chain.proceed()
                    }
                    hookedCount++
                }
        }
        HookEnv.logI("BLRouteInterceptor installed ($hookedCount constructors)")
    }

    private fun installModuleSettingsRouteHook() {
        val blRouterCls = "com.bilibili.lib.blrouter.BLRouter".findClassOrNull() ?: return
        val routeResponseCls = "com.bilibili.lib.blrouter.RouteResponse".findClassOrNull()
        val routeCodeCls = "com.bilibili.lib.blrouter.RouteResponse\$Code".findClassOrNull()
        val routeRequestCls = "com.bilibili.lib.blrouter.RouteRequest".findClassOrNull()
        val successCode = routeCodeCls?.enumConstants?.firstOrNull {
            val n = it.toString().uppercase()
            n.contains("SUCC") || n == "OK"
        } ?: routeCodeCls?.enumConstants?.firstOrNull()
        val respCtor = if (routeResponseCls != null && routeCodeCls != null && routeRequestCls != null) {
            runCatching { routeResponseCls.getDeclaredConstructor(routeCodeCls, routeRequestCls) }.getOrNull()
                ?.apply { isAccessible = true }
        } else null

        var hooked = 0
        blRouterCls.declaredMethods
            .filter { it.name == "routeTo" && it.parameterCount >= 2 }
            .forEachIndexed { idx, method ->
                HookEnv.hook(method, id = "blrouter_module_settings_$idx") { chain ->
                    val req = chain.args.getOrNull(0)
                    val targetUri = req?.callMethodOrNull("getTargetUri") as? Uri
                    if (targetUri != null &&
                        targetUri.scheme == "bilibili" &&
                        targetUri.authority == "bilimisc"
                    ) {
                        val hostArg = chain.args.getOrNull(1)
                        val ctx = (hostArg as? Context)
                            ?: (hostArg?.callMethodOrNull("getContext") as? Context)
                            ?: (hostArg?.callMethodOrNull("getActivity") as? Context)
                            ?: HookEnv.getTopActivity()
                            ?: HookEnv.hostContext
                        launchModuleSettings(ctx)
                        if (respCtor != null && successCode != null) {
                            return@hook runCatching { respCtor.newInstance(successCode, req) }.getOrNull()
                        }
                        return@hook null
                    }
                    chain.proceed()
                }
                hooked++
            }
        if (hooked > 0) {
            HookEnv.logI("BLRouteInterceptor: hooked BLRouter#routeTo ($hooked overloads) for module settings")
        }
    }

    private fun launchModuleSettings(context: Context?) {
        val ctx = context ?: HookEnv.getTopActivity() ?: HookEnv.hostContext ?: return
        // Primary: launch BiliCraft settings directly inside the host Bilibili process via hookbridge-activity.
        val hostLaunched = runCatching {
            BiliHooks.ensureModuleActivitiesRegistered(ctx)
            ModuleActivities.installInstrumentation()
            val intent = Intent(ctx, MainActivity::class.java).apply {
                if (ctx !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            ctx.startActivity(intent)
            HookEnv.logI("Launched BiliCraft settings in-host via hookbridge-activity")
            true
        }.onFailure {
            HookEnv.logW("In-host ModuleActivity launch failed, falling back to standalone app", it)
        }.getOrDefault(false)

        if (!hostLaunched) {
            runCatching {
                val intent = Intent().apply {
                    setClassName(MODULE_PACKAGE, MODULE_MAIN_ACTIVITY)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
                HookEnv.logI("Launched standalone BiliCraft settings fallback")
            }.onFailure {
                HookEnv.logE("Failed to launch BiliCraft settings", it)
            }
        }
    }

    fun interceptUri(uri: Uri): Uri {
        val cfg = HookEnv.config
        val scheme = uri.scheme.orEmpty()
        val url = uri.toString()
        val needRemovePreload = cfg.halfScreenQualityInt != 0 ||
            cfg.fullScreenQualityInt != 0 ||
            cfg.defaultSpeedPercent != 100

        if (scheme == "bilibili") {
            val authority = uri.encodedAuthority
            if (authority == "story" || authority == "video") {
                val builder = uri.buildUpon()
                var changed = false
                if (authority == "story" && cfg.replaceStoryVideo) {
                    builder.authority("video")
                    changed = true
                }
                val oldQuery = uri.encodedQuery
                if (!oldQuery.isNullOrEmpty()) {
                    var newQuery = oldQuery
                    if (cfg.replaceStoryVideo) {
                        newQuery = newQuery
                            .replace(STORY_ROUTER_QUERY, "")
                            .replace(STORY_TYPE_QUERY, "")
                            .replace("-Arouter=story&", "")
                            .replace("-Atype=story&", "")
                    }
                    if (needRemovePreload) {
                        newQuery = newQuery.replace(playerPreloadRegex, "").trimStart('&')
                    }
                    if (newQuery != oldQuery) {
                        builder.encodedQuery(newQuery)
                        changed = true
                    }
                }
                if (changed) {
                    val result = builder.build()
                    HookEnv.logD("BLRoute rewritten: $uri -> $result")
                    return result
                }
            } else if (needRemovePreload &&
                url.startsWith("bilibili://music/playlist/playpage") &&
                url != "bilibili://music/playlist/playpage/0"
            ) {
                val oldQuery = uri.encodedQuery.orEmpty()
                val newQuery = oldQuery.replace(playerPreloadRegex, "").trimStart('&')
                if (newQuery != oldQuery) {
                    return uri.buildUpon().encodedQuery(newQuery).build()
                }
            }
        } else if (scheme.startsWith("http")) {
            if (needRemovePreload && url.contains("www.bilibili.com/bangumi/play")) {
                val cleaned = url.replace(playerPreloadRegex, "")
                if (cleaned != url) return Uri.parse(cleaned)
            } else if (cfg.replaceStoryVideo && url.contains("www.bilibili.com/video")) {
                val cleaned = url.replace(STORY_ROUTER_QUERY, "").replace(STORY_TYPE_QUERY, "")
                if (cleaned != url) return Uri.parse(cleaned)
            } else if (cfg.liveQualityInt != 0 && url.contains("live.bilibili.com")) {
                val lastSeg = uri.pathSegments.singleOrNull()
                if (!lastSeg.isNullOrEmpty() && lastSeg.all { it.isDigit() }) {
                    val builder = uri.buildUpon().clearQuery()
                    for (name in uri.queryParameterNames) {
                        if (name != "current_quality" &&
                            !name.contains("current_qn") &&
                            !name.contains("playurl")
                        ) {
                            builder.appendQueryParameter(name, uri.getQueryParameter(name))
                        }
                    }
                    builder.appendQueryParameter("no_playurl", "1")
                    return builder.build()
                }
            }
        }
        return uri
    }
}
