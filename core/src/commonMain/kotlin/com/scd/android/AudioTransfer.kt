package com.scd.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

internal object PlaybackTransfer : CoroutineContext.Key<PlaybackPriority>

internal object PlaybackPriority : AbstractCoroutineContextElement(PlaybackTransfer) {
    private val loads = MutableStateFlow(0)

    fun launch(scope: CoroutineScope, load: suspend CoroutineScope.() -> Unit) = scope.launch(PlaybackPriority) {
        loads.update { it + 1 }
        try {
            load()
        } finally {
            loads.update { it - 1 }
        }
    }

    suspend fun yieldToPlayer() {
        if (loads.value > 0) withTimeoutOrNull(5_000L) { loads.first { it == 0 } }
    }
}

internal class AudioTransfer(private val clockMs: () -> Long = { monoNanos() / 1_000_000L }) :
    AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AudioTransfer>

    private val counters = mutableMapOf<() -> Long, Long>()
    private var lastProgress = clockMs()

    fun register(counter: () -> Long) = locked(counters) { counters[counter] = 0L }

    fun finish(counter: () -> Long, received: Boolean) = locked(counters) {
        counters.remove(counter)
        if (received) lastProgress = clockMs()
    }

    fun advanced() = locked(counters) { lastProgress = clockMs() }

    fun stalled(): Boolean = locked(counters) {
        val now = clockMs()
        for (entry in counters.entries) {
            val bytes = entry.key()
            if (bytes > entry.value) {
                lastProgress = now
                entry.setValue(bytes)
            }
        }
        now - lastProgress >= 30_000L
    }

    suspend fun <T> run(block: suspend () -> T): T? = coroutineScope {
        val work = async(this@AudioTransfer) { block() }
        while (!work.isCompleted) {
            if (withTimeoutOrNull(1_000L) { work.join(); true } == true) break
            if (stalled()) {
                work.cancel()
                return@coroutineScope null
            }
        }
        work.await()
    }
}
