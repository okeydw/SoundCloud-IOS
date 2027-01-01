package com.scd.android

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "$m:" + s.toString().padStart(2, '0')
}

expect fun oneDecimal(v: Double): String

fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> oneDecimal(n / 1_000_000.0) + "M"
    n >= 1_000 -> oneDecimal(n / 1_000.0) + "K"
    else -> n.toString()
}

private val authPrefixes = listOf(
    "/signin", "/login", "/logout", "/connect", "/authorize", "/oauth", "/signup",
    "/register", "/password", "/you/", "/settings", "/sso", "/google", "/apple", "/facebook",
)

fun isAuthPage(host: String, path: String): Boolean {
    if (host == "w.soundcloud.com") return path.substringBefore('?').removeSuffix("/") != "/player"
    if (host != "soundcloud.com" && host != "www.soundcloud.com" && host != "m.soundcloud.com" &&
        host != "on.soundcloud.com"
    ) return true
    val p = path.lowercase()
    return authPrefixes.any { p == it.trimEnd('/') || p.startsWith(it) }
}

fun isNewerVersion(latest: String, current: String): Boolean {
    fun nums(s: String) = s.split('.', '+').mapNotNull { it.toIntOrNull() }
    fun split(s: String): Pair<List<Int>, String?> {
        val clean = s.trimStart('v', 'V')
        val idx = clean.indexOf('-')
        return if (idx < 0) nums(clean) to null else nums(clean.substring(0, idx)) to clean.substring(idx + 1)
    }
    val (a, aPre) = split(latest)
    val (b, bPre) = split(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    if (aPre == null && bPre != null) return true
    if (aPre != null && bPre == null) return false
    if (aPre == null || bPre == null) return false
    val ap = nums(aPre)
    val bp = nums(bPre)
    for (i in 0 until maxOf(ap.size, bp.size)) {
        val x = ap.getOrElse(i) { 0 }
        val y = bp.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

fun Track.artModel(size: String = "t500x500"): Any? {
    TrackVisuals.revision(urn)
    return Downloads.artPath(urn)?.let { "file://$it" } ?: VideoCovers.displayUrl(this, size)
}

val Track.displayDuration: Long
    get() = maxOf(duration, full_duration ?: 0L, DurationCache.get(urn))
