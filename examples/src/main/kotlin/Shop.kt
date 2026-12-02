// Example shop: a tiny web app that takes payments through Alad, using the
// JDK's built-in HTTP server so it has no extra dependencies.
//
//   GET  /                 product page with a "Pay" button
//   POST /checkout         creates a hosted checkout and redirects to Alad
//   GET  /success          where Alad sends the payer back
//   POST /webhooks/alad    Alad's callback; re-checks the session before fulfilling
//   GET  /verify?bank=cbe&reference=FT...   verify a transfer reference
//
// Run:  ALAD_API_KEY=lk_test_... PUBLIC_URL=https://your-tunnel.example ./gradlew :examples:run

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import et.alad.Alad
import et.alad.AladException
import et.alad.CheckoutItem
import et.alad.CheckoutParams
import et.alad.VerifyParams
import et.alad.Webhook
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

private const val PRODUCT_NAME = "Habesha coffee, 500g"
private const val PRODUCT_PRICE = 250.0

private val port = System.getenv("PORT")?.toInt() ?: 8000
private val publicUrl = (System.getenv("PUBLIC_URL") ?: "http://localhost:$port").trimEnd('/')
private val alad = Alad(
    System.getenv("ALAD_API_KEY") ?: "lk_test_replace_me",
    System.getenv("ALAD_BASE_URL") ?: Alad.DEFAULT_BASE_URL,
)
private val paidOrders = ConcurrentHashMap.newKeySet<String>() // use your database in a real app

fun main() {
    val server = HttpServer.create(InetSocketAddress(port), 0)
    server.executor = Executors.newCachedThreadPool()

    server.createContext("/") { ex ->
        when {
            ex.requestURI.path == "/" && ex.requestMethod == "GET" -> ex.send(
                200,
                """<!doctype html><meta charset="utf-8"><title>Alad example shop</title>
                <body style="font-family:system-ui;max-width:32rem;margin:4rem auto">
                <h1>$PRODUCT_NAME</h1><p>${"%.2f".format(PRODUCT_PRICE)} ETB</p>
                <form method="post" action="/checkout"><button>Pay with Alad</button></form></body>""",
                "text/html",
            )
            ex.requestURI.path == "/success" -> {
                val order = ex.query()["order_id"].orEmpty().replace(Regex("[^A-Za-z0-9_-]"), "")
                ex.send(200, "<p>Thanks! Order $order is being confirmed.</p>", "text/html")
            }
            else -> ex.send(404, "not found", "text/plain")
        }
    }

    server.createContext("/checkout") { ex ->
        try {
            val checkout = runBlocking {
                alad.createCheckout(
                    CheckoutParams(
                        amount = PRODUCT_PRICE,
                        items = listOf(CheckoutItem(PRODUCT_NAME, 1, PRODUCT_PRICE)),
                        successUrl = "$publicUrl/success",
                        cancelUrl = "$publicUrl/",
                        callbackUrl = "$publicUrl/webhooks/alad",
                        nonce = UUID.randomUUID().toString(), // idempotency key
                    ),
                )
            }
            ex.responseHeaders.add("Location", checkout.payUrl ?: "/")
            ex.sendResponseHeaders(303, -1)
            ex.close()
        } catch (e: AladException) {
            ex.send(502, "Could not start checkout: ${e.message}", "text/plain")
        }
    }

    server.createContext("/webhooks/alad") { ex ->
        try {
            val event = Webhook.parse(ex.requestBody.readBytes().toString(Charsets.UTF_8))
            // Webhooks are unsigned: always re-check with the API before fulfilling.
            val checkout = runBlocking { alad.getCheckout(event.orderId) }
            if (checkout.isPaid && paidOrders.add(checkout.orderId)) {
                println("fulfil order ${checkout.orderId}: ${checkout.amount} ${checkout.currency}")
            }
            ex.send(200, """{"received":true}""", "application/json")
        } catch (e: AladException) {
            ex.send(400, buildJsonObject { put("error", JsonPrimitive(e.message)) }.toString(), "application/json")
        }
    }

    server.createContext("/verify") { ex ->
        val q = ex.query()
        try {
            val r = runBlocking { alad.verify(VerifyParams(url = q["url"], bank = q["bank"], reference = q["reference"])) }
            val json = buildJsonObject {
                put("valid", JsonPrimitive(r.valid))
                put("status", JsonPrimitive(r.status))
                put("bank", JsonPrimitive(r.bank))
                put("data", r.data ?: JsonNull)
            }
            ex.send(200, json.toString(), "application/json")
        } catch (e: AladException) {
            val status = if (e.statusCode == 0) 502 else e.statusCode
            ex.send(status, buildJsonObject { put("error", JsonPrimitive(e.message)) }.toString(), "application/json")
        }
    }

    server.start()
    println("Example shop on http://localhost:$port")
}

private fun HttpExchange.query(): Map<String, String> =
    requestURI.rawQuery.orEmpty().split('&').filter { '=' in it }.associate {
        val (k, v) = it.split('=', limit = 2)
        URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
    }

private fun HttpExchange.send(status: Int, body: String, contentType: String) {
    val bytes = body.toByteArray(Charsets.UTF_8)
    responseHeaders.add("Content-Type", "$contentType; charset=utf-8")
    sendResponseHeaders(status, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}
