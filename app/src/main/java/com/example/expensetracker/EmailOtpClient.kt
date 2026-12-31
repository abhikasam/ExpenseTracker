package com.example.expensetracker

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object EmailOtpClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isConfigured(context: Context): Boolean {
        val url = endpointUrl(context)
        return url.startsWith("https://script.google.com/", ignoreCase = true)
    }

    fun sendOtp(
        context: Context,
        email: String,
        onComplete: (Result<Int>) -> Unit
    ) {
        val url = endpointUrl(context)
        if (!isConfigured(context)) {
            onComplete(Result.failure(IllegalStateException("Email OTP URL isn't configured yet.")))
            return
        }
        val payload = JSONObject()
            .put("action", "send_otp")
            .put("email", email.trim().lowercase())
            .toString()

        executor.execute {
            val result = runCatching {
                val json = postJson(url, payload)
                json.optInt("cooldownSeconds", 60).coerceIn(15, 300)
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun verifyOtp(
        context: Context,
        email: String,
        otp: String,
        onComplete: (Result<String>) -> Unit
    ) {
        val url = endpointUrl(context)
        if (!isConfigured(context)) {
            onComplete(Result.failure(IllegalStateException("Email OTP URL isn't configured yet.")))
            return
        }
        val payload = JSONObject()
            .put("action", "verify_otp")
            .put("email", email.trim().lowercase())
            .put("otp", otp.trim())
            .toString()

        executor.execute {
            val result = runCatching {
                val json = postJson(url, payload)
                val token = json.optString("customToken").trim()
                if (token.isBlank()) {
                    throw IllegalStateException("Authentication service did not return a sign-in token.")
                }
                token
            }
            mainHandler.post { onComplete(result) }
        }
    }

    private fun postJson(endpointUrl: String, jsonPayload: String): JSONObject {
        val postConnection = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 25_000
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }

        val responseCode: Int
        val responseBody: String
        try {
            postConnection.outputStream.use { out ->
                out.write(jsonPayload.toByteArray(Charsets.UTF_8))
            }
            responseCode = postConnection.responseCode
            responseBody = if (responseCode in 301..303) {
                val redirectUrl = postConnection.getHeaderField("Location")
                    ?: throw IllegalStateException("Email OTP service returned an empty redirect.")
                getBody(redirectUrl)
            } else {
                readStream(postConnection)
            }
        } finally {
            postConnection.disconnect()
        }

        if (responseCode !in 200..299 && responseCode !in 301..303) {
            throw IllegalStateException("Email OTP service returned HTTP $responseCode.")
        }

        val json = runCatching { JSONObject(responseBody) }.getOrNull()
            ?: throw IllegalStateException("Email OTP service returned an unexpected response.")
        if (!json.optBoolean("ok", false)) {
            val serverError = json.optString("error").takeIf { it.isNotBlank() }
                ?: "Couldn't complete email verification."
            throw IllegalStateException(serverError)
        }
        return json
    }

    private fun getBody(targetUrl: String): String {
        val connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 25_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Email OTP service returned HTTP $code.")
            }
            readStream(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun readStream(connection: HttpURLConnection): String {
        val stream = if (connection.responseCode in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        } ?: return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun endpointUrl(context: Context): String =
        context.getString(R.string.email_otp_url).trim()
}
