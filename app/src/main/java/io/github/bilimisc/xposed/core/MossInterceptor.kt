package io.github.bilimisc.xposed.core

import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Handler for Bilibili Moss (gRPC / Protobuf) unary calls.
 * Matches requests by protobuf class name so no compile-time Bilibili stubs are needed.
 */
interface MossHandler {
    fun matchesRequest(reqClassName: String): Boolean
    fun onBefore(req: Any): Boolean = false // return true to short-circuit (returns null)
    fun onAfter(req: Any, reply: Any): Any = reply
}

/**
 * Intercepts MossService#blockingUnaryCall and asyncUnaryCall via libxposed API 102.
 *
 * Wrapping via API 102 Chain.proceed() guarantees after-hooks run on every exit path,
 * including Bilibili 8.91.1+ ignet fallback early returns.
 */
object MossInterceptor {
    private val handlers = CopyOnWriteArrayList<MossHandler>()

    fun register(handler: MossHandler) {
        handlers.add(handler)
    }

    fun clearHandlers() {
        handlers.clear()
    }

    fun install() {
        val mossClass = DexFinder.loadClass(DexFinder.symbols.mossServiceClass) ?: run {
            HookEnv.logW("MossService class not resolved; Moss hooks skipped")
            return
        }

        val blockingMethods = mossClass.declaredMethods.filter { it.name == "blockingUnaryCall" }
        blockingMethods.forEachIndexed { idx, method ->
            HookEnv.hook(method, id = "moss_blocking_$idx") { chain ->
                val req = chain.args.getOrNull(1)
                val reqName = req?.javaClass?.name
                if (req == null || reqName == null) {
                    return@hook chain.proceed()
                }
                val matched = handlers.filter { it.matchesRequest(reqName) }
                if (matched.isEmpty()) {
                    return@hook chain.proceed()
                }
                for (h in matched) {
                    val stop = runCatching { h.onBefore(req) }
                        .onFailure { HookEnv.logE("Moss blocking onBefore error ($reqName)", it) }
                        .getOrDefault(false)
                    if (stop) return@hook null
                }
                var reply = chain.proceed()
                if (reply != null) {
                    for (h in matched) {
                        reply = runCatching { h.onAfter(req, reply!!) }
                            .onFailure { HookEnv.logE("Moss blocking onAfter error ($reqName)", it) }
                            .getOrDefault(reply)
                    }
                }
                reply
            }
        }

        val asyncMethods = mossClass.declaredMethods.filter { it.name == "asyncUnaryCall" }
        asyncMethods.forEachIndexed { idx, method ->
            HookEnv.hook(method, id = "moss_async_$idx") { chain ->
                val args = chain.args.toTypedArray()
                val req = args.getOrNull(1)
                val reqName = req?.javaClass?.name
                if (req == null || reqName == null) {
                    return@hook chain.proceed()
                }
                val matched = handlers.filter { it.matchesRequest(reqName) }
                if (matched.isEmpty()) {
                    return@hook chain.proceed()
                }
                for (h in matched) {
                    val stop = runCatching { h.onBefore(req) }
                        .onFailure { HookEnv.logE("Moss async onBefore error ($reqName)", it) }
                        .getOrDefault(false)
                    if (stop) return@hook null
                }

                // Find MossResponseHandler argument (typically args[2] or last interface arg)
                val handlerIdx = args.indexOfLast { arg ->
                    arg != null && arg.javaClass.interfaces.any { it.name.contains("MossResponseHandler") }
                }.takeIf { it >= 0 } ?: args.indexOfLast { arg ->
                    arg != null && arg.javaClass.methods.any { it.name == "onNext" }
                }

                if (handlerIdx >= 0) {
                    val origHandler = args[handlerIdx]!!
                    val interfaces = origHandler.javaClass.interfaces
                    if (interfaces.isNotEmpty()) {
                        val proxy = Proxy.newProxyInstance(
                            origHandler.javaClass.classLoader,
                            interfaces,
                        ) { _, m, mArgs ->
                            val callArgs = mArgs ?: emptyArray()
                            if (m.name == "onNext" && callArgs.isNotEmpty() && callArgs[0] != null) {
                                var reply = callArgs[0]!!
                                HookEnv.logD("Moss async onNext: $reqName -> ${reply.javaClass.simpleName}")
                                for (h in matched) {
                                    reply = runCatching { h.onAfter(req, reply) }
                                        .onFailure { HookEnv.logE("Moss async onNext error ($reqName)", it) }
                                        .getOrDefault(reply)
                                }
                                callArgs[0] = reply
                            }
                            m.invoke(origHandler, *callArgs)
                        }
                        args[handlerIdx] = proxy
                        return@hook chain.proceed(args)
                    }
                }
                chain.proceed()
            }
        }

        HookEnv.logI("MossInterceptor installed (blocking=${blockingMethods.size}, async=${asyncMethods.size})")
    }
}
