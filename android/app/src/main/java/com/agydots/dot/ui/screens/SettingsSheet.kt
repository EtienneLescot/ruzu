package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.agydots.dot.ui.theme.RuzuJadeOnBadge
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
    var serverUrl by remember(config.serverUrl) { mutableStateOf(config.serverUrl) }
    var authToken by remember(config.authToken) { mutableStateOf(config.authToken) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DotSurface,
        contentColor = DotText
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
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
                label = { Text("URL HTTPS de ta VM (sslip.io, Tailscale ou domaine)") },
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
                Text(
                    "Push natif : APNs=${health.push.apnsConfigured}, FCM=${health.push.fcmConfigured}",
                    style = MaterialTheme.typography.labelSmall,
                    color = DotTextMuted
                )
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
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                    border = BorderStroke(1.dp, DotBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Tester")
                }
                Button(
                    onClick = { onSave(serverUrl, authToken) },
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
