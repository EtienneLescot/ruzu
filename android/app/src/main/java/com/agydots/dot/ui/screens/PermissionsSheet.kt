package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.permissions.CapabilityStatus
import com.agydots.dot.permissions.PermissionHealth
import com.agydots.dot.permissions.PermissionsSnapshot
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuSheetDragHandle
import com.agydots.dot.ui.components.RuzuSheetShape
import com.agydots.dot.ui.components.RuzuTonalIconBadge
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.ruzuPressScale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsSheet(
    snapshot: PermissionsSnapshot,
    isSendingTestPush: Boolean,
    pushTestStatus: String?,
    onDismiss: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestMicrophone: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onOpenBiometricSettings: () -> Unit,
    onOpenAppLinksSettings: () -> Unit,
    onSendTestPush: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = rememberRuzuHaptics()
    val testPushInteraction = remember { MutableInteractionSource() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RuzuSheetShape,
        dragHandle = { RuzuSheetDragHandle() },
        containerColor = DotSurface,
        contentColor = DotText
    ) {
        KeepDarkSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.Shield,
                    tint = DotEmerald,
                    containerColor = RuzuPositiveTint,
                    borderColor = DotEmerald.copy(alpha = 0.3f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("Autorisations & Système", "Permissions & System"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (snapshot.activeCount >= snapshot.totalTracked) RuzuPositiveTint else RuzuAccentSoft,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(
                        1.dp,
                        if (snapshot.activeCount >= snapshot.totalTracked) {
                            DotEmerald.copy(alpha = 0.5f)
                        } else {
                            DotAmber.copy(alpha = 0.5f)
                        }
                    )
                ) {
                    Text(
                        tr("${snapshot.activeCount}/${snapshot.totalTracked} actives", "${snapshot.activeCount}/${snapshot.totalTracked} active"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (snapshot.activeCount >= snapshot.totalTracked) DotEmerald else DotAmber,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                tr(
                    "État en direct des capacités Android utilisées par Ruzu. Aucune autorisation n'est demandée sans ton accord.",
                    "Live status of the Android capabilities used by Ruzu. No permission is requested without your consent."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = DotTextMuted
            )

            // 1. Notifications
            CapabilityPermissionCard(
                icon = Icons.Rounded.NotificationsActive,
                status = snapshot.notifications,
                actionLabel = when {
                    snapshot.notifications.health == PermissionHealth.ACTIVE -> tr("Gérer les canaux Android", "Manage Android channels")
                    snapshot.notifications.canRequestInApp -> tr("Activer les notifications", "Enable notifications")
                    else -> tr("Ouvrir réglages notifications", "Open notification settings")
                },
                primaryAction = snapshot.notifications.health != PermissionHealth.ACTIVE,
                onAction = {
                    if (snapshot.notifications.canRequestInApp) {
                        onRequestNotifications()
                    } else {
                        onOpenNotificationSettings()
                    }
                }
            )

            // 2. Microphone
            CapabilityPermissionCard(
                icon = Icons.Rounded.Mic,
                status = snapshot.microphone,
                actionLabel = when {
                    snapshot.microphone.health == PermissionHealth.ACTIVE -> null
                    snapshot.microphone.canRequestInApp -> tr("Autoriser le microphone", "Allow microphone")
                    else -> tr("Ouvrir réglages Android", "Open Android settings")
                },
                primaryAction = snapshot.microphone.health != PermissionHealth.ACTIVE,
                onAction = {
                    if (snapshot.microphone.canRequestInApp) {
                        onRequestMicrophone()
                    } else {
                        onOpenAppDetailsSettings()
                    }
                }
            )

            // 3. Biometrics & Vault
            CapabilityPermissionCard(
                icon = Icons.Rounded.Fingerprint,
                status = snapshot.biometrics,
                actionLabel = when (snapshot.biometrics.health) {
                    PermissionHealth.ACTION_NEEDED -> tr("Configurer empreinte / PIN", "Set up biometrics / PIN")
                    PermissionHealth.ACTIVE -> tr("Paramètres de sécurité", "Security settings")
                    else -> null
                },
                primaryAction = snapshot.biometrics.health == PermissionHealth.ACTION_NEEDED,
                onAction = onOpenBiometricSettings
            )

            // 4. Verified App Links (ruzu.me)
            CapabilityPermissionCard(
                icon = Icons.Rounded.Link,
                status = snapshot.appLinks,
                actionLabel = if (snapshot.appLinks.health == PermissionHealth.ACTIVE) {
                    tr("Vérifier dans Android", "Check in Android")
                } else {
                    tr("Activer les liens ruzu.me", "Enable ruzu.me links")
                },
                primaryAction = snapshot.appLinks.health != PermissionHealth.ACTIVE,
                onAction = onOpenAppLinksSettings
            )

            // 5. Background reliability (Battery)
            CapabilityPermissionCard(
                icon = Icons.Rounded.BatteryChargingFull,
                status = snapshot.battery,
                actionLabel = if (snapshot.battery.health == PermissionHealth.ACTIVE) {
                    tr("Réglages batterie", "Battery settings")
                } else {
                    tr("Passer en « Non restreinte »", "Set to \"Unrestricted\"")
                },
                primaryAction = false,
                onAction = onOpenAppDetailsSettings
            )

            // 6. Zero-permission QR Camera Scanner
            CapabilityPermissionCard(
                icon = Icons.Rounded.QrCodeScanner,
                status = snapshot.cameraQr,
                actionLabel = null,
                primaryAction = false,
                onAction = {}
            )

            HorizontalDivider(color = DotBorder)

            // 1-tap Test Notification card
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        tr("Diagnostic des notifications", "Notification diagnostics"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi
                    )
                    Text(
                        tr(
                            "Envoie une notification de test pour vérifier la réception temps réel, le chiffrement et l'ouverture directe dans Ruzu.",
                            "Send a test notification to verify real-time delivery, encryption, and direct opening in Ruzu."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted
                    )
                    Button(
                        onClick = {
                            haptics.confirm()
                            onSendTestPush()
                        },
                        enabled = !isSendingTestPush,
                        interactionSource = testPushInteraction,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RuzuTextHi,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurface,
                            disabledContentColor = DotTextMuted
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .ruzuPressScale(testPushInteraction, pressedScale = 0.97f)
                    ) {
                        if (isSendingTestPush) {
                            RuzuInlineSpinner(size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Envoi en cours…", "Sending…"), fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Envoyer une notification test", "Send test notification"), fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (!pushTestStatus.isNullOrBlank()) {
                        val isError = pushTestStatus.startsWith("Échec") ||
                            pushTestStatus.startsWith("Notifications désactivées") ||
                            pushTestStatus.startsWith("Failed") ||
                            pushTestStatus.startsWith("Notifications are disabled")
                        Text(
                            text = pushTestStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) DotAmber else DotEmerald
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CapabilityPermissionCard(
    icon: ImageVector,
    status: CapabilityStatus,
    actionLabel: String?,
    primaryAction: Boolean,
    onAction: () -> Unit
) {
    val (chipBg, chipFg, borderColor) = when (status.health) {
        PermissionHealth.ACTIVE -> Triple(RuzuPositiveTint, DotEmerald, DotEmerald.copy(alpha = 0.45f))
        PermissionHealth.ACTION_NEEDED -> Triple(RuzuAccentSoft, DotAmber, DotAmber.copy(alpha = 0.45f))
        PermissionHealth.DENIED -> Triple(DotError.copy(alpha = 0.18f), DotError, DotError.copy(alpha = 0.55f))
        PermissionHealth.UNAVAILABLE -> Triple(DotSurface, DotTextMuted, DotBorder)
    }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                RuzuTonalIconBadge(
                    icon = icon,
                    tint = chipFg,
                    containerColor = chipBg,
                    borderColor = borderColor,
                    size = 34.dp,
                    iconSize = 18.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = status.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = status.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = DotTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = chipBg,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = status.stateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = chipFg,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = status.detail,
                style = MaterialTheme.typography.bodySmall,
                color = DotTextMuted
            )

            if (!actionLabel.isNullOrBlank()) {
                if (primaryAction) {
                    Button(
                        onClick = onAction,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(
                        onClick = onAction,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                        border = BorderStroke(1.dp, DotBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
