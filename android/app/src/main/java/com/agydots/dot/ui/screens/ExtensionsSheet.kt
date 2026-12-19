package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.HubApiClient
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuAccent
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectorView
import com.agydots.dot.vault.EmailImapConfigRequest
import com.agydots.dot.vault.EmailPreset
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.RemoteMcpConfigRequest
import com.agydots.dot.vault.RemoteMcpPreset

private val FALLBACK_REMOTE_MCP_PRESETS = listOf(
    RemoteMcpPreset("notion", "Notion", "Pages et bases Notion", "https://mcp.notion.com/mcp", "Jeton d'intégration Notion"),
    RemoteMcpPreset("github", "GitHub", "Issues, PR et dépôts", "https://api.githubcopilot.com/mcp/", "Personal Access Token GitHub"),
    RemoteMcpPreset("linear", "Linear", "Tickets et feuilles de route", "https://mcp.linear.app/mcp", "Clé API Linear"),
    RemoteMcpPreset("slack", "Slack", "Canaux et messages d'équipe", "https://mcp.slack.com/mcp", "Jeton Slack"),
    RemoteMcpPreset("zapier", "Zapier", "Automatisations tierces", "https://mcp.zapier.com/api/mcp/mcp", "Clé MCP Zapier"),
    RemoteMcpPreset("custom", "Personnalisé", "Tout serveur MCP HTTPS", "", "Jeton Bearer optionnel")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsSheet(
    serverUrl: String,
    connectors: List<ConnectorView>,
    emailPresets: List<EmailPreset>,
    remoteMcpPresets: List<RemoteMcpPreset>,
    isBusyConnector: Boolean,
    gpmConfig: GpmExtensionConfig,
    isActivatingGpm: Boolean,
    connectedSites: List<ConnectedSiteRecord>,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onStartGoogleOAuth: (clientId: String?, clientSecret: String?) -> Unit,
    onConfigureEmailImap: (EmailImapConfigRequest) -> Unit,
    onAddRemoteMcp: (RemoteMcpConfigRequest) -> Unit,
    onRefreshRemoteMcp: (id: String) -> Unit,
    onUpdateConnector: (id: String, enabled: Boolean?, autonomy: String?) -> Unit,
    onDisconnectConnector: (id: String) -> Unit,
    onActivateGpm: () -> Unit,
    onToggleGpmAuthorized: (Boolean) -> Unit,
    onDisconnectSite: (domain: String) -> Unit
) {
    val gpmFullyActive = gpmConfig.enabled && gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled
    val googleSignedInOnly = gpmConfig.googleConnected && !gpmFullyActive
    val vmCallbackHint = remember(serverUrl) {
        val clean = serverUrl.trim()
        if (clean.isEmpty()) {
            "https://<ta-vm>/api/connectors/google/callback"
        } else {
            "${HubApiClient.normalizeBaseUrl(clean)}/api/connectors/google/callback"
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = DotPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Connecteurs & Coffres",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DotAmber.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DotAmber,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            val nativeConnectors = remember(connectors) {
                connectors.filter { it.kind != "remote_mcp" }
            }
            val remoteMcpConnectors = remember(connectors) {
                connectors.filter { it.kind == "remote_mcp" }
            }
            val effectiveMcpPresets = remember(remoteMcpPresets) {
                remoteMcpPresets.ifEmpty { FALLBACK_REMOTE_MCP_PRESETS }
            }

            // ---- Native Agent-Agnostic API Connectors ----
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Connecteurs natifs (API)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DotTextMuted
                )
                Text(
                    "Partagés avec tous les agents ACP · jetons chiffrés sur ta VM.",
                    style = MaterialTheme.typography.labelSmall,
                    color = DotTextMuted
                )
            }

            if (nativeConnectors.isEmpty()) {
                Text(
                    "Chargement des connecteurs de ta VM…",
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    nativeConnectors.forEach { connector ->
                        when (connector.id) {
                            "google_workspace" -> GoogleWorkspaceConnectorCard(
                                connector = connector,
                                vmCallbackHint = vmCallbackHint,
                                isBusy = isBusyConnector,
                                onStartOAuth = onStartGoogleOAuth,
                                onToggleEnabled = { onUpdateConnector(connector.id, it, null) },
                                onSelectAutonomy = { onUpdateConnector(connector.id, null, it) },
                                onDisconnect = { onDisconnectConnector(connector.id) }
                            )
                            "email_imap" -> EmailImapConnectorCard(
                                connector = connector,
                                presets = emailPresets,
                                isBusy = isBusyConnector,
                                onConfigure = onConfigureEmailImap,
                                onToggleEnabled = { onUpdateConnector(connector.id, it, null) },
                                onSelectAutonomy = { onUpdateConnector(connector.id, null, it) },
                                onDisconnect = { onDisconnectConnector(connector.id) }
                            )
                            else -> BuiltinConnectorCard(
                                connector = connector,
                                onToggleEnabled = { onUpdateConnector(connector.id, it, null) }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = DotBorder)

            // ---- Remote MCP Connectors Ecosystem ----
            RemoteMcpSection(
                connectors = remoteMcpConnectors,
                presets = effectiveMcpPresets,
                isBusy = isBusyConnector,
                onAddRemoteMcp = onAddRemoteMcp,
                onRefreshRemoteMcp = onRefreshRemoteMcp,
                onToggleEnabled = { id, enabled -> onUpdateConnector(id, enabled, null) },
                onSelectAutonomy = { id, autonomy -> onUpdateConnector(id, null, autonomy) },
                onDisconnect = onDisconnectConnector
            )

            HorizontalDivider(color = DotBorder)

            Text(
                "Gestionnaires de mots de passe",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
            )

            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    when {
                        gpmFullyActive -> DotEmerald.copy(alpha = 0.6f)
                        googleSignedInOnly -> DotAmber.copy(alpha = 0.6f)
                        else -> DotBorder
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Rounded.Key,
                            contentDescription = null,
                            tint = if (gpmFullyActive) DotEmerald else DotPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Google Password Manager",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DotText
                            )
                            val subtitle = when {
                                gpmFullyActive -> "Actif · ${gpmConfig.accountHint ?: "Compte Google"}"
                                googleSignedInOnly && gpmConfig.passwordsSyncEnabled ->
                                    "Compte Google connecté (${gpmConfig.accountHint ?: ""}) · en pause"
                                googleSignedInOnly ->
                                    "Compte Google connecté (${gpmConfig.accountHint ?: ""}) · synchro à activer"
                                else ->
                                    "Non activé · connexion Google + autorisation requise"
                            }
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    gpmFullyActive -> DotEmerald
                                    googleSignedInOnly -> DotAmber
                                    else -> DotTextMuted
                                }
                            )
                        }
                        if (gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled) {
                            Switch(
                                checked = gpmConfig.enabled,
                                onCheckedChange = onToggleGpmAuthorized,
                                colors = ruzuSwitchColors()
                            )
                        }
                    }

                    if (!gpmFullyActive && !(gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled)) {
                        Text(
                            if (googleSignedInOnly) {
                                "Ton compte Google est déjà connecté. Appuie ci-dessous pour activer la synchronisation et autoriser Ruzu."
                            } else {
                                "Permet à Ruzu de remplir tes mots de passe automatiquement, sans jamais les voir."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted
                        )
                        Button(
                            onClick = onActivateGpm,
                            enabled = !isActivatingGpm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurface,
                                disabledContentColor = DotTextMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isActivatingGpm) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = RuzuOnInk
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                "Activer Google Password Manager",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = DotBorder)

            Text(
                "Sites connectés (Navigateur)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
            )

            if (connectedSites.isEmpty()) {
                Text(
                    "Aucun site connecté pour le moment. Demande simplement à Ruzu de se connecter dans le fil.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    connectedSites.forEach { site ->
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = DotEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    site.domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(onClick = { onDisconnectSite(site.domain) }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Déconnecter",
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun GoogleWorkspaceConnectorCard(
    connector: ConnectorView,
    vmCallbackHint: String,
    isBusy: Boolean,
    onStartOAuth: (clientId: String?, clientSecret: String?) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectAutonomy: (String) -> Unit,
    onDisconnect: () -> Unit
) {
    var showByoFields by rememberSaveable { mutableStateOf(false) }
    var byoClientId by rememberSaveable { mutableStateOf("") }
    var byoClientSecret by remember { mutableStateOf("") }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (connector.connected && connector.enabled) DotEmerald.copy(alpha = 0.55f) else DotBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Rounded.Cloud,
                    contentDescription = null,
                    tint = if (connector.connected && connector.enabled) DotEmerald else DotPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        connector.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DotText
                    )
                    val modeTag = if (connector.authMode == "byo") "Client ID souverain" else "Relais auth.ruzu.me"
                    Text(
                        if (connector.connected) {
                            "${connector.accountLabel ?: "Connecté"} · $modeTag"
                        } else {
                            "Gmail, Agenda, Drive, Docs & Sheets"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (connector.connected) DotEmerald else DotTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (connector.connected) {
                    Switch(
                        checked = connector.enabled,
                        onCheckedChange = onToggleEnabled,
                        colors = ruzuSwitchColors()
                    )
                }
            }

            CapabilityChipsRow(connector.capabilities)

            if (connector.connected) {
                AutonomySelectorRow(
                    selected = connector.autonomy,
                    onSelect = onSelectAutonomy
                )
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onDisconnect, enabled = !isBusy) {
                        Text("Déconnecter", color = RuzuAccent, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                Button(
                    onClick = { onStartOAuth(null, null) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuzuTextHi,
                        contentColor = RuzuOnInk,
                        disabledContainerColor = DotSurface,
                        disabledContentColor = DotTextMuted
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = RuzuOnInk
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Connecter Google Workspace", fontWeight = FontWeight.SemiBold)
                }

                TextButton(
                    onClick = { showByoFields = !showByoFields },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Utiliser mon propre Client ID Google (souverain)",
                        style = MaterialTheme.typography.labelMedium,
                        color = DotTextMuted
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (showByoFields) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (showByoFields) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "URI de redirection à ajouter dans Google Cloud Console :",
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                        Surface(
                            color = DotSurface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                vmCallbackHint,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = DotEmerald,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        OutlinedTextField(
                            value = byoClientId,
                            onValueChange = { byoClientId = it },
                            label = { Text("Client ID Google") },
                            placeholder = { Text("123456-xxx.apps.googleusercontent.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = byoClientSecret,
                            onValueChange = { byoClientSecret = it },
                            label = { Text("Client Secret (optionnel)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { onStartOAuth(byoClientId.trim(), byoClientSecret.trim().ifEmpty { null }) },
                            enabled = !isBusy && byoClientId.trim().isNotEmpty(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = RuzuTextHi,
                                disabledContentColor = DotTextMuted
                            ),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Connecter avec mon Client ID", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmailImapConnectorCard(
    connector: ConnectorView,
    presets: List<EmailPreset>,
    isBusy: Boolean,
    onConfigure: (EmailImapConfigRequest) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectAutonomy: (String) -> Unit,
    onDisconnect: () -> Unit
) {
    var showForm by rememberSaveable { mutableStateOf(false) }
    var selectedPresetId by rememberSaveable { mutableStateOf(presets.firstOrNull()?.id ?: "gmail") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var customImapHost by rememberSaveable { mutableStateOf("") }
    var customImapPort by rememberSaveable { mutableStateOf("993") }
    var customSmtpHost by rememberSaveable { mutableStateOf("") }
    var customSmtpPort by rememberSaveable { mutableStateOf("465") }

    val effectivePresets = remember(presets) {
        presets.ifEmpty {
            listOf(
                EmailPreset("gmail", "Gmail", "imap.gmail.com", 993, true, "smtp.gmail.com", 465, true),
                EmailPreset("icloud", "iCloud", "imap.mail.me.com", 993, true, "smtp.mail.me.com", 587, false),
                EmailPreset("outlook", "Outlook", "outlook.office365.com", 993, true, "smtp.office365.com", 587, false),
                EmailPreset("ovh", "OVH Mail", "ssl0.ovh.net", 993, true, "ssl0.ovh.net", 465, true),
                EmailPreset("fastmail", "Fastmail", "imap.fastmail.com", 993, true, "smtp.fastmail.com", 465, true)
            )
        }
    }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (connector.connected && connector.enabled) DotEmerald.copy(alpha = 0.55f) else DotBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Rounded.Email,
                    contentDescription = null,
                    tint = if (connector.connected && connector.enabled) DotEmerald else DotPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        connector.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DotText
                    )
                    Text(
                        if (connector.connected) {
                            connector.accountLabel ?: "Boîte connectée"
                        } else {
                            "Gmail, iCloud, Outlook, OVH, Fastmail · zéro limite OAuth"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (connector.connected) DotEmerald else DotTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (connector.connected) {
                    Switch(
                        checked = connector.enabled,
                        onCheckedChange = onToggleEnabled,
                        colors = ruzuSwitchColors()
                    )
                }
            }

            if (connector.connected) {
                AutonomySelectorRow(
                    selected = connector.autonomy,
                    onSelect = onSelectAutonomy
                )
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onDisconnect, enabled = !isBusy) {
                        Text("Déconnecter", color = RuzuAccent, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { showForm = !showForm },
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = RuzuTextHi,
                        disabledContentColor = DotTextMuted
                    ),
                    border = BorderStroke(1.dp, DotBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (showForm) "Masquer la configuration" else "Connecter une boîte email",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (showForm) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            effectivePresets.forEach { preset ->
                                val active = selectedPresetId == preset.id
                                Surface(
                                    color = if (active) RuzuPositiveTint else DotSurface,
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, if (active) DotEmerald else DotBorder),
                                    modifier = Modifier.clickable { selectedPresetId = preset.id }
                                ) {
                                    Text(
                                        preset.label.substringBefore(" ("),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) DotEmerald else DotTextMuted,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            val customActive = selectedPresetId == "custom"
                            Surface(
                                color = if (customActive) RuzuPositiveTint else DotSurface,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, if (customActive) DotEmerald else DotBorder),
                                modifier = Modifier.clickable { selectedPresetId = "custom" }
                            ) {
                                Text(
                                    "Autre",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (customActive) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (customActive) DotEmerald else DotTextMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (selectedPresetId == "gmail" || selectedPresetId == "icloud") {
                            Text(
                                "Utilise un mot de passe d'application dédié (chiffré en AES-256-GCM sur ta VM uniquement).",
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Adresse email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Mot de passe / App password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (selectedPresetId == "custom") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = customImapHost,
                                    onValueChange = { customImapHost = it },
                                    label = { Text("Serveur IMAP") },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = customImapPort,
                                    onValueChange = { customImapPort = it.filter(Char::isDigit).take(5) },
                                    label = { Text("Port") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = customSmtpHost,
                                    onValueChange = { customSmtpHost = it },
                                    label = { Text("Serveur SMTP") },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = customSmtpPort,
                                    onValueChange = { customSmtpPort = it.filter(Char::isDigit).take(5) },
                                    label = { Text("Port") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        val canSubmit = !isBusy &&
                            email.trim().contains("@") &&
                            password.isNotEmpty() &&
                            (selectedPresetId != "custom" || (customImapHost.isNotBlank() && customSmtpHost.isNotBlank()))

                        Button(
                            onClick = {
                                onConfigure(
                                    EmailImapConfigRequest(
                                        preset = selectedPresetId.takeIf { it != "custom" },
                                        email = email.trim(),
                                        password = password,
                                        imapHost = customImapHost.trim().takeIf { selectedPresetId == "custom" && it.isNotEmpty() },
                                        imapPort = customImapPort.toIntOrNull().takeIf { selectedPresetId == "custom" },
                                        smtpHost = customSmtpHost.trim().takeIf { selectedPresetId == "custom" && it.isNotEmpty() },
                                        smtpPort = customSmtpPort.toIntOrNull().takeIf { selectedPresetId == "custom" }
                                    )
                                )
                            },
                            enabled = canSubmit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurface,
                                disabledContentColor = DotTextMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = RuzuOnInk
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Vérifier & Connecter", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuiltinConnectorCard(
    connector: ConnectorView,
    onToggleEnabled: (Boolean) -> Unit
) {
    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (connector.enabled) DotEmerald.copy(alpha = 0.45f) else DotBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Icon(
                Icons.Rounded.Bolt,
                contentDescription = null,
                tint = if (connector.enabled) DotEmerald else DotTextMuted,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    connector.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DotText
                )
                Text(
                    connector.accountLabel ?: connector.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connector.enabled) DotEmerald else DotTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = connector.enabled,
                onCheckedChange = onToggleEnabled,
                colors = ruzuSwitchColors()
            )
        }
    }
}

@Composable
private fun ruzuSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = RuzuOnInk,
    checkedTrackColor = DotEmerald,
    checkedBorderColor = DotEmerald,
    uncheckedThumbColor = DotTextMuted,
    uncheckedTrackColor = DotSurface,
    uncheckedBorderColor = DotBorder
)

@Composable
private fun CapabilityChipsRow(capabilities: List<String>) {
    if (capabilities.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        capabilities.forEach { cap ->
            Surface(
                color = DotSurface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, DotBorder)
            ) {
                Text(
                    cap,
                    style = MaterialTheme.typography.labelSmall,
                    color = DotTextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun RemoteMcpSection(
    connectors: List<ConnectorView>,
    presets: List<RemoteMcpPreset>,
    isBusy: Boolean,
    onAddRemoteMcp: (RemoteMcpConfigRequest) -> Unit,
    onRefreshRemoteMcp: (id: String) -> Unit,
    onToggleEnabled: (id: String, enabled: Boolean) -> Unit,
    onSelectAutonomy: (id: String, autonomy: String) -> Unit,
    onDisconnect: (id: String) -> Unit
) {
    var showAddForm by rememberSaveable { mutableStateOf(false) }
    var selectedPresetId by rememberSaveable { mutableStateOf(presets.firstOrNull()?.id ?: "notion") }
    var serverName by rememberSaveable { mutableStateOf(presets.firstOrNull()?.name ?: "Notion") }
    var serverUrl by rememberSaveable { mutableStateOf(presets.firstOrNull()?.defaultUrl ?: "https://mcp.notion.com/mcp") }
    var authToken by remember { mutableStateOf("") }
    var autonomy by rememberSaveable { mutableStateOf("ask_before_write") }

    val selectedPreset = remember(presets, selectedPresetId) {
        presets.firstOrNull { it.id == selectedPresetId }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Serveurs MCP distants (Notion, GitHub, Linear…)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
            )
            Text(
                "Outils distants HTTPS chiffrés sur ta VM et protégés par Sentinel.",
                style = MaterialTheme.typography.labelSmall,
                color = DotTextMuted
            )
        }

        if (connectors.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                connectors.forEach { connector ->
                    val toolCount = if (connector.toolsCount > 0) connector.toolsCount else connector.capabilities.size
                    Surface(
                        color = DotSurfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            1.dp,
                            if (connector.connected && connector.enabled) DotEmerald.copy(alpha = 0.55f) else DotBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = if (connector.enabled) DotEmerald else DotPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            connector.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DotText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            color = RuzuPositiveTint,
                                            shape = RoundedCornerShape(999.dp)
                                        ) {
                                            Text(
                                                "$toolCount outils",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = DotEmerald,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        connector.remoteUrl ?: connector.accountLabel ?: "Serveur MCP HTTPS",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DotTextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = connector.enabled,
                                    onCheckedChange = { onToggleEnabled(connector.id, it) },
                                    colors = ruzuSwitchColors()
                                )
                            }

                            CapabilityChipsRow(connector.capabilities.take(8))

                            AutonomySelectorRow(
                                selected = connector.autonomy,
                                onSelect = { onSelectAutonomy(connector.id, it) }
                            )

                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TextButton(
                                    onClick = { onRefreshRemoteMcp(connector.id) },
                                    enabled = !isBusy
                                ) {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = DotEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Actualiser outils",
                                        color = DotEmerald,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                TextButton(
                                    onClick = { onDisconnect(connector.id) },
                                    enabled = !isBusy
                                ) {
                                    Text(
                                        "Déconnecter",
                                        color = RuzuAccent,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { showAddForm = !showAddForm },
            enabled = !isBusy,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = RuzuTextHi,
                disabledContentColor = DotTextMuted
            ),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                if (showAddForm) Icons.Rounded.ExpandLess else Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (showAddForm) "Masquer le formulaire MCP" else "Connecter un serveur MCP",
                fontWeight = FontWeight.SemiBold
            )
        }

        AnimatedVisibility(visible = showAddForm) {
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        presets.forEach { preset ->
                            val active = selectedPresetId == preset.id
                            Surface(
                                color = if (active) RuzuPositiveTint else DotSurface,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, if (active) DotEmerald else DotBorder),
                                modifier = Modifier.clickable {
                                    selectedPresetId = preset.id
                                    serverName = if (preset.id == "custom") "" else preset.name
                                    serverUrl = preset.defaultUrl
                                }
                            ) {
                                Text(
                                    preset.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) DotEmerald else DotTextMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    if (!selectedPreset?.description.isNullOrBlank()) {
                        Text(
                            selectedPreset!!.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                    }

                    OutlinedTextField(
                        value = serverName,
                        onValueChange = { serverName = it },
                        label = { Text("Nom du serveur (ex: Notion)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("URL HTTPS du serveur MCP") },
                        placeholder = { Text("https://mcp.notion.com/mcp", color = DotTextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = authToken,
                        onValueChange = { authToken = it },
                        label = {
                            Text(
                                selectedPreset?.authHint?.takeIf { it.isNotBlank() }
                                    ?: "Jeton Bearer (optionnel)"
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    AutonomySelectorRow(
                        selected = autonomy,
                        onSelect = { autonomy = it }
                    )

                    val canSubmit = !isBusy &&
                        serverName.trim().isNotEmpty() &&
                        serverUrl.trim().startsWith("https://", ignoreCase = true)

                    Button(
                        onClick = {
                            if (canSubmit) {
                                onAddRemoteMcp(
                                    RemoteMcpConfigRequest(
                                        name = serverName.trim(),
                                        url = serverUrl.trim(),
                                        authToken = authToken.trim().ifEmpty { null },
                                        autonomy = autonomy
                                    )
                                )
                                authToken = ""
                                showAddForm = false
                            }
                        },
                        enabled = canSubmit,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurface,
                            disabledContentColor = DotTextMuted
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = RuzuOnInk
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Connecter le serveur MCP", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutonomySelectorRow(
    selected: String,
    onSelect: (String) -> Unit
) {
    val modes = listOf(
        "readonly" to "Lecture seule",
        "ask_before_write" to "Valider envoi",
        "autonomous" to "Autonome"
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Niveau d'autonomie Sentinel",
            style = MaterialTheme.typography.labelSmall,
            color = DotTextMuted
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            modes.forEach { (id, label) ->
                val isSelected = selected == id
                Surface(
                    color = if (isSelected) RuzuPositiveTint else DotSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isSelected) DotEmerald else DotBorder),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(id) }
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) DotEmerald else DotTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}
