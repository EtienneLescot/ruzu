package com.agydots.dot.notifications

import com.agydots.dot.data.HubApiClient
import com.agydots.dot.data.HubConfigStore
import com.agydots.dot.ui.L10n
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
        if (config.serverUrl.isBlank() || config.isDemoMode) return
        serviceScope.launch {
            val api = HubApiClient().apply { this.config = config }
            runCatching { api.registerPushToken(token, config.deviceId) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val isEncrypted = data["encrypted"] == "1"

        if (isEncrypted) {
            val pushKey = HubConfigStore(applicationContext).load().pushE2eKey
            val iv = data["iv"] ?: data["ivB64"]
            val ct = data["ct"] ?: data["ciphertextB64"]
            val decrypted = PushCrypto.decrypt(pushKey, iv, ct)

            if (decrypted != null) {
                val type = decrypted.resolvedType() ?: data["type"]
                val channel = decrypted.resolvedChannel() ?: data["channel"]
                val approvalId = decrypted.resolvedApprovalId() ?: data["approvalId"]
                val routineId = decrypted.resolvedRoutineId() ?: data["routineId"]
                val threadId = decrypted.resolvedThreadId() ?: data["threadId"]
                val deepLink = deriveDeepLink(
                    explicit = decrypted.resolvedDeepLink() ?: data["deepLink"],
                    approvalId = approvalId,
                    threadId = threadId,
                    type = type,
                    channel = channel
                )
                DotNotifications.showAlert(
                    context = applicationContext,
                    title = decrypted.title.ifBlank { "Ruzu" },
                    body = decrypted.body.ifBlank {
                        L10n.tr("Nouvelle notification de Ruzu.", "New notification from Ruzu.")
                    },
                    openBrowser = type == "takeover",
                    channel = channel,
                    deepLink = deepLink,
                    type = type,
                    approvalId = approvalId,
                    routineId = routineId,
                    threadId = threadId
                )
                return
            }

            // Graceful fallback if encrypted payload could not be decrypted (e.g., key rotated)
            val fallbackType = data["type"]
            val fallbackChannel = data["channel"]
            DotNotifications.showAlert(
                context = applicationContext,
                title = "Ruzu",
                body = L10n.tr(
                    "Nouvelle notification chiffrée — ouvre l'app pour la consulter.",
                    "New encrypted notification — open the app to view it."
                ),
                openBrowser = fallbackType == "takeover",
                channel = fallbackChannel,
                deepLink = deriveDeepLink(
                    explicit = data["deepLink"],
                    approvalId = data["approvalId"],
                    threadId = data["threadId"],
                    type = fallbackType,
                    channel = fallbackChannel
                ),
                type = fallbackType,
                approvalId = data["approvalId"],
                routineId = data["routineId"],
                threadId = data["threadId"]
            )
            return
        }

        val title = message.notification?.title ?: data["title"] ?: "Ruzu"
        val body = message.notification?.body ?: data["body"]
            ?: L10n.tr("Nouvelle mise à jour de Ruzu.", "New update from Ruzu.")
        val type = data["type"]
        val channel = data["channel"]
        val approvalId = data["approvalId"]
        val routineId = data["routineId"]
        val threadId = data["threadId"]
        val deepLink = deriveDeepLink(
            explicit = data["deepLink"],
            approvalId = approvalId,
            threadId = threadId,
            type = type,
            channel = channel
        )

        DotNotifications.showAlert(
            context = applicationContext,
            title = title,
            body = body,
            openBrowser = type == "takeover",
            channel = channel,
            deepLink = deepLink,
            type = type,
            approvalId = approvalId,
            routineId = routineId,
            threadId = threadId
        )
    }

    private fun deriveDeepLink(
        explicit: String?,
        approvalId: String?,
        threadId: String?,
        type: String?,
        channel: String?
    ): String? {
        if (!explicit.isNullOrBlank()) return explicit.trim()
        if (!approvalId.isNullOrBlank()) return "ruzu://approval/${approvalId.trim()}"
        if (type == "takeover") return "ruzu://browser"
        if (!threadId.isNullOrBlank()) return "ruzu://thread/${threadId.trim()}"
        if (channel == "watchers") return "ruzu://routines"
        return null
    }
}
