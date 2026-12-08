package io.github.bilimisc.xposed

import android.os.Build
import android.os.Process
import android.util.Log
import com.v7878.r8.annotations.DoNotObfuscate
import com.v7878.r8.annotations.DoNotObfuscateType
import com.v7878.r8.annotations.DoNotShrink
import com.v7878.r8.annotations.DoNotShrinkType
import com.v7878.zygisk.ZygoteLoader
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.nightstars1.hookbridge.HookBridge
import java.io.File

/**
 * Zygisk (ZygoteLoader + AndroidVMTools) entry point backed by HookBridge.
 *
 * Both `premain()` and `main()` are invoked by ZygoteLoader generated code and must stay intact.
 */
@DoNotShrinkType
@DoNotObfuscateType
object ZygiskEntry {

    @JvmStatic
    @DoNotShrink
    @DoNotObfuscate
    fun premain() {
        val moduleDir = runCatching { ZygoteLoader.getModuleDir().orEmpty() }.getOrDefault("")
        HookEnv.zygiskModuleDir = moduleDir
        if (moduleDir.isNotEmpty()) {
            preloadNativeLibrary(moduleDir, "libdexkit.so") {
                DexFinder.markNativeLoaded()
            }
            preloadNativeLibrary(moduleDir, "libandroidx.graphics.path.so")
        }
    }

    @JvmStatic
    @DoNotShrink
    @DoNotObfuscate
    fun main() {
        HookEnv.frameworkName = "Zygisk"
        HookEnv.frameworkVersion = "HookBridge"
        HookEnv.frameworkApiVersion = 0
        val procName = runCatching { ZygoteLoader.getProcessName().orEmpty() }.getOrDefault("")
        if (procName.isNotEmpty()) {
            HookEnv.hostProcessName = procName
        }
        HookBridge.installZygisk { packageName, classLoader ->
            BiliHooks.onPackageReady(
                packageName = packageName,
                classLoader = classLoader,
                processName = procName,
            )
        }
    }

    private fun preloadNativeLibrary(
        moduleDir: String,
        libFileName: String,
        onLoaded: (() -> Unit)? = null,
    ) {
        val abis = if (Process.is64Bit()) {
            Build.SUPPORTED_64_BIT_ABIS
        } else {
            Build.SUPPORTED_32_BIT_ABIS
        }
        for (abi in abis) {
            val soFile = File(File(File(moduleDir, "lib"), abi), libFileName)
            if (soFile.isFile) {
                runCatching {
                    System.load(soFile.absolutePath)
                    onLoaded?.invoke()
                    Log.i(HookEnv.TAG, "Preloaded $libFileName from ${soFile.absolutePath}")
                }.onFailure {
                    Log.e(HookEnv.TAG, "Failed to preload ${soFile.absolutePath}", it)
                }
                return
            }
        }
    }
}
