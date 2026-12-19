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
import androidx.core.content.ContextCompat
import com.agydots.dot.MainActivity
import com.agydots.dot.R
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging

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
            "Validations Sentinel & 2FA",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Demandes de validation Sentinel, connexions sécurisées et reprises navigateur"
        }

        val watchers = NotificationChannel(
            CHANNEL_WATCHERS,
            "Veille proactive",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alertes urgentes détectées par tes veilles emails, agenda ou pages web"
        }

        val routines = NotificationChannel(
            CHANNEL_ROUTINES,
            "Briefs & rappels",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Briefs planifiés, rappels et notifications système Ruzu"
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

    fun actionLabelForDeepLink(deepLink: String?, openBrowser: Boolean = false): String? {
        val link = deepLink?.trim()?.lowercase().orEmpty()
        return when {
            link.startsWith("ruzu://approval") || link.contains("/open/approval") -> "Ouvrir la validation"
            openBrowser ||
                link.startsWith("ruzu://browser") ||
                link.startsWith("ruzu://takeover") ||
                link.contains("/open/browser") -> "Ouvrir le navigateur"
            link.startsWith("ruzu://thread") || link.contains("/open/thread") -> "Voir le fil"
            link.startsWith("ruzu://routines") ||
                link.startsWith("ruzu://watchers") ||
                link.contains("/open/routines") -> "Voir les veilles"
            link.startsWith("ruzu://permissions") || link.contains("/open/permissions") -> "Autorisations"
            link.startsWith("ruzu://settings") || link.contains("/open/settings") -> "Ouvrir Réglages"
            link.startsWith("ruzu://extensions") ||
                link.startsWith("ruzu://channels") ||
                link.contains("/open/extensions") -> "Ouvrir Connecteurs"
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
        type: String? = null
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
        val channelId = resolveChannelId(
            channel = channel,
            type = type,
            deepLink = effectiveDeepLink,
            openBrowser = openBrowser
        )
        val notificationId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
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
