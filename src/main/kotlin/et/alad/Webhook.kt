package et.alad

import kotlinx.serialization.json.JsonObject

/** A webhook Alad POSTs to your callback URL when a checkout changes status. */
public data class WebhookEvent(
    val orderId: String,
    val status: String,
    val amount: Double,
    val currency: String,
    val paymentMethod: String?,
    val paymentReference: String?,
    /** Your idempotency key. */
    val nonce: String?,
    val raw: JsonObject,
) {
    /** True when the event reports a completed payment. Re-check with [Alad.getCheckout] before fulfilling. */
    val isPaid: Boolean get() = status == "paid" || status == "completed"
}

/** Webhook helpers. */
public object Webhook {
    /** Parse a webhook request body. Throws [AladException] when it is not a JSON object. */
    public fun parse(body: String): WebhookEvent {
        val m = runCatching { Alad.JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw AladException("Invalid webhook payload")
        return WebhookEvent(
            orderId = m.str("order_id", "sessionId", "order_number") ?: "",
            status = m.str("status") ?: "",
            amount = m.num("amount", "totalAmount"),
            currency = m.str("currency") ?: "",
            paymentMethod = m.str("payment_method"),
            paymentReference = m.str("payment_reference"),
            nonce = m.str("nonce"),
            raw = m,
        )
    }
}
