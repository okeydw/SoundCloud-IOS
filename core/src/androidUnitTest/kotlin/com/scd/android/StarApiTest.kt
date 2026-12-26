package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarApiTest {
    @Test fun formatsRubWithoutDividingBy100() {
        val price = StarPrice(RUB = 249, USD = 299, XTR = 150)
        assertEquals("249 ₽", StarApi.formatPrice(price, "RUB"))
        assertEquals("$2.99", StarApi.formatPrice(price, "USD"))
        assertEquals("150 ★", StarApi.formatPrice(price, "XTR"))
    }

    @Test fun extractsApiErrorMessage() {
        val ex = ApiHttpException(400, """{"error":"invalid_code"}""")
        assertEquals("invalid_code", StarApi.errorMessage(ex))
        val plain = ApiHttpException(502, "bad gateway")
        assertTrue(StarApi.errorMessage(plain).contains("bad gateway"))
    }
}
