package com.agydots.dot.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.agydots.dot.MainActivity
import com.agydots.dot.R
import com.agydots.dot.data.DeepLinkRouter
import com.agydots.dot.data.RuzuDestination
import com.agydots.dot.ui.L10n
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import java.util.Locale

object DotNotifications {
    const val CHANNEL_SENTINEL = "ruzu_sentinel"
    const val CHANNEL_WATCHERS = "ruzu_watchers"
    const val CHANNEL_ROUTINES = "ruzu_routines"
    const val CHANNEL_ID = CHANNEL_SENTINEL

    const val EXTRA_OPEN_BROWSER = "open_browser"
    const val EXTRA_DEEP_LINK = "extra_deep_link"

    fun ensureChannel(context: Context) {
        ensureChannels(context)
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val sentinel = NotificationChannel(
            CHANNEL_SENTINEL,
            L10n.tr("Validations Sentinel & 2FA", "Sentinel Approvals & 2FA"),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = L10n.tr(
                "Demandes de validation Sentinel, connexions sécurisées et reprises navigateur",
                "Sentinel approval prompts, secure sign-ins, and browser handoffs"
            )
        }

        val watchers = NotificationChannel(
            CHANNEL_WATCHERS,
            L10n.tr("Veille proactive", "Proactive Watchers"),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = L10n.tr(
                "Alertes urgentes détectées par tes veilles emails, agenda ou pages web",
                "Urgent alerts spotted by your email, calendar, or web watchers"
            )
        }

        val routines = NotificationChannel(
            CHANNEL_ROUTINES,
            L10n.tr("Briefs & rappels", "Briefs & Reminders"),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = L10n.tr(
                "Briefs planifiés, rappels et notifications système Ruzu",
                "Scheduled briefs, reminders, and Ruzu system updates"
            )
        }

        manager.createNotificationChannels(listOf(sentinel, watchers, routines))
    }

    fun resolveChannelId(
        channel: String? = null,
        type: String? = null,
        deepLink: String? = null,
        openBrowser: Boolean = false
    ): String {
        val normalizedChannel = channel?.trim()?.lowercase().orEmpty()
        when (normalizedChannel) {
            "sentinel", CHANNEL_SENTINEL -> return CHANNEL_SENTINEL
            "watchers", "watcher", CHANNEL_WATCHERS -> return CHANNEL_WATCHERS
            "routines", "routine", CHANNEL_ROUTINES -> return CHANNEL_ROUTINES
        }

        val normalizedType = type?.trim()?.lowercase().orEmpty()
        val normalizedLink = deepLink?.trim()?.lowercase().orEmpty()
        return when {
            openBrowser ||
                normalizedType in setOf("approval", "vault_approval", "sentinel", "takeover", "vault", "2fa") ||
                normalizedLink.startsWith("ruzu://approval") ||
                normalizedLink.startsWith("ruzu://browser") ||
                normalizedLink.startsWith("ruzu://takeover") ||
                normalizedLink.contains("/open/approval") ||
                normalizedLink.contains("/open/browser") -> CHANNEL_SENTINEL

            normalizedType in setOf("watcher", "watchers", "proactive") -> CHANNEL_WATCHERS

            else -> CHANNEL_ROUTINES
        }
    }

    fun actionLabelForDeepLink(
        deepLink: String?,
        openBrowser: Boolean = false,
        locale: Locale = Locale.getDefault()
    ): String? {
        val link = deepLink?.trim()?.lowercase().orEmpty()
        return when {
            link.startsWith("ruzu://approval") || link.contains("/open/approval") ->
                L10n.tr("Ouvrir la validation", "Open approval", locale)
            openBrowser ||
                link.startsWith("ruzu://browser") ||
                link.startsWith("ruzu://takeover") ||
                link.contains("/open/browser") ->
                L10n.tr("Ouvrir le navigateur", "Open browser", locale)
            link.startsWith("ruzu://thread") || link.contains("/open/thread") ->
                L10n.tr("Voir le fil", "View thread", locale)
            link.startsWith("ruzu://routines") ||
                link.startsWith("ruzu://watchers") ||
                link.contains("/open/routines") ->
                L10n.tr("Voir les veilles", "View watchers", locale)
            link.startsWith("ruzu://permissions") || link.contains("/open/permissions") ->
                L10n.tr("Autorisations", "Permissions", locale)
            link.startsWith("ruzu://settings") || link.contains("/open/settings") ->
                L10n.tr("Ouvrir Réglages", "Open Settings", locale)
            link.startsWith("ruzu://extensions") ||
                link.startsWith("ruzu://channels") ||
                link.contains("/open/extensions") ->
                L10n.tr("Ouvrir Connecteurs", "Open Accounts", locale)
            else -> null
        }
    }

    fun showAlert(
        context: Context,
        title: String,
        body: String,
        openBrowser: Boolean = false,
        channel: String? = null,
        deepLink: String? = null,
        type: String? = null,
        approvalId: String? = null,
        routineId: String? = null,
        threadId: String? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }

        ensureChannels(context)

        val effectiveDeepLink = deepLink?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (openBrowser) "ruzu://browser" else null
        val parsedDest = DeepLinkRouter.parse(effectiveDeepLink)
        val effectiveApprovalId = approvalId?.trim()?.takeIf { it.isNotEmpty() }
            ?: (parsedDest as? RuzuDestination.Approval)?.approvalId
        val effectiveRoutineId = routineId?.trim()?.takeIf { it.isNotEmpty() }
        val effectiveThreadId = threadId?.trim()?.takeIf { it.isNotEmpty() }
            ?: (parsedDest as? RuzuDestination.Thread)?.threadId
            ?: "main"

        val channelId = resolveChannelId(
            channel = channel,
            type = type,
            deepLink = effectiveDeepLink,
            openBrowser = openBrowser
        )
        val notificationId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt().coerceAtLeast(1)
        val requestCode = ((effectiveDeepLink ?: title).hashCode() and 0x7FFFFFFF)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openBrowser) {
                putExtra(EXTRA_OPEN_BROWSER, true)
            }
            if (!effectiveDeepLink.isNullOrBlank()) {
                putExtra(EXTRA_DEEP_LINK, effectiveDeepLink)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (channelId == CHANNEL_ROUTINES) {
            NotificationCompat.PRIORITY_DEFAULT
        } else {
            NotificationCompat.PRIORITY_HIGH
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title.take(100))
            .setContentText(body.take(180))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(400)))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        var addedDirectActions = false

        // Direct-action buttons for Sentinel approval notifications
        if (channelId == CHANNEL_SENTINEL && !effectiveApprovalId.isNullOrBlank()) {
            val approveIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_SENTINEL_APPROVE
                putExtra(NotificationActionReceiver.EXTRA_APPROVAL_ID, effectiveApprovalId)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val approvePi = PendingIntent.getBroadcast(
                context,
                (notificationId xor 0x1111) and 0x7FFFFFFF,
                approveIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, L10n.tr("Autoriser", "Allow"), approvePi)

            val rejectIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_SENTINEL_REJECT
                putExtra(NotificationActionReceiver.EXTRA_APPROVAL_ID, effectiveApprovalId)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val rejectPi = PendingIntent.getBroadcast(
                context,
                (notificationId xor 0x2222) and 0x7FFFFFFF,
                rejectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, L10n.tr("Refuser", "Decline"), rejectPi)
            addedDirectActions = true
        }

        // Direct-action buttons for Proactive Watcher / Routine notifications (+15 min snooze & Direct Reply)
        if ((channelId == CHANNEL_WATCHERS || channelId == CHANNEL_ROUTINES) && !effectiveRoutineId.isNullOrBlank()) {
            val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_ROUTINE_SNOOZE_15M
                putExtra(NotificationActionReceiver.EXTRA_ROUTINE_ID, effectiveRoutineId)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val snoozePi = PendingIntent.getBroadcast(
                context,
                (notificationId xor 0x3333) and 0x7FFFFFFF,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "+15 min", snoozePi)

            val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_DIRECT_REPLY
                putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, effectiveThreadId)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPi = PendingIntent.getBroadcast(
                context,
                (notificationId xor 0x4444) and 0x7FFFFFFF,
                replyIntent,
                replyFlags
            )
            val remoteInput = RemoteInput.Builder(NotificationActionReceiver.KEY_DIRECT_REPLY)
                .setLabel(L10n.tr("Répondre à Ruzu…", "Reply to Ruzu…"))
                .build()
            val replyAction = NotificationCompat.Action.Builder(0, L10n.tr("Répondre", "Reply"), replyPi)
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .build()
            builder.addAction(replyAction)
            addedDirectActions = true
        }

        if (!addedDirectActions) {
            val actionLabel = actionLabelForDeepLink(effectiveDeepLink, openBrowser)
            if (!actionLabel.isNullOrBlank()) {
                val actionPendingIntent = PendingIntent.getActivity(
                    context,
                    (requestCode xor 0x5A5A) and 0x7FFFFFFF,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, actionLabel, actionPendingIntent)
            }
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    fun requestFcmTokenIfConfigured(context: Context, onToken: (String) -> Unit) {
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (FirebaseApp.getApps(context).isEmpty()) return
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    onToken(token)
                }
            }
        }
    }
}
