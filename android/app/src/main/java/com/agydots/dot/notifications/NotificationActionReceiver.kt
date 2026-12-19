package com.agydots.dot.notifications

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.agydots.dot.R
import com.agydots.dot.data.HubApiClient
import com.agydots.dot.data.HubConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val appContext = context.applicationContext
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val approvalId = intent.getStringExtra(EXTRA_APPROVAL_ID)?.trim().orEmpty()
        val routineId = intent.getStringExtra(EXTRA_ROUTINE_ID)?.trim().orEmpty()
        val threadId = intent.getStringExtra(EXTRA_THREAD_ID)?.trim().orEmpty().ifEmpty { "main" }
        val replyText = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(KEY_DIRECT_REPLY)
            ?.toString()
            ?.trim()
            .orEmpty()

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val config = HubConfigStore(appContext).load()
                val canCallHub = !config.isDemoMode && config.isConfigured && config.serverUrl.isNotBlank()
                val api = HubApiClient().apply { this.config = config }

                when (action) {
                    ACTION_SENTINEL_APPROVE -> {
                        if (approvalId.isNotEmpty()) {
                            val ok = if (canCallHub) {
                                runCatching { api.submitChoiceApproval(approvalId, "approve") }.isSuccess
                            } else {
                                true
                            }
                            finishNotification(
                                context = appContext,
                                notificationId = notificationId,
                                channelId = DotNotifications.CHANNEL_SENTINEL,
                                title = if (ok) "Validation Sentinel envoyée" else "Échec de validation",
                                body = if (ok) "Action autorisée depuis la notification." else "Ouvre Ruzu pour réessayer.",
                                autoDismissOnSuccess = ok
                            )
                        }
                    }

                    ACTION_SENTINEL_REJECT -> {
                        if (approvalId.isNotEmpty()) {
                            val ok = if (canCallHub) {
                                runCatching {
                                    api.rejectVaultApproval(approvalId, "Refusé depuis la notification")
                                }.isSuccess
                            } else {
                                true
                            }
                            finishNotification(
                                context = appContext,
                                notificationId = notificationId,
                                channelId = DotNotifications.CHANNEL_SENTINEL,
                                title = if (ok) "Action Sentinel refusée" else "Refus non transmis",
                                body = if (ok) "Demande annulée en sécurité." else "Ouvre Ruzu pour vérifier l'état.",
                                autoDismissOnSuccess = ok
                            )
                        }
                    }

                    ACTION_ROUTINE_SNOOZE_15M -> {
                        if (routineId.isNotEmpty()) {
                            val ok = if (canCallHub) {
                                runCatching { api.snoozeRoutine(routineId, minutes = 15) }.isSuccess
                            } else {
                                true
                            }
                            finishNotification(
                                context = appContext,
                                notificationId = notificationId,
                                channelId = DotNotifications.CHANNEL_WATCHERS,
                                title = if (ok) "Rappel reporté (+15 min)" else "Report impossible",
                                body = if (ok) "Ruzu te le rappellera dans 15 minutes." else "Ouvre Ruzu pour reporter cette veille.",
                                autoDismissOnSuccess = ok
                            )
                        }
                    }

                    ACTION_DIRECT_REPLY -> {
                        if (replyText.isNotEmpty()) {
                            val ok = if (canCallHub) {
                                runCatching {
                                    api.sendMessage(replyText, emptyList(), threadId = threadId)
                                }.isSuccess
                            } else {
                                true
                            }
                            finishNotification(
                                context = appContext,
                                notificationId = notificationId,
                                channelId = DotNotifications.CHANNEL_WATCHERS,
                                title = if (ok) "Réponse envoyée à Ruzu" else "Envoi impossible",
                                body = if (ok) "« ${replyText.take(90)} »" else "Ouvre Ruzu pour renvoyer ton message.",
                                autoDismissOnSuccess = ok
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun finishNotification(
        context: Context,
        notificationId: Int,
        channelId: String,
        title: String,
        body: String,
        autoDismissOnSuccess: Boolean
    ) {
        if (notificationId == 0) return
        val canPost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val nm = NotificationManagerCompat.from(context)
        if (!canPost || !nm.areNotificationsEnabled()) {
            nm.cancel(notificationId)
            return
        }
        DotNotifications.ensureChannels(context)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setSilent(true)
            .setAutoCancel(true)
        if (autoDismissOnSuccess) {
            builder.setTimeoutAfter(3_500L)
        }
        runCatching { nm.notify(notificationId, builder.build()) }
    }

    companion object {
        const val ACTION_SENTINEL_APPROVE = "com.agydots.dot.action.SENTINEL_APPROVE"
        const val ACTION_SENTINEL_REJECT = "com.agydots.dot.action.SENTINEL_REJECT"
        const val ACTION_ROUTINE_SNOOZE_15M = "com.agydots.dot.action.ROUTINE_SNOOZE_15M"
        const val ACTION_DIRECT_REPLY = "com.agydots.dot.action.DIRECT_REPLY"

        const val KEY_DIRECT_REPLY = "key_direct_reply_text"
        const val EXTRA_APPROVAL_ID = "extra_approval_id"
        const val EXTRA_ROUTINE_ID = "extra_routine_id"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        private val SUPPORTED_ACTIONS = setOf(
            ACTION_SENTINEL_APPROVE,
            ACTION_SENTINEL_REJECT,
            ACTION_ROUTINE_SNOOZE_15M,
            ACTION_DIRECT_REPLY
        )
    }
}
