package com.scd.android

import com.scd.nativecore.scd_dsp_create
import com.scd.nativecore.scd_dsp_destroy
import com.scd.nativecore.scd_dsp_is_bypassed
import com.scd.nativecore.scd_dsp_process_interleaved_f32
import com.scd.nativecore.scd_dsp_process_planar_f32
import com.scd.nativecore.scd_dsp_reset
import com.scd.nativecore.scd_dsp_set_eq
import com.scd.nativecore.scd_dsp_set_fx
import com.scd.nativecore.scd_dsp_set_gain
import kotlinx.cinterop.*
import platform.AVFoundation.*
import platform.CoreFoundation.CFRelease
import platform.MediaToolbox.*
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class)
object IosEq {
    private const val FLAG_FLOAT = 1u
    private const val FLAG_NON_INTERLEAVED = 32u
    private const val TAP_POST_EFFECTS = 2u

    internal class TapState(val request: IosPitch?, val urn: String?) {
        val dsp = EqDsp()
        val fx = SoundFxDsp()
        var nativeHandle: ULong = 0uL
        var seenEq: EqParams? = null
        var seenFx: SoundFxParams? = null
        var seenStar: Boolean = false
        var seenGain: Float = Float.NaN
        var sourceFailures = 0
        @kotlin.concurrent.Volatile
        var sourceError = 0
        @kotlin.concurrent.Volatile
        var cancelled = false
        var attached = false
        @kotlin.concurrent.Volatile
        var processedFrames = 0L
        val watchdog = TapWatchdog()
        var pitch: IosPitchUnit? = null
        val trackGain = AudioProfiles.startingGain(urn)
        var gain = 1f
        var step = 0.001f
        var ready = false
        var float32 = false
        var nonInterleaved = false
        var channels = 2
        val channelPtrs = arrayOfNulls<CPointer<FloatVar>>(8)

        fun releaseNative() {
            val h = nativeHandle
            if (h != 0uL) {
                nativeHandle = 0uL
                scd_dsp_destroy(h)
            }
            seenEq = null
            seenFx = null
            seenStar = false
            seenGain = Float.NaN
        }
    }

    internal fun attach(item: AVPlayerItem, state: TapState, onDone: (Boolean) -> Unit = {}) {
        val request = state.request
        item.asset.loadValuesAsynchronouslyForKeys(listOf("tracks")) {
            dispatch_async(dispatch_get_main_queue()) {
                if (state.cancelled) {
                    onDone(false)
                    return@dispatch_async
                }
                var ok = false
                runCatching {
                    val track = item.asset.tracksWithMediaType(AVMediaTypeAudio).firstOrNull() as? AVAssetTrack
                    if (track == null) {
                        request?.failure = -4
                        return@runCatching
                    }
                    val tap = create(state)
                    if (tap == null) {
                        request?.failure = -4
                        return@runCatching
                    }
                    try {
                        val params = AVMutableAudioMixInputParameters()
                        params.setTrackID(track.trackID)
                        params.setAudioTapProcessor(tap)
                        val mix = AVMutableAudioMix()
                        mix.setInputParameters(listOf(params))
                        if (!state.cancelled) {
                            item.audioMix = mix
                            state.attached = true
                            ok = true
                        }
                    } finally {
                        CFRelease(tap)
                    }
                }.onFailure {
                    request?.failure = -4
                    Logs.add("eq", "tap attach failed: ${it::class.simpleName}")
                }
                onDone(ok)
            }
        }
    }

    private fun create(tapState: TapState): MTAudioProcessingTapRef? = memScoped {
        val state = StableRef.create(tapState)
        val callbacks = alloc<MTAudioProcessingTapCallbacks>()
        callbacks.version = 0
        callbacks.clientInfo = state.asCPointer()
        callbacks.`init` = staticCFunction(::tapInit).reinterpret()
        callbacks.finalize = staticCFunction(::tapFinalize).reinterpret()
        callbacks.prepare = staticCFunction(::tapPrepare).reinterpret()
        callbacks.unprepare = staticCFunction(::tapUnprepare).reinterpret()
        callbacks.process = staticCFunction(::tapProcess).reinterpret()
        val out = alloc<MTAudioProcessingTapRefVar>()
        out.value = null
        val status = MTAudioProcessingTapCreate(null, callbacks.ptr, TAP_POST_EFFECTS, out.ptr)
        val tap = out.value
        if (status != 0 || tap == null) {
            state.dispose()
            Logs.add("eq", "tap create failed: $status")
            null
        } else {
            tap
        }
    }

    internal fun stateOf(tap: COpaquePointer?): TapState? {
        if (tap == null) return null
        val storage = MTAudioProcessingTapGetStorage(tap.reinterpret()) ?: return null
        return storage.asStableRef<TapState>().get()
    }

    private fun u32(base: COpaquePointer, offset: Long): UInt =
        interpretCPointer<UIntVar>(base.rawValue + offset)!!.pointed.value

    internal fun prepare(state: TapState, format: COpaquePointer) {
        state.ready = false
        state.releaseNative()
        val rate = interpretCPointer<DoubleVar>(format.rawValue)!!.pointed.value
        if (!rate.isFinite() || rate < 8_000 || rate > 384_000) return
        if (u32(format, 8) != 0x6c70636du) return
        val flags = u32(format, 12)
        val channels = u32(format, 28).toInt()
        val bits = u32(format, 32).toInt()
        state.float32 = (flags and FLAG_FLOAT) != 0u && bits == 32
        state.nonInterleaved = (flags and FLAG_NON_INTERLEAVED) != 0u
        state.step = (50.0 / rate).toFloat()
        state.gain = 1f
        state.channels = channels.coerceIn(1, 8)
        val safeRate = rate.toInt().coerceAtLeast(8_000)
        state.dsp.configure(safeRate, state.channels)
        state.fx.configure(safeRate, state.channels)
        if (state.float32 && channels in 1..8) {
            state.nativeHandle = scd_dsp_create(safeRate.toUInt(), state.channels.toUShort())
        }
        state.ready = state.float32 && channels in 1..8
    }

    private fun syncNative(state: TapState, target: Float) {
        val handle = state.nativeHandle
        val eq = EqLive.params
        if (eq !== state.seenEq) {
            state.seenEq = eq
            eq.gains.usePinned {
                val en: UByte = if (eq.enabled) 1u else 0u
                val hp: UByte = 1u
                scd_dsp_set_eq(handle, en, it.addressOf(0), hp, eq.preamp)
            }
        }
        val fx = SoundFxLive.params
        val star = Prefs.star
        if (fx != state.seenFx || star != state.seenStar) {
            state.seenFx = fx
            state.seenStar = star
            val prem: UByte = if (star) 1u else 0u
            val ed: UByte = if (fx.eightD) 1u else 0u
            if (fx.enabled) {
                scd_dsp_set_fx(handle, prem, fx.reverb, fx.room, fx.warmth, ed, fx.eightDHz, fx.bassDb)
            } else {
                scd_dsp_set_fx(handle, prem, 0f, fx.room, fx.warmth, 0u, fx.eightDHz, 0f)
            }
        }
        if (target != state.seenGain) {
            state.seenGain = target
            scd_dsp_set_gain(handle, target)
        }
    }

    internal fun process(state: TapState, list: COpaquePointer, frames: Int) {
        if (!state.ready || frames <= 0) return
        val buffers = u32(list, 0).toInt()
        if (buffers <= 0) return
        fun fits(index: Int, channels: Int): Boolean {
            val offset = 8L + index * 16L
            return u32(list, offset) == channels.toUInt() &&
                u32(list, offset + 4L).toULong() >= frames.toULong() * channels.toULong() * 4uL
        }
        fun data(index: Int): CPointer<FloatVar>? =
            interpretCPointer<COpaquePointerVar>(list.rawValue + 8L + index * 16L + 8L)!!.pointed.value?.reinterpret()
        val target = if (EqLive.normalizeVolume) (AudioProfiles.get(state.urn)?.gain ?: state.trackGain) else 1f
        val handle = state.nativeHandle
        if (handle != 0uL) {
            syncNative(state, target)
            if (scd_dsp_is_bypassed(handle) != 0u.toUByte()) return
            if (state.nonInterleaved) {
                val ch = state.channels
                if (buffers < ch) return
                for (c in 0 until ch) {
                    if (!fits(c, 1)) return
                    state.channelPtrs[c] = data(c) ?: return
                }
                val rc = memScoped {
                    val planes = allocArray<CPointerVar<FloatVar>>(ch)
                    for (c in 0 until ch) planes[c] = state.channelPtrs[c]
                    scd_dsp_process_planar_f32(handle, planes, frames.toUInt(), ch.toUShort())
                }
                if (rc == 0) return
            } else {
                val ch = state.channels
                if (!fits(0, ch)) return
                val p = data(0) ?: return
                val rc = scd_dsp_process_interleaved_f32(handle, p, frames.toUInt(), ch.toUShort())
                if (rc == 0) return
            }
        }
        val dsp = state.dsp
        val fx = state.fx
        if (target == 1f && state.gain == 1f && dsp.bypassBuffer() && fx.bypassBuffer()) return
        dsp.beginBlock()
        fx.beginBlock()
        val step = state.step
        if (state.nonInterleaved) {
            val ch = state.channels
            if (buffers < ch) return
            for (c in 0 until ch) {
                if (!fits(c, 1)) return
                state.channelPtrs[c] = data(c) ?: return
            }
            if (ch == 2) {
                val pL = state.channelPtrs[0] ?: return
                val pR = state.channelPtrs[1] ?: return
                for (i in 0 until frames) {
                    if (i == 0 || dsp.isRamping || fx.isRamping || (i and 63) == 0) {
                        dsp.beginFrame()
                        fx.beginFrame()
                    }
                    if (state.gain != target) state.gain += (target - state.gain).coerceIn(-step, step)
                    val g = state.gain
                    if (dsp.bypass && fx.bypass && g == 1f) continue
                    val eqL = if (dsp.bypass) pL[i].toDouble() else dsp.process(0, pL[i].toDouble())
                    val eqR = if (dsp.bypass) pR[i].toDouble() else dsp.process(1, pR[i].toDouble())
                    if (!fx.bypass) {
                        fx.processStereoInPlace(eqL, eqR)
                        pL[i] = softLimit(fx.outL * g).toFloat()
                        pR[i] = softLimit(fx.outR * g).toFloat()
                    } else {
                        pL[i] = softLimit(eqL * g).toFloat()
                        pR[i] = softLimit(eqR * g).toFloat()
                    }
                }
                return
            }
            for (i in 0 until frames) {
                if (i == 0 || dsp.isRamping || fx.isRamping || (i and 63) == 0) {
                    dsp.beginFrame()
                    fx.beginFrame()
                }
                if (state.gain != target) state.gain += (target - state.gain).coerceIn(-step, step)
                val g = state.gain
                if (dsp.bypass && fx.bypass && g == 1f) continue
                if (ch >= 2 && !fx.bypass) {
                    val pL = state.channelPtrs[0] ?: continue
                    val pR = state.channelPtrs[1] ?: continue
                    val eqL = if (dsp.bypass) pL[i].toDouble() else dsp.process(0, pL[i].toDouble())
                    val eqR = if (dsp.bypass) pR[i].toDouble() else dsp.process(1, pR[i].toDouble())
                    fx.processStereoInPlace(eqL, eqR)
                    pL[i] = softLimit(fx.outL * g).toFloat()
                    pR[i] = softLimit(fx.outR * g).toFloat()
                    for (c in 2 until ch) {
                        val p = state.channelPtrs[c] ?: continue
                        val eq = if (dsp.bypass) p[i].toDouble() else dsp.process(c, p[i].toDouble())
                        p[i] = softLimit(eq * g).toFloat()
                    }
                } else {
                    for (c in 0 until ch) {
                        val p = state.channelPtrs[c] ?: continue
                        val eq = if (dsp.bypass) p[i].toDouble() else dsp.process(c, p[i].toDouble())
                        val out = if (ch == 1 && !fx.bypass) fx.processMono(eq) else eq
                        p[i] = softLimit(out * g).toFloat()
                    }
                }
            }
        } else {
            val ch = state.channels
            if (!fits(0, ch)) return
            val p = data(0) ?: return
            var at = 0
            for (i in 0 until frames) {
                if (i == 0 || dsp.isRamping || fx.isRamping || (i and 63) == 0) {
                    dsp.beginFrame()
                    fx.beginFrame()
                }
                if (state.gain != target) state.gain += (target - state.gain).coerceIn(-step, step)
                val g = state.gain
                if (dsp.bypass && fx.bypass && g == 1f) {
                    at += ch
                    continue
                }
                if (ch >= 2 && !fx.bypass) {
                    val eqL = if (dsp.bypass) p[at].toDouble() else dsp.process(0, p[at].toDouble())
                    val eqR = if (dsp.bypass) p[at + 1].toDouble() else dsp.process(1, p[at + 1].toDouble())
                    fx.processStereoInPlace(eqL, eqR)
                    p[at] = softLimit(fx.outL * g).toFloat()
                    p[at + 1] = softLimit(fx.outR * g).toFloat()
                    for (c in 2 until ch) {
                        val eq = if (dsp.bypass) p[at + c].toDouble() else dsp.process(c, p[at + c].toDouble())
                        p[at + c] = softLimit(eq * g).toFloat()
                    }
                    at += ch
                } else {
                    for (c in 0 until ch) {
                        val eq = if (dsp.bypass) p[at].toDouble() else dsp.process(c, p[at].toDouble())
                        val out = if (ch == 1 && !fx.bypass) fx.processMono(eq) else eq
                        p[at] = softLimit(out * g).toFloat()
                        at++
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun tapInit(tap: COpaquePointer?, clientInfo: COpaquePointer?, storageOut: COpaquePointer?) {
    storageOut?.reinterpret<COpaquePointerVar>()?.pointed?.value = clientInfo
}

@OptIn(ExperimentalForeignApi::class)
private fun tapFinalize(tap: COpaquePointer?) {
    runCatching {
        val storage = tap?.let { MTAudioProcessingTapGetStorage(it.reinterpret()) } ?: return
        val ref = storage.asStableRef<IosEq.TapState>()
        ref.get().releaseNative()
        ref.get().pitch?.dispose()
        ref.dispose()
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun tapPrepare(tap: COpaquePointer?, maxFrames: Long, format: COpaquePointer?) {
    runCatching {
        val state = IosEq.stateOf(tap) ?: return
        state.pitch?.dispose()
        state.pitch = null
        IosEq.prepare(state, format ?: return)
        val request = state.request ?: return
        request.failure = 0
        if (tap != null && state.ready) {
            state.pitch = IosPitchUnit.create(tap.reinterpret(), format.reinterpret(), maxFrames, request)
        }
        if (state.pitch == null && request.failure == 0) request.failure = -3
    }.onFailure {
        IosEq.stateOf(tap)?.request?.failure = -3
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun tapUnprepare(tap: COpaquePointer?) {
    runCatching {
        IosEq.stateOf(tap)?.let {
            it.ready = false
            it.releaseNative()
            it.pitch?.dispose()
            it.pitch = null
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun tapProcess(
    tap: COpaquePointer?,
    numberFrames: Long,
    flags: UInt,
    bufferList: COpaquePointer?,
    numberFramesOut: COpaquePointer?,
    flagsOut: COpaquePointer?,
) {
    if (tap == null || bufferList == null || numberFramesOut == null) return
    numberFramesOut.reinterpret<LongVar>().pointed.value = 0L
    flagsOut?.reinterpret<UIntVar>()?.pointed?.value = 0u
    val state = IosEq.stateOf(tap)
    if ((flags and kMTAudioProcessingTapFlag_StartOfStream) != 0u) {
        if (state != null && state.nativeHandle != 0uL) scd_dsp_reset(state.nativeHandle)
        state?.dsp?.reset()
        state?.fx?.reset()
    }
    val pitch = state?.pitch
    var processed = false
    if (pitch != null && state.request?.failure == 0) {
        try {
            pitch.process(numberFrames.toInt(), flags, bufferList.reinterpret(), numberFramesOut.reinterpret(), flagsOut?.reinterpret())
            processed = true
        } catch (_: Exception) {
            state.request.failure = -2
        }
    }
    if (!processed) {
        val status = MTAudioProcessingTapGetSourceAudio(
            tap.reinterpret(), numberFrames, bufferList.reinterpret(), flagsOut?.reinterpret(), null, numberFramesOut.reinterpret(),
        )
        if (status != 0) {
            if (state != null && ++state.sourceFailures >= 3) state.sourceError = status
            return
        }
        if (state != null) {
            state.sourceFailures = 0
            state.sourceError = 0
        }
    }
    runCatching {
        val frames = numberFramesOut.reinterpret<LongVar>().pointed.value.toInt()
        if (state != null && frames > 0) {
            state.processedFrames += frames.toLong()
            IosEq.process(state, bufferList, frames)
        }
    }.onFailure {
        runCatching {
            IosEq.stateOf(tap)?.let { state ->
                state.ready = false
                state.releaseNative()
                state.dsp.reset()
                state.fx.reset()
            }
        }
    }
}
