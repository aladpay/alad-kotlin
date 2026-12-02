package et.alad

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

/**
 * Client for the Alad payments API: hosted checkout and payment verification
 * for Ethiopian banks and wallets. Works on the JVM and on Android.
 *
 * ```kotlin
 * val alad = Alad("lk_live_...")
 * val checkout = alad.createCheckout(CheckoutParams(amount = 250.0, successUrl = "https://shop/ok"))
 * // redirect the payer to checkout.payUrl
 * ```
 */
public class Alad(
    private val apiKey: String,
    baseUrl: String = DEFAULT_BASE_URL,
    private val transport: Transport = UrlConnectionTransport(),
) {
    private val baseUrl = baseUrl.trimEnd('/')

    init {
        require(apiKey.isNotEmpty()) { "apiKey is required" }
    }

    /** Create a hosted checkout session. Direct the payer to [Checkout.payUrl]. */
    public suspend fun createCheckout(params: CheckoutParams): Checkout {
        val env = request("POST", "/api/v1/checkout/session", body = params.toJson())
        val data = env.obj("data").toMutableMap()
        for (k in listOf("order_id", "pay_url")) {
            if (k !in data) env[k]?.let { data[k] = it }
        }
        return Checkout.from(JsonObject(data))
    }

    /** Fetch a checkout session by its public token or order id. */
    public suspend fun getCheckout(token: String): Checkout =
        Checkout.from(request("GET", "/api/v1/checkouts/${enc(token)}").obj("checkout", "data"))

    /** Cancel an open checkout session. */
    public suspend fun cancelCheckout(token: String): Checkout =
        Checkout.from(request("POST", "/api/v1/checkouts/${enc(token)}/cancel").obj("checkout", "data"))

    /** Submit a payment reference against a session. */
    public suspend fun confirmCheckout(token: String, params: ConfirmParams): Checkout =
        Checkout.from(
            request("POST", "/api/v1/checkouts/${enc(token)}/confirm", body = params.toJson()).obj("checkout", "data"),
        )

    /** Verify a payment at the source. */
    public suspend fun verify(params: VerifyParams): VerifyResult =
        VerifyResult.from(request("GET", "/api/v2/verify", query = params.toQuery()))

    /** List supported banks and wallets. */
    public suspend fun listInstitutions(): JsonArray =
        request("GET", "/api/v1/institutions")["data"] as? JsonArray ?: JsonArray(emptyList())

    /** List public pricing plans. */
    public suspend fun listPlans(): JsonArray =
        request("GET", "/api/v1/plans")["data"] as? JsonArray ?: JsonArray(emptyList())

    /** Current platform status. */
    public suspend fun getStatus(): JsonObject = request("GET", "/api/v1/status")

    private suspend fun request(
        method: String,
        path: String,
        query: List<Pair<String, String?>> = emptyList(),
        body: JsonObject? = null,
    ): JsonObject {
        val qs = query.filter { !it.second.isNullOrEmpty() }.joinToString("&") { "${enc(it.first)}=${enc(it.second!!)}" }
        val url = baseUrl + path + if (qs.isEmpty()) "" else "?$qs"

        val headers = buildMap {
            put("Authorization", "Bearer $apiKey")
            put("Accept", "application/json")
            put("User-Agent", "alad-kotlin/$VERSION")
            if (body != null) put("Content-Type", "application/json")
        }

        val res = try {
            withContext(Dispatchers.IO) { transport.request(method, url, headers, body?.toString()) }
        } catch (e: IOException) {
            throw AladException("Network error: ${e.message}", cause = e)
        }

        val decoded = if (res.body.isEmpty()) {
            JsonObject(emptyMap())
        } else {
            runCatching { JSON.parseToJsonElement(res.body) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        }

        if (res.status !in 200..299) {
            throw AladException(decoded.str("msg", "error", "message") ?: "HTTP ${res.status}", res.status, decoded)
        }
        return decoded
    }

    /** HTTP transport abstraction so the client can be tested without real I/O. */
    public fun interface Transport {
        /** Perform a blocking HTTP request. Called on [Dispatchers.IO]. */
        @Throws(IOException::class)
        public fun request(method: String, url: String, headers: Map<String, String>, body: String?): Response

        /** A raw HTTP response. */
        public data class Response(val status: Int, val body: String)
    }

    /** Default transport backed by [HttpURLConnection] (available on JVM and Android). */
    public class UrlConnectionTransport(private val timeoutMillis: Int = 30_000) : Transport {
        override fun request(method: String, url: String, headers: Map<String, String>, body: String?): Transport.Response {
            val conn = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = timeoutMillis
                conn.readTimeout = timeoutMillis
                headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (body != null) {
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val status = conn.responseCode
                val stream = if (status >= 400) conn.errorStream else conn.inputStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                return Transport.Response(status, text)
            } finally {
                conn.disconnect()
            }
        }
    }

    public companion object {
        /** SDK version. */
        public const val VERSION: String = "0.1.0"

        /** Production API base URL. */
        public const val DEFAULT_BASE_URL: String = "https://api.alad.et"

        internal val JSON = Json { ignoreUnknownKeys = true }

        private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }
}
