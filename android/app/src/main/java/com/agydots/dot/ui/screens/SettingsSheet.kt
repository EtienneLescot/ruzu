package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SettingsBrightness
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agydots.dot.BuildConfig
import com.agydots.dot.data.AcpEngineInfo
import com.agydots.dot.data.EngineAuthSessionUi
import com.agydots.dot.data.HealthResponse
import com.agydots.dot.data.HubConfig
import com.agydots.dot.permissions.PermissionsSnapshot
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuMascot
import com.agydots.dot.ui.components.RuzuMascotState
import com.agydots.dot.ui.components.RuzuMorphingLoader
import com.agydots.dot.ui.components.RuzuSheetDragHandle
import com.agydots.dot.ui.components.RuzuSheetShape
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.currentUiLocale
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.ruzuPressScale
import com.agydots.dot.ui.tr
import com.agydots.dot.vault.GatewayOverviewResponse
import java.net.URI

private fun fallbackEngines(locale: java.util.Locale): List<AcpEngineInfo> = listOf(
    AcpEngineInfo(
        id = "agy",
        name = "AGY (Antigravity)",
        command = "agy",
        installed = true,
        description = L10n.tr("IA par défaut · navigation et tâches autonomes", "Default AI · browsing and autonomous tasks", locale),
        hasCredentials = true,
        credentialHint = "Google ✓",
        authMethod = "oauth",
        supportsOAuth = true,
        oauthLabel = L10n.tr("Compte Google (AGY)", "Google Account (AGY)", locale)
    ),
    AcpEngineInfo(
        id = "claude",
        name = "Claude Code",
        command = "claude",
        installed = false,
        description = L10n.tr("Claude (Anthropic) · analyse et code", "Claude (Anthropic) · analysis and coding", locale),
        installable = true,
        envKeyName = "ANTHROPIC_API_KEY",
        supportsOAuth = true,
        oauthLabel = L10n.tr("Compte Claude", "Claude Account", locale)
    ),
    AcpEngineInfo(
        id = "codex",
        name = "Codex CLI",
        command = "codex",
        installed = false,
        description = L10n.tr("ChatGPT / Codex (OpenAI) · automatisation", "ChatGPT / Codex (OpenAI) · automation", locale),
        installable = true,
        envKeyName = "OPENAI_API_KEY",
        supportsOAuth = true,
        oauthLabel = "ChatGPT (Plus / Pro)"
    ),
    AcpEngineInfo(
        id = "opencode",
        name = "OpenCode",
        command = "opencode",
        installed = false,
        description = L10n.tr("IA open-source multi-modèles", "Open-source multi-model AI", locale),
        installable = true,
        envKeyName = "OPENROUTER_API_KEY",
        supportsOAuth = false,
        oauthLabel = null
    )
)

private fun extractCleanServerHost(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return ""
    return runCatching {
        URI(
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
        ).host?.takeIf { it.isNotBlank() }
    }.getOrNull()
        ?: trimmed.removePrefix("https://").removePrefix("http://").substringBefore("/")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    config: HubConfig,
    health: HealthResponse?,
    testStatus: String?,
    engines: List<AcpEngineInfo>,
    activeEngineId: String,
    isSwitchingEngine: Boolean,
    installingEngineId: String?,
    isSavingEngineCredentials: Boolean,
    engineStatusMessage: String?,
    permissionsSnapshot: PermissionsSnapshot?,
    initialTab: Int = 0,
    activeConnectorsCount: Int = 0,
    focusEngines: Boolean = false,
    gatewayOverview: GatewayOverviewResponse? = null,
    isBusyGateway: Boolean = false,
    engineAuthSheetEngineId: String? = null,
    engineAuthSession: EngineAuthSessionUi? = null,
    isStartingEngineAuth: Boolean = false,
    isCompletingEngineAuth: Boolean = false,
    isLiveBrowserOpen: Boolean = false,
    engineAuthSuccessNonce: Int = 0,
    onSelectThemeMode: (String) -> Unit = {},
    onOpenPermissions: () -> Unit,
    onSelectEngine: (String) -> Unit,
    onInstallEngine: (String) -> Unit,
    onSaveEngineCredentials: (engineId: String, apiKey: String) -> Unit,
    onDeleteEngineCredentials: (engineId: String) -> Unit,
    onBridgeEngineMcp: (engineId: String, mcpName: String) -> Unit = { _, _ -> },
    onRemoveBridgedStdio: (id: String) -> Unit = {},
    onOpenEngineAuth: (String) -> Unit = {},
    onDismissEngineAuth: () -> Unit = {},
    onStartEngineOAuth: (engineId: String, openInBrowser: Boolean) -> Unit = { _, _ -> },
    onReopenEngineAuthUrl: () -> Unit = {},
    onReopenEngineAuthLiveBrowser: () -> Unit = {},
    onCompleteEngineOAuth: (engineId: String, callbackUrlOrCode: String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
    onTest: (serverUrl: String, authToken: String) -> Unit,
    onSave: (serverUrl: String, authToken: String) -> Unit,
    onScanQr: () -> Unit = {},
    onResetThread: () -> Unit,
    onSwitchVm: () -> Unit = {},
    onOpenChromeSync: () -> Unit = {},
    safePassContent: (@Composable () -> Unit)? = null,
    pluginsContent: (@Composable () -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uiLocale = currentUiLocale()
    val effectiveEngines = remember(engines, uiLocale) { engines.ifEmpty { fallbackEngines(uiLocale) } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RuzuSheetShape,
        dragHandle = { RuzuSheetDragHandle() },
        containerColor = DotSurface,
        contentColor = DotText
    ) {
        KeepDarkSystemBars()
        SettingsSheetContent(
            config = config,
            health = health,
            testStatus = testStatus,
            engines = effectiveEngines,
            activeEngineId = activeEngineId,
            isSwitchingEngine = isSwitchingEngine,
            installingEngineId = installingEngineId,
            isSavingEngineCredentials = isSavingEngineCredentials,
            engineStatusMessage = engineStatusMessage,
            permissionsSnapshot = permissionsSnapshot,
            initialTab = if (focusEngines) 0 else initialTab.coerceIn(0, 3),
            activeConnectorsCount = activeConnectorsCount,
            focusEngines = focusEngines,
            gatewayOverview = gatewayOverview,
            isBusyGateway = isBusyGateway,
            isStartingEngineAuth = isStartingEngineAuth,
            isCompletingEngineAuth = isCompletingEngineAuth,
            engineAuthSuccessNonce = engineAuthSuccessNonce,
            onSelectThemeMode = onSelectThemeMode,
            onOpenPermissions = onOpenPermissions,
            onSelectEngine = onSelectEngine,
            onInstallEngine = onInstallEngine,
            onOpenEngineAuth = onOpenEngineAuth,
            onBridgeEngineMcp = onBridgeEngineMcp,
            onRemoveBridgedStdio = onRemoveBridgedStdio,
            onTest = onTest,
            onSave = onSave,
            onScanQr = onScanQr,
            onResetThread = onResetThread,
            onSwitchVm = onSwitchVm,
            onOpenChromeSync = onOpenChromeSync,
            safePassContent = safePassContent,
            pluginsContent = pluginsContent
        )
    }

    val signInEngine = remember(engineAuthSheetEngineId, effectiveEngines) {
        engineAuthSheetEngineId?.let { id -> effectiveEngines.firstOrNull { it.id == id } }
    }
    if (signInEngine != null && !isLiveBrowserOpen) {
        EngineSignInDialog(
            engine = signInEngine,
            session = engineAuthSession?.takeIf { it.engineId == signInEngine.id },
            browserReady = health?.browserReady != false && !config.isDemoMode,
            isDemoMode = config.isDemoMode,
            isStartingOAuth = isStartingEngineAuth,
            isCompletingOAuth = isCompletingEngineAuth,
            isSavingCredentials = isSavingEngineCredentials,
            onStartOAuth = { openInBrowser -> onStartEngineOAuth(signInEngine.id, openInBrowser) },
            onReopenAuthUrl = onReopenEngineAuthUrl,
            onReopenLiveBrowser = onReopenEngineAuthLiveBrowser,
            onCompleteOAuth = { input -> onCompleteEngineOAuth(signInEngine.id, input) },
            onSaveApiKey = { key -> onSaveEngineCredentials(signInEngine.id, key) },
            onDeleteCredentials = { onDeleteEngineCredentials(signInEngine.id) },
            onDismiss = onDismissEngineAuth
        )
    }
}

/**
 * Calm, ultra-clean 4-tab Settings body (`Mon IA` · `SafePass` · `Plugins` · `App`).
 * Kept as a standalone composable so both [SettingsSheet] and visual snapshot tests render
 * the exact same layout.
 */
@Composable
fun SettingsSheetContent(
    config: HubConfig,
    health: HealthResponse?,
    testStatus: String?,
    engines: List<AcpEngineInfo>,
    activeEngineId: String,
    isSwitchingEngine: Boolean,
    installingEngineId: String?,
    isSavingEngineCredentials: Boolean,
    engineStatusMessage: String?,
    permissionsSnapshot: PermissionsSnapshot?,
    initialTab: Int = 0,
    activeConnectorsCount: Int = 0,
    focusEngines: Boolean = false,
    gatewayOverview: GatewayOverviewResponse? = null,
    isBusyGateway: Boolean = false,
    isStartingEngineAuth: Boolean = false,
    isCompletingEngineAuth: Boolean = false,
    engineAuthSuccessNonce: Int = 0,
    onSelectThemeMode: (String) -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onSelectEngine: (String) -> Unit = {},
    onInstallEngine: (String) -> Unit = {},
    onOpenEngineAuth: (String) -> Unit = {},
    onBridgeEngineMcp: (engineId: String, mcpName: String) -> Unit = { _, _ -> },
    onRemoveBridgedStdio: (id: String) -> Unit = {},
    onTest: (serverUrl: String, authToken: String) -> Unit = { _, _ -> },
    onSave: (serverUrl: String, authToken: String) -> Unit = { _, _ -> },
    onScanQr: () -> Unit = {},
    onResetThread: () -> Unit = {},
    onSwitchVm: () -> Unit = {},
    onOpenChromeSync: () -> Unit = {},
    safePassContent: (@Composable () -> Unit)? = null,
    pluginsContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val scrollState = rememberScrollState()
    var selectedTab by remember(initialTab, focusEngines) {
        mutableIntStateOf(if (focusEngines) 0 else initialTab.coerceIn(0, 3))
    }
    var serverUrl by remember(config.serverUrl) { mutableStateOf(config.serverUrl) }
    var authToken by remember(config.authToken) { mutableStateOf(config.authToken) }
    var aiAdvancedExpanded by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var lastSuccessNonce by remember { mutableIntStateOf(engineAuthSuccessNonce) }

    LaunchedEffect(engineAuthSuccessNonce) {
        if (engineAuthSuccessNonce > lastSuccessNonce) {
            lastSuccessNonce = engineAuthSuccessNonce
            haptics.confirm()
        }
    }

    LaunchedEffect(selectedTab) {
        scrollState.scrollTo(0)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = tr("Paramètres", "Settings"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = RuzuTextHi
        )

        // ---- Clean 4-Tab Segmented Control: Mon IA · SafePass · Plugins · App ----
        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp)
            ) {
                val tabs = listOf(
                    0 to tr("Mon IA", "My AI"),
                    1 to "SafePass",
                    2 to "Plugins",
                    3 to "App"
                )
                tabs.forEach { (idx, label) ->
                    val active = selectedTab == idx
                    Surface(
                        color = if (active) RuzuTextHi else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (!active) {
                                    haptics.tick()
                                    selectedTab = idx
                                }
                            }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) RuzuOnInk else DotTextMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                fadeIn(RuzuMotion.effectsFast(reduceMotion)) togetherWith
                    fadeOut(RuzuMotion.effectsFast(reduceMotion))
            },
            label = "settingsTabTransition"
        ) { tab ->
            when (tab) {
                // =============================================================
                // TAB 0 — MON IA / MY AI (100% AI-only + collapsed Advanced AI Gateway)
                // =============================================================
                0 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (focusEngines) DotAmber else DotEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = tr("Ton IA", "Your AI"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RuzuTextHi,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSwitchingEngine || isSavingEngineCredentials || isStartingEngineAuth || isCompletingEngineAuth) {
                                    RuzuMorphingLoader(
                                        size = 18.dp,
                                        color = DotEmerald
                                    )
                                }
                            }
                            Text(
                                text = tr(
                                    "Choisis l'IA active sur ton serveur privé. Abonnements et clés restent chiffrés chez toi.",
                                    "Choose your active AI on your private server. Subscriptions and keys stay encrypted locally."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = DotTextMuted
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                engines.forEach { engine ->
                                    EngineOptionCard(
                                        engine = engine,
                                        isActive = engine.id == activeEngineId,
                                        isSwitching = isSwitchingEngine,
                                        isInstalling = engine.installing || installingEngineId == engine.id,
                                        isAnyInstalling = installingEngineId != null,
                                        isSavingCredentials = isSavingEngineCredentials,
                                        onSelect = { onSelectEngine(engine.id) },
                                        onInstall = { onInstallEngine(engine.id) },
                                        onOpenAuth = { onOpenEngineAuth(engine.id) }
                                    )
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

                        // Collapsed-by-default Advanced AI Gateway / Cross-Engine Tool Sharing
                        if (gatewayOverview != null) {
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
                                                aiAdvancedExpanded = !aiAdvancedExpanded
                                            }
                                            .padding(horizontal = 14.dp, vertical = 13.dp)
                                    ) {
                                        Text(
                                            text = tr("Avancé · Partage d'outils", "Advanced · Shared AI tools"),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = DotTextMuted,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            if (aiAdvancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = DotTextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = aiAdvancedExpanded,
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
                                            AcpGatewayBridgeSection(
                                                overview = gatewayOverview,
                                                isBusy = isBusyGateway,
                                                onBridgeEngineMcp = onBridgeEngineMcp,
                                                onRemoveBridgedStdio = onRemoveBridgedStdio
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                    }
                }

                // =============================================================
                // TAB 1 — SAFEPASS (Vault / Google Password Manager + Connected Sites modal)
                // =============================================================
                1 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (safePassContent != null) {
                            safePassContent()
                        } else {
                            Surface(
                                color = DotSurfaceVariant,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, DotBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr(
                                        "Active SafePass (Google Password Manager) et gère tes sites connectés.",
                                        "Enable SafePass (Google Password Manager) and manage connected sites."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                // =============================================================
                // TAB 2 — PLUGINS (Connected Services + collapsed Advanced MCP)
                // =============================================================
                2 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (pluginsContent != null) {
                            pluginsContent()
                        } else {
                            Surface(
                                color = DotSurfaceVariant,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, DotBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr(
                                        "Connecte tes services (Google Workspace, Email) et tes serveurs MCP distants.",
                                        "Connect your services (Google Workspace, Email) and remote MCP servers."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                // =============================================================
                // TAB 3 — APP / APP (Appearance, Permissions, Private Server, Advanced, Footer)
                // =============================================================
                else -> {
                    val isDemo = config.isDemoMode
                    val isServerReady = isDemo || (health?.ok == true && health.acpReady)
                    val hostDisplay = when {
                        isDemo -> tr("Mode démo", "Demo mode")
                        else -> extractCleanServerHost(config.serverUrl).ifBlank {
                            tr("Serveur privé", "Private server")
                        }
                    }
                    val statusSubtitle = when {
                        isDemo -> tr("Serveur démo interactif · Prêt", "Interactive demo server · Ready")
                        isServerReady -> tr("Serveur connecté · Prêt", "Server connected · Ready")
                        health?.ok == true -> tr("Serveur connecté · Démarrage…", "Server connected · Starting…")
                        else -> tr("En attente de connexion", "Waiting for connection")
                    }
                    val statusDotColor = if (isServerReady) DotEmerald else DotAmber

                    val activePerms = permissionsSnapshot?.activeCount ?: 0
                    val totalPerms = permissionsSnapshot?.totalTracked ?: 5
                    val allPermsActive = permissionsSnapshot != null && activePerms >= totalPerms
                    val permsInteraction = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 1. Appearance right at the top
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = tr("Apparence", "Appearance"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RuzuTextHi
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val options = listOf(
                                        Triple(HubConfig.THEME_MODE_SYSTEM, tr("Auto", "Auto"), Icons.Rounded.SettingsBrightness),
                                        Triple(HubConfig.THEME_MODE_LIGHT, tr("Clair", "Light"), Icons.Rounded.LightMode),
                                        Triple(HubConfig.THEME_MODE_DARK, tr("Sombre", "Dark"), Icons.Rounded.DarkMode)
                                    )
                                    options.forEach { (mode, label, icon) ->
                                        val selected = config.themeMode == mode
                                        Surface(
                                            color = if (selected) RuzuTextHi else DotSurface,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, if (selected) RuzuTextHi else DotBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    haptics.tick()
                                                    onSelectThemeMode(mode)
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp)
                                            ) {
                                                Icon(
                                                    icon,
                                                    contentDescription = null,
                                                    tint = if (selected) RuzuOnInk else DotTextMuted,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (selected) RuzuOnInk else DotText,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Compact 1-Line Permissions Entry
                        Surface(
                            onClick = {
                                haptics.tick()
                                onOpenPermissions()
                            },
                            interactionSource = permsInteraction,
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (allPermsActive) DotEmerald.copy(alpha = 0.4f) else DotBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .ruzuPressScale(permsInteraction, pressedScale = 0.98f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 13.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = if (allPermsActive) DotEmerald else DotAmber,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = tr("Autorisations", "Permissions"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RuzuTextHi,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    color = if (allPermsActive) RuzuPositiveTint else RuzuAccentSoft,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = tr("$activePerms/$totalPerms actives", "$activePerms/$totalPerms active"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (allPermsActive) DotEmerald else DotAmber,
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

                        // 3. Calm Private Server Card (status + Scan QR + Switch server)
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(statusDotColor)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = hostDisplay,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = RuzuTextHi,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = statusSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DotTextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        color = if (isServerReady) RuzuPositiveTint else RuzuAccentSoft,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                isDemo -> tr("Démo", "Demo")
                                                isServerReady -> tr("Prêt", "Ready")
                                                else -> tr("Hors ligne", "Offline")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = statusDotColor,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        haptics.tap()
                                        onScanQr()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = RuzuTextHi,
                                        contentColor = RuzuOnInk
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        Icons.Rounded.QrCodeScanner,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = tr("Scanner un QR code", "Scan QR code"),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        haptics.tick()
                                        onSwitchVm()
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                                    border = BorderStroke(1.dp, DotBorder),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tr("Changer de serveur", "Switch server"),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // 4. Advanced Accordion (CLOSED by default)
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
                                            advancedExpanded = !advancedExpanded
                                        }
                                        .padding(horizontal = 14.dp, vertical = 13.dp)
                                ) {
                                    Text(
                                        text = tr("Avancé", "Advanced"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = DotTextMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                AnimatedVisibility(
                                    visible = advancedExpanded,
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

                                        OutlinedTextField(
                                            value = serverUrl,
                                            onValueChange = { serverUrl = it },
                                            label = { Text(tr("URL du serveur (HTTPS)", "Server URL (HTTPS)")) },
                                            placeholder = { Text("https://203-0-113-42.sslip.io", color = DotTextMuted) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        OutlinedTextField(
                                            value = authToken,
                                            onValueChange = { authToken = it },
                                            label = { Text(tr("Jeton d'accès (optionnel)", "Access token (optional)")) },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        if (!testStatus.isNullOrBlank()) {
                                            val isSuccess = testStatus.startsWith("Connexion réussie") ||
                                                testStatus.startsWith("Connected")
                                            Text(
                                                text = testStatus,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isSuccess) DotEmerald else DotTextMuted
                                            )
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
                                                Text(tr("Tester", "Test"))
                                            }
                                            Button(
                                                onClick = {
                                                    haptics.confirm()
                                                    onSave(serverUrl, authToken)
                                                },
                                                enabled = serverUrl.isNotBlank(),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = RuzuTextHi,
                                                    contentColor = RuzuOnInk,
                                                    disabledContainerColor = DotSurface,
                                                    disabledContentColor = DotTextMuted
                                                ),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(tr("Enregistrer", "Save"), fontWeight = FontWeight.SemiBold)
                                            }
                                        }

                                        HorizontalDivider(color = DotBorder)

                                        OutlinedButton(
                                            onClick = onOpenChromeSync,
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                                            border = BorderStroke(1.dp, DotBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(tr("Synchronisation Chrome", "Chrome Sync"))
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                haptics.reject()
                                                onResetThread()
                                            },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DotError),
                                            border = BorderStroke(1.dp, DotError.copy(alpha = 0.55f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(tr("Effacer l'historique du fil actif", "Clear active thread history"))
                                        }
                                    }
                                }
                            }
                        }

                        // 5. Discreet Centered Version Footer
                        Text(
                            text = "Ruzu v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineOptionCard(
    engine: AcpEngineInfo,
    isActive: Boolean,
    isSwitching: Boolean,
    isInstalling: Boolean,
    isAnyInstalling: Boolean,
    isSavingCredentials: Boolean,
    onSelect: () -> Unit,
    onInstall: () -> Unit,
    onOpenAuth: () -> Unit
) {
    val haptics = rememberRuzuHaptics()
    val isSelectable = engine.installed || engine.id == "agy"
    val isAuthenticated = engine.hasCredentials
    val isActuallyActive = isActive && isAuthenticated
    val needsSignIn = isSelectable && !isAuthenticated
    val canTap = !isSwitching && !isInstalling && isSelectable && !isActuallyActive
    val canManageAuth = engine.supportsOAuth || engine.envKeyName != null || engine.id != "agy"

    val credentialPillText: String? = if (isAuthenticated) {
        when {
            engine.authMethod == "oauth" ->
                engine.credentialHint?.takeIf { it.isNotBlank() } ?: tr("Connecté ✓", "Signed in ✓")
            !engine.credentialHint.isNullOrBlank() -> {
                val hint = engine.credentialHint
                if (hint.contains("✓")) hint else tr("Clé · $hint", "Key · $hint")
            }
            else -> tr("Connecté ✓", "Connected ✓")
        }
    } else {
        null
    }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isActuallyActive || (needsSignIn && isActive)) 1.5.dp else 1.dp,
            color = when {
                isActuallyActive -> DotEmerald
                needsSignIn && isActive -> DotAmber.copy(alpha = 0.7f)
                else -> DotBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = canTap) {
                if (needsSignIn) {
                    haptics.tap()
                    onOpenAuth()
                } else {
                    haptics.confirm()
                    onSelect()
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = engine.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelectable || isActuallyActive) RuzuTextHi else DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (credentialPillText != null) {
                            Surface(
                                color = RuzuPositiveTint,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = credentialPillText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = DotEmerald,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (engine.description.isNotBlank()) {
                        Text(
                            text = engine.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                when {
                    isInstalling -> {
                        Surface(
                            color = RuzuAccentSoft,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                RuzuInlineSpinner(
                                    size = 12.dp,
                                    color = DotAmber
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    tr("Installation…", "Installing…"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotAmber
                                )
                            }
                        }
                    }
                    isActuallyActive -> {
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
                                    tr("Actif", "Active"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotEmerald
                                )
                            }
                        }
                    }
                    needsSignIn -> {
                        Surface(
                            color = RuzuAccentSoft,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, DotAmber.copy(alpha = 0.55f))
                        ) {
                            Text(
                                tr("Connexion requise", "Sign-in required"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DotAmber,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    isSelectable -> {
                        Surface(
                            color = DotSurface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, DotBorder)
                        ) {
                            Text(
                                tr("Prêt", "Ready"),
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
                                tr("Non installé", "Not installed"),
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            val showInstallButton = !engine.installed && engine.installable
            val showConnectButton = needsSignIn && canManageAuth
            val showManageAccountButton = isAuthenticated && canManageAuth && !showInstallButton

            if (showInstallButton || showConnectButton || showManageAccountButton) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (showInstallButton) {
                        Button(
                            onClick = {
                                haptics.confirm()
                                onInstall()
                            },
                            enabled = !isAnyInstalling && !isInstalling,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurface,
                                disabledContentColor = DotTextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isInstalling) {
                                RuzuInlineSpinner(size = 14.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Installation…", "Installing…"), style = MaterialTheme.typography.labelMedium)
                            } else {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    tr("Installer", "Install"),
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    if (showConnectButton) {
                        Button(
                            onClick = {
                                haptics.confirm()
                                onOpenAuth()
                            },
                            enabled = !isSwitching && !isSavingCredentials,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RuzuTextHi,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurface,
                                disabledContentColor = DotTextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                if (engine.supportsOAuth) Icons.Rounded.Person else Icons.Rounded.Key,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (engine.supportsOAuth && !engine.oauthLabel.isNullOrBlank()) {
                                    tr("Connecter (${engine.oauthLabel})", "Sign in (${engine.oauthLabel})")
                                } else {
                                    tr("Connecter", "Sign in")
                                },
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (showManageAccountButton) {
                        OutlinedButton(
                            onClick = {
                                haptics.tick()
                                onOpenAuth()
                            },
                            enabled = !isSavingCredentials,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.45f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                if (engine.authMethod == "oauth") Icons.Rounded.Person else Icons.Rounded.Key,
                                contentDescription = null,
                                tint = DotEmerald,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                tr("Compte & Clé · Modifier", "Account & Key · Manage"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineSignInDialog(
    engine: AcpEngineInfo,
    session: EngineAuthSessionUi?,
    browserReady: Boolean,
    isDemoMode: Boolean,
    isStartingOAuth: Boolean,
    isCompletingOAuth: Boolean,
    isSavingCredentials: Boolean,
    onStartOAuth: (openInBrowser: Boolean) -> Unit,
    onReopenAuthUrl: () -> Unit,
    onReopenLiveBrowser: () -> Unit,
    onCompleteOAuth: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onDeleteCredentials: () -> Unit,
    onDismiss: () -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    var callbackInput by remember(engine.id, session?.sessionId) { mutableStateOf("") }
    var apiKeyInput by remember(engine.id) { mutableStateOf("") }
    var showApiKeySection by remember(engine.id) { mutableStateOf(!engine.supportsOAuth) }
    var otherOptionsExpanded by remember(engine.id, session?.sessionId) { mutableStateOf(false) }
    var manualPasteExpanded by remember(engine.id, session?.sessionId) { mutableStateOf(false) }

    val hasApiKeyOption = engine.envKeyName != null || !engine.supportsOAuth
    val canAutoBrowser = (browserReady && (session?.browserAvailable != false)) || isDemoMode
    val waitingManualCallback = session != null &&
        !session.openedInBrowser &&
        !session.sessionId.isNullOrBlank() &&
        session.status != "failed"
    val waitingBrowserAuto = session != null &&
        session.openedInBrowser &&
        !session.sessionId.isNullOrBlank() &&
        session.status == "pending"
    val relayActive = waitingManualCallback && session?.loopbackRelayActive == true
    val relayError = session?.loopbackRelayError?.takeIf { it.isNotBlank() }

    LaunchedEffect(session?.status) {
        if (session?.status == "failed" && engine.envKeyName != null) {
            showApiKeySection = true
        }
    }

    LaunchedEffect(relayError, waitingBrowserAuto, isStartingOAuth, session?.openedInBrowser) {
        if (relayError != null || waitingBrowserAuto || (isStartingOAuth && session?.openedInBrowser == true)) {
            otherOptionsExpanded = true
        }
    }

    LaunchedEffect(session?.loopbackRelayActive, session?.loopbackRelayError) {
        if (session != null && !session.openedInBrowser && (!session.loopbackRelayActive || !session.loopbackRelayError.isNullOrBlank())) {
            manualPasteExpanded = true
        }
    }

    val primarySignInLabel = when (engine.id) {
        "codex" -> tr("Continuer avec ChatGPT", "Continue with ChatGPT")
        "claude" -> tr("Continuer avec Claude", "Continue with Claude")
        "agy" -> tr("Continuer avec Google", "Continue with Google")
        else -> tr("Connexion rapide", "Quick sign-in")
    }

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
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RuzuMascot(
                        size = 58.dp,
                        state = when {
                            isCompletingOAuth || isStartingOAuth || relayActive -> RuzuMascotState.Thinking
                            engine.hasCredentials -> RuzuMascotState.Idle
                            else -> RuzuMascotState.Listening
                        },
                        showSealBackground = false
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Connecter ${engine.name}", "Sign in to ${engine.name}"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            text = if (engine.hasCredentials) {
                                tr("Compte connecté · modifie ou déconnecte ici", "Account connected · update or disconnect here")
                            } else {
                                tr("Connexion requise avant d'activer cette IA", "Sign-in required before activating this AI")
                            },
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

                // ---- Primary Section: Direct 1-Tap Phone Sign-In (Zero Jargon) ----
                if (engine.supportsOAuth) {
                    Surface(
                        color = DotSurfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, DotBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Primary GREEN CTA: direct phone sign-in with automatic return to Ruzu
                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onStartOAuth(false)
                                },
                                enabled = !isStartingOAuth && !isCompletingOAuth && !isSavingCredentials,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DotEmerald,
                                    contentColor = RuzuOnInk,
                                    disabledContainerColor = DotSurface,
                                    disabledContentColor = DotTextMuted
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isStartingOAuth && session?.openedInBrowser != true) {
                                    RuzuInlineSpinner(size = 15.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        tr("Ouverture…", "Opening…"),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else if (isCompletingOAuth) {
                                    RuzuInlineSpinner(size = 15.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        tr("Activation…", "Activating…"),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = primarySignInLabel,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = tr(
                                    "Connexion directe depuis ton téléphone · retour automatique dans Ruzu.",
                                    "Sign in directly on your phone · automatic return to Ruzu."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = DotTextMuted
                            )

                            // Calm waiting strip while user completes sign-in in phone browser
                            if (relayActive) {
                                Surface(
                                    color = RuzuPositiveTint,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        RuzuInlineSpinner(size = 14.dp, color = DotEmerald)
                                        Text(
                                            text = tr(
                                                "Termine la connexion dans ton navigateur — Ruzu reprend automatiquement.",
                                                "Finish signing in in your browser — Ruzu will resume automatically."
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RuzuTextHi,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!session?.authUrl.isNullOrBlank()) {
                                            TextButton(
                                                onClick = onReopenAuthUrl,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    tr("Rouvrir", "Reopen"),
                                                    color = DotEmerald,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Clear busy-port / timeout fallback notice
                            if (relayError != null) {
                                Surface(
                                    color = RuzuAccentSoft,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, DotAmber.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = DotAmber,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = relayError,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RuzuTextHi,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            // Discreet collapsed-by-default "Autre méthode" accordion for server browser fallback
                            if (canAutoBrowser) {
                                HorizontalDivider(color = DotBorder)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            haptics.tick()
                                            otherOptionsExpanded = !otherOptionsExpanded
                                        }
                                        .padding(vertical = 2.dp)
                                ) {
                                    Text(
                                        text = tr("Autre méthode", "Other options"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = DotTextMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        if (otherOptionsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                AnimatedVisibility(
                                    visible = otherOptionsExpanded,
                                    enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) +
                                        fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                                    exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) +
                                        fadeOut(RuzuMotion.effectsFast(reduceMotion))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                haptics.tap()
                                                onStartOAuth(true)
                                            },
                                            enabled = !isStartingOAuth && !isCompletingOAuth && !isSavingCredentials,
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                                            border = BorderStroke(1.dp, DotBorder),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (isStartingOAuth && session?.openedInBrowser == true) {
                                                RuzuInlineSpinner(size = 15.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    tr("Ouverture…", "Opening…"),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Rounded.Language,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    tr("Passer par le navigateur du serveur", "Use server browser instead"),
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        if (waitingBrowserAuto) {
                                            Surface(
                                                color = RuzuPositiveTint,
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.4f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                                ) {
                                                    RuzuInlineSpinner(size = 14.dp, color = DotEmerald)
                                                    Text(
                                                        text = tr(
                                                            "Termine la connexion dans le navigateur — Ruzu reprend automatiquement.",
                                                            "Finish signing in in the browser — Ruzu will resume automatically."
                                                        ),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = RuzuTextHi,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(
                                                        onClick = onReopenLiveBrowser,
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            tr("Rouvrir", "Reopen"),
                                                            color = DotEmerald,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Discreet collapsible manual callback paste fallback (collapsed while loopback relay is active)
                            AnimatedVisibility(
                                visible = waitingManualCallback,
                                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) +
                                    fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) +
                                    fadeOut(RuzuMotion.effectsFast(reduceMotion))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    HorizontalDivider(color = DotBorder)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                haptics.tick()
                                                manualPasteExpanded = !manualPasteExpanded
                                            }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (relayActive) {
                                                tr("Coller l'URL manuellement (secours)", "Paste callback URL manually (fallback)")
                                            } else {
                                                tr("Coller l'URL de retour ou le code", "Paste callback URL or code")
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = DotTextMuted,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            if (manualPasteExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = DotTextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = manualPasteExpanded,
                                        enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) +
                                            fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                                        exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) +
                                            fadeOut(RuzuMotion.effectsFast(reduceMotion))
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = session?.instructions?.takeIf { it.isNotBlank() } ?: tr(
                                                    "Après t'être connecté, copie l'URL de retour (http://localhost:1455/…) et colle-la ci-dessous.",
                                                    "After signing in, copy the callback URL (http://localhost:1455/…) and paste it below."
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = DotTextMuted
                                            )
                                            if (!session?.authUrl.isNullOrBlank()) {
                                                TextButton(
                                                    onClick = onReopenAuthUrl,
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                                        contentDescription = null,
                                                        tint = DotEmerald,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        tr("Ouvrir la page de connexion", "Open sign-in page"),
                                                        color = DotEmerald,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                            OutlinedTextField(
                                                value = callbackInput,
                                                onValueChange = { callbackInput = it },
                                                label = {
                                                    Text(
                                                        tr(
                                                            "URL de retour (http://localhost:1455/…)",
                                                            "Callback URL (http://localhost:1455/…)"
                                                        )
                                                    )
                                                },
                                                placeholder = {
                                                    Text("http://localhost:1455/auth/callback?code=…", color = DotTextMuted)
                                                },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Button(
                                                onClick = {
                                                    if (callbackInput.isNotBlank()) {
                                                        haptics.confirm()
                                                        onCompleteOAuth(callbackInput.trim())
                                                    }
                                                },
                                                enabled = callbackInput.isNotBlank() && !isCompletingOAuth,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = RuzuTextHi,
                                                    contentColor = RuzuOnInk,
                                                    disabledContainerColor = DotSurface,
                                                    disabledContentColor = DotTextMuted
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                if (isCompletingOAuth) {
                                                    RuzuInlineSpinner(size = 15.dp)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(tr("Validation…", "Verifying…"), fontWeight = FontWeight.SemiBold)
                                                } else {
                                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(tr("Valider et activer", "Verify & activate"), fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- Inline Error Banner ----
                val sessionError = session?.error?.takeIf { it.isNotBlank() }
                if (sessionError != null) {
                    Surface(
                        color = DotError.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DotError.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = DotError,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = sessionError,
                                style = MaterialTheme.typography.bodySmall,
                                color = RuzuTextHi,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // ---- Secondary Section: API Key (Collapsible if OAuth supported, primary otherwise) ----
                if (hasApiKeyOption) {
                    Surface(
                        color = DotSurfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, DotBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = engine.supportsOAuth) {
                                        haptics.tick()
                                        showApiKeySection = !showApiKeySection
                                    }
                            ) {
                                Icon(
                                    Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = if (showApiKeySection) DotEmerald else DotTextMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (engine.supportsOAuth) {
                                        tr(
                                            "Ou utiliser une clé API (${engine.envKeyName ?: "API"})",
                                            "Or use an API key (${engine.envKeyName ?: "API"})"
                                        )
                                    } else {
                                        tr(
                                            "Clé API (${engine.envKeyName ?: "API"})",
                                            "API Key (${engine.envKeyName ?: "API"})"
                                        )
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RuzuTextHi,
                                    modifier = Modifier.weight(1f)
                                )
                                if (engine.supportsOAuth) {
                                    Icon(
                                        if (showApiKeySection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = showApiKeySection || !engine.supportsOAuth,
                                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) +
                                    fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) +
                                    fadeOut(RuzuMotion.effectsFast(reduceMotion))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = apiKeyInput,
                                        onValueChange = { apiKeyInput = it },
                                        label = { Text(engine.envKeyName ?: tr("Clé API", "API Key")) },
                                        placeholder = {
                                            Text(
                                                tr("Colle ta clé API (chiffrée sur ton serveur)", "Paste your API key (encrypted on your server)"),
                                                color = DotTextMuted
                                            )
                                        },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            if (apiKeyInput.isNotBlank()) {
                                                haptics.confirm()
                                                onSaveApiKey(apiKeyInput.trim())
                                                apiKeyInput = ""
                                            }
                                        },
                                        enabled = apiKeyInput.isNotBlank() && !isSavingCredentials,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = RuzuTextHi,
                                            contentColor = RuzuOnInk,
                                            disabledContainerColor = DotSurface,
                                            disabledContentColor = DotTextMuted
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (isSavingCredentials) {
                                            RuzuInlineSpinner(size = 15.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text(tr("Enregistrement…", "Saving…"), fontWeight = FontWeight.SemiBold)
                                        } else {
                                            Text(
                                                tr("Enregistrer et activer", "Save & activate"),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- Disconnect existing credentials ----
                if (engine.hasCredentials) {
                    OutlinedButton(
                        onClick = {
                            haptics.reject()
                            onDeleteCredentials()
                        },
                        enabled = !isSavingCredentials,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DotError),
                        border = BorderStroke(1.dp, DotError.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            tr("Déconnecter ${engine.name}", "Disconnect ${engine.name}"),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
