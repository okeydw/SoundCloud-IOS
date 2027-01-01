package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.io.IOException
import platform.Foundation.*
import platform.darwin.NSObject
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object StreamPrefetch : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    object Key : kotlin.coroutines.CoroutineContext.Key<StreamPrefetch>
}

class DarwinHttpEngine : HttpEngine {
    private val sessions = HashMap<HttpProfile, NSURLSession>()

    private class Limits(val request: Double, val resource: Double, val noCache: Boolean = false)

    private fun limits(p: HttpProfile): Limits = when (p) {
        HttpProfile.BASE -> Limits(60.0, 600.0)
        HttpProfile.API -> Limits(45.0, 60.0)
        HttpProfile.MUTATE -> Limits(60.0, 90.0)
        HttpProfile.SLOW -> Limits(180.0, 180.0)
        HttpProfile.PROBE -> Limits(8.0, 8.0)
        HttpProfile.SHORT_LINK -> Limits(8.0, 8.0, noCache = true)
        HttpProfile.LOGOUT -> Limits(15.0, 15.0)
        HttpProfile.REFRESH -> Limits(45.0, 45.0)
        HttpProfile.GATEWAY -> Limits(10.0, 20.0, noCache = true)
        HttpProfile.VOLUME -> Limits(6.0, 20.0, noCache = true)
        HttpProfile.QUICK -> Limits(10.0, 12.0, noCache = true)
        HttpProfile.HEALTH -> Limits(8.0, 10.0, noCache = true)
        HttpProfile.IMAGE -> Limits(5.0, 12.0, noCache = true)
        HttpProfile.ANON -> Limits(8.0, 12.0, noCache = true)
        HttpProfile.ANON_HOME -> Limits(20.0, 30.0, noCache = true)
    }

    private val sessionLock = NSLock()
    private val redirectGuard = RedirectGuard()

    private fun session(p: HttpProfile): NSURLSession {
        sessionLock.lock()
        try {
            return sessionFor(p)
        } finally {
            sessionLock.unlock()
        }
    }

    private fun sessionFor(p: HttpProfile): NSURLSession =
        sessions.getOrPut(p) {
            val l = limits(p)
            val config = if (p == HttpProfile.GATEWAY || p == HttpProfile.HEALTH) NSURLSessionConfiguration.ephemeralSessionConfiguration else NSURLSessionConfiguration.defaultSessionConfiguration
            config.timeoutIntervalForRequest = l.request
            config.timeoutIntervalForResource = l.resource
            config.HTTPMaximumConnectionsPerHost = if (p == HttpProfile.HEALTH || p == HttpProfile.IMAGE) 16 else 8
            if (l.noCache) config.URLCache = null
            NSURLSession.sessionWithConfiguration(config, delegate = redirectGuard, delegateQueue = null)
        }

    fun onNetworkChanged() {
        val invalidated = ArrayList<NSURLSession>(8)
        sessionLock.lock()
        try {
            sessions.remove(HttpProfile.HEALTH)?.let(invalidated::add)
            sessions.remove(HttpProfile.QUICK)?.let(invalidated::add)
            sessions.remove(HttpProfile.GATEWAY)?.let(invalidated::add)
            sessions.remove(HttpProfile.IMAGE)?.let(invalidated::add)
            sessions.remove(HttpProfile.BASE)?.let(invalidated::add)
            sessions.remove(HttpProfile.API)?.let(invalidated::add)
            sessions.remove(HttpProfile.MUTATE)?.let(invalidated::add)
            sessions.remove(HttpProfile.SLOW)?.let(invalidated::add)
        } finally {
            sessionLock.unlock()
        }
        invalidated.forEach { it.finishTasksAndInvalidate() }
    }

    private fun request(r: HttpRequest): NSMutableURLRequest {
        val url = NSURL.URLWithString(r.url) ?: throw IOException("bad url")
        val req = NSMutableURLRequest.requestWithURL(url)
        req.setHTTPMethod(r.method)
        r.headers.forEach { (k, v) -> req.setValue(v, forHTTPHeaderField = k) }
        r.body?.let { b ->
            req.setHTTPBody(b.bytes.toNSData())
            b.contentType?.let { req.setValue(it, forHTTPHeaderField = "Content-Type") }
        }
        if (r.cacheOnly) req.setCachePolicy(NSURLRequestReturnCacheDataDontLoad)
        else if (r.forceNetwork) req.setCachePolicy(NSURLRequestReloadIgnoringLocalCacheData)
        return req
    }

    override suspend fun execute(req: HttpRequest): HttpResponse {
        val ns = request(req)
        val session = session(req.profile)
        val context = kotlin.coroutines.coroutineContext
        val transfer = context[AudioTransfer]
        if (req.profile == HttpProfile.SLOW && (context[PlaybackTransfer] != null || context[StreamPrefetch.Key] != null)) {
            ns.setTimeoutInterval(25.0)
        }
        var counter: (() -> Long)? = null
        var received = false
        try {
            val result = suspendCancellableCoroutine<HttpResponse> { cont ->
                val task = session.dataTaskWithRequest(ns) { data: NSData?, response: NSURLResponse?, error: NSError? ->
                    if (error != null) {
                        if (cont.isActive) cont.resumeWithException(error.toIo())
                    } else {
                        val http = response as? NSHTTPURLResponse
                        val out = HttpResponse(
                            code = http?.statusCode?.toInt() ?: 0,
                            headers = http.headerMap(),
                            body = if (req.discardBody) ByteArray(0) else data?.toByteArray() ?: ByteArray(0),
                            finalUrl = response?.URL?.absoluteString ?: req.url,
                        )
                        if (cont.isActive) cont.resume(out)
                    }
                }
                if (transfer != null) {
                    task.priority = 0.25f
                    val read = { task.countOfBytesReceived }
                    counter = read
                    transfer.register(read)
                } else if (context[PlaybackTransfer] != null) {
                    task.priority = 1.0f
                }
                cont.invokeOnCancellation { task.cancel() }
                task.resume()
            }
            received = result.isSuccessful && result.body.isNotEmpty()
            return result
        } finally {
            counter?.let { transfer?.finish(it, received) }
        }
    }

    override fun <T> stream(req: HttpRequest, block: (HttpStream) -> T): T {
        val ns = request(req)
        val sem = dispatch_semaphore_create(0)
        var result: HttpResponse? = null
        var failure: Throwable? = null
        val task = session(req.profile).dataTaskWithRequest(ns) { data: NSData?, response: NSURLResponse?, error: NSError? ->
            if (error != null) {
                failure = error.toIo()
            } else {
                val http = response as? NSHTTPURLResponse
                result = HttpResponse(
                    http?.statusCode?.toInt() ?: 0,
                    http.headerMap(),
                    data?.toByteArray() ?: ByteArray(0),
                    response?.URL?.absoluteString ?: req.url,
                )
            }
            dispatch_semaphore_signal(sem)
        }
        task.resume()
        val cancelCheck = req.cancelCheck
        if (cancelCheck == null) {
            dispatch_semaphore_wait(sem, DISPATCH_TIME_FOREVER)
        } else {
            while (dispatch_semaphore_wait(sem, dispatch_time(DISPATCH_TIME_NOW, 100_000_000L)) != 0L) {
                if (cancelCheck()) {
                    task.cancel()
                    throw IOException("cancelled")
                }
            }
        }
        failure?.let { throw it }
        val res = result ?: throw IOException("no response")
        var pos = 0
        return block(object : HttpStream {
            override val code: Int = res.code
            override fun header(name: String): String? = res.header(name)
            override fun read(buf: ByteArray): Int {
                if (pos >= res.body.size) return -1
                val n = minOf(buf.size, res.body.size - pos)
                res.body.copyInto(buf, 0, pos, pos + n)
                pos += n
                return n
            }
        })
    }
}

private val proRelayHosts = ProRelay.nodes.mapTo(HashSet()) { "$it.pro.scnative.dev" }

private class RedirectGuard : NSObject(), NSURLSessionTaskDelegateProtocol {
    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) {
        if (task.originalRequest?.valueForHTTPHeaderField(PROBE_HEADER) != null) {
            completionHandler(null)
            return
        }
        if (task.originalRequest?.URL?.host in proRelayHosts) {
            completionHandler(null)
            return
        }
        val target = newRequest.URL?.absoluteString.orEmpty()
        if (Endpoints.trustedUrl(target)) {
            val source = willPerformHTTPRedirection.URL?.absoluteString ?: task.originalRequest?.URL?.absoluteString.orEmpty()
            val routed = StreamRedirect.route(source, target)
            if (routed == target) {
                completionHandler(newRequest)
                return
            }
            val url = routed?.let { NSURL.URLWithString(it) }
            val redirected = newRequest.mutableCopy() as? NSMutableURLRequest
            if (url == null || redirected == null) {
                completionHandler(null)
                return
            }
            redirected.setURL(url)
            redirected.setValue(null, forHTTPHeaderField = "x-session-id")
            redirected.setValue(null, forHTTPHeaderField = "Authorization")
            redirected.setValue(null, forHTTPHeaderField = "Cookie")
            completionHandler(redirected)
            return
        }
        val clean = newRequest.mutableCopy() as? NSMutableURLRequest
        if (clean == null) {
            completionHandler(null)
            return
        }
        clean.setValue(null, forHTTPHeaderField = "x-session-id")
        clean.setValue(null, forHTTPHeaderField = "Authorization")
        clean.setValue(null, forHTTPHeaderField = "Cookie")
        val parts = newRequest.URL?.let { NSURLComponents.componentsWithURL(it, resolvingAgainstBaseURL = false) }
        val items = parts?.queryItems?.filterIsInstance<NSURLQueryItem>()
        if (parts != null && items != null && items.any { it.name == "session_id" }) {
            val kept = items.filter { it.name != "session_id" }
            parts.queryItems = kept.ifEmpty { null }
            parts.URL?.let { clean.setURL(it) }
        }
        completionHandler(clean)
    }
}

private val unreachableCodes = setOf(-1003L, -1004L, -1006L, -1009L, -1200L)

internal class AudioNetworkFailure(val code: Long, val host: String?, phase: Int?) :
    UnreachableException("URL error $code", phase)

internal class AudioTransferFailure(val code: Long, val host: String?) : IOException("URL error $code")

private fun NSError.toIo(): IOException {
    if (domain != NSURLErrorDomain) return IOException(localizedDescription)
    val host = (userInfo[NSURLErrorFailingURLErrorKey] as? NSURL)?.host
    if (code == -1001L || code == -1005L) return AudioTransferFailure(code, host)
    if (code !in unreachableCodes) return IOException(localizedDescription)
    val phase = when (code) {
        -1003L, -1006L -> 0
        -1004L -> 1
        -1200L -> 2
        else -> null
    }
    return AudioNetworkFailure(code, host, phase)
}

private fun NSHTTPURLResponse?.headerMap(): Map<String, String> {
    val out = HashMap<String, String>()
    this?.allHeaderFields?.forEach { (k, v) ->
        val key = k as? String ?: return@forEach
        out[key.lowercase()] = v?.toString().orEmpty()
    }
    return out
}

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

@OptIn(ExperimentalForeignApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
