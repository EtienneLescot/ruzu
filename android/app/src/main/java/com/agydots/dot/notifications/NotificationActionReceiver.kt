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
import com.agydots.dot.ui.L10n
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
                                title = if (ok) {
                                    L10n.tr("Validation Sentinel envoyée", "Sentinel approval sent")
                                } else {
                                    L10n.tr("Échec de validation", "Approval failed")
                                },
                                body = if (ok) {
                                    L10n.tr("Action autorisée depuis la notification.", "Action approved from notification.")
                                } else {
                                    L10n.tr("Ouvre Ruzu pour réessayer.", "Open Ruzu to try again.")
                                },
                                autoDismissOnSuccess = ok
                            )
                        }
                    }

                    ACTION_SENTINEL_REJECT -> {
                        if (approvalId.isNotEmpty()) {
                            val ok = if (canCallHub) {
                                runCatching {
                                    api.rejectVaultApproval(
                                        approvalId,
                                        L10n.tr("Refusé depuis la notification", "Declined from notification")
                                    )
                                }.isSuccess
                            } else {
                                true
                            }
                            finishNotification(
                                context = appContext,
                                notificationId = notificationId,
                                channelId = DotNotifications.CHANNEL_SENTINEL,
                                title = if (ok) {
                                    L10n.tr("Action Sentinel refusée", "Sentinel action declined")
                                } else {
                                    L10n.tr("Refus non transmis", "Decline failed")
                                },
                                body = if (ok) {
                                    L10n.tr("Demande annulée en sécurité.", "Request safely canceled.")
                                } else {
                                    L10n.tr("Ouvre Ruzu pour vérifier l'état.", "Open Ruzu to check status.")
                                },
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
                                title = if (ok) {
                                    L10n.tr("Rappel reporté (+15 min)", "Reminder snoozed (+15 min)")
                                } else {
                                    L10n.tr("Report impossible", "Unable to snooze")
                                },
                                body = if (ok) {
                                    L10n.tr("Ruzu te le rappellera dans 15 minutes.", "Ruzu will remind you in 15 minutes.")
                                } else {
                                    L10n.tr("Ouvre Ruzu pour reporter cette veille.", "Open Ruzu to snooze this watcher.")
                                },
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
                                title = if (ok) {
                                    L10n.tr("Réponse envoyée à Ruzu", "Reply sent to Ruzu")
                                } else {
                                    L10n.tr("Envoi impossible", "Could not send")
                                },
                                body = if (ok) {
                                    L10n.tr("« ${replyText.take(90)} »", "\"${replyText.take(90)}\"")
                                } else {
                                    L10n.tr("Ouvre Ruzu pour renvoyer ton message.", "Open Ruzu to resend your message.")
                                },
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
