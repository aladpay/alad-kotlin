package et.alad

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AladTest {
    private class Fake(val status: Int, val body: String) : Alad.Transport {
        var method = ""
        var url = ""
        var headers = emptyMap<String, String>()
        var sent: String? = null

        override fun request(method: String, url: String, headers: Map<String, String>, body: String?): Alad.Transport.Response {
            this.method = method
            this.url = url
            this.headers = headers
            this.sent = body
            return Alad.Transport.Response(status, this.body)
        }
    }

    @Test
    fun createCheckoutMapsFields() = runBlocking {
        val t = Fake(
            201,
            """{"success":true,"order_id":"LK123","pay_url":"https://pay.alad.et/LK123",
               "data":{"sessionId":"LK123","token":"tok_1","totalAmount":250,"currency":"ETB"}}""",
        )
        val co = Alad("lk_test_key", "https://api.test/", t)
            .createCheckout(CheckoutParams(amount = 250.0, successUrl = "https://shop/ok"))

        assertEquals("LK123", co.orderId)
        assertEquals("tok_1", co.token)
        assertEquals(250.0, co.amount)
        assertEquals("https://pay.alad.et/LK123", co.payUrl)
        assertEquals("POST", t.method)
        assertEquals("https://api.test/api/v1/checkout/session", t.url)
        assertEquals("Bearer lk_test_key", t.headers["Authorization"])
        assertTrue(t.sent!!.contains("\"success_url\":\"https://shop/ok\""))
        assertFalse(t.sent!!.contains("cancel_url"))
    }

    @Test
    fun verifyUsesV2Query() = runBlocking {
        val t = Fake(200, """{"valid":true,"status":"verified","bank":"cbe","data":{"amount":100}}""")
        val r = Alad("k", "https://api.test", t).verify(VerifyParams(bank = "cbe", reference = "FT 1", expectedAmount = 100.0))
        assertTrue(r.valid)
        assertEquals("cbe", r.bank)
        assertEquals("https://api.test/api/v2/verify?bank=cbe&reference=FT%201&expected_amount=100", t.url)
    }

    @Test
    fun apiErrorThrows() {
        val t = Fake(401, """{"error":true,"msg":"invalid api key"}""")
        val e = assertFailsWith<AladException> { runBlocking { Alad("k", "https://api.test", t).getCheckout("x") } }
        assertEquals(401, e.statusCode)
        assertEquals("invalid api key", e.message)
    }

    @Test
    fun getCheckoutReadsCheckoutObject() = runBlocking {
        val t = Fake(200, """{"checkout":{"order_id":"LK9","status":"completed","amount":50}}""")
        val co = Alad("k", "https://api.test", t).getCheckout("tok")
        assertTrue(co.isPaid)
        assertEquals("LK9", co.orderId)
    }

    @Test
    fun webhookParses() {
        val ev = Webhook.parse("""{"order_id":"LK1","status":"paid","amount":250}""")
        assertEquals("LK1", ev.orderId)
        assertTrue(ev.isPaid)
        assertFailsWith<AladException> { Webhook.parse("not json") }
    }
}
