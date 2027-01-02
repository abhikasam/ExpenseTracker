package com.example.expensetracker

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class ExpenseFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val user = FirebaseAuth.getInstance().currentUser ?: return
        if (user.isEmailVerified) {
            PushNotificationManager.saveToken(applicationContext, user.uid, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val title = message.notification?.title ?: data["title"].orEmpty()
        val body = message.notification?.body ?: data["body"].orEmpty()
        if (title.isBlank() && body.isBlank()) return
        PushNotificationManager.showNotification(
            context = applicationContext,
            title = title.ifBlank { "Expense Tracker" },
            body = body,
            data = data
        )
    }
}
