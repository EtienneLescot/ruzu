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
                title = "Caméra (Scanner QR)",
                subtitle = "Google Play Services Code Scanner",
                detail = "Scanner natif isolé sans aucune autorisation caméra accordée à Ruzu.",
                stateLabel = "Actif",
                health = PermissionHealth.ACTIVE
            )
        )
    }

    private fun inspectNotifications(context: Context, activity: Activity?): CapabilityStatus {
        val granted = isNotificationsGranted(context)
        if (granted) {
            return CapabilityStatus(
                id = "notifications",
                title = "Notifications temps réel",
                subtitle = "Validations Sentinel, veille proactive & briefs",
                detail = "3 canaux actifs (Sentinel, Veille, Briefs) avec chiffrement E2EE.",
                stateLabel = "Actif",
                health = PermissionHealth.ACTIVE
            )
        }
        val permDenied = isNotificationPermanentlyDenied(context, activity)
        return if (permDenied) {
            CapabilityStatus(
                id = "notifications",
                title = "Notifications temps réel",
                subtitle = "Validations Sentinel, veille proactive & briefs",
                detail = "Notifications bloquées dans Android. Ouvre les réglages système pour les réactiver.",
                stateLabel = "Refusé",
                health = PermissionHealth.DENIED,
                canRequestInApp = false,
                permanentlyDenied = true
            )
        } else {
            CapabilityStatus(
                id = "notifications",
                title = "Notifications temps réel",
                subtitle = "Validations Sentinel, veille proactive & briefs",
                detail = "Indispensable pour recevoir les alertes Sentinel et la veille proactive en arrière-plan.",
                stateLabel = "À activer",
                health = PermissionHealth.ACTION_NEEDED,
                canRequestInApp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                permanentlyDenied = false
            )
        }
    }

    private fun inspectMicrophone(context: Context, activity: Activity?): CapabilityStatus {
        if (isMicrophoneGranted(context)) {
            return CapabilityStatus(
                id = "microphone",
                title = "Microphone (Dictée vocale)",
                subtitle = "Parler directement à Ruzu depuis le compositeur",
                detail = "Autorisation accordée · dictée vocale prête à la demande.",
                stateLabel = "Actif",
                health = PermissionHealth.ACTIVE
            )
        }
        val permDenied = isMicrophonePermanentlyDenied(context, activity)
        return if (permDenied) {
            CapabilityStatus(
                id = "microphone",
                title = "Microphone (Dictée vocale)",
                subtitle = "Parler directement à Ruzu depuis le compositeur",
                detail = "Micro refusé dans Android. Active-le dans les réglages de l'application.",
                stateLabel = "Refusé",
                health = PermissionHealth.DENIED,
                canRequestInApp = false,
                permanentlyDenied = true
            )
        } else {
            CapabilityStatus(
                id = "microphone",
                title = "Microphone (Dictée vocale)",
                subtitle = "Parler directement à Ruzu depuis le compositeur",
                detail = "Demandé uniquement lorsque tu appuies sur le bouton micro.",
                stateLabel = "À activer",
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

        return when (status) {
            BiometricManager.BIOMETRIC_SUCCESS -> CapabilityStatus(
                id = "biometrics",
                title = "Biométrie & Coffre-fort",
                subtitle = "Empreinte, visage ou code pour le coffre et Sentinel",
                detail = "Authentification matérielle prête pour sceller tes connexions.",
                stateLabel = "Actif",
                health = PermissionHealth.ACTIVE
            )
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> CapabilityStatus(
                id = "biometrics",
                title = "Biométrie & Coffre-fort",
                subtitle = "Empreinte, visage ou code pour le coffre et Sentinel",
                detail = "Aucune empreinte ni verrouillage d'écran configuré sur cet appareil.",
                stateLabel = "Non configurée",
                health = PermissionHealth.ACTION_NEEDED
            )
            else -> CapabilityStatus(
                id = "biometrics",
                title = "Biométrie & Coffre-fort",
                subtitle = "Empreinte, visage ou code pour le coffre et Sentinel",
                detail = "Capteur biométrique indisponible sur cet appareil.",
                stateLabel = "Indisponible",
                health = PermissionHealth.UNAVAILABLE
            )
        }
    }

    private fun inspectAppLinks(context: Context): CapabilityStatus {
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
                    title = "Liens vérifiés ($APP_LINK_HOST)",
                    subtitle = "App Links HTTPS & raccourcis ruzu://",
                    detail = "L'ouverture des liens pris en charge est désactivée dans Android.",
                    stateLabel = "Refusé",
                    health = PermissionHealth.DENIED
                )
                domainState == DomainVerificationUserState.DOMAIN_STATE_VERIFIED -> CapabilityStatus(
                    id = "app_links",
                    title = "Liens vérifiés ($APP_LINK_HOST)",
                    subtitle = "App Links HTTPS & raccourcis ruzu://",
                    detail = "Domaine $APP_LINK_HOST vérifié par Android · ouverture directe dans Ruzu.",
                    stateLabel = "Actif",
                    health = PermissionHealth.ACTIVE
                )
                domainState == DomainVerificationUserState.DOMAIN_STATE_SELECTED -> CapabilityStatus(
                    id = "app_links",
                    title = "Liens vérifiés ($APP_LINK_HOST)",
                    subtitle = "App Links HTTPS & raccourcis ruzu://",
                    detail = "Domaine $APP_LINK_HOST activé par défaut pour Ruzu.",
                    stateLabel = "Actif",
                    health = PermissionHealth.ACTIVE
                )
                else -> CapabilityStatus(
                    id = "app_links",
                    title = "Liens vérifiés ($APP_LINK_HOST)",
                    subtitle = "App Links HTTPS & raccourcis ruzu://",
                    detail = "Les liens ruzu:// fonctionnent déjà. Active $APP_LINK_HOST dans « Ouvrir par défaut ».",
                    stateLabel = "À activer",
                    health = PermissionHealth.ACTION_NEEDED
                )
            }
        }

        return CapabilityStatus(
            id = "app_links",
            title = "Liens vérifiés ($APP_LINK_HOST)",
            subtitle = "App Links HTTPS & raccourcis ruzu://",
            detail = "Prise en charge native des liens https://$APP_LINK_HOST et ruzu://.",
            stateLabel = "Actif",
            health = PermissionHealth.ACTIVE
        )
    }

    private fun inspectBattery(context: Context): CapabilityStatus {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoring = runCatching {
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)

        return if (ignoring) {
            CapabilityStatus(
                id = "battery",
                title = "Fiabilité arrière-plan (Batterie)",
                subtitle = "Maintien des alertes et du temps réel",
                detail = "Aucune restriction batterie active · livraison optimale des alertes.",
                stateLabel = "Actif",
                health = PermissionHealth.ACTIVE
            )
        } else {
            CapabilityStatus(
                id = "battery",
                title = "Fiabilité arrière-plan (Batterie)",
                subtitle = "Maintien des alertes et du temps réel",
                detail = "Optionnel : choisis « Batterie → Non restreinte » dans les réglages de l'app.",
                stateLabel = "À activer",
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
