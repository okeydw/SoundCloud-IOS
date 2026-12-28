@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.scd.android

import com.scd.nativecore.*
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.toKString
import kotlinx.serialization.json.*
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

internal object IosNativeCore : CoreBackend {
    private val workers = NSOperationQueue().apply { maxConcurrentOperationCount = 12 }

    fun init() {
        runCatching {
            val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String
            val input = buildJsonObject {
                put("dataDir", "${Dirs.files}/soundcloud-core")
                put("cacheDir", "${caches ?: Dirs.files}/soundcloud-core-cache")
                put("version", platform.Foundation.NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0")
            }
            val result = Json.parseToJsonElement(read(scd_core_init(input.toString()))).jsonObject
            check(result["error"] == null)
            CoreGateway.backend = this
            Logs.add("core", "network and library cache ready")
        }.onFailure { Logs.add("core", "native initialization failed") }
    }

    private fun read(pointer: CPointer<ByteVar>?): String {
        check(pointer != null)
        return try { pointer.toKString() } finally { scd_core_free(pointer) }
    }

    override fun prepare(): Long = scd_core_prepare().toLong()
    override fun cancel(id: Long) = scd_core_cancel(id.toULong())
    override fun cache(input: String): String = read(scd_core_cache(input))
    override fun execute(input: String, complete: (String) -> Unit) {
        workers.addOperationWithBlock {
            val response = runCatching { read(scd_core_execute(input)) }.getOrElse { "{\"error\":\"Core bridge failed\"}" }
            complete(response)
        }
    }
}
