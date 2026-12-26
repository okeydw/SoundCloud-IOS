package com.scd.android

import kotlinx.cinterop.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.AudioToolbox.*
import platform.CoreAudioTypes.*
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFURLCreateFromFileSystemRepresentation
import kotlin.math.sqrt

@OptIn(ExperimentalForeignApi::class)
internal suspend fun localWaveform(urn: String): List<Float>? = withContext(IoDispatcher) {
    val path = Downloads.localPath(urn) ?: StreamFiles.cached(urn) ?: return@withContext null
    readWaveformFile(path)
}

@OptIn(ExperimentalForeignApi::class)
internal suspend fun readWaveformFile(path: String, scan: AudioScan? = null): List<Float>? {
    if (path.isEmpty()) return null
    val context = currentCoroutineContext()
    return memScoped {
        val bytes = path.encodeToByteArray()
        val url = bytes.usePinned {
            CFURLCreateFromFileSystemRepresentation(null, it.addressOf(0).reinterpret(), bytes.size.toLong(), false)
        } ?: return@memScoped null
        val ref = alloc<ExtAudioFileRefVar>()
        val opened = try { ExtAudioFileOpenURL(url, ref.ptr) } finally { CFRelease(url) }
        if (opened != 0) return@memScoped null
        val file = ref.value ?: return@memScoped null
        try {
            val format = alloc<AudioStreamBasicDescription>()
            val size = alloc<UIntVar>()
            size.value = sizeOf<AudioStreamBasicDescription>().toUInt()
            if (ExtAudioFileGetProperty(file, kExtAudioFileProperty_FileDataFormat, size.ptr, format.ptr) != 0) return@memScoped null
            val channels = format.mChannelsPerFrame.toInt()
            if (channels !in 1..32 || !format.mSampleRate.isFinite() || format.mSampleRate <= 0.0) return@memScoped null
            scan?.configure((format.mSampleRate * channels).toInt())
            val length = alloc<LongVar>()
            size.value = sizeOf<LongVar>().toUInt()
            if (ExtAudioFileGetProperty(file, kExtAudioFileProperty_FileLengthFrames, size.ptr, length.ptr) != 0 || length.value <= 0) return@memScoped null
            val client = alloc<AudioStreamBasicDescription> {
                mFormatID = kAudioFormatLinearPCM
                mFormatFlags = kAudioFormatFlagIsFloat or kAudioFormatFlagIsPacked
                mSampleRate = format.mSampleRate
                mFramesPerPacket = 1u
                mChannelsPerFrame = channels.toUInt()
                mBitsPerChannel = 32u
                mBytesPerFrame = (channels * 4).toUInt()
                mBytesPerPacket = mBytesPerFrame
                mReserved = 0u
            }
            if (ExtAudioFileSetProperty(file, kExtAudioFileProperty_ClientDataFormat, sizeOf<AudioStreamBasicDescription>().toUInt(), client.ptr) != 0) return@memScoped null
            val capacity = 8192
            val samples = allocArray<FloatVar>(capacity * channels)
            val buffers = alloc<AudioBufferList>()
            buffers.mNumberBuffers = 1u
            val buffer = buffers.mBuffers[0]
            buffer.mNumberChannels = channels.toUInt()
            buffer.mData = samples
            val count = alloc<UIntVar>()
            val sums = DoubleArray(144)
            val counts = LongArray(sums.size)
            var position = 0L
            while (position < length.value) {
                context.ensureActive()
                count.value = minOf(capacity.toLong(), length.value - position).toUInt()
                buffer.mDataByteSize = count.value * client.mBytesPerFrame
                if (ExtAudioFileRead(file, count.ptr, buffers.ptr) != 0) return@memScoped null
                val frames = count.value.toInt()
                if (frames == 0) break
                if (frames !in 1..capacity) return@memScoped null
                if (scan != null) {
                    for (i in 0 until frames * channels) scan.sample(samples[i].toDouble())
                }
                for (i in 0 until frames step 8) {
                    val bin = ((position + i).toDouble() / length.value * sums.size).toInt().coerceIn(sums.indices)
                    for (channel in 0 until channels) {
                        val value = samples[i * channels + channel].toDouble()
                        sums[bin] += value * value
                        counts[bin]++
                    }
                }
                position += frames
            }
            if (position == 0L) return@memScoped null
            val peaks = sums.indices.map { sqrt(sums[it] / counts[it].coerceAtLeast(1)).toFloat() }
            val top = peaks.max().coerceAtLeast(0.001f)
            peaks.map { (it / top).coerceIn(0f, 1f) }
        } finally {
            ExtAudioFileDispose(file)
        }
    }
}

internal suspend fun measureIosAudio(urn: String, path: String) = withContext(IoDispatcher) {
    AudioProfiles.measure(urn, "file:" + StreamFiles.sizeOf(path) + ":" + StreamFiles.modified(path)) {
        val scan = AudioScan()
        if (readWaveformFile(path, scan) == null) null else scan.finish()
    }
}
