package com.agydots.dot.notifications

import com.agydots.dot.data.HubApiClient
import com.agydots.dot.data.HubConfigStore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DotFirebaseMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val config = HubConfigStore(applicationContext).load()
        if (config.serverUrl.isBlank()) return
        serviceScope.launch {
            val api = HubApiClient().apply { this.config = config }
            runCatching { api.registerPushToken(token) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "Ruzu"
        val body = message.notification?.body ?: message.data["body"] ?: "Nouvelle mise à jour de Ruzu."
        val openBrowser = message.data["type"] == "takeover"
        DotNotifications.showAlert(applicationContext, title, body, openBrowser)
    }
}
