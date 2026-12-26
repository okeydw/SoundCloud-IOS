package com.scd.android

internal object StreamRedirect {
    private val relay = Regex("""https://(?:api|stream)(?:-star)?\.(r[0-9]{1,2})\.relay\.scnative\.dev(?::443)?/""", RegexOption.IGNORE_CASE)
    private val direct = Regex("""https://(stream(?:-star)?)\.scnative\.dev(?::443)?/""", RegexOption.IGNORE_CASE)

    fun route(source: String, target: String): String? {
        val destination = direct.matchAt(target, 0) ?: return target
        val origin = relay.matchAt(source, 0) ?: return target
        val service = destination.groupValues[1].lowercase()
        val node = origin.groupValues[1].lowercase()
        val suffix = target.substring(destination.value.length)
        val routed = "https://$service.$node.relay.scnative.dev/$suffix"
        return routed.takeUnless { it == source }
    }
}
