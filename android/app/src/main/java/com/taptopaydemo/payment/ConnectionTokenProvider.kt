package com.taptopaydemo.payment

import com.stripe.stripeterminal.external.callable.ConnectionTokenCallback
import com.stripe.stripeterminal.external.callable.ConnectionTokenProvider
import com.stripe.stripeterminal.external.models.ConnectionTokenException
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * ConnectionTokenProvider
 *
 * The Stripe Terminal SDK calls fetchConnectionToken() every time it needs
 * to authenticate with Stripe's servers. This proves your app belongs to your
 * Stripe account — like a session token for the terminal.
 *
 * YOU must provide the implementation that calls your backend.
 * Your backend then calls Stripe's API with your secret key.
 * The secret key NEVER leaves your server.
 */
class ConnectionTokenProvider(private val backendUrl: String) : ConnectionTokenProvider {

    private val httpClient = OkHttpClient()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    override fun fetchConnectionToken(callback: ConnectionTokenCallback) {
        val request = Request.Builder()
            .url("$backendUrl/connection-token")
            .post("{}".toRequestBody(JSON))
            .build()

        httpClient.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback.onFailure(
                    ConnectionTokenException("Failed to fetch connection token", e)
                )
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string()
                if (response.isSuccessful && body != null) {
                    val secret = JSONObject(body).getString("secret")
                    callback.onSuccess(secret)
                } else {
                    callback.onFailure(
                        ConnectionTokenException("Backend returned error: ${response.code}")
                    )
                }
            }
        })
    }
}
