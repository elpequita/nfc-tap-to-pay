package com.taptopaydemo

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.stripe.stripeterminal.Terminal
import com.stripe.stripeterminal.log.LogLevel
import com.taptopaydemo.payment.ConnectionTokenProvider

/**
 * MainActivity — Entry point
 *
 * Initializes the Stripe Terminal SDK once on startup.
 * The SDK must be initialized before any payment operations.
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initializeStripeTerminal()
    }

    private fun initializeStripeTerminal() {
        val backendUrl = getString(R.string.backend_url)

        // Initialize the Terminal SDK with your connection token provider
        // This should only be called ONCE per app session
        if (!Terminal.isInitialized()) {
            Terminal.initializeWithApplicationContext(
                context = applicationContext,
                tokenProvider = ConnectionTokenProvider(backendUrl),
                logLevel = LogLevel.VERBOSE  // Change to LogLevel.NONE for production
            )
        }
    }
}
