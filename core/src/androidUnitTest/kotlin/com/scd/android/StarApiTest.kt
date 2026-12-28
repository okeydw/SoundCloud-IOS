package com.scd.android

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarApiTest {
    @Test fun formatsRubWithoutDividingBy100() {
        val price = StarPrice(RUB = 249, USD = 299, XTR = 150)
        assertEquals("249 ₽", StarApi.formatPrice(price, "RUB"))
        assertEquals("$2.99", StarApi.formatPrice(price, "USD"))
        assertEquals("150 ★", StarApi.formatPrice(price, "XTR"))
        assertEquals("mobile", StarApi.PAY_SOURCE)
    }

    @Test fun extractsApiErrorMessage() {
        val ex = ApiHttpException(400, """{"error":"invalid_code"}""")
        assertEquals("invalid_code", StarApi.errorMessage(ex))
        val plain = ApiHttpException(502, "bad gateway")
        assertTrue(StarApi.errorMessage(plain).contains("bad gateway"))
    }

    @Test fun parsesPartnerBonusAndDeepLinks() {
        val sample = """
            {
              "status": "attached",
              "ineligible_reason": null,
              "attribution": {
                "id": "attr-1",
                "partner_id": "part-1",
                "partner_name": "Vanya",
                "slug": "vanya",
                "choice": "discount",
                "allowed_choices": ["days", "discount"],
                "bonus_days": 14,
                "discount_pct": 30
              }
            }
        """.trimIndent()
        val view = StarApi.json.decodeFromString(StarPartnerBonusView.serializer(), sample)
        assertEquals("attached", view.status)
        assertEquals("vanya", view.attribution?.slug)
        assertEquals("discount", view.attribution?.choice)
        assertEquals(PartnerRefIntent("vanya", "discount"), PartnerRefFlow.parseUrl("sc://ref/Vanya?bonus=discount"))
        assertEquals(PartnerRefIntent("creator_1", null), PartnerRefFlow.parseUrl("sc://ref/creator_1"))
        assertNull(PartnerRefFlow.parseUrl("sc://ref/x"))
        assertNull(PartnerRefFlow.parseUrl("sc://auth?code=123"))
    }

    @Test fun boostsQuietAudioForShazamPeaks() {
        val sr = 16_000
        val frames = sr * 5
        val chords = arrayOf(
            floatArrayOf(320f, 740f, 1750f, 3900f),
            floatArrayOf(440f, 990f, 2350f, 4450f),
            floatArrayOf(370f, 830f, 1980f, 4150f),
        )
        val quiet = FloatArray(frames) { i ->
            val chord = chords[(i / 6_000) % chords.size]
            val env = sin(PI * ((i % 6_000).toDouble() / 6_000.0)).pow(0.5)
            val t = i.toDouble() / sr.toDouble()
            var sum = 0.0
            for (f in chord) sum += sin(2.0 * PI * f * t) * 0.00025
            (sum * env).toFloat()
        }
        val gain = quietShazamGain(quiet)
        assertNotNull(gain)
        assertTrue((gain ?: 0f) >= 30f)
        val acc = CaptureAccumulator()
        acc.pushF32(quiet, quiet.size, sr, 1)
        val snap = acc.snapshot()
        assertNotNull(snap.shazamUri)
    }

    @Test fun filtersTracksAcrossSeparateFieldsWithoutLowercaseCopies() {
        val t1 = Track(urn = "1", title = "Track 2", user = TrackUser(username = "Alpha"), genre = "Rock")
        val t2 = Track(urn = "2", title = "Track 3", user = TrackUser(username = "Alpha"), genre = "Pop")
        val t3 = Track(urn = "3", title = "Ночная Волна", user = TrackUser(username = "Звук"), genre = "Synthwave")
        val list = listOf(t1, t2, t3)
        assertEquals(list, filterTracksFast(list, "   "))
        assertEquals(listOf(t1), filterTracksFast(list, "alpha track 2"))
        assertEquals(emptyList<Track>(), filterTracksFast(list, "alpha track 9"))
        assertEquals(listOf(t3), filterTracksFast(list, "волна звук"))
        assertTrue(matchesSearchTerms(splitSearchTerms("alpha rock"), "Track 2", "", "Alpha", "Rock"))
        assertTrue(!matchesSearchTerms(splitSearchTerms("alpha track 3"), "Track 2", "Alpha"))
    }
}
