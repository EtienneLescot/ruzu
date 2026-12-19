package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import com.agydots.dot.BuildConfig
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
import androidx.compose.material3.TextButton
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
import com.agydots.dot.permissions.PermissionsSnapshot
import com.agydots.dot.ui.theme.DotAmber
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
import com.agydots.dot.ui.theme.RuzuShell
import com.agydots.dot.ui.theme.RuzuTextHi

private val FALLBACK_ENGINES = listOf(
    AcpEngineInfo("agy", "AGY (Antigravity)", "agy", installed = true, description = "Moteur par défaut"),
    AcpEngineInfo(
        id = "claude",
        name = "Claude Code",
        command = "claude",
        installed = false,
        description = "Agent Anthropic ACP",
        installable = true,
        packageName = "@zed-industries/claude-code-acp",
        envKeyName = "ANTHROPIC_API_KEY"
    ),
    AcpEngineInfo(
        id = "codex",
        name = "Codex CLI",
        command = "codex",
        installed = false,
        description = "Agent OpenAI ACP",
        installable = true,
        packageName = "@zed-industries/codex-acp",
        envKeyName = "OPENAI_API_KEY"
    ),
    AcpEngineInfo(
        id = "opencode",
        name = "OpenCode",
        command = "opencode",
        installed = false,
        description = "Agent open-source ACP",
        installable = true,
        packageName = "opencode-ai",
        envKeyName = "OPENROUTER_API_KEY"
    )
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
    installingEngineId: String?,
    isSavingEngineCredentials: Boolean,
    engineStatusMessage: String?,
    permissionsSnapshot: PermissionsSnapshot?,
    initialTab: Int = 0,
    activeRoutinesCount: Int = 0,
    activeConnectorsCount: Int = 0,
    memoriesArtifactsCount: Int = 0,
    focusEngines: Boolean = false,
    onSelectThemeMode: (String) -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    onOpenMemoryActivity: () -> Unit = {},
    onOpenLiveBrowser: () -> Unit = {},
    onOpenFrictionReport: () -> Unit = {},
    onOpenPermissions: () -> Unit,
    onSelectEngine: (String) -> Unit,
    onInstallEngine: (String) -> Unit,
    onSaveEngineCredentials: (engineId: String, apiKey: String) -> Unit,
    onDeleteEngineCredentials: (engineId: String) -> Unit,
    onDismiss: () -> Unit,
    onTest: (serverUrl: String, authToken: String) -> Unit,
    onSave: (serverUrl: String, authToken: String) -> Unit,
    onScanQr: () -> Unit = {},
    onResetThread: () -> Unit,
    onSwitchVm: () -> Unit = {},
    onOpenChromeSync: () -> Unit = {},
    authAndVaultContent: (@Composable () -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab.coerceIn(0, 1)) }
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Paramètres",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, DotBorder)
                ) {
                    val serverSuffix = health?.serverVersion?.takeIf { it.isNotBlank() }?.let { " · VM $it" }.orEmpty()
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})$serverSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = DotTextMuted,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // ---- Clean 2-Tab Selector: Général | Comptes & Coffre ----
            if (authAndVaultContent != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val tabs = listOf(
                        0 to "Général",
                        1 to if (activeConnectorsCount > 0) "Comptes & Coffre ($activeConnectorsCount)" else "Comptes & Coffre"
                    )
                    tabs.forEach { (idx, label) ->
                        val active = selectedTab == idx
                        Surface(
                            color = if (active) RuzuTextHi else DotSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (active) RuzuTextHi else DotBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedTab = idx }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) RuzuOnInk else DotText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            if (selectedTab == 1 && authAndVaultContent != null) {
                authAndVaultContent()
                Spacer(Modifier.height(16.dp))
            } else {
            // ---- Appearance (Auto OS by default, Light Paper / Dark Matsu) ----
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Apparence",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val options = listOf(
                            Triple(HubConfig.THEME_MODE_SYSTEM, "Auto (OS)", Icons.Rounded.SettingsBrightness),
                            Triple(HubConfig.THEME_MODE_LIGHT, "Clair", Icons.Rounded.LightMode),
                            Triple(HubConfig.THEME_MODE_DARK, "Sombre", Icons.Rounded.DarkMode)
                        )
                        options.forEach { (mode, label, icon) ->
                            val selected = config.themeMode == mode
                            Surface(
                                color = if (selected) RuzuTextHi else DotSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (selected) RuzuTextHi else DotBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectThemeMode(mode) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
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

            // ---- Native Permissions & App Links Entry Card ----
            val activePerms = permissionsSnapshot?.activeCount ?: 0
            val totalPerms = permissionsSnapshot?.totalTracked ?: 5
            val allPermsActive = permissionsSnapshot != null && activePerms >= totalPerms
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (allPermsActive) DotEmerald.copy(alpha = 0.45f) else DotBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenPermissions)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (allPermsActive) DotEmerald else DotAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Autorisations & Liens natifs",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            "Notifications E2EE, micro, biométrie, ruzu.me & test push",
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = if (allPermsActive) RuzuPositiveTint else RuzuAccentSoft,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            "$activePerms/$totalPerms actives",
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

            // ---- Discreet Routines & Background Watchers Control Card ----
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenRoutines)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = if (activeRoutinesCount > 0) DotEmerald else DotTextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Veilles & Routines",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            "Crée-les par chat · contrôle, pause ou supprime ici",
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (activeRoutinesCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = RuzuPositiveTint,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                "$activeRoutinesCount active${if (activeRoutinesCount > 1) "s" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DotEmerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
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

            // ---- Discreet Memory, Activity & Files Audit Card ----
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenMemoryActivity)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = DotEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Mémoire, Activité & Fichiers",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            "Géré par chat · consulter, effacer ou exporter ici",
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (memoriesArtifactsCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = RuzuPositiveTint,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                "$memoriesArtifactsCount",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DotEmerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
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

            // ---- Discreet Live Browser Fallback Entry ----
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenLiveBrowser)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        Icons.Rounded.Language,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Navigateur en direct (VM)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            "Aussi accessible directement dans le fil quand Ruzu navigue",
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // ---- Dogfooding Friction Reporter Card (100% local to user's VM) ----
            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenFrictionReport)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = DotAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Signaler une friction (Dogfooding)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            "Enregistre une note sur ta VM pour les prochaines itérations",
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(color = DotBorder)

            // ---- Multi-ACP Agent Engine Selector + Installer & API Keys ----
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (focusEngines) DotAmber else DotEmerald,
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
                    if (isSwitchingEngine || isSavingEngineCredentials) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = DotEmerald
                        )
                    }
                }
                Text(
                    "Installe et configure Claude Code, Codex ou OpenCode sur ta VM. Clés API chiffrées en AES-256-GCM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    effectiveEngines.forEach { engine ->
                        EngineOptionCard(
                            engine = engine,
                            isActive = engine.id == activeEngineId,
                            isSwitching = isSwitchingEngine,
                            isInstalling = engine.installing || installingEngineId == engine.id,
                            isAnyInstalling = installingEngineId != null,
                            isSavingCredentials = isSavingEngineCredentials,
                            onSelect = { onSelectEngine(engine.id) },
                            onInstall = { onInstallEngine(engine.id) },
                            onSaveCredentials = { key -> onSaveEngineCredentials(engine.id, key) },
                            onDeleteCredentials = { onDeleteEngineCredentials(engine.id) }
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
                val pushActive = health.push.fcmConfigured || health.push.apnsConfigured || health.push.relayConfigured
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
                            text = when {
                                health.push.relayConfigured -> "Push temps réel E2EE actif (relais push.ruzu.me)"
                                pushActive -> "Notifications push temps réel actives"
                                else -> "Notifications push : actives dès que l'app est ouverte"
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
    onSaveCredentials: (String) -> Unit,
    onDeleteCredentials: () -> Unit
) {
    var showApiKeyForm by remember(engine.id) { mutableStateOf(false) }
    var apiKeyInput by remember(engine.id) { mutableStateOf("") }

    val isSelectable = engine.installed || engine.id == "agy"
    val canTap = !isSwitching && !isInstalling && isSelectable && !isActive
    val supportsApiKey = engine.envKeyName != null || engine.id != "agy"

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) DotEmerald else DotBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = canTap, onClick = onSelect)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = engine.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelectable || isActive) RuzuTextHi else DotTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (engine.hasCredentials) {
                            Surface(
                                color = RuzuPositiveTint,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = engine.credentialHint?.let { "Clé · $it" } ?: "Clé API ✓",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = DotEmerald,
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
                    isInstalling -> {
                        Surface(
                            color = RuzuAccentSoft,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = DotAmber
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Installation…",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotAmber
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

            val showInstallButton = !engine.installed && engine.installable
            if (showInstallButton || supportsApiKey) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (showInstallButton) {
                        Button(
                            onClick = onInstall,
                            enabled = !isAnyInstalling && !isInstalling,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurface,
                                disabledContentColor = DotTextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isInstalling) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = DotTextMuted
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Installation…", style = MaterialTheme.typography.labelMedium)
                            } else {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text("Installer", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    if (supportsApiKey) {
                        OutlinedButton(
                            onClick = { showApiKeyForm = !showApiKeyForm },
                            enabled = !isSavingCredentials,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                            border = BorderStroke(
                                1.dp,
                                if (engine.hasCredentials) DotEmerald.copy(alpha = 0.55f) else DotBorder
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = if (showInstallButton) Modifier.weight(1f) else Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Rounded.Key,
                                contentDescription = null,
                                tint = if (engine.hasCredentials) DotEmerald else DotTextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (engine.hasCredentials) "Clé API · Modifier" else "Clé API",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showApiKeyForm) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(engine.envKeyName ?: "Clé API") },
                        placeholder = { Text("Colle ta clé API (chiffrée sur ta VM)", color = DotTextMuted) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                if (apiKeyInput.isNotBlank()) {
                                    onSaveCredentials(apiKeyInput.trim())
                                    apiKeyInput = ""
                                    showApiKeyForm = false
                                }
                            },
                            enabled = apiKeyInput.isNotBlank() && !isSavingCredentials,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RuzuTextHi,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurface,
                                disabledContentColor = DotTextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Enregistrer la clé", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                        }
                        if (engine.hasCredentials) {
                            TextButton(
                                onClick = {
                                    onDeleteCredentials()
                                    showApiKeyForm = false
                                },
                                enabled = !isSavingCredentials
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Supprimer la clé",
                                    tint = DotError,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Purger", color = DotError, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
