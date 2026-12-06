package io.github.bilimisc

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import io.github.bilimisc.config.MiscPrefs
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class App : Application(), XposedServiceHelper.OnServiceListener {

    override fun onCreate() {
        super.onCreate()
        instance = this
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        _xposedService.value = service
        // Sync any local preferences written before activation if remote prefs are still empty.
        runCatching {
            if ((service.frameworkProperties and XposedService.PROP_CAP_REMOTE) != 0L) {
                val remote = service.getRemotePreferences(MiscPrefs.PREFS_GROUP)
                if (remote.all.isEmpty()) {
                    val local = getSharedPreferences(MiscPrefs.PREFS_GROUP, Context.MODE_PRIVATE)
                    if (local.all.isNotEmpty()) {
                        copyPrefs(local, remote)
                    }
                }
            }
        }
    }

    override fun onServiceDied(service: XposedService) {
        if (_xposedService.value === service) {
            _xposedService.value = null
        }
    }

    companion object {
        lateinit var instance: App
            private set

        private val _xposedService = MutableStateFlow<XposedService?>(null)
        val xposedService: StateFlow<XposedService?> = _xposedService.asStateFlow()

        fun getActivePreferences(context: Context, service: XposedService? = _xposedService.value): SharedPreferences {
            if (service != null && (service.frameworkProperties and XposedService.PROP_CAP_REMOTE) != 0L) {
                runCatching {
                    return service.getRemotePreferences(MiscPrefs.PREFS_GROUP)
                }
            }
            return context.getSharedPreferences(MiscPrefs.PREFS_GROUP, Context.MODE_PRIVATE)
        }

        private fun copyPrefs(src: SharedPreferences, dst: SharedPreferences) {
            val editor = dst.edit()
            for ((k, v) in src.all) {
                when (v) {
                    is Boolean -> editor.putBoolean(k, v)
                    is Int -> editor.putInt(k, v)
                    is Long -> editor.putLong(k, v)
                    is Float -> editor.putFloat(k, v)
                    is String -> editor.putString(k, v)
                    is Set<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        editor.putStringSet(k, v as Set<String>)
                    }
                }
            }
            editor.apply()
        }
    }
}
