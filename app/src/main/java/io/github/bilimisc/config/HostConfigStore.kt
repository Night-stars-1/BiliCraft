package io.github.bilimisc.config

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/**
 * Host-private JSON config store (`<hostFilesDir>/bilimisc/config.json`).
 *
 * - Shared seamlessly by both LSPosed and Zygisk modes without requiring RemotePreferences.
 * - Uses atomic temp-file rename writes so `:web` and `:download` subprocesses never read
 *   a half-written file.
 * - Subprocesses transparently reload when the file's `lastModified` changes (throttled stat).
 */
object HostConfigStore {
    private const val DIR_NAME = "bilimisc"
    private const val FILE_NAME = "config.json"
    private const val SUBPROCESS_STAT_INTERVAL_MS = 500L

    private val lock = Any()

    @Volatile
    private var configFile: File? = null

    @Volatile
    private var lastLoadedMtime: Long = -1L

    @Volatile
    private var lastStatCheckElapsedMs: Long = 0L

    @Volatile
    private var cachedState: MiscConfigState = MiscConfigState()

    @Volatile
    private var isSubprocess: Boolean = false

    private val _stateFlow = MutableStateFlow(MiscConfigState())
    val stateFlow: StateFlow<MiscConfigState> = _stateFlow.asStateFlow()

    fun init(
        context: Context,
        subprocess: Boolean = false,
        legacyRemotePrefs: SharedPreferences? = null,
    ): MiscConfigState {
        synchronized(lock) {
            isSubprocess = subprocess
            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val file = File(dir, FILE_NAME)
            configFile = file

            // One-time seamless migration from legacy LSPosed RemotePreferences if host config is absent.
            if (!subprocess && !file.exists() && legacyRemotePrefs != null) {
                runCatching {
                    val all = legacyRemotePrefs.all
                    if (all.isNotEmpty()) {
                        val jo = JSONObject()
                        for ((k, v) in all) {
                            when (v) {
                                is Boolean, is Int, is Long, is Double, is Float, is String -> jo.put(k, v)
                            }
                        }
                        writeAtomically(file, jo)
                    }
                }
            }

            return reloadLocked(force = true)
        }
    }

    fun currentConfig(): MiscConfigState {
        val file = configFile ?: return cachedState
        if (isSubprocess) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastStatCheckElapsedMs >= SUBPROCESS_STAT_INTERVAL_MS) {
                lastStatCheckElapsedMs = now
                val mtime = runCatching { file.lastModified() }.getOrDefault(0L)
                if (mtime > 0L && mtime != lastLoadedMtime) {
                    synchronized(lock) {
                        return reloadLocked(force = false)
                    }
                }
            }
        }
        return cachedState
    }

    fun reload(): MiscConfigState = synchronized(lock) {
        reloadLocked(force = true)
    }

    fun setBoolean(context: Context, key: String, value: Boolean): MiscConfigState =
        mutate(context) { put(key, value) }

    fun setInt(context: Context, key: String, value: Int): MiscConfigState =
        mutate(context) { put(key, value) }

    fun setString(context: Context, key: String, value: String): MiscConfigState =
        mutate(context) { put(key, value) }

    fun resetAll(
        context: Context,
        keepUiStyle: Int,
        keepTheme: Int,
        keepKeyColor: Int,
        keepColorSpec: Int,
        keepPaletteStyle: Int,
        keepDexGen: Int,
    ): MiscConfigState =
        synchronized(lock) {
            val file = ensureFileLocked(context)
            val fresh = JSONObject().apply {
                put(MiscPrefs.KEY_FIX_SPACE, true)
                put(MiscPrefs.KEY_UI_STYLE, keepUiStyle)
                put(MiscPrefs.KEY_THEME_MODE, keepTheme)
                put(MiscPrefs.KEY_THEME_KEY_COLOR, keepKeyColor)
                put(MiscPrefs.KEY_THEME_COLOR_SPEC, keepColorSpec)
                put(MiscPrefs.KEY_THEME_PALETTE_STYLE, keepPaletteStyle)
                put(MiscPrefs.KEY_DEX_CACHE_GENERATION, keepDexGen)
            }
            writeAtomically(file, fresh)
            applyJsonLocked(fresh, file.lastModified())
        }

    private fun mutate(context: Context, block: JSONObject.() -> Unit): MiscConfigState =
        synchronized(lock) {
            val file = ensureFileLocked(context)
            val jo = readJsonOrEmpty(file)
            jo.block()
            writeAtomically(file, jo)
            applyJsonLocked(jo, file.lastModified())
        }

    private fun ensureFileLocked(context: Context): File {
        val existing = configFile
        if (existing != null) return existing
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        return File(dir, FILE_NAME).also { configFile = it }
    }

    private fun reloadLocked(force: Boolean): MiscConfigState {
        val file = configFile ?: return cachedState
        val mtime = runCatching { file.lastModified() }.getOrDefault(0L)
        if (!force && mtime == lastLoadedMtime) return cachedState
        val jo = readJsonOrEmpty(file)
        return applyJsonLocked(jo, mtime)
    }

    private fun applyJsonLocked(jo: JSONObject, mtime: Long): MiscConfigState {
        val state = MiscConfigState.from(JsonReader(jo))
        cachedState = state
        lastLoadedMtime = mtime
        _stateFlow.value = state
        return state
    }

    private fun readJsonOrEmpty(file: File): JSONObject {
        if (!file.exists()) return JSONObject()
        return runCatching {
            val text = file.readText(Charsets.UTF_8)
            if (text.isBlank()) JSONObject() else JSONObject(text)
        }.getOrDefault(JSONObject())
    }

    private fun writeAtomically(file: File, jo: JSONObject) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "$FILE_NAME.tmp.${android.os.Process.myPid()}")
            tmp.writeText(jo.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(jo.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private class JsonReader(private val jo: JSONObject) : MiscConfigState.Reader {
        override fun getBoolean(key: String, default: Boolean): Boolean =
            if (jo.has(key) && !jo.isNull(key)) jo.optBoolean(key, default) else default

        override fun getInt(key: String, default: Int): Int =
            if (jo.has(key) && !jo.isNull(key)) jo.optInt(key, default) else default

        override fun getString(key: String, default: String): String =
            if (jo.has(key) && !jo.isNull(key)) jo.optString(key, default) else default
    }
}
