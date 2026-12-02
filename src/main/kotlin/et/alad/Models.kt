package et.alad

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Raised for API errors (non-2xx responses) and transport failures. */
public class AladException(
    message: String,
    /** HTTP status code, or 0 for transport failures. */
    public val statusCode: Int = 0,
    /** The decoded error body. */
    public val body: JsonObject = JsonObject(emptyMap()),
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** A hosted checkout session. */
public data class Checkout(
    val orderId: String,
    val token: String,
    val status: String,
    val amount: Double,
    val currency: String,
    val paymentMethod: String?,
    val paymentReference: String?,
    /** Hosted page to send the payer to. */
    val payUrl: String?,
    val expiresAt: String?,
    val raw: JsonObject,
) {
    /** True when the session has been paid. */
    val isPaid: Boolean get() = status == "paid" || status == "completed"

    internal companion object {
        fun from(m: JsonObject) = Checkout(
            orderId = m.str("order_id", "sessionId", "session_id") ?: "",
            token = m.str("token") ?: "",
            status = m.str("status") ?: "",
            amount = m.num("amount", "totalAmount", "total_amount"),
            currency = m.str("currency") ?: "",
            paymentMethod = m.str("payment_method"),
            paymentReference = m.str("payment_reference"),
            payUrl = m.str("pay_url", "paymentUrl", "payment_url"),
            expiresAt = m.str("expires_at"),
            raw = m,
        )
    }
}

/** The outcome of a payment verification. */
public data class VerifyResult(
    /** True when the payment was confirmed at the source. */
    val valid: Boolean,
    val status: String,
    val bank: String?,
    val cached: Boolean,
    /** Transaction details from the institution. */
    val data: JsonObject?,
    val error: String?,
    val raw: JsonObject,
) {
    internal companion object {
        fun from(m: JsonObject) = VerifyResult(
            valid = m.bool("valid"),
            status = m.str("status") ?: "",
            bank = m.str("bank"),
            cached = m.bool("cached"),
            data = m["data"] as? JsonObject,
            error = m.str("error"),
            raw = m,
        )
    }
}

/** A line item on a checkout. */
public data class CheckoutItem(val name: String, val quantity: Int, val price: Double)

/** A bank or wallet account that funds settle into. */
public data class SettlementAccount(val bank: String, val accountNumber: String, val accountName: String? = null)

/** Inputs to [Alad.createCheckout]. */
public data class CheckoutParams(
    /** Amount in ETB. Required unless [items] are priced. */
    val amount: Double? = null,
    val items: List<CheckoutItem>? = null,
    val successUrl: String? = null,
    val failureUrl: String? = null,
    val cancelUrl: String? = null,
    /** Receives the webhook when the session changes status. */
    val callbackUrl: String? = null,
    /** Idempotency key. */
    val nonce: String? = null,
    val expiresMinutes: Int? = null,
    val name: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val metadata: Map<String, JsonElement>? = null,
    val settlementAccounts: List<SettlementAccount>? = null,
) {
    internal fun toJson(): JsonObject = buildMap {
        amount?.let { put("amount", JsonPrimitive(it)) }
        items?.takeIf { it.isNotEmpty() }?.let { list ->
            put(
                "items",
                JsonArray(
                    list.map {
                        JsonObject(
                            mapOf(
                                "name" to JsonPrimitive(it.name),
                                "quantity" to JsonPrimitive(it.quantity),
                                "price" to JsonPrimitive(it.price),
                            ),
                        )
                    },
                ),
            )
        }
        putStr("success_url", successUrl)
        putStr("failure_url", failureUrl)
        putStr("cancel_url", cancelUrl)
        putStr("callback_url", callbackUrl)
        putStr("nonce", nonce)
        expiresMinutes?.let { put("expires_minutes", JsonPrimitive(it)) }
        putStr("name", name)
        putStr("phone", phone)
        putStr("email", email)
        metadata?.takeIf { it.isNotEmpty() }?.let { put("metadata", JsonObject(it)) }
        settlementAccounts?.takeIf { it.isNotEmpty() }?.let { list ->
            put(
                "settlement_accounts",
                JsonArray(
                    list.map {
                        JsonObject(
                            buildMap {
                                put("bank", JsonPrimitive(it.bank))
                                put("account_number", JsonPrimitive(it.accountNumber))
                                putStr("account_name", it.accountName)
                            },
                        )
                    },
                ),
            )
        }
    }.let(::JsonObject)
}

/** Inputs to [Alad.confirmCheckout]. */
public data class ConfirmParams(
    val paymentMethod: String? = null,
    val paymentReference: String? = null,
    val phone: String? = null,
    val accountNumber: String? = null,
) {
    internal fun toJson(): JsonObject = buildMap {
        putStr("payment_method", paymentMethod)
        putStr("payment_reference", paymentReference)
        putStr("phone", phone)
        putStr("account_number", accountNumber)
    }.let(::JsonObject)
}

/** Inputs to [Alad.verify]. Give a receipt [url], or [bank] + [reference]. */
public data class VerifyParams(
    val url: String? = null,
    val bank: String? = null,
    val reference: String? = null,
    val phone: String? = null,
    val accountNumber: String? = null,
    val settlementAccount: String? = null,
    val expectedAmount: Double? = null,
) {
    internal fun toQuery(): List<Pair<String, String?>> = listOf(
        "url" to url,
        "bank" to bank,
        "reference" to reference,
        "phone" to phone,
        "account_number" to accountNumber,
        "settlement_account" to settlementAccount,
        "expected_amount" to expectedAmount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() },
    )
}

private fun MutableMap<String, JsonElement>.putStr(key: String, value: String?) {
    if (!value.isNullOrEmpty()) put(key, JsonPrimitive(value))
}

internal fun JsonObject.str(vararg keys: String): String? {
    for (k in keys) {
        val p = this[k] as? JsonPrimitive ?: continue
        if (p.isString && p.content.isNotEmpty()) return p.content
    }
    return null
}

internal fun JsonObject.num(vararg keys: String): Double {
    for (k in keys) {
        val p = this[k] as? JsonPrimitive ?: continue
        if (!p.isString) p.doubleOrNull?.let { return it }
    }
    return 0.0
}

internal fun JsonObject.bool(key: String): Boolean {
    val p = this[key] as? JsonPrimitive ?: return false
    return !p.isString && p.booleanOrNull == true
}

internal fun JsonObject.obj(vararg keys: String): JsonObject {
    for (k in keys) (this[k] as? JsonObject)?.let { return it }
    return JsonObject(emptyMap())
}
