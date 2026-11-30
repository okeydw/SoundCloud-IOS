package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import platform.AVFoundation.*
import platform.Foundation.*
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class)
internal class VideoRangeAsset(private val stream: CoverStream) : NSObject(), AVAssetResourceLoaderDelegateProtocol {
    val asset = AVURLAsset.URLAssetWithURL(NSURL.URLWithString("scd-video://local/cover.mp4")!!, null)
    private val scope = MainScope()
    private val pending = mutableMapOf<AVAssetResourceLoadingRequest, Job>()

    init { asset.resourceLoader.setDelegate(this, dispatch_get_main_queue()) }

    @kotlinx.cinterop.ObjCSignatureOverride
    override fun resourceLoader(resourceLoader: AVAssetResourceLoader,
                                shouldWaitForLoadingOfRequestedResource: AVAssetResourceLoadingRequest): Boolean {
        val request = shouldWaitForLoadingOfRequestedResource
        request.contentInformationRequest?.apply {
            contentType = "public.mpeg-4"
            contentLength = stream.length
            byteRangeAccessSupported = true
        }
        val data = request.dataRequest
        if (data == null) { request.finishLoading(); return true }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                var pos = maxOf(data.currentOffset, data.requestedOffset)
                val end = if (data.requestsAllDataToEndOfResource) stream.length else
                    minOf(stream.length, data.requestedOffset + data.requestedLength)
                while (pos < end) {
                    val size = minOf(1024L * 1024, end - pos)
                    val block = range(pos, size)
                    if (block == null || block.length.toLong() != size) {
                        request.finishLoadingWithError(NSError.errorWithDomain(NSURLErrorDomain, NSURLErrorBadServerResponse, null))
                        return@launch
                    }
                    data.respondWithData(block)
                    pos += size
                }
                request.finishLoading()
            } finally { pending.remove(request) }
        }
        pending[request] = job
        job.start()
        return true
    }

    @kotlinx.cinterop.ObjCSignatureOverride
    override fun resourceLoader(resourceLoader: AVAssetResourceLoader, didCancelLoadingRequest: AVAssetResourceLoadingRequest) {
        pending.remove(didCancelLoadingRequest)?.cancel()
    }

    private suspend fun range(start: Long, size: Long): NSData? = suspendCancellableCoroutine { cont ->
        val path = stream.url + (if ('?' in stream.url) "&" else "?") + "range=$start-" + (start + size - 1)
        val req = NSMutableURLRequest.requestWithURL(NSURL.URLWithString(path)!!)
        req.setValue(stream.agent, forHTTPHeaderField = "User-Agent")
        val task = NSURLSession.sharedSession.dataTaskWithRequest(req) { bytes, response, error ->
            val status = (response as? NSHTTPURLResponse)?.statusCode
            if (cont.isActive) cont.resume(bytes.takeIf { error == null && status != null && status in 200L..299L })
        }
        cont.invokeOnCancellation { task.cancel() }
        task.resume()
    }

    fun close() {
        asset.resourceLoader.setDelegate(null, null)
        scope.cancel()
    }
}
