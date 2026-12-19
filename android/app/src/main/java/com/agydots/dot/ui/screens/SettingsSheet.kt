package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.AcpEngineInfo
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
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuShell
import com.agydots.dot.ui.theme.RuzuTextHi

private val FALLBACK_ENGINES = listOf(
    AcpEngineInfo("agy", "AGY (Antigravity)", "agy", installed = true, description = "Moteur par défaut"),
    AcpEngineInfo("claude", "Claude Code", "claude", installed = false, description = "Agent Anthropic ACP"),
    AcpEngineInfo("codex", "Codex CLI", "codex", installed = false, description = "Agent OpenAI ACP"),
    AcpEngineInfo("opencode", "OpenCode", "opencode", installed = false, description = "Agent open-source ACP")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    config: HubConfig,
    health: HealthResponse?,
    testStatus: String?,
    engines: List<AcpEngineInfo>,
    activeEngineId: String,
    isSwitchingEngine: Boolean,
    engineStatusMessage: String?,
    onSelectEngine: (String) -> Unit,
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
    val effectiveEngines = remember(engines) { engines.ifEmpty { FALLBACK_ENGINES } }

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
                "Réglages & VM Ruzu",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = RuzuTextHi
            )

            // ---- Multi-ACP Agent Engine Selector ----
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = DotEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Moteur d'agent (ACP)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSwitchingEngine) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = DotEmerald
                        )
                    }
                }
                Text(
                    "Choisis le moteur d'intelligence exécuté sur ta VM. Tes connecteurs, mémoire et Sentinel restent partagés.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    effectiveEngines.forEach { engine ->
                        val isActive = engine.id == activeEngineId
                        val isSelectable = engine.installed || engine.id == "agy"
                        val canTap = !isSwitchingEngine && isSelectable && !isActive
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) DotEmerald else DotBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = canTap) { onSelectEngine(engine.id) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = engine.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelectable || isActive) RuzuTextHi else DotTextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (engine.description.isNotBlank()) {
                                        Text(
                                            text = engine.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DotTextMuted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                when {
                                    isActive -> {
                                        Surface(
                                            color = RuzuPositiveTint,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.5f))
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = DotEmerald,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "Actif",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = DotEmerald
                                                )
                                            }
                                        }
                                    }
                                    isSelectable -> {
                                        Surface(
                                            color = DotSurface,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, DotBorder)
                                        ) {
                                            Text(
                                                if (engine.installed) "Installé" else "Par défaut",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = RuzuTextHi,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    else -> {
                                        Surface(
                                            color = DotSurface,
                                            shape = RoundedCornerShape(999.dp)
                                        ) {
                                            Text(
                                                "Non installé",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DotTextMuted,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!engineStatusMessage.isNullOrBlank()) {
                    Text(
                        text = engineStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DotEmerald
                    )
                }
            }

            HorizontalDivider(color = DotBorder)

            Text(
                "Connexion à ta VM Ruzu",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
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
                Text("Effacer l'historique du fil actif")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
