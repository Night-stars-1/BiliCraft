package io.github.bilimisc.xposed.core

import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

/**
 * Intercepts Bilibili BLConfig & AB test sources (compatible with Bilibili 8.x through 8.97.0+).
 */
object BLConfigInterceptor {
    private val configOverrides = ConcurrentHashMap<String, () -> String?>()
    private val abOverrides = ConcurrentHashMap<String, () -> Boolean?>()

    fun overrideConfig(key: String, provider: () -> String?) {
        configOverrides[key] = provider
    }

    fun overrideAb(key: String, provider: () -> Boolean?) {
        abOverrides[key] = provider
    }

    fun clearOverrides() {
        configOverrides.clear()
        abOverrides.clear()
    }

    fun install() {
        // 1. Hook ConfigSource (String getConfig(String, String))
        DexFinder.loadClass(DexFinder.symbols.configSourceClass)?.let { cls ->
            cls.declaredMethods.filter { m ->
                m.returnType == String::class.java &&
                    m.parameterCount == 2 &&
                    m.parameterTypes[0] == String::class.java &&
                    m.parameterTypes[1] == String::class.java
            }.forEachIndexed { idx, method ->
                HookEnv.hook(method, id = "blconfig_source_$idx") { chain ->
                    val key = chain.args.getOrNull(0) as? String
                    val override = key?.let { configOverrides[it]?.invoke() }
                    override ?: chain.proceed()
                }
            }
        }

        // 2. Hook ABSource (Boolean getAb(String, Boolean))
        DexFinder.loadClass(DexFinder.symbols.abSourceClass)?.let { cls ->
            cls.declaredMethods.filter { m ->
                (m.returnType == Boolean::class.javaObjectType || m.returnType == Boolean::class.javaPrimitiveType) &&
                    m.parameterCount == 2 &&
                    m.parameterTypes[0] == String::class.java
            }.forEachIndexed { idx, method ->
                HookEnv.hook(method, id = "blconfig_ab_$idx") { chain ->
                    val key = chain.args.getOrNull(0) as? String
                    val override = key?.let { abOverrides[it]?.invoke() }
                    override ?: chain.proceed()
                }
            }
        }

        // 3. Hook OverrideConfig (8.28 ~ 8.97.0+, handles realConfig == null on 8.97.0+)
        "com.bilibili.lib.blconfig.internal.OverrideConfig".findClassOrNull()?.let { cls ->
            cls.declaredConstructors.forEachIndexed { idx, ctor ->
                HookEnv.hook(ctor, id = "blconfig_override_ctor_$idx") { chain ->
                    val args = chain.args.toTypedArray()
                    val delegate = args.getOrNull(0)
                    val realConfig = args.getOrNull(1)
                    if (delegate != null && delegate.javaClass.interfaces.isNotEmpty()) {
                        args[0] = Proxy.newProxyInstance(
                            delegate.javaClass.classLoader,
                            delegate.javaClass.interfaces,
                        ) { _, m, mArgs ->
                            val callArgs = mArgs ?: emptyArray()
                            if (m.name == "getConfig" && callArgs.isNotEmpty()) {
                                val key = callArgs[0] as? String
                                val override = key?.let { configOverrides[it]?.invoke() }
                                if (override != null) {
                                    return@newProxyInstance override
                                }
                            } else if (m.name == "get" && realConfig != null && callArgs.isNotEmpty()) {
                                val key = callArgs[0] as? String
                                val override = key?.let { configOverrides[it]?.invoke() }
                                if (override != null) {
                                    return@newProxyInstance override
                                }
                            }
                            m.invoke(delegate, *callArgs)
                        }
                        return@hook chain.proceed(args)
                    }
                    chain.proceed()
                }
            }
        }

        HookEnv.logI("BLConfigInterceptor installed")
    }
}
