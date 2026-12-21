package com.agydots.dot.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.agydots.dot.ui.L10n

enum class PermissionHealth {
    ACTIVE,
    ACTION_NEEDED,
    DENIED,
    UNAVAILABLE
}

data class CapabilityStatus(
    val id: String,
    val title: String,
    val subtitle: String,
    val detail: String,
    val stateLabel: String,
    val health: PermissionHealth,
    val canRequestInApp: Boolean = false,
    val permanentlyDenied: Boolean = false
)

data class PermissionsSnapshot(
    val notifications: CapabilityStatus,
    val microphone: CapabilityStatus,
    val biometrics: CapabilityStatus,
    val appLinks: CapabilityStatus,
    val battery: CapabilityStatus,
    val cameraQr: CapabilityStatus
) {
    val allCapabilities: List<CapabilityStatus>
        get() = listOf(notifications, microphone, biometrics, appLinks, battery, cameraQr)

    val trackedCapabilities: List<CapabilityStatus>
        get() = listOf(notifications, microphone, biometrics, appLinks, battery)

    val activeCount: Int
        get() = trackedCapabilities.count { it.health == PermissionHealth.ACTIVE }

    val totalTracked: Int
        get() = trackedCapabilities.size
}

object PermissionsManager {
    private const val PREFS_NAME = "ruzu_permissions_state"
    private const val KEY_NOTIF_REQUESTED_ONCE = "notif_requested_once"
    private const val KEY_NOTIF_PRE_PROMPT_SHOWN = "notif_pre_prompt_shown"
    private const val KEY_MIC_REQUESTED_ONCE = "mic_requested_once"
    private const val APP_LINK_HOST = "ruzu.me"

    private const val BIOMETRIC_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun markNotificationRequested(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_NOTIF_REQUESTED_ONCE, true)
            .putBoolean(KEY_NOTIF_PRE_PROMPT_SHOWN, true)
            .apply()
    }

    fun wasNotificationRequestedOnce(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_REQUESTED_ONCE, false)

    fun markNotificationPrePromptShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_NOTIF_PRE_PROMPT_SHOWN, true).apply()
    }

    fun wasNotificationPrePromptShown(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_PRE_PROMPT_SHOWN, false)

    fun shouldShowNotificationPrePrompt(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (isNotificationsGranted(context)) return false
        return !wasNotificationPrePromptShown(context)
    }

    fun markMicrophoneRequested(context: Context) {
        prefs(context).edit().putBoolean(KEY_MIC_REQUESTED_ONCE, true).apply()
    }

    fun wasMicrophoneRequestedOnce(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MIC_REQUESTED_ONCE, false)

    fun isNotificationsGranted(context: Context): Boolean {
        val osEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            return permGranted && osEnabled
        }
        return osEnabled
    }

    fun isMicrophoneGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun isNotificationPermanentlyDenied(context: Context, activity: Activity?): Boolean {
        if (isNotificationsGranted(context)) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // Below API 33 there is no runtime dialog; disabled means user turned it off in OS Settings
            return true
        }
        val permGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (permGranted && !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return true
        }
        if (!wasNotificationRequestedOnce(context)) return false
        val shouldShowRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS)
        } ?: false
        return !shouldShowRationale
    }

    fun isMicrophonePermanentlyDenied(context: Context, activity: Activity?): Boolean {
        if (isMicrophoneGranted(context)) return false
        if (!wasMicrophoneRequestedOnce(context)) return false
        val shouldShowRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } ?: false
        return !shouldShowRationale
    }

    fun inspect(context: Context, activity: Activity? = null): PermissionsSnapshot {
        return PermissionsSnapshot(
            notifications = inspectNotifications(context, activity),
            microphone = inspectMicrophone(context, activity),
            biometrics = inspectBiometrics(context),
            appLinks = inspectAppLinks(context),
            battery = inspectBattery(context),
            cameraQr = CapabilityStatus(
                id = "camera_qr",
                title = L10n.tr("Caméra (Scanner QR)", "Camera (QR Scanner)"),
                subtitle = "Google Play Services Code Scanner",
                detail = L10n.tr(
                    "Scanner natif isolé sans aucune autorisation caméra accordée à Ruzu.",
                    "Isolated system scanner — Ruzu never needs camera permission."
                ),
                stateLabel = L10n.tr("Actif", "Active"),
                health = PermissionHealth.ACTIVE
            )
        )
    }

    private fun inspectNotifications(context: Context, activity: Activity?): CapabilityStatus {
        val granted = isNotificationsGranted(context)
        val title = L10n.tr("Notifications temps réel", "Real-time notifications")
        val subtitle = L10n.tr(
            "Validations Sentinel, veille proactive & briefs",
            "Sentinel approvals, proactive watchers & briefs"
        )
        if (granted) {
            return CapabilityStatus(
                id = "notifications",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "3 canaux actifs (Sentinel, Veille, Briefs) chiffrés de bout en bout.",
                    "3 active channels (Sentinel, Watchers, Briefs) with end-to-end encryption."
                ),
                stateLabel = L10n.tr("Actif", "Active"),
                health = PermissionHealth.ACTIVE
            )
        }
        val permDenied = isNotificationPermanentlyDenied(context, activity)
        return if (permDenied) {
            CapabilityStatus(
                id = "notifications",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Notifications bloquées dans Android. Ouvre les réglages système pour les réactiver.",
                    "Notifications are blocked in Android. Open system settings to re-enable them."
                ),
                stateLabel = L10n.tr("Refusé", "Denied"),
                health = PermissionHealth.DENIED,
                canRequestInApp = false,
                permanentlyDenied = true
            )
        } else {
            CapabilityStatus(
                id = "notifications",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Indispensable pour recevoir les alertes Sentinel et la veille proactive en arrière-plan.",
                    "Required to receive Sentinel approvals and proactive watcher alerts in the background."
                ),
                stateLabel = L10n.tr("À activer", "Enable"),
                health = PermissionHealth.ACTION_NEEDED,
                canRequestInApp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                permanentlyDenied = false
            )
        }
    }

    private fun inspectMicrophone(context: Context, activity: Activity?): CapabilityStatus {
        val title = L10n.tr("Microphone (Dictée vocale)", "Microphone (Voice dictation)")
        val subtitle = L10n.tr(
            "Parler directement à Ruzu depuis le compositeur",
            "Speak directly to Ruzu from the message bar"
        )
        if (isMicrophoneGranted(context)) {
            return CapabilityStatus(
                id = "microphone",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Autorisation accordée · dictée vocale prête à la demande.",
                    "Permission granted · voice dictation ready on demand."
                ),
                stateLabel = L10n.tr("Actif", "Active"),
                health = PermissionHealth.ACTIVE
            )
        }
        val permDenied = isMicrophonePermanentlyDenied(context, activity)
        return if (permDenied) {
            CapabilityStatus(
                id = "microphone",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Micro refusé dans Android. Active-le dans les réglages de l'application.",
                    "Microphone denied in Android. Enable it in app settings."
                ),
                stateLabel = L10n.tr("Refusé", "Denied"),
                health = PermissionHealth.DENIED,
                canRequestInApp = false,
                permanentlyDenied = true
            )
        } else {
            CapabilityStatus(
                id = "microphone",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Demandé uniquement lorsque tu appuies sur le bouton micro.",
                    "Only requested when you tap the microphone button."
                ),
                stateLabel = L10n.tr("À activer", "Enable"),
                health = PermissionHealth.ACTION_NEEDED,
                canRequestInApp = true,
                permanentlyDenied = false
            )
        }
    }

    private fun inspectBiometrics(context: Context): CapabilityStatus {
        val status = runCatching {
            BiometricManager.from(context).canAuthenticate(BIOMETRIC_AUTHENTICATORS)
        }.getOrDefault(BiometricManager.BIOMETRIC_STATUS_UNKNOWN)
        val title = L10n.tr("Biométrie & Coffre-fort", "Biometrics & Vault")
        val subtitle = L10n.tr(
            "Empreinte, visage ou code pour le coffre et Sentinel",
            "Fingerprint, face, or PIN for vault and Sentinel"
        )

        return when (status) {
            BiometricManager.BIOMETRIC_SUCCESS -> CapabilityStatus(
                id = "biometrics",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Authentification matérielle prête pour sceller tes connexions.",
                    "Hardware authentication ready to seal your sign-ins."
                ),
                stateLabel = L10n.tr("Actif", "Active"),
                health = PermissionHealth.ACTIVE
            )
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> CapabilityStatus(
                id = "biometrics",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Aucune empreinte ni verrouillage d'écran configuré sur cet appareil.",
                    "No fingerprint or screen lock configured on this device."
                ),
                stateLabel = L10n.tr("Non configurée", "Not set up"),
                health = PermissionHealth.ACTION_NEEDED
            )
            else -> CapabilityStatus(
                id = "biometrics",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Capteur biométrique indisponible sur cet appareil.",
                    "Biometric sensor unavailable on this device."
                ),
                stateLabel = L10n.tr("Indisponible", "Unavailable"),
                health = PermissionHealth.UNAVAILABLE
            )
        }
    }

    private fun inspectAppLinks(context: Context): CapabilityStatus {
        val title = L10n.tr("Liens vérifiés ($APP_LINK_HOST)", "Verified links ($APP_LINK_HOST)")
        val subtitle = L10n.tr("App Links HTTPS & raccourcis ruzu://", "HTTPS App Links & ruzu:// shortcuts")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val userState = runCatching {
                val manager = context.getSystemService(DomainVerificationManager::class.java)
                manager?.getDomainVerificationUserState(context.packageName)
            }.getOrNull()

            val domainState = userState?.hostToStateMap?.get(APP_LINK_HOST)
            val linkHandlingAllowed = userState?.isLinkHandlingAllowed ?: true

            return when {
                !linkHandlingAllowed -> CapabilityStatus(
                    id = "app_links",
                    title = title,
                    subtitle = subtitle,
                    detail = L10n.tr(
                        "L'ouverture des liens pris en charge est désactivée dans Android.",
                        "Opening supported links is disabled in Android."
                    ),
                    stateLabel = L10n.tr("Refusé", "Denied"),
                    health = PermissionHealth.DENIED
                )
                domainState == DomainVerificationUserState.DOMAIN_STATE_VERIFIED -> CapabilityStatus(
                    id = "app_links",
                    title = title,
                    subtitle = subtitle,
                    detail = L10n.tr(
                        "Domaine $APP_LINK_HOST vérifié par Android · ouverture directe dans Ruzu.",
                        "Domain $APP_LINK_HOST verified by Android · opens directly in Ruzu."
                    ),
                    stateLabel = L10n.tr("Actif", "Active"),
                    health = PermissionHealth.ACTIVE
                )
                domainState == DomainVerificationUserState.DOMAIN_STATE_SELECTED -> CapabilityStatus(
                    id = "app_links",
                    title = title,
                    subtitle = subtitle,
                    detail = L10n.tr(
                        "Domaine $APP_LINK_HOST activé par défaut pour Ruzu.",
                        "Domain $APP_LINK_HOST enabled by default for Ruzu."
                    ),
                    stateLabel = L10n.tr("Actif", "Active"),
                    health = PermissionHealth.ACTIVE
                )
                else -> CapabilityStatus(
                    id = "app_links",
                    title = title,
                    subtitle = subtitle,
                    detail = L10n.tr(
                        "Les liens ruzu:// fonctionnent déjà. Active $APP_LINK_HOST dans « Ouvrir par défaut ».",
                        "ruzu:// links already work. Enable $APP_LINK_HOST under \"Open by default\"."
                    ),
                    stateLabel = L10n.tr("À activer", "Enable"),
                    health = PermissionHealth.ACTION_NEEDED
                )
            }
        }

        return CapabilityStatus(
            id = "app_links",
            title = title,
            subtitle = subtitle,
            detail = L10n.tr(
                "Prise en charge native des liens https://$APP_LINK_HOST et ruzu://.",
                "Native support for https://$APP_LINK_HOST and ruzu:// links."
            ),
            stateLabel = L10n.tr("Actif", "Active"),
            health = PermissionHealth.ACTIVE
        )
    }

    private fun inspectBattery(context: Context): CapabilityStatus {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoring = runCatching {
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
        val title = L10n.tr("Fiabilité arrière-plan (Batterie)", "Background reliability (Battery)")
        val subtitle = L10n.tr("Maintien des alertes et du temps réel", "Keeps alerts and real-time updates reliable")

        return if (ignoring) {
            CapabilityStatus(
                id = "battery",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Aucune restriction batterie active · livraison optimale des alertes.",
                    "No battery restrictions active · optimal alert delivery."
                ),
                stateLabel = L10n.tr("Actif", "Active"),
                health = PermissionHealth.ACTIVE
            )
        } else {
            CapabilityStatus(
                id = "battery",
                title = title,
                subtitle = subtitle,
                detail = L10n.tr(
                    "Optionnel : choisis « Batterie → Non restreinte » dans les réglages de l'app.",
                    "Optional: choose \"Battery → Unrestricted\" in app settings."
                ),
                stateLabel = L10n.tr("À activer", "Enable"),
                health = PermissionHealth.ACTION_NEEDED
            )
        }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launchWithFallback(context, intent) { openAppDetailsSettings(context) }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openBiometricSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val enrollIntent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_AUTHENTICATORS)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchWithFallback(context, enrollIntent) { openSecuritySettings(context) }
        } else {
            openSecuritySettings(context)
        }
    }

    private fun openSecuritySettings(context: Context) {
        val secIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launchWithFallback(context, secIntent) { openAppDetailsSettings(context) }
    }

    fun openAppLinksSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val linksIntent = Intent(
                Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchWithFallback(context, linksIntent) { openAppDetailsSettings(context) }
        } else {
            openAppDetailsSettings(context)
        }
    }

    private fun launchWithFallback(context: Context, primary: Intent, fallback: () -> Unit) {
        val launched = runCatching {
            context.startActivity(primary)
            true
        }.getOrDefault(false)
        if (!launched) {
            fallback()
        }
    }
}
