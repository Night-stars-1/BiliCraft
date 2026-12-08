package io.github.bilimisc.xposed

import android.app.Application
import android.os.Bundle
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.xposed.util.HookEnv
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.github.nightstars1.hookbridge.XposedHookBridge

/**
 * LSPosed (libxposed API 101/102) entry point backed by HookBridge.
 *
 * Keeps native API 102 hot-reload support while delegating all hook logic to [BiliHooks].
 */
class BiliMiscModule : XposedModule() {

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        bindXposedBackend(param.processName)
        HookEnv.logI(
            "BiliMisc v${BuildConfig.VERSION_NAME} loaded via LSPosed in ${param.processName} " +
                "($frameworkName $frameworkVersion, API $apiVersion)",
        )
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (!param.isFirstPackage) return
        bindXposedBackend(HookEnv.hostProcessName)
        BiliHooks.onPackageReady(
            packageName = param.packageName,
            classLoader = param.classLoader,
            hostApkPath = param.applicationInfo.sourceDir.orEmpty(),
            processName = HookEnv.hostProcessName,
            remotePrefsProvider = {
                runCatching { getRemotePreferences(MiscPrefs.PREFS_GROUP) }.getOrNull()
            },
        )
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        HookEnv.logI("Preparing BiliMisc for API 102 hot reload...")
        val state = Bundle().apply {
            putString("pkg", HookEnv.hostPackageName)
            putString("proc", HookEnv.hostProcessName)
            putString("apk", HookEnv.hostApkPath)
        }
        param.setSavedInstanceState(state)
        BiliHooks.onHotReloadReset()
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        bindXposedBackend(param.processName)
        HookEnv.logI(
            "BiliMisc hot reloaded in ${param.processName}, retiring ${param.oldHookHandles.size} old hooks",
        )
        param.oldHookHandles.forEach { runCatching { it.unhook() } }

        val state = param.savedInstanceState as? Bundle
        val pkg = state?.getString("pkg").orEmpty()
        val apk = state?.getString("apk").orEmpty()
        if (pkg.isEmpty() || apk.isEmpty()) return

        HookEnv.hostPackageName = pkg
        HookEnv.hostApkPath = apk

        val app = currentApplicationOrNull() ?: return
        BiliHooks.onHotReloaded(app, param.processName)
    }

    private fun bindXposedBackend(processName: String) {
        XposedHookBridge.attach(this)
        HookEnv.frameworkName = runCatching { frameworkName }.getOrDefault("LSPosed")
        HookEnv.frameworkVersion = runCatching { frameworkVersion }.getOrDefault("")
        HookEnv.frameworkApiVersion = runCatching { apiVersion }.getOrDefault(102)
        if (processName.isNotEmpty()) {
            HookEnv.hostProcessName = processName
        }
        runCatching { moduleApplicationInfo.sourceDir }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { HookEnv.moduleApkPath = it }

        HookEnv.externalLogger = { priority, tag, msg, tr ->
            if (tr != null) log(priority, tag, msg, tr) else log(priority, tag, msg)
        }
        HookEnv.originInvoker = { method, thisObject, args ->
            getInvoker(method)
                .setType(XposedInterface.Invoker.Type.ORIGIN)
                .invoke(thisObject, *args)
        }
    }

    private fun currentApplicationOrNull(): Application? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        at.getDeclaredMethod("currentApplication").invoke(null) as? Application
    }.getOrNull()
}
