package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamRedirectTest {
    private val path = "/stream/soundcloud%3Atracks%3A1?ticket=a%2Bb%2F%3D&quality=hq&x=1&x=2"
    private val target = "https://stream.scnative.dev$path"
    private val source = "https://api.r1.relay.scnative.dev/tracks/1/stream?quality=hq"

    @Test fun keepsEachRequestedRelayAndSignedUrl() {
        for (node in listOf("r1", "r2", "r3", "r4", "r12")) {
            for (tier in listOf("", "-star")) {
                val api = "https://api$tier.$node.relay.scnative.dev/tracks/1/stream"
                val stream = "https://stream$tier.scnative.dev$path"
                assertEquals("https://stream$tier.$node.relay.scnative.dev$path", StreamRedirect.route(api, stream))
            }
        }
    }

    @Test fun followsDestinationTierAndStopsSelfRedirects() {
        val routed = "https://stream.r1.relay.scnative.dev$path"
        assertEquals(routed, StreamRedirect.route(source.replace("api.", "api-star."), target))
        assertEquals(routed, StreamRedirect.route("https://stream.r1.relay.scnative.dev/download/1", target))
        assertNull(StreamRedirect.route(routed, target))
    }

    @Test fun leavesUnrelatedSourcesAndDestinationsAlone() {
        for (origin in listOf("api.scnative.dev", "r1.pro.scnative.dev", "storage.r1.relay.scnative.dev",
            "api.r1.relay.scnative.dev.example.org", "api.r1.relay.scnative.dev@example.org")) {
            assertEquals(target, StreamRedirect.route("https://$origin/tracks/1/stream", target))
        }
        for (other in listOf("http://stream.scnative.dev", "https://stream.scnative.dev:8080",
            "https://stream.scnative.dev@example.org", "https://stream.scnative.dev.example.org",
            "https://stream.r2.relay.scnative.dev", "https://storage.scnative.dev", "https://cdn.example.org")) {
            assertEquals(other + path, StreamRedirect.route(source, other + path))
        }
    }
}
