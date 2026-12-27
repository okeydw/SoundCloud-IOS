package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.roundToLong
import kotlin.random.Random

@Serializable
data class StarPrice(
    val RUB: Long = 0,
    val USD: Long = 0,
    val XTR: Long? = null,
)

@Serializable
data class StarPlan(
    val id: String = "",
    val months: Int = 1,
    val period_days: Long = 30,
    val savings_pct: Int = 0,
    val price: StarPrice = StarPrice(),
    val second_price: StarPrice? = null,
    val list_price: StarPrice? = null,
    val renews_at_price: StarPrice? = null,
)

@Serializable
data class StarSharedTier(
    val tier: String = "duo",
    val seats: Int = 2,
    val plans: List<StarPlan> = emptyList(),
)

@Serializable
data class StarMethod(
    val id: String = "",
    val tag: String = "ru",
    val currency: String = "RUB",
    val flow: String = "open",
    val gift: Boolean = true,
    val shared: Boolean = true,
    val recurring: Boolean = false,
    val supports_recurring: Boolean = false,
) {
    val canRecur: Boolean
        get() = recurring || supports_recurring || flow == "qr" || id in setOf("sbp", "card", "yookassa", "tbank", "stripe")
}

@Serializable
data class StarTrialMethodTerms(
    val method: String = "",
    val mode: String = "bind",
    val days: Long = 0,
    val initial_amount_minor: Long = 0,
    val currency: String = "RUB",
)

@Serializable
data class StarContinuePlan(
    val mode: String = "",
    val method: String? = null,
    val preserve_until: Long = 0,
    val amount_minor: Long = 0,
    val currency: String = "RUB",
)

@Serializable
data class StarOpenAlt(
    val kind: String = "",
    val url: String = "",
)

@Serializable
data class StarPlansResponse(
    val plans: List<StarPlan> = emptyList(),
    val shared: List<StarSharedTier> = emptyList(),
    val methods: List<StarMethod> = emptyList(),
)

@Serializable
data class StarSource(
    val category: String = "",
    val ends_at: Long? = null,
)

@Serializable
data class StarRenewal(
    val method: String = "",
    val plan_id: String = "",
    val next_charge_at: Long? = null,
    val relink: Boolean = false,
    val needs_confirm: Boolean = false,
    val amount_minor: Long = 0,
    val currency: String = "RUB",
    @kotlinx.serialization.SerialName("continue") val continuePlan: StarContinuePlan? = null,
)

@Serializable
data class StarTrial(
    val available: Boolean = false,
    val days: Long = 0,
    val methods: List<StarTrialMethodTerms> = emptyList(),
)

@Serializable
data class StarSubscriptionInfo(
    val premium: Boolean = false,
    val premium_until: Long = 0,
    val star_since: Long? = null,
    val sources: List<StarSource> = emptyList(),
    val renewal: StarRenewal? = null,
    val trial: StarTrial? = null,
    val discord: DiscordLink? = null,
)

@Serializable
data class StarOrderAction(
    val type: String = "",
    val url: String? = null,
    val qr: String? = null,
    val expires_in: Long? = null,
    val can_refresh: Boolean = false,
    val poll_ms: Long? = null,
    val alt: List<StarOpenAlt> = emptyList(),
)

@Serializable
data class StarOrderResponse(
    val order_id: String = "",
    val status: String = "",
    val reason: String? = null,
    val gift_code: String? = null,
    val action: StarOrderAction? = null,
)

@Serializable
data class StarGift(
    val order_id: String = "",
    val plan_id: String = "",
    val period_days: Int = 30,
    val code: String = "",
    val created_at: Long = 0,
    val redeemed: Boolean = false,
    val redeemed_at: Long? = null,
)

@Serializable
data class StarGiftsResponse(
    val gifts: List<StarGift> = emptyList(),
)

@Serializable
data class StarReferral(
    val code: String = "",
    val invited: Long = 0,
    val days_earned: Long = 0,
    val bonus_days: Long = 0,
    val cap: Long = 10,
)

@Serializable
data class ShopTagSku(
    val id: String = "",
    val slug: String = "",
    val label: String = "",
    val description: String? = null,
    val rarity: String = "common",
    val gradient: String? = null,
    val style: String? = null,
    val sale_mode: String = "permanent",
    val price_rub: Long = 0,
    val price_usd_cents: Long = 0,
    val price_xtr: Long? = null,
    val stock_limit: Int? = null,
    val stock_sold: Int = 0,
    val remaining_stock: Int? = null,
    val owned: Boolean = false,
    val available: Boolean = true,
    val sort_order: Int = 0,
)

@Serializable
data class ShopTagCaseItem(
    val id: String = "",
    val reward_kind: String = "tag_sku",
    val sku_id: String? = null,
    val rarity: String? = null,
    val label: String? = null,
    val gradient: String? = null,
    val style: String? = null,
    val weight: Int = 0,
    val effective_chance_bps: Int = 0,
    val owned: Boolean = false,
)

@Serializable
data class ShopTagCase(
    val id: String = "",
    val slug: String = "",
    val name: String = "",
    val description: String? = null,
    val kind: String = "standard",
    val theme: String? = null,
    val price_rub: Long = 0,
    val price_usd_cents: Long = 0,
    val price_xtr: Long? = null,
    val odds_mode: String = "rarity_tiers",
    val stock_limit: Int? = null,
    val stock_sold: Int = 0,
    val remaining_stock: Int? = null,
    val available: Boolean = true,
    val unowned_count: Int = 0,
    val items: List<ShopTagCaseItem> = emptyList(),
)

@Serializable
data class ShopCustomTagSubmission(
    val id: String = "",
    val order_id: String? = null,
    val status: String = "draft",
    val label: String? = null,
    val gradient: String? = null,
    val style: String? = null,
    val attempts_used: Int = 0,
    val max_attempts: Int = 0,
    val reject_reason: String? = null,
    val created_at: Long = 0,
    val updated_at: Long = 0,
)

@Serializable
data class ShopCustomTagConfig(
    val enabled: Boolean = false,
    val price_rub: Long = 0,
    val price_usd_cents: Long = 0,
    val price_xtr: Long? = null,
    val max_attempts: Int = 0,
    val submissions: List<ShopCustomTagSubmission> = emptyList(),
)

@Serializable
data class TagShopPayload(
    val skus: List<ShopTagSku> = emptyList(),
    val cases: List<ShopTagCase> = emptyList(),
    val owned_slugs: List<String> = emptyList(),
    val custom_tag: ShopCustomTagConfig = ShopCustomTagConfig(),
    val methods: List<StarMethod> = emptyList(),
)

@Serializable
data class StarPartnerAttribution(
    val id: String = "",
    val partner_id: String = "",
    val partner_name: String = "",
    val slug: String = "",
    val choice: String = "days",
    val allowed_choices: List<String> = emptyList(),
    val bonus_days: Long = 0,
    val discount_pct: Int = 0,
    val expires_at: Long? = null,
    val attached_at: Long? = null,
    val is_returning: Boolean = false,
)

@Serializable
data class StarPartnerBonusView(
    val status: String = "none",
    val ineligible_reason: String? = null,
    val attribution: StarPartnerAttribution? = null,
)

@Serializable
data class StarRedeemResponse(
    val ok: Boolean = false,
    val plan_id: String = "",
    val period_days: Int = 0,
    val premium_until: Long = 0,
)

object StarApi {
    const val BASE_URL = "https://pay.scnative.dev"
    const val SITE_URL = "https://getsoundcloud.app/star#price"
    const val PAY_SOURCE = "mobile"
    private const val PAY_CAPS = "runner=0; flows=open,qr"
    private const val APP_VERSION = "9.1.0"

    internal val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun headers(): List<Pair<String, String>> = buildList {
        add("x-pay-caps" to PAY_CAPS)
        add("x-pay-source" to PAY_SOURCE)
        add("x-app-version" to APP_VERSION)
        Api.sessionId?.let { add("x-session-id" to it) }
    }

    private fun uuidLike(): String {
        val b = Random.nextBytes(16)
        b[6] = ((b[6].toInt() and 0x0F) or 0x40).toByte()
        b[8] = ((b[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = b.toHex()
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
    }

    private suspend fun execute(path: String, method: String = "GET", body: HttpBody? = null): String {
        val bases = (Endpoints.serviceHosts("pay") + BASE_URL).distinct()
        var lastError: Throwable? = null
        val reqHeaders = headers()
        for (base in bases) {
            try {
                val res = Http.execute(
                    HttpRequest(
                        url = "$base$path",
                        method = method,
                        headers = reqHeaders,
                        body = body,
                        profile = HttpProfile.MUTATE,
                        forceNetwork = true,
                    ),
                )
                val text = res.text()
                if (res.isSuccessful) return text
                Logs.add("star", "$base$path HTTP ${res.code}")
                lastError = ApiHttpException(res.code, text.take(240))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Logs.add("star", "$base$path failed: ${e::class.simpleName}")
                lastError = e
            }
        }
        throw (lastError ?: IOException("Star network error"))
    }

    suspend fun subscription(refresh: Boolean = false): StarSubscriptionInfo = withContext(IoDispatcher) {
        try {
            val path = if (refresh) "/api/me/subscription?refresh=1" else "/api/me/subscription"
            val raw = execute(path)
            json.decodeFromString(StarSubscriptionInfo.serializer(), raw)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val fallback = Api.paySubscription(refresh)
            StarSubscriptionInfo(
                premium = fallback.premium,
                premium_until = fallback.premium_until ?: 0L,
                star_since = fallback.star_since,
            )
        }
    }

    suspend fun syncPremium(forceRefresh: Boolean = false): StarSubscriptionInfo {
        val prev = Prefs.star
        val info = subscription(refresh = forceRefresh)
        Prefs.saveStar(info.premium)
        if (forceRefresh || info.premium != prev) {
            runCatching { Api.subscription(refresh = true) }
        }
        return info
    }

    suspend fun plans(): StarPlansResponse = withContext(IoDispatcher) {
        val raw = execute("/api/plans")
        json.decodeFromString(StarPlansResponse.serializer(), raw)
    }

    suspend fun checkout(
        planId: String,
        method: String,
        recurring: Boolean,
        gift: Boolean,
        tier: String,
    ): StarOrderResponse = withContext(IoDispatcher) {
        val body = buildJsonObject {
            put("plan_id", planId)
            put("method", method)
            put("recurring", recurring)
            put("idempotency_key", uuidLike())
            put("source_pay", PAY_SOURCE)
            if (gift) put("gift", true)
            if (tier != "solo") put("tier", tier)
        }
        val raw = execute("/api/checkout", method = "POST", body = HttpBody.json(body.toString()))
        json.decodeFromString(StarOrderResponse.serializer(), raw)
    }

    suspend fun order(id: String): StarOrderResponse = withContext(IoDispatcher) {
        val raw = execute("/api/orders/${formEncode(id)}")
        json.decodeFromString(StarOrderResponse.serializer(), raw)
    }

    suspend fun continueSubscription(method: String?): StarOrderResponse = withContext(IoDispatcher) {
        val body = buildJsonObject {
            if (!method.isNullOrBlank()) put("method", method)
            put("source_pay", PAY_SOURCE)
        }
        val raw = execute("/api/subscription/continue", method = "POST", body = HttpBody.json(body.toString()))
        json.decodeFromString(StarOrderResponse.serializer(), raw)
    }

    suspend fun cancelRenewal(method: String) = withContext(IoDispatcher) {
        val body = buildJsonObject { put("method", method) }
        execute("/api/subscription/cancel", method = "POST", body = HttpBody.json(body.toString()))
    }

    suspend fun redeem(rawCode: String): String = withContext(IoDispatcher) {
        val code = rawCode.trim().uppercase()
        if (code.startsWith("JOIN-")) {
            val body = buildJsonObject { put("code", code) }
            execute("/api/shared/join", method = "POST", body = HttpBody.json(body.toString()))
            Prefs.saveStar(true)
            return@withContext code
        }
        val body = buildJsonObject { put("code", code) }
        val raw = execute("/api/redeem", method = "POST", body = HttpBody.json(body.toString()))
        val parsed = runCatching {
            json.decodeFromString(StarRedeemResponse.serializer(), raw)
        }.getOrNull()
        if (parsed?.ok == true || raw.isNotBlank()) Prefs.saveStar(true)
        code
    }

    suspend fun gifts(): List<StarGift> = withContext(IoDispatcher) {
        val raw = execute("/api/me/gifts")
        json.decodeFromString(StarGiftsResponse.serializer(), raw).gifts
    }

    suspend fun referral(): StarReferral = withContext(IoDispatcher) {
        val raw = execute("/api/me/referral")
        json.decodeFromString(StarReferral.serializer(), raw)
    }

    suspend fun tagShop(): TagShopPayload = withContext(IoDispatcher) {
        val raw = execute("/api/shop/tags")
        json.decodeFromString(TagShopPayload.serializer(), raw)
    }

    suspend fun shopCheckout(
        productKind: String,
        productRef: String?,
        method: String,
    ): StarOrderResponse = withContext(IoDispatcher) {
        val body = buildJsonObject {
            put("product_kind", productKind)
            if (productRef != null) put("product_ref", productRef)
            put("method", method)
            put("idempotency_key", uuidLike())
            put("source_pay", PAY_SOURCE)
        }
        val raw = execute("/api/shop/checkout", method = "POST", body = HttpBody.json(body.toString()))
        json.decodeFromString(StarOrderResponse.serializer(), raw)
    }

    suspend fun partnerBonus(): StarPartnerBonusView = withContext(IoDispatcher) {
        try {
            val raw = execute("/api/me/partner-bonus")
            json.decodeFromString(StarPartnerBonusView.serializer(), raw)
        } catch (e: ApiHttpException) {
            if (e.code == 404) StarPartnerBonusView() else throw e
        }
    }

    suspend fun attachPartner(slug: String, choice: String? = null): StarPartnerBonusView = withContext(IoDispatcher) {
        val body = buildJsonObject {
            put("slug", slug.trim().lowercase())
            if (choice != null) put("choice", choice)
        }
        val raw = execute("/api/partners/attach", method = "POST", body = HttpBody.json(body.toString()))
        json.decodeFromString(StarPartnerBonusView.serializer(), raw)
    }

    suspend fun setPartnerChoice(choice: String): StarPartnerBonusView = withContext(IoDispatcher) {
        val body = buildJsonObject { put("choice", choice) }
        val raw = execute("/api/me/partner-bonus", method = "PATCH", body = HttpBody.json(body.toString()))
        json.decodeFromString(StarPartnerBonusView.serializer(), raw)
    }

    suspend fun shopOrder(id: String): StarOrderResponse = withContext(IoDispatcher) {
        val raw = execute("/api/shop/orders/${formEncode(id)}")
        json.decodeFromString(StarOrderResponse.serializer(), raw)
    }

    suspend fun submitCustomTag(
        id: String,
        label: String,
        gradient: String?,
        style: String?,
    ): ShopCustomTagSubmission = withContext(IoDispatcher) {
        val body = buildJsonObject {
            put("label", label)
            if (gradient != null) put("gradient", gradient)
            if (style != null) put("style", style)
        }
        val raw = execute("/api/shop/custom-tag/${formEncode(id)}/submit", method = "POST", body = HttpBody.json(body.toString()))
        json.decodeFromString(ShopCustomTagSubmission.serializer(), raw)
    }

    fun formatShopPrice(rub: Long, usdCents: Long, xtr: Long?, currency: String): String = when (currency.uppercase()) {
        "USD" -> {
            val cents = usdCents.coerceAtLeast(0L)
            val whole = cents / 100L
            val frac = (cents % 100L).toString().padStart(2, '0')
            "\$$whole.$frac"
        }
        "XTR" -> "${xtr ?: 0} ★"
        else -> "$rub ₽"
    }

    fun formatPrice(price: StarPrice, currency: String): String = when (currency.uppercase()) {
        "USD" -> {
            val cents = (price.USD.coerceAtLeast(0L)).toDouble().roundToLong()
            val whole = cents / 100L
            val frac = (cents % 100L).toString().padStart(2, '0')
            "\$$whole.$frac"
        }
        "XTR" -> "${price.XTR ?: 0} ★"
        else -> "${price.RUB} ₽"
    }

    fun errorMessage(err: Throwable): String {
        val http = err as? ApiHttpException ?: return ""
        val parsed = runCatching {
            json.decodeFromString(JsonElement.serializer(), http.body)
        }.getOrNull() as? JsonObject ?: return http.body.take(80)
        return parsed["error"]?.jsonPrimitive?.content
            ?: parsed["message"]?.jsonPrimitive?.content
            ?: parsed["code"]?.jsonPrimitive?.content
            ?: http.body.take(80)
    }
}
