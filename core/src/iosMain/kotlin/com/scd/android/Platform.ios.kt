package com.scd.android

import platform.Foundation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.native.identityHashCode

actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual fun clockText(ms: Long): String {
    val sec = (ms / 1000L) + utcOffsetMinutes().toLong() * 60L
    val day = ((sec % 86_400L) + 86_400L) % 86_400L
    val h = (day / 3600L).toInt()
    val m = ((day % 3600L) / 60L).toInt()
    val s = (day % 60L).toInt()
    return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
}

actual fun fileExists(path: String): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

private val stripes = Array(256) { NSRecursiveLock() }

@OptIn(kotlin.experimental.ExperimentalNativeApi::class)
actual fun <T> locked(lock: Any, block: () -> T): T {
    val l = stripes[lock.identityHashCode() and 255]
    l.lock()
    try {
        return block()
    } finally {
        l.unlock()
    }
}

actual fun monoNanos(): Long = (NSProcessInfo.processInfo.systemUptime * 1_000_000_000.0).toLong()

@kotlin.concurrent.Volatile
private var cachedTzOffsetMinutes = 0
@kotlin.concurrent.Volatile
private var cachedTzAtNanos = -60_000_000_001L

actual fun utcOffsetMinutes(): Int {
    val now = monoNanos()
    if (now - cachedTzAtNanos >= 60_000_000_000L) {
        cachedTzOffsetMinutes = (NSTimeZone.localTimeZone.secondsFromGMT / 60).toInt()
        cachedTzAtNanos = now
    }
    return cachedTzOffsetMinutes
}

actual fun isUnreachable(e: Throwable): Boolean = e is UnreachableException

actual val IoDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO

actual fun isNetworkFailure(e: Throwable): Boolean = e is kotlinx.io.IOException

actual fun oneDecimal(v: Double): String {
    val scaled = kotlin.math.round(kotlin.math.abs(v) * 10).toLong()
    return (if (v < 0 && scaled != 0L) "-" else "") + "${scaled / 10}.${scaled % 10}"
}

actual fun currentRecapYear(): Int? {
    val formatter = NSDateFormatter().apply {
        locale = NSLocale(localeIdentifier = "en_US_POSIX")
        timeZone = NSTimeZone.localTimeZone
        dateFormat = "yyyy-MM-dd"
    }
    val parts = formatter.stringFromDate(NSDate()).split('-').map { it.toInt() }
    return recapYear(parts[0], parts[1], parts[2])
}
