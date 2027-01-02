package com.example.expensetracker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import java.security.MessageDigest

internal object PushNotificationManager {
    const val CHANNEL_ID = "expense_tracker_updates"
    private const val CHANNEL_NAME = "Group & expense updates"
    private const val CHANNEL_DESC = "Invitations, invite responses, and new or edited group expenses"

    const val EXTRA_OPEN_INVITATIONS = "open_invitations"

    private const val PREFS_NAME = "expense_tracker_prefs"
    private const val KEY_LAST_TOKEN = "fcm_last_token"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = CHANNEL_DESC
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun syncToken(context: Context) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        if (!user.isEmailVerified) return
        ensureChannel(context)
        val appContext = context.applicationContext
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    saveToken(appContext, user.uid, token)
                }
            }
            .addOnFailureListener { error ->
                Log.w("PushNotifications", "Failed to fetch FCM token", error)
            }
    }

    fun saveToken(context: Context, uid: String, token: String) {
        if (uid.isBlank() || token.isBlank()) return
        val docId = tokenDocId(token)
        val db = FirebaseFirestore.getInstance()
        db.collection("users")
            .document(uid)
            .collection("fcmTokens")
            .document(docId)
            .set(
                mapOf(
                    "token" to token,
                    "platform" to "android",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnSuccessListener {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_TOKEN, token)
                    .apply()
            }
            .addOnFailureListener { error ->
                Log.w("PushNotifications", "Failed to save FCM token", error)
            }
    }

    fun clearTokenForSignOut(context: Context, uid: String?) {
        if (uid.isNullOrBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastToken = prefs.getString(KEY_LAST_TOKEN, null)
        if (lastToken.isNullOrBlank()) return
        val docId = tokenDocId(lastToken)
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .collection("fcmTokens")
            .document(docId)
            .delete()
            .addOnCompleteListener {
                prefs.edit().remove(KEY_LAST_TOKEN).apply()
            }
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        data: Map<String, String>
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val targetIntent = buildTargetIntent(context, data).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val requestCode = (title + body + (data["groupId"].orEmpty()) + (data["expenseId"].orEmpty())).hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode, notification)
        }.onFailure { error ->
            Log.w("PushNotifications", "Unable to post notification", error)
        }
    }

    private fun buildTargetIntent(context: Context, data: Map<String, String>): Intent {
        val type = data["type"].orEmpty()
        val groupId = data["groupId"].orEmpty()
        val groupName = data["groupName"].orEmpty()
        val expenseId = data["expenseId"].orEmpty()
        val splitId = data["splitId"].orEmpty()

        return when {
            type == "invite" -> Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_INVITATIONS, true)

            type == "invite_response" && groupId.isNotBlank() ->
                Intent(context, GroupExpensesActivity::class.java)
                    .putExtra(GroupExpensesActivity.EXTRA_GROUP_ID, groupId)

            type == "expense" && groupId.isNotBlank() && (expenseId.isNotBlank() || splitId.isNotBlank()) ->
                Intent(context, ExpenseDetailsActivity::class.java).apply {
                    putExtra(ExpenseDetailsActivity.EXTRA_GROUP_ID, groupId)
                    putExtra(ExpenseDetailsActivity.EXTRA_GROUP_NAME, groupName)
                    if (splitId.isNotBlank()) {
                        putExtra(ExpenseDetailsActivity.EXTRA_SPLIT_ID, splitId)
                    } else {
                        putExtra(ExpenseDetailsActivity.EXTRA_EXPENSE_ID, expenseId)
                    }
                }

            groupId.isNotBlank() -> Intent(context, GroupExpensesActivity::class.java)
                .putExtra(GroupExpensesActivity.EXTRA_GROUP_ID, groupId)

            else -> Intent(context, MainActivity::class.java)
        }
    }

    fun sendBackgroundPush(
        context: Context?,
        recipientUids: Collection<String> = emptyList(),
        recipientEmails: Collection<String> = emptyList(),
        type: String,
        title: String,
        body: String,
        groupId: String = "",
        groupName: String = "",
        expenseId: String = "",
        splitId: String = ""
    ) {
        val ctx = context?.applicationContext ?: return
        val url = runCatching { ctx.getString(R.string.email_otp_url).trim() }.getOrDefault("")
        if (!url.startsWith("https://script.google.com/", ignoreCase = true)) return
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val targetUids = recipientUids.map { it.trim() }.filter { it.isNotBlank() && it != user.uid }.distinct()
        val targetEmails = recipientEmails.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct()
        if (targetUids.isEmpty() && targetEmails.isEmpty()) return

        user.getIdToken(false).addOnSuccessListener { tokenResult ->
            val idToken = tokenResult.token ?: return@addOnSuccessListener
            Thread {
                runCatching {
                    val payload = org.json.JSONObject().apply {
                        put("action", "send_push")
                        put("idToken", idToken)
                        put("recipientUids", org.json.JSONArray(targetUids))
                        put("recipientEmails", org.json.JSONArray(targetEmails))
                        put("type", type)
                        put("title", title.take(120))
                        put("body", body.take(300))
                        put("groupId", groupId)
                        put("groupName", groupName)
                        put("expenseId", expenseId)
                        put("splitId", splitId)
                    }
                    val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "POST"
                        instanceFollowRedirects = false
                        connectTimeout = 10_000
                        readTimeout = 25_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Accept", "application/json")
                    }
                    val responseBody: String
                    val code: Int
                    try {
                        conn.outputStream.use { out ->
                            out.write(payload.toString().toByteArray(Charsets.UTF_8))
                        }
                        code = conn.responseCode
                        responseBody = if (code in 301..303) {
                            val redirectUrl = conn.getHeaderField("Location").orEmpty()
                            if (redirectUrl.isNotBlank()) {
                                val getConn = (java.net.URL(redirectUrl).openConnection() as java.net.HttpURLConnection).apply {
                                    requestMethod = "GET"
                                    connectTimeout = 10_000
                                    readTimeout = 25_000
                                    setRequestProperty("Accept", "application/json")
                                }
                                try {
                                    val stream = if (getConn.responseCode in 200..299) getConn.inputStream else getConn.errorStream
                                    stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                                } finally {
                                    getConn.disconnect()
                                }
                            } else {
                                ""
                            }
                        } else {
                            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        }
                    } finally {
                        conn.disconnect()
                    }
                    if (code in 200..303) {
                        Log.i("PushNotifications", "send_push result ($code): $responseBody")
                    } else {
                        Log.w("PushNotifications", "send_push HTTP $code: $responseBody")
                    }
                }.onFailure { err ->
                    Log.w("PushNotifications", "Apps Script send_push failed", err)
                }
            }.start()
        }
    }

    private fun tokenDocId(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
