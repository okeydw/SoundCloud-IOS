package com.scd.android

import kotlinx.coroutines.withContext

internal suspend fun inspectNetwork(url: String, pro: String?, volume: Boolean): NetworkReading = withContext(IoDispatcher) {
    val req = HttpRequest(url, profile = if (volume) HttpProfile.VOLUME else HttpProfile.QUICK, forceNetwork = true, discardBody = !volume)
    try {
        val result = if (pro != null) MobileGateway.execute(pro, req) else Http.engine.execute(req)
        val ok = if (!volume) null else {
            val digest = result.header("x-probe-sha256")
            result.isSuccessful && result.body.size.toLong() == Endpoints.PROBE_BYTES &&
                (digest == null || Sha256().apply { update(result.body) }.digest().toHex().equals(digest, true))
        }
        NetworkReading(result.code, volumeOk = ok)
    } catch (e: UnreachableException) { NetworkReading(failedPhase = e.phase) }
}

