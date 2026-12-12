package io.github.bilimisc.ui

import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.bilimisc.App
import io.github.bilimisc.R
import io.github.bilimisc.xposed.util.HookEnv
import io.github.nightstars1.hookbridge.activity.ModuleActivities
import io.github.nightstars1.hookbridge.activity.ModuleActivity

/**
 * Unified settings Activity:
 * - When launched inside Bilibili via `hookbridge-activity`, acts as a [ModuleActivity]
 *   managing host-private JSON config (`HostConfigStore`) for both LSPosed and Zygisk.
 * - When launched as a standalone app from the launcher, shows framework status and guides
 *   the user to open Bilibili's in-host settings entry.
 */
class MainActivity : ComponentActivity(), ModuleActivity {
    private lateinit var store: MiscPrefsStore
    private var moduleAssets: AssetManager? = null

    override val moduleTheme: Int
        get() = R.style.Theme_BiliMisc

    override fun getClassLoader(): ClassLoader =
        if (HookEnv.isInHostProcess) delegate.getClassLoader() else super.getClassLoader()

    override fun getResources(): Resources {
        val res = super.getResources()
        // Loading WebView can replace the host's AssetManager without a configuration change.
        if (HookEnv.isInHostProcess) {
            val assets = res.assets
            if (moduleAssets !== assets) {
                ModuleActivities.ensureResources(res)
                moduleAssets = assets
            }
        }
        return res
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (HookEnv.isInHostProcess) {
            delegate.onCreate(savedInstanceState)
        }
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        store = MiscPrefsStore(applicationContext)
        setContent {
            BiliMiscApp(store = store)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (HookEnv.isInHostProcess) {
            delegate.onConfigurationChanged(newConfig)
        }
        super.onConfigurationChanged(newConfig)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        if (HookEnv.isInHostProcess) {
            delegate.onRestoreInstanceState(savedInstanceState)
        }
        super.onRestoreInstanceState(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        store.refreshFromService(if (HookEnv.isInHostProcess) null else App.xposedService.value)
    }
}
