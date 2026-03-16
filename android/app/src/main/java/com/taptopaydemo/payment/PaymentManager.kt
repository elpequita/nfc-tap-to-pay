package com.taptopaydemo.payment

import android.content.Context
import com.stripe.stripeterminal.Terminal
import com.stripe.stripeterminal.external.callable.*
import com.stripe.stripeterminal.external.models.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * PaymentManager handles the full payment lifecycle:
 * 1. Connect to the Tap-to-Pay reader (your phone's NFC)
 * 2. Create a PaymentIntent via your backend
 * 3. Collect the payment method (card tap)
 * 4. Confirm/capture the payment
 */
class PaymentManager(private val context: Context, private val backendUrl: String) {

    private val apiClient = BackendApiClient(backendUrl)

    /**
     * Connects to the Tap-to-Pay reader.
     * Call this on app startup — it takes a few seconds and you want it ready
     * before the customer approaches.
     */
    suspend fun connectTapToPayReader(): Reader {
        val config = DiscoveryConfiguration.TapToPayDiscoveryConfiguration(isSimulated = false)

        return suspendCancellableCoroutine { continuation ->
            Terminal.getInstance().discoverReaders(config, object : DiscoveryListener {
                override fun onUpdateDiscoveredReaders(readers: List<Reader>) {
                    if (readers.isNotEmpty()) {
                        connectToReader(readers.first(), continuation)
                    }
                }
            }, object : Callback {
                override fun onSuccess() { /* discovery finished */ }
                override fun onFailure(e: TerminalException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
            })
        }
    }

    private fun connectToReader(
        reader: Reader,
        continuation: kotlin.coroutines.Continuation<Reader>
    ) {
        val params = TapToPayConnectionParams.Builder(locationId = "YOUR_LOCATION_ID").build()

        Terminal.getInstance().connectTapToPayReader(reader, params,
            object : ReaderCallback {
                override fun onSuccess(reader: Reader) {
                    if (continuation.isActive) continuation.resume(reader)
                }
                override fun onFailure(e: TerminalException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
            }
        )
    }

    /**
     * The main payment flow. Call this when ready to charge.
     *
     * @param amountCents  Amount in cents (e.g. 2500 = $25.00)
     * @param description  Optional description (shown on receipt)
     * @return PaymentResult with charge details
     */
    suspend fun collectPayment(amountCents: Int, description: String = ""): PaymentResult {
        // Step 1: Create PaymentIntent on your backend
        val paymentIntentParams = apiClient.createPaymentIntent(amountCents, description)

        // Step 2: Retrieve the PaymentIntent in the Terminal SDK
        val paymentIntent = retrievePaymentIntent(paymentIntentParams.clientSecret)

        // Step 3: Collect payment method — this activates NFC and waits for card tap
        val paymentIntentWithMethod = collectPaymentMethod(paymentIntent)

        // Step 4: Confirm (process) the payment — this hits the bank for authorization
        val confirmedIntent = processPayment(paymentIntentWithMethod)

        // Step 5: Capture on your backend (only needed if using manual capture)
        // With automatic capture this is handled by Stripe already
        val result = apiClient.capturePayment(confirmedIntent.id)

        return result
    }

    private suspend fun retrievePaymentIntent(clientSecret: String): PaymentIntent =
        suspendCancellableCoroutine { continuation ->
            Terminal.getInstance().retrievePaymentIntent(clientSecret,
                object : PaymentIntentCallback {
                    override fun onSuccess(paymentIntent: PaymentIntent) {
                        continuation.resume(paymentIntent)
                    }
                    override fun onFailure(e: TerminalException) {
                        continuation.resumeWithException(e)
                    }
                }
            )
        }

    private suspend fun collectPaymentMethod(paymentIntent: PaymentIntent): PaymentIntent =
        suspendCancellableCoroutine { continuation ->
            val cancelable = Terminal.getInstance().collectPaymentMethod(
                paymentIntent,
                object : PaymentIntentCallback {
                    override fun onSuccess(paymentIntent: PaymentIntent) {
                        continuation.resume(paymentIntent)
                    }
                    override fun onFailure(e: TerminalException) {
                        continuation.resumeWithException(e)
                    }
                }
            )
            // Allow cancellation (e.g. user presses back during tap)
            continuation.invokeOnCancellation { cancelable.cancel(object : Callback {
                override fun onSuccess() {}
                override fun onFailure(e: TerminalException) {}
            }) }
        }

    private suspend fun processPayment(paymentIntent: PaymentIntent): PaymentIntent =
        suspendCancellableCoroutine { continuation ->
            Terminal.getInstance().confirmPaymentIntent(paymentIntent,
                object : PaymentIntentCallback {
                    override fun onSuccess(paymentIntent: PaymentIntent) {
                        continuation.resume(paymentIntent)
                    }
                    override fun onFailure(e: TerminalException) {
                        continuation.resumeWithException(e)
                    }
                }
            )
        }
}

data class PaymentResult(
    val paymentIntentId: String,
    val status: String,          // "succeeded", "requires_capture", "canceled"
    val amount: Int,             // in cents
    val currency: String,        // "usd"
    val receiptUrl: String?,     // Stripe-hosted receipt URL
    val authorizationCode: String?,  // Bank approval code (e.g. "123456")
    val cardBrand: String?,      // "visa", "mastercard", "amex"
    val cardLast4: String?,      // Last 4 digits of card
)
