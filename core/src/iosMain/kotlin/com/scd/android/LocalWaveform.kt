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
            val totalFrames = length.value
            val sampleRate = format.mSampleRate
            val durationSec = totalFrames.toDouble() / sampleRate

            if (scan == null && durationSec > 240.0) {
                val buckets = 144
                val sums = DoubleArray(buckets)
                val counts = LongArray(buckets)
                for (b in 0 until buckets) {
                    context.ensureActive()
                    val target = ((totalFrames.toDouble() * b) / buckets).toLong().coerceIn(0L, totalFrames - 1L)
                    if (ExtAudioFileSeek(file, target) != 0) continue
                    val toRead = minOf(1024L, totalFrames - target).coerceAtLeast(1L)
                    count.value = toRead.toUInt()
                    buffer.mDataByteSize = count.value * client.mBytesPerFrame
                    if (ExtAudioFileRead(file, count.ptr, buffers.ptr) != 0) continue
                    val frames = count.value.toInt()
                    for (i in 0 until frames step 2) {
                        for (channel in 0 until channels) {
                            val value = samples[i * channels + channel].toDouble()
                            if (value.isFinite()) {
                                sums[b] += value * value
                                counts[b]++
                            }
                        }
                    }
                }
                val peaks = sums.indices.map { sqrt(sums[it] / counts[it].coerceAtLeast(1)).toFloat() }
                val top = peaks.max().coerceAtLeast(0.001f)
                return@memScoped peaks.map { (it / top).coerceIn(0f, 1f) }
            }

            if (scan != null && durationSec > 360.0) {
                val rate = (sampleRate * channels).toInt().coerceAtLeast(1)
                val durationMs = (durationSec * 1000.0).toLong()
                val edgeFrames = (sampleRate * 12.0).toLong().coerceAtMost(totalFrames)
                val midWindowFrames = (sampleRate * 1.2).toLong().coerceAtLeast(1L)

                suspend fun readRange(startFrame: Long, maxFrames: Long, onSample: (Double, Long) -> Unit) {
                    if (ExtAudioFileSeek(file, startFrame.coerceIn(0L, totalFrames - 1L)) != 0) return
                    var pos = startFrame.coerceAtLeast(0L)
                    val end = (pos + maxFrames).coerceAtMost(totalFrames)
                    while (pos < end) {
                        context.ensureActive()
                        val want = minOf(capacity.toLong(), end - pos).toUInt()
                        count.value = want
                        buffer.mDataByteSize = count.value * client.mBytesPerFrame
                        if (ExtAudioFileRead(file, count.ptr, buffers.ptr) != 0) break
                        val frames = count.value.toInt()
                        if (frames <= 0 || frames > capacity) break
                        val baseMs = (pos.toDouble() / sampleRate * 1000.0).toLong()
                        for (i in 0 until frames * channels) {
                            onSample(samples[i].toDouble(), baseMs)
                        }
                        pos += frames
                    }
                }

                var leadPower = 0.0
                var leadCount = 0
                var firstSoundMs = -1L
                var winMs = 0L
                readRange(0L, edgeFrames) { s, ms ->
                    val x = if (s.isFinite()) s else 0.0
                    scan.sample(x)
                    if (firstSoundMs < 0L) {
                        if (leadCount == 0) winMs = ms
                        leadPower += x * x
                        leadCount++
                        if (leadCount >= rate / 20) {
                            if (leadPower / leadCount >= 1e-5) firstSoundMs = winMs
                            leadPower = 0.0
                            leadCount = 0
                        }
                    }
                }

                val midStart = edgeFrames
                val midEnd = (totalFrames - edgeFrames).coerceAtLeast(midStart)
                val midSpan = (midEnd - midStart).coerceAtLeast(1L)
                for (i in 0 until 16) {
                    val start = midStart + (midSpan.toDouble() * i / 16).toLong()
                    readRange(start, midWindowFrames) { s, _ -> scan.sample(s) }
                }

                var tailPower = 0.0
                var tailCount = 0
                var lastSoundMs = -1L
                readRange((totalFrames - edgeFrames).coerceAtLeast(0L), edgeFrames) { s, ms ->
                    val x = if (s.isFinite()) s else 0.0
                    scan.sample(x)
                    tailPower += x * x
                    tailCount++
                    if (tailCount >= rate / 20) {
                        if (tailPower / tailCount >= 1e-5) lastSoundMs = ms + 50L
                        tailPower = 0.0
                        tailCount = 0
                    }
                }

                val leadMs = if (firstSoundMs >= 1500L) firstSoundMs - 50L else 0L
                val tailMs = if (lastSoundMs >= 0L && durationMs - lastSoundMs >= 1500L) lastSoundMs + 300L else 0L
                scan.setEdges(leadMs, tailMs)
                scan.setKnownDuration(durationMs)
                return@memScoped listOf(0.5f)
            }

            val sums = DoubleArray(144)
            val counts = LongArray(sums.size)
            var position = 0L
            while (position < totalFrames) {
                context.ensureActive()
                count.value = minOf(capacity.toLong(), totalFrames - position).toUInt()
                buffer.mDataByteSize = count.value * client.mBytesPerFrame
                if (ExtAudioFileRead(file, count.ptr, buffers.ptr) != 0) return@memScoped null
                val frames = count.value.toInt()
                if (frames == 0) break
                if (frames !in 1..capacity) return@memScoped null
                if (scan != null) {
                    for (i in 0 until frames * channels) scan.sample(samples[i].toDouble())
                }
                for (i in 0 until frames step 8) {
                    val bin = ((position + i).toDouble() / totalFrames * sums.size).toInt().coerceIn(sums.indices)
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
