package com.scd.android

import kotlinx.coroutines.*
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.readByteArray

internal object MobileGateway {
    private val cleanup = CoroutineScope(SupervisorJob() + IoDispatcher)
    class Wire(
        private val check: () -> Unit = {},
        private val profile: HttpProfile = HttpProfile.GATEWAY,
        private val cancelled: () -> Boolean = { false },
    ) : RelayWire {
        override fun send(method: String, url: String, body: ByteArray?, json: Boolean): RelayReply {
            check()
            val req = HttpRequest(url, method, body = body?.let { HttpBody(it, if (json) "application/json" else "application/octet-stream") },
                profile = profile, forceNetwork = true, cancelCheck = cancelled)
            return Http.engine.stream(req) { stream ->
                val buf = ByteArray(8192)
                val bytes = Buffer()
                while (true) {
                    val n = stream.read(buf)
                    if (n <= 0) break
                    if (bytes.size + n > 131072) throw IOException("Oversized Pro gateway reply")
                    bytes.write(buf, 0, n)
                }
                RelayReply(stream.code, bytes.readByteArray(), stream.header("x-pro-end") == "1", stream.header("x-pro-total")?.toLongOrNull())
            }
        }

        override fun release(url: String) {
            cleanup.launch { runCatching { Http.engine.execute(HttpRequest(url, "DELETE", profile = HttpProfile.GATEWAY, discardBody = true)) } }
        }
    }

    fun route(req: HttpRequest): String? = Endpoints.activeNode.takeIf {
        it in ProRelay.nodes && !req.cacheOnly && ProRelay.target(req.url) != null
    }

    private fun open(node: String, req: HttpRequest, wire: RelayWire): RelayAnswer {
        val headers = req.headers + listOfNotNull(req.body?.contentType?.let { "Content-Type" to it })
        val upload = req.body?.bytes?.let { bytes ->
            RelayUpload(bytes.size.toLong()) { emit ->
                var at = 0
                while (at < bytes.size) {
                    val end = minOf(at + 8192, bytes.size)
                    emit(bytes.copyOfRange(at, end))
                    at = end
                }
            }
        }
        return ProRelay.open(node, req.method, req.url, headers, upload, wire)
    }

    private fun redirect(req: HttpRequest, answer: RelayAnswer): HttpRequest? {
        if (req.method !in setOf("GET", "HEAD") || answer.status !in setOf(301,302,303,307,308)) return null
        val ref = answer.headers.firstOrNull { it.first.equals("Location", true) }?.second ?: return null
        var url = HlsSource.resolve(req.url, ref)
        if (!url.startsWith("https://") || url.any { it == '\\' || it < ' ' }) throw IOException("Invalid redirect")
        val own = ProRelay.target(url) != null
        if (!own && '?' in url) {
            val kept = url.substringAfter('?').substringBefore('#').split('&').filterNot { it.substringBefore('=').equals("session_id", true) }
            url = url.substringBefore('?') + if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        }
        val safe = if (own) req.headers else req.headers.filter { it.first.lowercase() in setOf("accept", "range", "user-agent", "if-range") }
        return HttpRequest(url, req.method, safe, profile = req.profile, forceNetwork = req.forceNetwork, discardBody = req.discardBody)
    }

    suspend fun execute(node: String, req: HttpRequest): HttpResponse = withContext(IoDispatcher) {
        val job = coroutineContext.job
        val wireProfile = if (req.profile == HttpProfile.HEALTH) HttpProfile.HEALTH else HttpProfile.GATEWAY
        val wire = Wire(check = { job.ensureActive() }, profile = wireProfile, cancelled = { !job.isActive })
        val transfer = coroutineContext[AudioTransfer]
        var next = req
        repeat(11) {
            val answer = open(node, next, wire)
            try {
                val redirected = redirect(next, answer)
                if (redirected == null) {
                    val bytes = Buffer()
                    if (!req.discardBody) while (true) {
                        val part = answer.next() ?: break
                        bytes.write(part)
                        if (answer.status in 200..299 && part.isNotEmpty()) transfer?.advanced()
                    }
                    return@withContext HttpResponse(answer.status, answer.headers.associate { it.first.lowercase() to it.second }, bytes.readByteArray(), next.url)
                }
                next = redirected
            } finally { answer.close() }
            if (ProRelay.target(next.url) == null) return@withContext Http.engine.execute(next)
        }
        throw IOException("Too many redirects")
    }

    fun <T> stream(node: String, req: HttpRequest, block: (HttpStream) -> T): T {
        var next = req
        val wire = Wire()
        repeat(11) {
            val answer = open(node, next, wire)
            try {
                val redirected = redirect(next, answer)
                if (redirected == null) {
                    val pending = Buffer()
                    return block(object : HttpStream {
                        override val code = answer.status
                        override fun header(name: String) = answer.headers.firstOrNull { it.first.equals(name, true) }?.second
                        override fun read(buf: ByteArray): Int {
                            if (buf.isEmpty()) return 0
                            if (pending.size == 0L) pending.write(answer.next() ?: return -1)
                            return pending.readAtMostTo(buf)
                        }
                    })
                }
                next = redirected
            } finally { answer.close() }
            if (ProRelay.target(next.url) == null) return Http.engine.stream(next, block)
        }
        throw IOException("Too many redirects")
    }
}

