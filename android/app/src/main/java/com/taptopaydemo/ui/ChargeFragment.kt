package com.taptopaydemo.ui

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.taptopaydemo.R
import com.taptopaydemo.payment.PaymentManager
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/**
 * ChargeFragment — The main payment screen
 *
 * Flow:
 * 1. Merchant enters amount
 * 2. Taps "Charge" button
 * 3. SDK shows full-screen NFC prompt ("Tap your card")
 * 4. Customer taps card/phone
 * 5. Result shown (success or failure)
 */
class ChargeFragment : Fragment(R.layout.fragment_charge) {

    private lateinit var paymentManager: PaymentManager

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val backendUrl = getString(R.string.backend_url)
        paymentManager = PaymentManager(requireContext(), backendUrl)

        val amountInput = view.findViewById<EditText>(R.id.amount_input)
        val chargeButton = view.findViewById<Button>(R.id.charge_button)
        val statusText = view.findViewById<TextView>(R.id.status_text)
        val progressBar = view.findViewById<ProgressBar>(R.id.progress_bar)

        chargeButton.setOnClickListener {
            val amountDollars = amountInput.text.toString().toDoubleOrNull()
            if (amountDollars == null || amountDollars < 0.50) {
                statusText.text = "Enter an amount of at least $0.50"
                return@setOnClickListener
            }

            val amountCents = (amountDollars * 100).toInt()

            progressBar.visibility = View.VISIBLE
            chargeButton.isEnabled = false
            statusText.text = "Waiting for card tap..."

            lifecycleScope.launch {
                try {
                    val result = paymentManager.collectPayment(amountCents)

                    val formatted = NumberFormat.getCurrencyInstance(Locale.US)
                        .format(result.amount / 100.0)

                    statusText.text = """
                        ✅ Payment Successful!
                        Amount: $formatted
                        Card: ${result.cardBrand?.uppercase()} ••••${result.cardLast4}
                        Auth Code: ${result.authorizationCode}
                    """.trimIndent()

                } catch (e: Exception) {
                    statusText.text = "❌ Payment failed: ${e.message}"
                } finally {
                    progressBar.visibility = View.GONE
                    chargeButton.isEnabled = true
                }
            }
        }
    }
}
