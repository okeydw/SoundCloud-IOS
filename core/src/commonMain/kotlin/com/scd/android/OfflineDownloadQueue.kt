package com.scd.android

internal class PendingDownload(val track: Track, val key: String?) {
    var retryAt = 0L
    var cancelled = false
}

internal class OfflineDownloadQueue {
    private val entries = ArrayDeque<PendingDownload>()

    fun add(track: Track, key: String?) { entries.addLast(PendingDownload(track, key)) }

    fun poll(now: Long): PendingDownload? {
        val index = entries.indexOfFirst { it.retryAt <= now }
        return if (index >= 0) entries.removeAt(index) else null
    }

    fun waitMillis(now: Long): Long? = entries.minOfOrNull { (it.retryAt - now).coerceAtLeast(0L) }

    fun defer(item: PendingDownload, now: Long): Boolean {
        if (item.cancelled || item.retryAt != 0L) return false
        item.retryAt = now + 30_000L
        entries.addLast(item)
        return true
    }

    fun hasList(key: String) = entries.any { it.key == key }

    fun cancel(key: String): Set<String> {
        val removed = entries.filter { it.key == key }.map { it.track.urn }.toSet()
        entries.removeAll { it.key == key }
        return removed
    }
}
