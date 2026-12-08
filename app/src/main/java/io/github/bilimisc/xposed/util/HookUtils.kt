package io.github.bilimisc.xposed.util

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import io.github.bilimisc.config.HostConfigStore
import io.github.bilimisc.config.MiscConfigState
import io.github.nightstars1.hookbridge.HookBridge
import io.github.nightstars1.hookbridge.HookChain
import io.github.nightstars1.hookbridge.HookFramework
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Thin adapter over [HookChain] preserving `chain.args` / `chain.thisObject` / `chain.proceed(...)`
 * semantics across both LSPosed (libxposed API 101/102) and Zygisk (AndroidVMTools) backends.
 */
class BridgeHookChain(private val raw: HookChain) {
    val executable: Executable get() = raw.executable
    val thisObject: Any? get() = raw.thisObject
    val argCount: Int get() = raw.argCount
    val args: List<Any?> by lazy(LazyThreadSafetyMode.NONE) {
        List(raw.argCount) { raw.arg(it) }
    }

    fun arg(index: Int): Any? = raw.arg(index)
    fun proceed(): Any? = raw.proceed()
    fun proceed(args: Array<Any?>): Any? = raw.proceed(args)
}

fun interface BridgeHooker {
    @Throws(Throwable::class)
    fun intercept(chain: BridgeHookChain): Any?
}

/**
 * Runtime context & unified HookBridge helper layer (Zygisk + LSPosed API 101/102).
 *
 * Intentionally holds zero direct references to `io.github.libxposed.api.*` so the class
 * verifies and loads cleanly under Zygisk where libxposed API is absent from the classpath.
 */
object HookEnv {
    const val TAG = "BiliMisc"

    @Volatile
    var frameworkName: String = ""

    @Volatile
    var frameworkVersion: String = ""

    @Volatile
    var frameworkApiVersion: Int = 0

    @Volatile
    var moduleApkPath: String = ""

    @Volatile
    var zygiskModuleDir: String = ""

    @Volatile
    var externalLogger: ((priority: Int, tag: String, msg: String, tr: Throwable?) -> Unit)? = null

    @Volatile
    var originInvoker: ((method: Method, thisObject: Any?, args: Array<out Any?>) -> Any?)? = null

    @Volatile
    lateinit var hostClassLoader: ClassLoader

    @Volatile
    var hostContext: Context? = null

    @Volatile
    var hostPackageName: String = ""

    @Volatile
    var hostProcessName: String = ""

    @Volatile
    var hostApkPath: String = ""

    val isInHostProcess: Boolean
        get() = HookBridge.framework != null

    val isZygisk: Boolean
        get() = HookBridge.framework == HookFramework.ZYGISK

    val config: MiscConfigState
        get() = HostConfigStore.currentConfig()

    @Volatile
    private var activityCallback: Application.ActivityLifecycleCallbacks? = null

    @Volatile
    private var topActivityRef: WeakReference<Activity> = WeakReference(null)

    @Volatile
    private var onNonMainActivityCreated: (() -> Unit)? = null

    fun setOnNonMainActivityCreated(callback: (() -> Unit)?) {
        onNonMainActivityCreated = callback
    }

    @Volatile
    private var ioExecutor: ExecutorService? = null

    @Volatile
    private var mainHandlerRef: Handler? = null

    val mainHandler: Handler
        get() = mainHandlerRef ?: synchronized(this) {
            mainHandlerRef ?: Handler(Looper.getMainLooper()).also { mainHandlerRef = it }
        }

    private val installedHookIds = ConcurrentHashMap.newKeySet<String>()

    fun hasHook(id: String): Boolean = id in installedHookIds

    fun hasHookPrefix(prefix: String): Boolean = installedHookIds.any { it.startsWith(prefix) }

    fun attachApplication(app: Application) {
        hostContext = app.applicationContext ?: app
        val cb = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                topActivityRef = WeakReference(activity)
                val cb = onNonMainActivityCreated
                if (cb != null && activity.javaClass.name != "tv.danmaku.bili.MainActivityV2") {
                    onNonMainActivityCreated = null
                    runCatching(cb).onFailure { logE("onNonMainActivityCreated failed", it) }
                }
            }

            override fun onActivityStarted(activity: Activity) {
                topActivityRef = WeakReference(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                topActivityRef = WeakReference(activity)
            }

            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (topActivityRef.get() === activity) {
                    onNonMainActivityCreated = null
                    topActivityRef = WeakReference(null)
                }
            }
        }
        activityCallback = cb
        app.registerActivityLifecycleCallbacks(cb)
    }

    fun getTopActivity(): Activity? = topActivityRef.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    fun runOnMain(delayMs: Long = 0L, block: () -> Unit) {
        if (delayMs <= 0L && Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block).onFailure { logE("runOnMain failed", it) }
        } else {
            mainHandler.postDelayed({
                runCatching(block).onFailure { logE("runOnMain delayed failed", it) }
            }, delayMs)
        }
    }

    fun runAsync(block: () -> Unit) {
        val exec = ioExecutor ?: synchronized(this) {
            ioExecutor ?: Executors.newCachedThreadPool { r ->
                Thread(r, "BiliMisc-IO").apply { isDaemon = true }
            }.also { ioExecutor = it }
        }
        runCatching {
            exec.execute {
                runCatching(block).onFailure { logE("runAsync failed", it) }
            }
        }
    }

    fun toast(msg: String) {
        val ctx = hostContext ?: return
        runOnMain {
            Toast.makeText(ctx, "哔哩工坊：$msg", Toast.LENGTH_SHORT).show()
        }
    }

    fun logI(msg: String) {
        externalLogger?.invoke(Log.INFO, TAG, msg, null) ?: Log.i(TAG, msg)
    }

    fun logD(msg: String) {
        if (config.debugLog) {
            externalLogger?.invoke(Log.DEBUG, TAG, msg, null) ?: Log.d(TAG, msg)
        }
    }

    fun logW(msg: String, tr: Throwable? = null) {
        val ext = externalLogger
        if (ext != null) {
            ext.invoke(Log.WARN, TAG, msg, tr)
        } else {
            if (tr != null) Log.w(TAG, msg, tr) else Log.w(TAG, msg)
        }
    }

    fun logE(msg: String, tr: Throwable? = null) {
        val ext = externalLogger
        if (ext != null) {
            ext.invoke(Log.ERROR, TAG, msg, tr)
        } else {
            if (tr != null) Log.e(TAG, msg, tr) else Log.e(TAG, msg)
        }
    }

    fun hook(
        executable: Executable,
        id: String? = null,
        hooker: BridgeHooker,
    ): Boolean {
        if (HookBridge.framework == null) return false
        return runCatching {
            HookBridge.hook(executable) { raw ->
                hooker.intercept(BridgeHookChain(raw))
            }
            if (id != null) installedHookIds.add(id)
            true
        }.onFailure {
            logW("Failed to hook ${executable.declaringClass.name}#${executable.name}", it)
        }.getOrDefault(false)
    }

    fun invokeOrigin(method: Method, thisObject: Any?, vararg args: Any?): Any? {
        val invoker = originInvoker
        return if (invoker != null) {
            invoker(method, thisObject, args)
        } else {
            method.isAccessible = true
            method.invoke(thisObject, *args)
        }
    }

    /**
     * Releases module-owned callbacks and threads cleanly before API 102 hot reload.
     */
    fun releaseForHotReload() {
        runCatching {
            val app = hostContext as? Application
            val cb = activityCallback
            if (app != null && cb != null) {
                app.unregisterActivityLifecycleCallbacks(cb)
            }
        }
        activityCallback = null

        runCatching { mainHandlerRef?.removeCallbacksAndMessages(null) }
        runCatching { ioExecutor?.shutdownNow() }
        ioExecutor = null
        onNonMainActivityCreated = null
        topActivityRef = WeakReference(null)
        installedHookIds.clear()
        externalLogger = null
        originInvoker = null
    }
}

/* ---------- Reflection & Bilibili Helpers ---------- */

fun String.findClassOrNull(cl: ClassLoader = HookEnv.hostClassLoader): Class<*>? =
    runCatching { Class.forName(this, false, cl) }.getOrNull()

fun Class<*>.findMethodOrNull(name: String, vararg paramTypes: Class<*>): Method? {
    var c: Class<*>? = this
    while (c != null) {
        runCatching {
            return c.getDeclaredMethod(name, *paramTypes).apply { isAccessible = true }
        }
        c = c.superclass
    }
    return null
}

fun Class<*>.findAllMethods(name: String): List<Method> {
    val result = mutableListOf<Method>()
    var c: Class<*>? = this
    while (c != null) {
        c.declaredMethods.filterTo(result) { it.name == name }
        c = c.superclass
    }
    return result
}

fun Class<*>.findFieldOrNull(name: String): Field? {
    var c: Class<*>? = this
    while (c != null) {
        runCatching {
            return c.getDeclaredField(name).apply { isAccessible = true }
        }
        c = c.superclass
    }
    return null
}

fun Class<*>.findFirstFieldByType(type: Class<*>): Field? {
    var c: Class<*>? = this
    while (c != null) {
        c.declaredFields.firstOrNull { it.type == type }?.let {
            it.isAccessible = true
            return it
        }
        c = c.superclass
    }
    return null
}

fun Class<*>.findFirstFieldAssignableTo(type: Class<*>): Field? {
    var c: Class<*>? = this
    while (c != null) {
        c.declaredFields.firstOrNull { type.isAssignableFrom(it.type) }?.let {
            it.isAccessible = true
            return it
        }
        c = c.superclass
    }
    return null
}

@Suppress("UNCHECKED_CAST")
fun <T> Any.getFieldOrNull(name: String): T? =
    runCatching { javaClass.findFieldOrNull(name)?.get(this) as? T }.getOrNull()

fun Any.setFieldOrNull(name: String, value: Any?): Boolean =
    runCatching {
        val f = javaClass.findFieldOrNull(name) ?: return false
        f.set(this, value)
        true
    }.getOrDefault(false)

fun Any.callMethodOrNull(name: String, vararg args: Any?): Any? {
    return runCatching {
        var c: Class<*>? = this.javaClass
        while (c != null) {
            val method = c.declaredMethods.firstOrNull { m ->
                m.name == name && m.parameterCount == args.size &&
                    m.parameterTypes.zip(args).all { (pType, arg) -> isCompatible(pType, arg) }
            }
            if (method != null) {
                method.isAccessible = true
                return method.invoke(this, *args)
            }
            c = c.superclass
        }
        null
    }.getOrNull()
}

fun Class<*>.callStaticMethodOrNull(name: String, vararg args: Any?): Any? {
    return runCatching {
        val method = declaredMethods.firstOrNull { m ->
            m.name == name && m.parameterCount == args.size &&
                m.parameterTypes.zip(args).all { (pType, arg) -> isCompatible(pType, arg) }
        } ?: return null
        method.isAccessible = true
        method.invoke(null, *args)
    }.getOrNull()
}

fun Class<*>.newInstanceOrNull(vararg args: Any?): Any? {
    return runCatching {
        val ctor: Constructor<*> = declaredConstructors.firstOrNull { c ->
            c.parameterCount == args.size &&
                c.parameterTypes.zip(args).all { (pType, arg) -> isCompatible(pType, arg) }
        } ?: return null
        ctor.isAccessible = true
        ctor.newInstance(*args)
    }.getOrNull()
}

private fun isCompatible(paramType: Class<*>, arg: Any?): Boolean {
    if (arg == null) return !paramType.isPrimitive
    if (paramType.isAssignableFrom(arg.javaClass)) return true
    if (!paramType.isPrimitive) return false
    return when (paramType) {
        Boolean::class.javaPrimitiveType -> arg is Boolean
        Int::class.javaPrimitiveType -> arg is Int
        Long::class.javaPrimitiveType -> arg is Long
        Float::class.javaPrimitiveType -> arg is Float
        Double::class.javaPrimitiveType -> arg is Double
        Byte::class.javaPrimitiveType -> arg is Byte
        Short::class.javaPrimitiveType -> arg is Short
        Char::class.javaPrimitiveType -> arg is Char
        else -> false
    }
}

fun Context.getResId(name: String, type: String): Int =
    resources.getIdentifier(name, type, packageName)

fun <T : View> View.findViewByName(name: String): T? {
    val id = context.getResId(name, "id")
    return if (id != 0) findViewById(id) else null
}

fun <T : View> Activity.findViewByName(name: String): T? {
    val id = getResId(name, "id")
    return if (id != 0) findViewById(id) else null
}

object BvAvUtil {
    private const val XOR_CODE = 23442827791579L
    private const val MASK_CODE = 2251799813685247L
    private const val MAX_AID = 1L shl 51
    private const val ALPHABET = "FcwAPNKTMug3GV5Lj7EJnHpWsx4tb8haYeviqBz6rkCy12mUSDQX9RdoZf"
    private val REV_MAP = IntArray(128) { -1 }.apply {
        ALPHABET.forEachIndexed { idx, c -> this[c.code] = idx }
    }

    fun bv2av(bv: String): Long {
        if (bv.length != 12 || !bv.startsWith("BV1", ignoreCase = true)) return 0L
        val chars = bv.toCharArray()
        chars[3] = chars[9].also { chars[9] = chars[3] }
        chars[4] = chars[7].also { chars[7] = chars[4] }
        var tmp = 0L
        for (i in 3 until 12) {
            val code = chars[i].code
            val idx = if (code in REV_MAP.indices) REV_MAP[code] else -1
            if (idx < 0) return 0L
            tmp = tmp * 58L + idx
        }
        return (tmp and MASK_CODE) xor XOR_CODE
    }

    fun av2bv(aid: Long): String {
        val bytes = CharArray(12) { if (it < 3) "BV1"[it] else '0' }
        var tmp = (MAX_AID or aid) xor XOR_CODE
        var idx = 11
        while (tmp > 0 && idx >= 3) {
            bytes[idx--] = ALPHABET[(tmp % 58L).toInt()]
            tmp /= 58L
        }
        bytes[3] = bytes[9].also { bytes[9] = bytes[3] }
        bytes[4] = bytes[7].also { bytes[7] = bytes[4] }
        return String(bytes)
    }
}
