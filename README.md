# alad-kotlin

Official Kotlin client for the [Alad](https://alad.et) payments API — hosted
checkout and payment verification for Ethiopian banks and wallets.

Coroutine-based (`suspend`) API. Uses `HttpURLConnection`, so it works on the JVM (11+)
and on Android.

```kotlin
// build.gradle.kts
dependencies {
    implementation("et.alad:alad-kotlin:0.1.0")
}
```

## Usage

```kotlin
import et.alad.Alad
import et.alad.CheckoutParams

val alad = Alad("lk_live_...") // your API key

val checkout = alad.createCheckout(
    CheckoutParams(
        amount = 250.0, // ETB
        successUrl = "https://shop.example/success",
        callbackUrl = "https://shop.example/webhooks/alad",
        name = "Abebe",
        phone = "0911000000",
    ),
)
println("Send the payer to: ${checkout.payUrl}")
```

Point at a sandbox with `Alad(key, "https://sandbox.api.alad.et")`. Supply your own
`Alad.Transport` (for example backed by OkHttp) as the third argument.

## API

| Function | Description |
|---|---|
| `createCheckout(params)` | Create a hosted checkout; redirect to `checkout.payUrl`. |
| `getCheckout(token)` | Fetch a session by token or order id. |
| `cancelCheckout(token)` | Cancel an open session. |
| `confirmCheckout(token, params)` | Submit a payment reference. |
| `verify(params)` | Verify a payment at the source (bank + reference, or receipt URL). |
| `listInstitutions()` | Supported banks and wallets. |
| `listPlans()` | Public pricing plans. |
| `getStatus()` | Platform status. |

Non-2xx responses throw `AladException` (`statusCode`, `message`, `body`).

## Webhooks

```kotlin
val event = Webhook.parse(requestBody)
if (event.isPaid) {
    val checkout = alad.getCheckout(event.orderId) // webhooks are unsigned: re-check
    if (checkout.isPaid) fulfil(checkout.orderId)
}
```

## Examples

- [`examples/.../Quickstart.kt`](examples/src/main/kotlin/Quickstart.kt) — create, fetch and verify.
- [`examples/.../Shop.kt`](examples/src/main/kotlin/Shop.kt) — a small web shop (JDK `HttpServer`) with a
  pay button, success page, webhook handler and a `/verify` endpoint.

```bash
ALAD_API_KEY=lk_test_... PUBLIC_URL=https://your-tunnel.example ./gradlew :examples:run
ALAD_API_KEY=lk_test_... ./gradlew :examples:run -Pexample=QuickstartKt
```

## License

MIT
