package com.scd.android

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

object Logs {
    private const val MAX = 2000
    private val lock = Any()
    private val buffer = ArrayDeque<String>()
    private var count = 0
    private var version by mutableIntStateOf(0)
    val lines: List<String> by derivedStateOf {
        version
        locked(lock) { buffer.toList() }
    }
    var totalCount by mutableIntStateOf(0)
        private set

    fun add(tag: String, msg: String) {
        val t = clockText(nowMillis())
        val line = "[$t] $tag · $msg"
        val total = locked(lock) {
            buffer.addFirst(line)
            while (buffer.size > MAX) buffer.removeLast()
            ++count
        }
        Snapshot.withMutableSnapshot {
            totalCount = total
            version++
        }
    }

    fun clear() {
        locked(lock) {
            buffer.clear()
            count = 0
        }
        Snapshot.withMutableSnapshot {
            totalCount = 0
            version++
        }
    }

    fun dump(): String = locked(lock) { buffer.joinToString("\n") }
}
