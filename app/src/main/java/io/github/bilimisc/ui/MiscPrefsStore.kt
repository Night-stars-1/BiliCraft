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
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FrameworkStatus(
    val active: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
    val supportsRemotePrefs: Boolean = false,
    val scope: List<String> = emptyList(),
    val runningProcesses: List<String> = emptyList(),
)

/**
 * Coordinates Miuix UI state with libxposed API 102 XposedService & RemotePreferences.
 */
class MiscPrefsStore(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _config = MutableStateFlow(MiscConfigState())
    val config: StateFlow<MiscConfigState> = _config.asStateFlow()

    private val _status = MutableStateFlow(FrameworkStatus())
    val status: StateFlow<FrameworkStatus> = _status.asStateFlow()

    private var currentPrefs: SharedPreferences = App.getActivePreferences(context)
    private var currentService: XposedService? = null

    init {
        refreshFromService(App.xposedService.value)
    }

    fun refreshFromService(service: XposedService?) {
        currentService = service
        currentPrefs = App.getActivePreferences(context, service)
        _config.value = MiscConfigState.from(currentPrefs)

        if (service == null) {
            _status.value = FrameworkStatus(active = false)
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
            frameworkName = runCatching { service.frameworkName }.getOrDefault("LSPosed"),
            frameworkVersion = runCatching { service.frameworkVersion }.getOrDefault(""),
            apiVersion = apiVer,
            supportsRemotePrefs = (props and XposedService.PROP_CAP_REMOTE) != 0L,
            scope = runCatching { service.scope }.getOrDefault(emptyList()),
            runningProcesses = targets,
        )
    }

    fun setBoolean(key: String, value: Boolean) {
        currentPrefs.edit().putBoolean(key, value).apply()
        mirrorToLocalIfRemote { putBoolean(key, value) }
        _config.value = MiscConfigState.from(currentPrefs)
    }

    fun setInt(key: String, value: Int) {
        currentPrefs.edit().putInt(key, value).apply()
        mirrorToLocalIfRemote { putInt(key, value) }
        _config.value = MiscConfigState.from(currentPrefs)
    }

    fun setString(key: String, value: String) {
        currentPrefs.edit().putString(key, value).apply()
        mirrorToLocalIfRemote { putString(key, value) }
        _config.value = MiscConfigState.from(currentPrefs)
    }

    fun rebuildDexCache(): Int {
        val nextGen = _config.value.dexCacheGeneration + 1
        setInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, nextGen)
        return nextGen
    }

    fun resetAllSettings() {
        val keepTheme = _config.value.themeMode
        val keepGen = _config.value.dexCacheGeneration
        currentPrefs.edit().clear()
            .putBoolean(MiscPrefs.KEY_FIX_SPACE, true)
            .putInt(MiscPrefs.KEY_THEME_MODE, keepTheme)
            .putInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, keepGen)
            .apply()
        mirrorToLocalIfRemote {
            clear()
            putBoolean(MiscPrefs.KEY_FIX_SPACE, true)
            putInt(MiscPrefs.KEY_THEME_MODE, keepTheme)
            putInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, keepGen)
        }
        _config.value = MiscConfigState.from(currentPrefs)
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
        val installedPkg = MiscPrefs.TARGET_PACKAGES.firstOrNull { isPackageInstalled(it) }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (installedPkg != null) setPackage(installedPkg)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            // Retry without explicit package name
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

    private inline fun mirrorToLocalIfRemote(block: SharedPreferences.Editor.() -> Unit) {
        val local = context.getSharedPreferences(MiscPrefs.PREFS_GROUP, Context.MODE_PRIVATE)
        if (local !== currentPrefs) {
            local.edit().apply(block).apply()
        }
    }
}
