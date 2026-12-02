// Minimal end-to-end example for the Alad Kotlin SDK.
// Run:  ALAD_API_KEY=lk_live_... ./gradlew :examples:run -Pexample=QuickstartKt

import et.alad.Alad
import et.alad.CheckoutParams
import et.alad.VerifyParams
import kotlinx.coroutines.runBlocking

fun main(): Unit = runBlocking {
    val alad = Alad(System.getenv("ALAD_API_KEY") ?: "lk_live_...")

    // 1. Create a hosted checkout and send the payer to payUrl.
    val checkout = alad.createCheckout(
        CheckoutParams(
            amount = 250.0, // ETB
            successUrl = "https://shop.example/success",
            callbackUrl = "https://shop.example/webhooks/alad",
            name = "Abebe",
            phone = "0911000000",
        ),
    )
    println("Pay URL: ${checkout.payUrl}")
    println("Order: ${checkout.orderId} status: ${checkout.status}")

    // 2. Later, confirm status (poll or from your webhook).
    val latest = alad.getCheckout(checkout.token)
    println("Latest status: ${latest.status} paid: ${latest.isPaid}")

    // 3. Verify a bank reference directly.
    val result = alad.verify(VerifyParams(bank = "cbe", reference = "FT25ABC123"))
    println("Verify: ${result.status} valid: ${result.valid}")
}
