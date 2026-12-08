package io.github.bilimisc.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import io.github.bilimisc.App
import io.github.bilimisc.config.CustomSplashStorage
import io.github.bilimisc.config.HostConfigStore
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.xposed.util.HookEnv
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FrameworkStatus(
    val active: Boolean = false,
    val inHostMode: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
    val supportsRemotePrefs: Boolean = false,
    val scope: List<String> = emptyList(),
    val runningProcesses: List<String> = emptyList(),
    val hostProcessName: String = "",
    val configStorageLabel: String = "",
)

/**
 * Coordinates Miuix UI state across:
 * 1. Host-process mode (`hookbridge-activity`): directly manages host-private JSON config
 *    ([HostConfigStore]) for both LSPosed and Zygisk with zero-latency effect.
 * 2. Standalone app mode: reads libxposed API 102 XposedService status & local fallback.
 */
class MiscPrefsStore(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    val inHostMode: Boolean = HookEnv.isInHostProcess

    private val _config = MutableStateFlow(
        if (inHostMode) HostConfigStore.currentConfig() else MiscConfigState(),
    )
    val config: StateFlow<MiscConfigState> = _config.asStateFlow()

    private val _status = MutableStateFlow(FrameworkStatus(inHostMode = inHostMode))
    val status: StateFlow<FrameworkStatus> = _status.asStateFlow()

    private var currentPrefs: SharedPreferences? =
        if (inHostMode) null else App.getActivePreferences(context)
    private var currentService: XposedService? = null

    init {
        refreshFromService(if (inHostMode) null else App.xposedService.value)
    }

    fun refreshFromService(service: XposedService?) {
        if (inHostMode) {
            _config.value = HostConfigStore.reload()
            val pkg = HookEnv.hostPackageName.ifEmpty { context.packageName }
            val proc = HookEnv.hostProcessName.ifEmpty { pkg }
            val fwName = HookEnv.frameworkName.ifEmpty { if (HookEnv.isZygisk) "Zygisk" else "LSPosed" }
            val fwVer = HookEnv.frameworkVersion
            _status.value = FrameworkStatus(
                active = true,
                inHostMode = true,
                frameworkName = fwName,
                frameworkVersion = fwVer,
                apiVersion = HookEnv.frameworkApiVersion,
                supportsRemotePrefs = true,
                scope = listOf(pkg),
                runningProcesses = listOf(proc),
                hostProcessName = proc,
                configStorageLabel = "宿主私有 JSON",
            )
            return
        }

        currentService = service
        val prefs = App.getActivePreferences(context, service)
        currentPrefs = prefs
        _config.value = MiscConfigState.from(prefs)

        if (service == null) {
            _status.value = FrameworkStatus(
                active = false,
                inHostMode = false,
                configStorageLabel = "请在 B 站内管理",
            )
            return
        }

        val apiVer = runCatching { service.apiVersion }.getOrDefault(0)
        val targets = if (apiVer >= XposedService.API_102) {
            runCatching { service.runningTargets.map { it.processName } }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val props = runCatching { service.frameworkProperties }.getOrDefault(0L)
        _status.value = FrameworkStatus(
            active = true,
            inHostMode = false,
            frameworkName = runCatching { service.frameworkName }.getOrDefault("LSPosed"),
            frameworkVersion = runCatching { service.frameworkVersion }.getOrDefault(""),
            apiVersion = apiVer,
            supportsRemotePrefs = (props and XposedService.PROP_CAP_REMOTE) != 0L,
            scope = runCatching { service.scope }.getOrDefault(emptyList()),
            runningProcesses = targets,
            configStorageLabel = "宿主内管理 (推荐)",
        )
    }

    fun setBoolean(key: String, value: Boolean) {
        if (inHostMode) {
            _config.value = HostConfigStore.setBoolean(context, key, value)
            return
        }
        val prefs = currentPrefs ?: return
        prefs.edit().putBoolean(key, value).apply()
        mirrorToLocalIfRemote(prefs) { putBoolean(key, value) }
        _config.value = MiscConfigState.from(prefs)
    }

    fun setInt(key: String, value: Int) {
        if (inHostMode) {
            _config.value = HostConfigStore.setInt(context, key, value)
            return
        }
        val prefs = currentPrefs ?: return
        prefs.edit().putInt(key, value).apply()
        mirrorToLocalIfRemote(prefs) { putInt(key, value) }
        _config.value = MiscConfigState.from(prefs)
    }

    fun setString(key: String, value: String) {
        if (inHostMode) {
            _config.value = HostConfigStore.setString(context, key, value)
            return
        }
        val prefs = currentPrefs ?: return
        prefs.edit().putString(key, value).apply()
        mirrorToLocalIfRemote(prefs) { putString(key, value) }
        _config.value = MiscConfigState.from(prefs)
    }

    fun rebuildDexCache(): Int {
        val nextGen = _config.value.dexCacheGeneration + 1
        setInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, nextGen)
        return nextGen
    }

    fun saveCustomSplashImage(uri: Uri, onComplete: (Result<String>) -> Unit) {
        Thread {
            val res = CustomSplashStorage.saveFromUri(context, uri).map {
                CustomSplashStorage.imageInfoSummary(context) ?: "已保存"
            }
            mainHandler.post {
                if (res.isSuccess) {
                    val nextVer = _config.value.customSplashVersion + 1
                    setInt(MiscPrefs.KEY_CUSTOM_SPLASH_VERSION, nextVer)
                    setBoolean(MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED, true)
                }
                onComplete(res)
            }
        }.start()
    }

    fun resetAllSettings() {
        CustomSplashStorage.clear(context)
        val cur = _config.value
        val keepUiStyle = cur.uiStyle
        val keepTheme = cur.themeMode
        val keepKeyColor = cur.themeKeyColor
        val keepColorSpec = cur.themeColorSpec
        val keepPaletteStyle = cur.themePaletteStyle
        val keepGen = cur.dexCacheGeneration
        if (inHostMode) {
            _config.value = HostConfigStore.resetAll(
                context,
                keepUiStyle,
                keepTheme,
                keepKeyColor,
                keepColorSpec,
                keepPaletteStyle,
                keepGen,
            )
            return
        }
        val prefs = currentPrefs ?: return
        prefs.edit().clear()
            .putBoolean(MiscPrefs.KEY_FIX_SPACE, true)
            .putInt(MiscPrefs.KEY_UI_STYLE, keepUiStyle)
            .putInt(MiscPrefs.KEY_THEME_MODE, keepTheme)
            .putInt(MiscPrefs.KEY_THEME_KEY_COLOR, keepKeyColor)
            .putInt(MiscPrefs.KEY_THEME_COLOR_SPEC, keepColorSpec)
            .putInt(MiscPrefs.KEY_THEME_PALETTE_STYLE, keepPaletteStyle)
            .putInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, keepGen)
            .apply()
        mirrorToLocalIfRemote(prefs) {
            clear()
            putBoolean(MiscPrefs.KEY_FIX_SPACE, true)
            putInt(MiscPrefs.KEY_UI_STYLE, keepUiStyle)
            putInt(MiscPrefs.KEY_THEME_MODE, keepTheme)
            putInt(MiscPrefs.KEY_THEME_KEY_COLOR, keepKeyColor)
            putInt(MiscPrefs.KEY_THEME_COLOR_SPEC, keepColorSpec)
            putInt(MiscPrefs.KEY_THEME_PALETTE_STYLE, keepPaletteStyle)
            putInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, keepGen)
        }
        _config.value = MiscConfigState.from(prefs)
    }

    fun launchBilibiliApp(onMessage: (String) -> Unit) {
        val installedPkg = MiscPrefs.TARGET_PACKAGES.firstOrNull { isPackageInstalled(it) }
        if (installedPkg == null) {
            onMessage("未检测到已安装的哔哩哔哩客户端")
            return
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(installedPkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntent == null) {
            onMessage("无法获取哔哩哔哩启动入口")
            return
        }
        runCatching {
            context.startActivity(launchIntent)
        }.onFailure { err ->
            onMessage("无法打开哔哩哔哩：${err.message}")
        }
    }

    fun requestBilibiliScope(onMessage: (String) -> Unit) {
        val service = currentService
        if (service == null) {
            onMessage("模块尚未激活，请先在 LSPosed 中启用")
            return
        }
        val installed = MiscPrefs.TARGET_PACKAGES.filter { isPackageInstalled(it) }
            .ifEmpty { listOf("tv.danmaku.bili") }
        runCatching {
            service.requestScope(
                installed,
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: List<String>) {
                        mainHandler.post {
                            refreshFromService(service)
                            onMessage("已授权作用域：${approved.joinToString()}")
                        }
                    }

                    override fun onScopeRequestFailed(message: String) {
                        mainHandler.post { onMessage("申请作用域失败：$message") }
                    }
                },
            )
        }.onFailure {
            onMessage("申请作用域异常：${it.message}")
        }
    }

    fun hotReloadTargets(onMessage: (String) -> Unit) {
        val service = currentService
        if (service == null) {
            onMessage("模块尚未激活")
            return
        }
        if (service.apiVersion < XposedService.API_102) {
            onMessage("当前框架 API ${service.apiVersion} 不支持 API 102 热重载")
            return
        }
        val targets = runCatching { service.runningTargets }.getOrDefault(emptyList())
        if (targets.isEmpty()) {
            onMessage("当前没有正在运行的目标哔哩哔哩进程")
            return
        }
        targets.forEach { target ->
            runCatching {
                service.hotReloadModule(target, null) { proc, result ->
                    mainHandler.post {
                        refreshFromService(service)
                        onMessage("热重载 ${proc.processName}：${result.status}")
                    }
                }
            }.onFailure {
                onMessage("热重载请求失败：${it.message}")
            }
        }
    }

    fun openCustomBilibiliLink(rawLink: String, onMessage: (String) -> Unit) {
        val link = rawLink.trim()
        if (!link.startsWith("bilibili://")) {
            onMessage("仅支持 bilibili:// 开头的自定义链接")
            return
        }
        setString(MiscPrefs.KEY_CUSTOM_LINK, link)
        val uri = runCatching { Uri.parse(link) }.getOrNull()
        if (uri == null) {
            onMessage("链接格式无效")
            return
        }
        val installedPkg = if (inHostMode) {
            HookEnv.hostPackageName.ifEmpty { context.packageName }
        } else {
            MiscPrefs.TARGET_PACKAGES.firstOrNull { isPackageInstalled(it) }
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (installedPkg != null) setPackage(installedPkg)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { err ->
                onMessage("无法打开链接，请确认已安装哔哩哔哩：${err.message}")
            }
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private inline fun mirrorToLocalIfRemote(
        activePrefs: SharedPreferences,
        block: SharedPreferences.Editor.() -> Unit,
    ) {
        val local = context.getSharedPreferences(MiscPrefs.PREFS_GROUP, Context.MODE_PRIVATE)
        if (local !== activePrefs) {
            local.edit().apply(block).apply()
        }
    }
}
