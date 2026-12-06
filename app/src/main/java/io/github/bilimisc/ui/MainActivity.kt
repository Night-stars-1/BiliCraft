package io.github.bilimisc.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    private lateinit var store: MiscPrefsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = MiscPrefsStore(applicationContext)
        setContent {
            BiliMiscApp(store = store)
        }
    }

    override fun onResume() {
        super.onResume()
        store.refreshFromService(io.github.bilimisc.App.xposedService.value)
    }
}
