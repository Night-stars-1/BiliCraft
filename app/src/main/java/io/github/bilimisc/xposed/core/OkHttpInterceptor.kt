package io.github.bilimisc.xposed.core

import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.findFirstFieldByType
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPInputStream

interface OkHttpHook {
    fun shouldHookBefore(url: String): Boolean = false
    fun hookBefore(url: String, headers: Array<String>): Pair<String, Array<String>> = url to headers

    fun shouldHookResponse(url: String, statusCode: Int): Boolean = false
    fun hookResponse(url: String, statusCode: Int, requestBody: String, responseBody: String): String = responseBody
}

/**
 * Intercepts obfuscated OkHttp3 RealCall#getResponseWithInterceptorChain via libxposed API 102.
 */
object OkHttpInterceptor {
    private val hooks = CopyOnWriteArrayList<OkHttpHook>()

    private var requestUrlField: Field? = null
    private var requestHeadersField: Field? = null
    private var requestBodyField: Field? = null
    private var requestBodyWriteToMethod: Method? = null
    private var realCallRequestField: Field? = null

    private var responseRequestField: Field? = null
    private var responseCodeField: Field? = null
    private var responseHeadersField: Field? = null
    private var responseBodyField: Field? = null

    private var headersValuesField: Field? = null
    private var headersCtor: Constructor<*>? = null

    private var httpUrlParseMethod: Method? = null
    private var responseBodyByteStreamMethod: Method? = null
    private var responseBodyCreateMethod: Method? = null
    private var mediaTypeGetMethod: Method? = null
    private var bufferClass: Class<*>? = null
    private var bufferInputStreamMethod: Method? = null
    private var bodyWrapperClasses: List<Class<*>> = emptyList()

    fun register(hook: OkHttpHook) {
        hooks.add(hook)
    }

    fun clearHooks() {
        hooks.clear()
    }

    fun install() {
        val sym = DexFinder.symbols
        val realCallMethod = DexFinder.loadMethod(sym.okHttpRealCallMethod)
        val httpUrlClass = DexFinder.loadClass(sym.okHttpHttpUrlClass)
        val requestClass = DexFinder.loadClass(sym.okHttpRequestClass)
        val responseClass = DexFinder.loadClass(sym.okHttpResponseClass)
        val responseBodyClass = DexFinder.loadClass(sym.okHttpResponseBodyClass)
        val headersClass = DexFinder.loadClass(sym.okHttpHeadersClass)
        val mediaTypeGet = DexFinder.loadMethod(sym.okHttpMediaTypeGetMethod)
        val bufClass = DexFinder.loadClass(sym.okHttpBufferClass)

        if (realCallMethod == null || httpUrlClass == null || requestClass == null ||
            responseClass == null || responseBodyClass == null || headersClass == null ||
            mediaTypeGet == null
        ) {
            HookEnv.logW("OkHttp classes incomplete; OkHttpInterceptor skipped")
            return
        }

        val realCallClass = realCallMethod.declaringClass
        realCallRequestField = realCallClass.findFirstFieldByType(requestClass)
        requestUrlField = requestClass.findFirstFieldByType(httpUrlClass)
        requestHeadersField = requestClass.findFirstFieldByType(headersClass)
        requestBodyField = requestClass.declaredFields.firstOrNull { f ->
            Modifier.isAbstract(f.type.modifiers) && !f.type.isInterface && !f.type.isPrimitive
        }?.apply { isAccessible = true }
        requestBodyWriteToMethod = requestBodyField?.type?.declaredMethods?.firstOrNull { m ->
            Modifier.isAbstract(m.modifiers) && m.returnType == Void.TYPE && m.parameterCount == 1
        }?.apply { isAccessible = true }

        responseRequestField = responseClass.findFirstFieldByType(requestClass)
        responseCodeField = responseClass.declaredFields.firstOrNull {
            it.type == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true }
        responseHeadersField = responseClass.findFirstFieldByType(headersClass)
        responseBodyField = responseClass.findFirstFieldByType(responseBodyClass)

        headersValuesField = headersClass.declaredFields.firstOrNull {
            it.type == Array<String>::class.java
        }?.apply { isAccessible = true }
        headersCtor = headersClass.declaredConstructors.firstOrNull {
            it.parameterCount == 1 && it.parameterTypes[0] == Array<String>::class.java
        }?.apply { isAccessible = true }

        httpUrlParseMethod = httpUrlClass.declaredMethods.firstOrNull { m ->
            Modifier.isStatic(m.modifiers) &&
                m.returnType == httpUrlClass &&
                m.parameterCount == 1 &&
                m.parameterTypes[0] == String::class.java
        }?.apply { isAccessible = true }

        responseBodyByteStreamMethod = responseBodyClass.declaredMethods.firstOrNull { m ->
            m.parameterCount == 0 && m.returnType == InputStream::class.java
        }?.apply { isAccessible = true }

        val mediaTypeClass = mediaTypeGet.declaringClass
        responseBodyCreateMethod = responseBodyClass.declaredMethods.firstOrNull { m ->
            Modifier.isStatic(m.modifiers) &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == mediaTypeClass &&
                m.parameterTypes[1] == String::class.java
        }?.apply { isAccessible = true }
        mediaTypeGetMethod = mediaTypeGet.apply { isAccessible = true }

        bufferClass = bufClass
        bufferInputStreamMethod = bufClass?.declaredMethods?.firstOrNull { m ->
            m.parameterCount == 0 && m.returnType == InputStream::class.java
        }?.apply { isAccessible = true }

        bodyWrapperClasses = sym.okHttpBodyWrapperClasses.mapNotNull { DexFinder.loadClass(it) }

        HookEnv.hook(realCallMethod, id = "okhttp_realcall") { chain ->
            val call = chain.thisObject
            if (call != null && hooks.isNotEmpty()) {
                runCatching { handleRequestBefore(call) }
                    .onFailure { HookEnv.logE("OkHttp hookBefore failed", it) }
            }
            val response = chain.proceed()
            if (response != null && hooks.isNotEmpty()) {
                runCatching { handleResponseAfter(response) }
                    .onFailure { HookEnv.logE("OkHttp hookAfter failed", it) }
            }
            response
        }

        HookEnv.logI("OkHttpInterceptor installed on ${realCallClass.name}#${realCallMethod.name}")
    }

    private fun handleRequestBefore(call: Any) {
        val req = realCallRequestField?.get(call) ?: return
        val urlObj = requestUrlField?.get(req) ?: return
        val origUrl = urlObj.toString()
        val matched = hooks.filter { it.shouldHookBefore(origUrl) }
        if (matched.isEmpty()) return

        val headersObj = requestHeadersField?.get(req)
        @Suppress("UNCHECKED_CAST")
        var curHeaders = (headersObj?.let { headersValuesField?.get(it) } as? Array<String>) ?: emptyArray()
        var curUrl = origUrl

        for (h in matched) {
            val (nextUrl, nextHeaders) = h.hookBefore(curUrl, curHeaders)
            curUrl = nextUrl
            curHeaders = nextHeaders
        }

        if (curUrl != origUrl) {
            val newHttpUrl = httpUrlParseMethod?.invoke(null, curUrl)
            if (newHttpUrl != null) {
                requestUrlField?.set(req, newHttpUrl)
            }
        }
        if (headersObj != null && curHeaders !== headersValuesField?.get(headersObj)) {
            val newHeaders = headersCtor?.newInstance(curHeaders)
            if (newHeaders != null) {
                requestHeadersField?.set(req, newHeaders)
            }
        }
    }

    private fun handleResponseAfter(response: Any) {
        val body = responseBodyField?.get(response) ?: return

        val req = responseRequestField?.get(response) ?: return
        val url = requestUrlField?.get(req)?.toString() ?: return
        val statusCode = responseCodeField?.getInt(response) ?: return

        val matched = hooks.filter { it.shouldHookResponse(url, statusCode) }
        if (matched.isEmpty()) return
        HookEnv.logD("OkHttp matched response ($statusCode, body=${body.javaClass.name}): ${url.substringBefore('?')}")

        val respHeadersObj = responseHeadersField?.get(response)
        @Suppress("UNCHECKED_CAST")
        val headerArr = (respHeadersObj?.let { headersValuesField?.get(it) } as? Array<String>) ?: emptyArray()
        val contentEncoding = findHeader(headerArr, "content-encoding")
        val contentType = findHeader(headerArr, "content-type") ?: "application/json; charset=utf-8"

        val rawStream = responseBodyByteStreamMethod?.invoke(body) as? InputStream ?: return
        val rawBytes = rawStream.use { it.readBytes() }
        val isGzipMagic = rawBytes.size >= 2 &&
            rawBytes[0] == 0x1f.toByte() &&
            rawBytes[1] == 0x8b.toByte()
        val decodedBytes = if (isGzipMagic || contentEncoding.equals("gzip", ignoreCase = true)) {
            runCatching { GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() } }
                .getOrDefault(rawBytes)
        } else {
            rawBytes
        }
        val origBodyText = String(decodedBytes, StandardCharsets.UTF_8)
        val reqBodyText = readRequestBodyText(req)

        var modified = origBodyText
        for (h in matched) {
            modified = runCatching {
                h.hookResponse(url, statusCode, reqBodyText, modified)
            }.onFailure {
                HookEnv.logE("OkHttp hookResponse error ($url)", it)
            }.getOrDefault(modified)
        }

        // Always rebuild ResponseBody because rawStream was already consumed!
        val mediaType = runCatching { mediaTypeGetMethod?.invoke(null, contentType) }.getOrNull()
            ?: runCatching { mediaTypeGetMethod?.invoke(null, "application/json; charset=utf-8") }.getOrNull()
            ?: return
        val newBody = responseBodyCreateMethod?.invoke(null, mediaType, modified) ?: return
        responseBodyField?.set(response, newBody)

        // Strip Content-Encoding / Content-Length if we decompressed or altered length
        if (respHeadersObj != null && (contentEncoding != null || modified != origBodyText)) {
            val cleaned = removeHeaders(headerArr, setOf("content-encoding", "content-length"))
            headersCtor?.newInstance(cleaned)?.let { responseHeadersField?.set(response, it) }
        }
    }

    private fun readRequestBodyText(req: Any): String {
        return runCatching {
            val reqBody = requestBodyField?.get(req) ?: return ""
            val bufCls = bufferClass ?: return ""
            val writeTo = requestBodyWriteToMethod ?: return ""
            val inStreamMethod = bufferInputStreamMethod ?: return ""
            val buf = bufCls.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            writeTo.invoke(reqBody, buf)
            val stream = inStreamMethod.invoke(buf) as? InputStream ?: return ""
            stream.use { String(it.readBytes(), StandardCharsets.UTF_8) }
        }.getOrDefault("")
    }

    fun findHeader(headers: Array<String>, name: String): String? {
        var i = 0
        while (i + 1 < headers.size) {
            if (headers[i].equals(name, ignoreCase = true)) return headers[i + 1]
            i += 2
        }
        return null
    }

    private fun removeHeaders(headers: Array<String>, names: Set<String>): Array<String> {
        val out = ArrayList<String>(headers.size)
        var i = 0
        while (i + 1 < headers.size) {
            if (headers[i].lowercase() !in names) {
                out.add(headers[i])
                out.add(headers[i + 1])
            }
            i += 2
        }
        return out.toTypedArray()
    }
}
