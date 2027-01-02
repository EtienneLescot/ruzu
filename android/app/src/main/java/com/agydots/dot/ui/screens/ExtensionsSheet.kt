package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agydots.dot.data.HubApiClient
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuMorphingLoader
import com.agydots.dot.ui.components.RuzuSheetDragHandle
import com.agydots.dot.ui.components.RuzuSheetShape
import com.agydots.dot.ui.components.RuzuTonalIconBadge
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.currentUiLocale
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccent
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.ruzuPressScale
import com.agydots.dot.ui.tr
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectorView
import com.agydots.dot.vault.EmailImapConfigRequest
import com.agydots.dot.vault.EmailPreset
import com.agydots.dot.vault.GatewayOverviewResponse
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.RemoteMcpConfigRequest
import com.agydots.dot.vault.RemoteMcpPreset

private fun fallbackRemoteMcpPresets(locale: java.util.Locale): List<RemoteMcpPreset> = listOf(
    RemoteMcpPreset(
        "notion",
        "Notion",
        L10n.tr("Pages et bases Notion", "Notion pages and databases", locale),
        "https://mcp.notion.com/mcp",
        L10n.tr("OAuth 1-clic ou jeton Notion", "1-tap OAuth or Notion token", locale),
        supportsOAuth = true
    ),
    RemoteMcpPreset(
        "linear",
        "Linear",
        L10n.tr("Tickets et feuilles de route", "Issues and roadmaps", locale),
        "https://mcp.linear.app/mcp",
        L10n.tr("OAuth 1-clic ou clé API Linear", "1-tap OAuth or Linear API key", locale),
        supportsOAuth = true
    ),
    RemoteMcpPreset(
        "figma",
        "Figma",
        L10n.tr("Maquettes et design systems", "Designs and design systems", locale),
        "https://mcp.figma.com/mcp",
        L10n.tr("OAuth 1-clic Figma", "1-tap Figma OAuth", locale),
        supportsOAuth = true
    ),
    RemoteMcpPreset(
        "github",
        "GitHub",
        L10n.tr("Issues, PR et dépôts", "Issues, PRs, and repositories", locale),
        "https://api.githubcopilot.com/mcp/",
        L10n.tr("OAuth GitHub ou jeton", "GitHub OAuth or token", locale),
        supportsOAuth = true
    ),
    RemoteMcpPreset(
        "slack",
        "Slack",
        L10n.tr("Canaux et messages d'équipe", "Team channels and messages", locale),
        "https://mcp.slack.com/mcp",
        L10n.tr("OAuth 1-clic ou jeton Slack", "1-tap OAuth or Slack token", locale),
        supportsOAuth = true
    ),
    RemoteMcpPreset(
        "zapier",
        "Zapier",
        L10n.tr("Automatisations tierces", "Third-party automations", locale),
        "https://mcp.zapier.com/api/mcp/mcp",
        L10n.tr("Clé MCP Zapier", "Zapier MCP key", locale),
        supportsOAuth = false
    ),
    RemoteMcpPreset(
        "custom",
        L10n.tr("Personnalisé", "Custom", locale),
        L10n.tr("Tout serveur d'outils HTTPS", "Any HTTPS tool server", locale),
        "",
        L10n.tr("OAuth 2.1 ou jeton Bearer", "OAuth 2.1 or Bearer token", locale),
        supportsOAuth = true
    )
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
    onStartMcpOAuth: (preset: String?, name: String?, url: String?, autonomy: String) -> Unit = { _, _, _, _ -> },
    onRefreshRemoteMcp: (id: String) -> Unit,
    onUpdateConnector: (id: String, enabled: Boolean?, autonomy: String?) -> Unit,
    onDisconnectConnector: (id: String) -> Unit,
    onActivateGpm: () -> Unit,
    onToggleGpmAuthorized: (Boolean) -> Unit,
    onDisconnectSite: (domain: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.Shield,
                    tint = DotEmerald,
                    containerColor = RuzuPositiveTint,
                    borderColor = DotEmerald.copy(alpha = 0.3f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("Comptes", "Accounts"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            ConnectorsAndVaultContent(
                serverUrl = serverUrl,
                connectors = connectors,
                emailPresets = emailPresets,
                remoteMcpPresets = remoteMcpPresets,
                isBusyConnector = isBusyConnector,
                gpmConfig = gpmConfig,
                isActivatingGpm = isActivatingGpm,
                connectedSites = connectedSites,
                statusMessage = statusMessage,
                onStartGoogleOAuth = onStartGoogleOAuth,
                onConfigureEmailImap = onConfigureEmailImap,
                onAddRemoteMcp = onAddRemoteMcp,
                onStartMcpOAuth = onStartMcpOAuth,
                onRefreshRemoteMcp = onRefreshRemoteMcp,
                onUpdateConnector = onUpdateConnector,
                onDisconnectConnector = onDisconnectConnector,
                onActivateGpm = onActivateGpm,
                onToggleGpmAuthorized = onToggleGpmAuthorized,
                onDisconnectSite = onDisconnectSite
            )

            Spacer(Modifier.height(14.dp))
        }
    }
}

/**
 * Tab 1 — `SafePass`:
 * 1. SafePass · Vault (Google Password Manager, zero-cloud biometric activation)
 * 2. Single compact `Connected sites (N) ›` row opening the dedicated [ConnectedSitesDialog]
 */
@Composable
fun SafePassTabContent(
    gpmConfig: GpmExtensionConfig,
    isActivatingGpm: Boolean,
    connectedSites: List<ConnectedSiteRecord>,
    statusMessage: String?,
    onActivateGpm: () -> Unit,
    onToggleGpmAuthorized: (Boolean) -> Unit,
    onDisconnectSite: (domain: String) -> Unit
) {
    val haptics = rememberRuzuHaptics()
    val gpmFullyActive = gpmConfig.enabled && gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled
    val googleSignedInOnly = gpmConfig.googleConnected && !gpmFullyActive
    var showConnectedSitesModal by remember { mutableStateOf(false) }
    val sitesInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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

        // 1. SafePass · Vault (Google Password Manager)
        Text(
            tr("SafePass · Coffre-fort", "SafePass · Vault"),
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
                        val googleAccountFallback = tr("Compte Google", "Google account")
                        val subtitle = when {
                            gpmFullyActive -> tr(
                                "Actif · ${gpmConfig.accountHint ?: googleAccountFallback}",
                                "Active · ${gpmConfig.accountHint ?: googleAccountFallback}"
                            )
                            googleSignedInOnly && gpmConfig.passwordsSyncEnabled -> tr(
                                "Compte Google connecté (${gpmConfig.accountHint ?: ""}) · en pause",
                                "Google account connected (${gpmConfig.accountHint ?: ""}) · paused"
                            )
                            googleSignedInOnly -> tr(
                                "Compte Google connecté (${gpmConfig.accountHint ?: ""}) · synchro à activer",
                                "Google account connected (${gpmConfig.accountHint ?: ""}) · enable sync"
                            )
                            else -> tr(
                                "Non activé · connexion Google requise",
                                "Not enabled · Google sign-in required"
                            )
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
                            tr(
                                "Ton compte Google est connecté. Active la synchronisation pour autoriser Ruzu.",
                                "Your Google account is signed in. Turn on sync to authorize Ruzu."
                            )
                        } else {
                            tr(
                                "Remplissage sécurisé des mots de passe, sans jamais les exposer à l'IA.",
                                "Secure password autofill, without ever exposing credentials to the AI."
                            )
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
                            RuzuInlineSpinner(size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            tr("Activer Google Password Manager", "Enable Google Password Manager"),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 2. Single Compact Connected Sites Entry Row -> Dedicated Modal
        Surface(
            onClick = {
                haptics.tick()
                showConnectedSitesModal = true
            },
            interactionSource = sitesInteraction,
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier
                .fillMaxWidth()
                .ruzuPressScale(sitesInteraction, pressedScale = 0.98f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                Icon(
                    Icons.Rounded.Language,
                    contentDescription = null,
                    tint = if (connectedSites.isNotEmpty()) DotEmerald else DotTextMuted,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = tr("Sites connectés", "Connected sites"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (connectedSites.isNotEmpty()) RuzuPositiveTint else DotSurface,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${connectedSites.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (connectedSites.isNotEmpty()) DotEmerald else DotTextMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = DotTextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(6.dp))
    }

    if (showConnectedSitesModal) {
        ConnectedSitesDialog(
            sites = connectedSites,
            onDisconnectSite = onDisconnectSite,
            onDismiss = { showConnectedSitesModal = false }
        )
    }
}

/**
 * Tab 2 — `Plugins`:
 * 1. Connected services (Google Workspace, Email…)
 * 2. Collapsed-by-default `Avancé · MCP (N)` accordion holding Remote MCP servers & add form
 */
@Composable
fun PluginsTabContent(
    serverUrl: String,
    connectors: List<ConnectorView>,
    emailPresets: List<EmailPreset>,
    remoteMcpPresets: List<RemoteMcpPreset>,
    isBusyConnector: Boolean,
    statusMessage: String?,
    onStartGoogleOAuth: (clientId: String?, clientSecret: String?) -> Unit,
    onConfigureEmailImap: (EmailImapConfigRequest) -> Unit,
    onAddRemoteMcp: (RemoteMcpConfigRequest) -> Unit,
    onStartMcpOAuth: (preset: String?, name: String?, url: String?, autonomy: String) -> Unit = { _, _, _, _ -> },
    onRefreshRemoteMcp: (id: String) -> Unit,
    onUpdateConnector: (id: String, enabled: Boolean?, autonomy: String?) -> Unit,
    onDisconnectConnector: (id: String) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val uiLocale = currentUiLocale()
    val vmCallbackHint = remember(serverUrl, uiLocale) {
        val clean = serverUrl.trim()
        if (clean.isEmpty()) {
            L10n.tr(
                "https://<ton-serveur>/api/connectors/google/callback",
                "https://<your-server>/api/connectors/google/callback",
                uiLocale
            )
        } else {
            "${HubApiClient.normalizeBaseUrl(clean)}/api/connectors/google/callback"
        }
    }

    var mcpAdvancedExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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
        val effectiveMcpPresets = remember(remoteMcpPresets, uiLocale) {
            remoteMcpPresets.ifEmpty { fallbackRemoteMcpPresets(uiLocale) }
        }

        // 1. Connected Services (Google Workspace, Email…)
        Text(
            tr("Services connectés", "Connected services"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = DotTextMuted
        )

        if (nativeConnectors.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                RuzuMorphingLoader(size = 18.dp, color = DotEmerald)
                Text(
                    tr("Chargement des services…", "Loading services…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )
            }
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

        // 2. Collapsed-by-default Advanced Accordion: Remote MCP Servers
        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.tick()
                            mcpAdvancedExpanded = !mcpAdvancedExpanded
                        }
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                ) {
                    Text(
                        text = if (remoteMcpConnectors.isNotEmpty()) {
                            tr(
                                "Avancé · MCP (${remoteMcpConnectors.size})",
                                "Advanced · MCP (${remoteMcpConnectors.size})"
                            )
                        } else {
                            tr("Avancé · Serveurs MCP", "Advanced · MCP servers")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = DotTextMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (mcpAdvancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                AnimatedVisibility(
                    visible = mcpAdvancedExpanded,
                    enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) +
                        fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                    exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) +
                        fadeOut(RuzuMotion.effectsFast(reduceMotion))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = DotBorder)
                        RemoteMcpSection(
                            connectors = remoteMcpConnectors,
                            presets = effectiveMcpPresets,
                            isBusy = isBusyConnector,
                            onAddRemoteMcp = onAddRemoteMcp,
                            onStartMcpOAuth = onStartMcpOAuth,
                            onRefreshRemoteMcp = onRefreshRemoteMcp,
                            onToggleEnabled = { id, enabled -> onUpdateConnector(id, enabled, null) },
                            onSelectAutonomy = { id, autonomy -> onUpdateConnector(id, null, autonomy) },
                            onDisconnect = onDisconnectConnector
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

/**
 * Combined wrapper used by standalone [ExtensionsSheet] fallback.
 */
@Composable
fun ConnectorsAndVaultContent(
    serverUrl: String,
    connectors: List<ConnectorView>,
    emailPresets: List<EmailPreset>,
    remoteMcpPresets: List<RemoteMcpPreset>,
    isBusyConnector: Boolean,
    gpmConfig: GpmExtensionConfig,
    isActivatingGpm: Boolean,
    connectedSites: List<ConnectedSiteRecord>,
    statusMessage: String?,
    onStartGoogleOAuth: (clientId: String?, clientSecret: String?) -> Unit,
    onConfigureEmailImap: (EmailImapConfigRequest) -> Unit,
    onAddRemoteMcp: (RemoteMcpConfigRequest) -> Unit,
    onStartMcpOAuth: (preset: String?, name: String?, url: String?, autonomy: String) -> Unit = { _, _, _, _ -> },
    onRefreshRemoteMcp: (id: String) -> Unit,
    onUpdateConnector: (id: String, enabled: Boolean?, autonomy: String?) -> Unit,
    onDisconnectConnector: (id: String) -> Unit,
    onActivateGpm: () -> Unit,
    onToggleGpmAuthorized: (Boolean) -> Unit,
    onDisconnectSite: (domain: String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SafePassTabContent(
            gpmConfig = gpmConfig,
            isActivatingGpm = isActivatingGpm,
            connectedSites = connectedSites,
            statusMessage = statusMessage,
            onActivateGpm = onActivateGpm,
            onToggleGpmAuthorized = onToggleGpmAuthorized,
            onDisconnectSite = onDisconnectSite
        )
        HorizontalDivider(color = DotBorder)
        PluginsTabContent(
            serverUrl = serverUrl,
            connectors = connectors,
            emailPresets = emailPresets,
            remoteMcpPresets = remoteMcpPresets,
            isBusyConnector = isBusyConnector,
            statusMessage = null,
            onStartGoogleOAuth = onStartGoogleOAuth,
            onConfigureEmailImap = onConfigureEmailImap,
            onAddRemoteMcp = onAddRemoteMcp,
            onStartMcpOAuth = onStartMcpOAuth,
            onRefreshRemoteMcp = onRefreshRemoteMcp,
            onUpdateConnector = onUpdateConnector,
            onDisconnectConnector = onDisconnectConnector
        )
    }
}

@Composable
private fun ConnectedSitesDialog(
    sites: List<ConnectedSiteRecord>,
    onDisconnectSite: (domain: String) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = rememberRuzuHaptics()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        KeepDarkSystemBars()
        Surface(
            color = DotSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RuzuTonalIconBadge(
                        icon = Icons.Rounded.Language,
                        tint = DotEmerald,
                        containerColor = RuzuPositiveTint,
                        borderColor = DotEmerald.copy(alpha = 0.35f),
                        size = 36.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Sites connectés", "Connected sites"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            text = tr(
                                "${sites.size} session${if (sites.size > 1) "s" else ""} navigateur active${if (sites.size > 1) "s" else ""}",
                                "${sites.size} active browser session${if (sites.size == 1) "" else "s"}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = tr("Fermer", "Close"),
                            tint = DotTextMuted
                        )
                    }
                }

                if (sites.isEmpty()) {
                    Surface(
                        color = DotSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DotBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                "Aucun site connecté pour le moment. Demande simplement à Ruzu de se connecter à un site dans le chat.",
                                "No connected sites yet. Simply ask Ruzu in chat to sign in to a website."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sites.forEach { site ->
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
                                        color = RuzuTextHi,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = {
                                            haptics.reject()
                                            onDisconnectSite(site.domain)
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = tr("Déconnecter", "Disconnect"),
                                            tint = DotTextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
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
                    val modeTag = if (connector.authMode == "byo") {
                        tr("Client ID personnel", "Personal Client ID")
                    } else {
                        tr("Relais auth.ruzu.me", "auth.ruzu.me relay")
                    }
                    Text(
                        if (connector.connected) {
                            "${connector.accountLabel ?: tr("Connecté", "Connected")} · $modeTag"
                        } else {
                            tr("Gmail, Agenda, Drive, Docs & Sheets", "Gmail, Calendar, Drive, Docs & Sheets")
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
                        Text(tr("Déconnecter", "Disconnect"), color = RuzuAccent, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                Button(
                    onClick = {
                        haptics.confirm()
                        onStartOAuth(null, null)
                    },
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
                        RuzuInlineSpinner(size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(tr("Connecter Google Workspace", "Connect Google Workspace"), fontWeight = FontWeight.SemiBold)
                }

                TextButton(
                    onClick = {
                        haptics.tick()
                        showByoFields = !showByoFields
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        tr("Utiliser mon propre Client ID Google (avancé)", "Use my own Google Client ID (advanced)"),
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

                AnimatedVisibility(
                    visible = showByoFields,
                    enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                    exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            tr(
                                "URI de redirection à ajouter dans Google Cloud Console :",
                                "Redirect URI to add in Google Cloud Console:"
                            ),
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
                            label = { Text(tr("Client ID Google", "Google Client ID")) },
                            placeholder = { Text("123456-xxx.apps.googleusercontent.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = byoClientSecret,
                            onValueChange = { byoClientSecret = it },
                            label = { Text(tr("Client Secret (optionnel)", "Client Secret (optional)")) },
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
                            Text(tr("Connecter avec mon Client ID", "Connect with my Client ID"), fontWeight = FontWeight.SemiBold)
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
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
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
                            connector.accountLabel ?: tr("Boîte connectée", "Mailbox connected")
                        } else {
                            tr(
                                "Gmail, iCloud, Outlook, OVH, Fastmail · accès direct IMAP/SMTP",
                                "Gmail, iCloud, Outlook, OVH, Fastmail · direct IMAP/SMTP access"
                            )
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
                        Text(tr("Déconnecter", "Disconnect"), color = RuzuAccent, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        haptics.tick()
                        showForm = !showForm
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = RuzuTextHi,
                        disabledContentColor = DotTextMuted
                    ),
                    border = BorderStroke(1.dp, DotBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (showForm) {
                            tr("Masquer la configuration", "Hide setup")
                        } else {
                            tr("Connecter une boîte email", "Connect an email inbox")
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }

                AnimatedVisibility(
                    visible = showForm,
                    enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                    exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                ) {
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
                                    tr("Autre", "Other"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (customActive) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (customActive) DotEmerald else DotTextMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (selectedPresetId == "gmail" || selectedPresetId == "icloud") {
                            Text(
                                tr(
                                    "Utilise un mot de passe d'application dédié (chiffré sur ton serveur privé uniquement).",
                                    "Use a dedicated app password (encrypted on your private server only)."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text(tr("Adresse email", "Email address")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(tr("Mot de passe / App password", "Password / App password")) },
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
                                    label = { Text(tr("Serveur IMAP", "IMAP server")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = customImapPort,
                                    onValueChange = { customImapPort = it.filter(Char::isDigit).take(5) },
                                    label = { Text(tr("Port", "Port")) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = customSmtpHost,
                                    onValueChange = { customSmtpHost = it },
                                    label = { Text(tr("Serveur SMTP", "SMTP server")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = customSmtpPort,
                                    onValueChange = { customSmtpPort = it.filter(Char::isDigit).take(5) },
                                    label = { Text(tr("Port", "Port")) },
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
                                haptics.confirm()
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
                                RuzuInlineSpinner(size = 16.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(tr("Vérifier & Connecter", "Verify & Connect"), fontWeight = FontWeight.SemiBold)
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
    onStartMcpOAuth: (preset: String?, name: String?, url: String?, autonomy: String) -> Unit,
    onRefreshRemoteMcp: (id: String) -> Unit,
    onToggleEnabled: (id: String, enabled: Boolean) -> Unit,
    onSelectAutonomy: (id: String, autonomy: String) -> Unit,
    onDisconnect: (id: String) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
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
        Text(
            tr(
                "Connecte tes serveurs MCP distants (Notion, GitHub, Linear…) en 1 clic ou par clé API.",
                "Connect remote MCP servers (Notion, GitHub, Linear…) in 1 tap or via API key."
            ),
            style = MaterialTheme.typography.labelSmall,
            color = DotTextMuted
        )

        if (connectors.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                connectors.forEach { connector ->
                    val toolCount = if (connector.toolsCount > 0) connector.toolsCount else connector.capabilities.size
                    Surface(
                        color = DotSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (connector.connected && connector.enabled) DotEmerald.copy(alpha = 0.55f) else DotBorder
                        ),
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
                                Icon(
                                    Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = if (connector.enabled) DotEmerald else DotPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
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
                                                tr("$toolCount outils", "$toolCount tools"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = DotEmerald,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        connector.remoteUrl ?: connector.accountLabel ?: tr("Serveur HTTPS", "HTTPS server"),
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
                                        tr("Actualiser outils", "Refresh tools"),
                                        color = DotEmerald,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                TextButton(
                                    onClick = { onDisconnect(connector.id) },
                                    enabled = !isBusy
                                ) {
                                    Text(
                                        tr("Déconnecter", "Disconnect"),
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
            onClick = {
                haptics.tick()
                showAddForm = !showAddForm
            },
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
                if (showAddForm) {
                    tr("Masquer le formulaire", "Hide form")
                } else {
                    tr("Connecter une application MCP", "Connect an MCP app")
                },
                fontWeight = FontWeight.SemiBold
            )
        }

        AnimatedVisibility(
            visible = showAddForm,
            enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
            exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
        ) {
            Surface(
                color = DotSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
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
                                color = if (active) RuzuPositiveTint else DotSurfaceVariant,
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
                        label = { Text(tr("Nom du service (ex: Notion)", "App name (e.g. Notion)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text(tr("URL HTTPS du serveur (MCP)", "Server HTTPS URL (MCP)")) },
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
                                    ?: tr("Jeton Bearer (optionnel)", "Bearer token (optional)")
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

                    if (selectedPreset?.supportsOAuth != false) {
                        Button(
                            onClick = {
                                if (canSubmit) {
                                    onStartMcpOAuth(
                                        selectedPresetId,
                                        serverName.trim(),
                                        serverUrl.trim(),
                                        autonomy
                                    )
                                    showAddForm = false
                                }
                            },
                            enabled = canSubmit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RuzuTextHi,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurfaceVariant,
                                disabledContentColor = DotTextMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Connexion OAuth (1-clic)", "1-tap OAuth sign-in"), fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (canSubmit) {
                                haptics.confirm()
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
                        border = BorderStroke(1.dp, DotBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = RuzuTextHi,
                            disabledContentColor = DotTextMuted
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isBusy) {
                            RuzuInlineSpinner(size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            if (authToken.isNotBlank()) {
                                tr("Connecter avec ce jeton API", "Connect with this API token")
                            } else {
                                tr("Connecter en mode direct / clé API", "Connect directly / with API key")
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared cross-engine AI Gateway & Plugins section, tucked inside `Mon IA → Avancé` (collapsed by default).
 */
@Composable
internal fun AcpGatewayBridgeSection(
    overview: GatewayOverviewResponse,
    isBusy: Boolean,
    onBridgeEngineMcp: (engineId: String, mcpName: String) -> Unit,
    onRemoveBridgedStdio: (id: String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            tr(
                "Partage tes connecteurs et plugins locaux entre Gemini, Claude, ChatGPT et OpenCode.",
                "Share your local connectors and plugins across Gemini, Claude, ChatGPT, and OpenCode."
            ),
            style = MaterialTheme.typography.labelSmall,
            color = DotTextMuted
        )

        if (overview.bridgedStdio.isNotEmpty()) {
            Surface(
                color = DotSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        tr("Connecteurs locaux partagés avec toutes tes IA", "Local connectors shared across all your AIs"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DotEmerald
                    )
                    overview.bridgedStdio.forEach { b ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = DotText)
                                Text(tr("Source : ${b.sourceEngine}", "Source: ${b.sourceEngine}"), style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                            }
                            TextButton(onClick = { onRemoveBridgedStdio(b.id) }, enabled = !isBusy) {
                                Text(tr("Retirer", "Remove"), color = RuzuAccent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        overview.engines.filter { it.installed || it.plugins.isNotEmpty() || it.mcpServers.isNotEmpty() }.forEach { eng ->
            Surface(
                color = DotSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (eng.active) DotEmerald.copy(alpha = 0.5f) else DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            eng.engineName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Surface(
                            color = if (eng.active) RuzuPositiveTint else DotSurfaceVariant,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                when {
                                    eng.active -> tr("Actif", "Active")
                                    eng.installed -> tr("Prêt", "Ready")
                                    else -> tr("Config détectée", "Config detected")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (eng.active) DotEmerald else DotTextMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (eng.plugins.isEmpty() && eng.mcpServers.isEmpty()) {
                        Text(
                            tr(
                                "Aucun plugin installé · demande directement dans le chat pour en installer.",
                                "No plugins installed · ask directly in chat to install one."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                    } else {
                        if (eng.plugins.isNotEmpty()) {
                            Text(
                                tr(
                                    "Plugins : ${eng.plugins.joinToString(", ") { it.name }}",
                                    "Plugins: ${eng.plugins.joinToString(", ") { it.name }}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = DotText
                            )
                        }
                        eng.mcpServers.forEach { mcp ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        mcp.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = DotText
                                    )
                                    Text(
                                        if (mcp.transport == "http") (mcp.url ?: "HTTP") else "Local (${mcp.command ?: "stdio"})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotTextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (mcp.alreadyShared) {
                                    Text(
                                        tr("Partagé ✓", "Shared ✓"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotEmerald,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    TextButton(
                                        onClick = { onBridgeEngineMcp(eng.engineId, mcp.name) },
                                        enabled = !isBusy
                                    ) {
                                        Text(tr("Partager", "Share"), color = DotEmerald, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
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
        "readonly" to tr("Lecture seule", "Read-only"),
        "ask_before_write" to tr("Valider envoi", "Ask first"),
        "autonomous" to tr("Autonome", "Autonomous")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            tr("Niveau d'autonomie Sentinel", "Sentinel autonomy level"),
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
