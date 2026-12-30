package com.example.expensetracker

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object InviteEmailClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isConfigured(context: Context): Boolean {
        val url = endpointUrl(context)
        return url.startsWith("https://script.google.com/", ignoreCase = true)
    }

    fun sendInvite(
        context: Context,
        to: String,
        nickname: String,
        groupName: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val url = endpointUrl(context)
        if (!url.startsWith("https://script.google.com/", ignoreCase = true)) {
            onComplete(Result.failure(IllegalStateException("Invite mailer URL isn't configured yet.")))
            return
        }

        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            onComplete(Result.failure(IllegalStateException("Please sign in again before sending invites.")))
            return
        }

        currentUser.getIdToken(false)
            .addOnSuccessListener { tokenResult ->
                val idToken = tokenResult.token
                if (idToken.isNullOrBlank()) {
                    onComplete(Result.failure(IllegalStateException("Couldn't verify your sign-in token.")))
                    return@addOnSuccessListener
                }
                val payload = JSONObject()
                    .put("idToken", idToken)
                    .put("to", to.trim())
                    .put("nickname", nickname.trim())
                    .put("groupName", groupName.trim())
                    .toString()

                executor.execute {
                    val result = runCatching { postJson(url, payload) }
                    mainHandler.post { onComplete(result) }
                }
            }
            .addOnFailureListener { error ->
                onComplete(Result.failure(error))
            }
    }

    private fun postJson(endpointUrl: String, jsonPayload: String) {
        val postConnection = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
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
                    ?: throw IllegalStateException("Invite service returned an empty redirect.")
                getBody(redirectUrl)
            } else {
                readStream(postConnection)
            }
        } finally {
            postConnection.disconnect()
        }

        if (responseCode !in 200..299 && responseCode !in 301..303) {
            throw IllegalStateException("Invite service returned HTTP $responseCode.")
        }

        val json = runCatching { JSONObject(responseBody) }.getOrNull()
            ?: throw IllegalStateException("Invite service returned an unexpected response.")
        if (!json.optBoolean("ok", false)) {
            val serverError = json.optString("error").takeIf { it.isNotBlank() }
                ?: "Couldn't send the invitation email."
            throw IllegalStateException(serverError)
        }
    }

    private fun getBody(targetUrl: String): String {
        val connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Invite service returned HTTP $code.")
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
        context.getString(R.string.invite_mailer_url).trim()
}
