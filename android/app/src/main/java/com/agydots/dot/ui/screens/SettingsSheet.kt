package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.HealthResponse
import com.agydots.dot.data.HubConfig
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuShell
import com.agydots.dot.ui.theme.RuzuTextHi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    config: HubConfig,
    health: HealthResponse?,
    testStatus: String?,
    onDismiss: () -> Unit,
    onTest: (serverUrl: String, authToken: String) -> Unit,
    onSave: (serverUrl: String, authToken: String) -> Unit,
    onScanQr: () -> Unit = {},
    onResetThread: () -> Unit,
    onSwitchVm: () -> Unit = {},
    onOpenChromeSync: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var serverUrl by remember(config.serverUrl) { mutableStateOf(config.serverUrl) }
    var authToken by remember(config.authToken) { mutableStateOf(config.authToken) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Connexion à ta VM Ruzu",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = RuzuTextHi
            )

            Button(
                onClick = onScanQr,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RuzuTextHi,
                    contentColor = RuzuShell
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Scanner un QR code d'appairage", fontWeight = FontWeight.SemiBold)
            }

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("URL HTTPS de ta VM") },
                placeholder = { Text("https://203-0-113-42.sslip.io", color = DotTextMuted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = authToken,
                onValueChange = { authToken = it },
                label = { Text("Jeton d'accès (optionnel sur Tailscale)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (health != null) {
                val pushActive = health.push.fcmConfigured || health.push.apnsConfigured
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DotBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            if (pushActive) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = if (pushActive) DotEmerald else DotTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (pushActive) {
                                "Notifications push temps réel actives"
                            } else {
                                "Notifications push : actives dès que l'app est ouverte"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pushActive) DotEmerald else DotTextMuted
                        )
                    }
                }
            }

            if (!testStatus.isNullOrBlank()) {
                val color = if (testStatus.startsWith("Connexion réussie")) DotEmerald else DotTextMuted
                Text(testStatus, style = MaterialTheme.typography.bodySmall, color = color)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { onTest(serverUrl, authToken) },
                    enabled = serverUrl.isNotBlank(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                    border = BorderStroke(1.dp, DotBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Tester")
                }
                Button(
                    onClick = { onSave(serverUrl, authToken) },
                    enabled = serverUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuzuTextHi,
                        contentColor = RuzuShell,
                        disabledContainerColor = DotSurfaceVariant,
                        disabledContentColor = DotTextMuted
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Enregistrer", fontWeight = FontWeight.SemiBold)
                }
            }

            OutlinedButton(
                onClick = onOpenChromeSync,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Synchronisation Chrome (avancé)")
            }

            OutlinedButton(
                onClick = onSwitchVm,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Changer de VM (écran d'accueil)")
            }

            OutlinedButton(
                onClick = onResetThread,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DotError),
                border = BorderStroke(1.dp, DotError.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Nouveau fil (effacer l'historique)")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
