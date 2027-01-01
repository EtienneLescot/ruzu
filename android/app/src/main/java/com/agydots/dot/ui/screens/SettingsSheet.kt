package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuMorphingLoader
import com.agydots.dot.ui.components.RuzuSheetDragHandle
import com.agydots.dot.ui.components.RuzuSheetShape
import com.agydots.dot.ui.components.RuzuTonalIconBadge
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.currentUiLocale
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
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.ruzuPressScale

private fun fallbackEngines(locale: java.util.Locale): List<AcpEngineInfo> = listOf(
    AcpEngineInfo(
        "agy",
        "AGY (Antigravity)",
        "agy",
        installed = true,
        description = L10n.tr("IA par défaut · navigation et tâches autonomes", "Default AI · browsing and autonomous tasks", locale)
    ),
    AcpEngineInfo(
        id = "claude",
        name = "Claude Code",
        command = "claude",
        installed = false,
        description = L10n.tr("Claude (Anthropic) · analyse approfondie et code", "Claude (Anthropic) · deep analysis and coding", locale),
        installable = true,
        packageName = "@zed-industries/claude-code-acp",
        envKeyName = "ANTHROPIC_API_KEY"
    ),
    AcpEngineInfo(
        id = "codex",
        name = "Codex CLI",
        command = "codex",
        installed = false,
        description = L10n.tr("ChatGPT / Codex (OpenAI) · automatisation et scripts", "ChatGPT / Codex (OpenAI) · automation and scripts", locale),
        installable = true,
        packageName = "@zed-industries/codex-acp",
        envKeyName = "OPENAI_API_KEY"
    ),
    AcpEngineInfo(
        id = "opencode",
        name = "OpenCode",
        command = "opencode",
        installed = false,
        description = L10n.tr("IA open-source multi-modèles", "Open-source multi-model AI", locale),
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
    val uiLocale = currentUiLocale()
    val haptics = rememberRuzuHaptics()
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab.coerceIn(0, 1)) }
    var serverUrl by remember(config.serverUrl) { mutableStateOf(config.serverUrl) }
    var authToken by remember(config.authToken) { mutableStateOf(config.authToken) }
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
                    tr("Paramètres", "Settings"),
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
                    val serverLabel = tr("Serveur", "Server")
                    val serverSuffix = health?.serverVersion?.takeIf { it.isNotBlank() }?.let { " · $serverLabel $it" }.orEmpty()
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})$serverSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = DotTextMuted,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // ---- Clean 2-Tab Selector: Général/General | Comptes & Coffre/Accounts & Vault ----
            if (authAndVaultContent != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val tabs = listOf(
                        0 to tr("Général", "General"),
                        1 to if (activeConnectorsCount > 0) {
                            tr("Comptes & Coffre ($activeConnectorsCount)", "Accounts & Vault ($activeConnectorsCount)")
                        } else {
                            tr("Comptes & Coffre", "Accounts & Vault")
                        }
                    )
                    tabs.forEach { (idx, label) ->
                        val active = selectedTab == idx
                        Surface(
                            color = if (active) RuzuTextHi else DotSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (active) RuzuTextHi else DotBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    haptics.tick()
                                    selectedTab = idx
                                }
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
                        tr("Apparence", "Appearance"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val options = listOf(
                            Triple(HubConfig.THEME_MODE_SYSTEM, tr("Auto (OS)", "Auto (OS)"), Icons.Rounded.SettingsBrightness),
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
            val permsInteraction = remember { MutableInteractionSource() }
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
                    if (allPermsActive) DotEmerald.copy(alpha = 0.45f) else DotBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .ruzuPressScale(permsInteraction, pressedScale = 0.98f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    RuzuTonalIconBadge(
                        icon = Icons.Rounded.Shield,
                        tint = if (allPermsActive) DotEmerald else DotAmber,
                        containerColor = if (allPermsActive) RuzuPositiveTint else RuzuAccentSoft,
                        borderColor = (if (allPermsActive) DotEmerald else DotAmber).copy(alpha = 0.3f),
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            tr("Autorisations & Liens natifs", "Permissions & Native Links"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            tr(
                                "Notifications chiffrées, micro, biométrie, ruzu.me & test",
                                "Encrypted alerts, mic, biometrics, ruzu.me & test"
                            ),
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
                            tr("$activePerms/$totalPerms actives", "$activePerms/$totalPerms active"),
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
            val routinesInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    haptics.tick()
                    onOpenRoutines()
                },
                interactionSource = routinesInteraction,
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .ruzuPressScale(routinesInteraction, pressedScale = 0.98f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    RuzuTonalIconBadge(
                        icon = Icons.Rounded.Schedule,
                        tint = if (activeRoutinesCount > 0) DotEmerald else DotTextMuted,
                        containerColor = if (activeRoutinesCount > 0) RuzuPositiveTint else DotSurface,
                        borderColor = if (activeRoutinesCount > 0) DotEmerald.copy(alpha = 0.3f) else DotBorder,
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            tr("Veilles & Routines", "Watchers & Routines"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            tr(
                                "Crée-les par chat · contrôle, pause ou supprime ici",
                                "Create them in chat · manage, pause, or delete here"
                            ),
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
                                tr(
                                    "$activeRoutinesCount active${if (activeRoutinesCount > 1) "s" else ""}",
                                    "$activeRoutinesCount active"
                                ),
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
            val memoryInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    haptics.tick()
                    onOpenMemoryActivity()
                },
                interactionSource = memoryInteraction,
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .ruzuPressScale(memoryInteraction, pressedScale = 0.98f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    RuzuTonalIconBadge(
                        icon = Icons.Rounded.Psychology,
                        tint = DotEmerald,
                        containerColor = RuzuPositiveTint,
                        borderColor = DotEmerald.copy(alpha = 0.3f),
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            tr("Mémoire, Activité & Fichiers", "Memory, Activity & Files"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            tr(
                                "Géré par chat · consulter, effacer ou exporter ici",
                                "Managed via chat · view, delete, or export here"
                            ),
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
            val browserInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    haptics.tick()
                    onOpenLiveBrowser()
                },
                interactionSource = browserInteraction,
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .ruzuPressScale(browserInteraction, pressedScale = 0.98f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    RuzuTonalIconBadge(
                        icon = Icons.Rounded.Language,
                        tint = DotTextMuted,
                        containerColor = DotSurface,
                        borderColor = DotBorder,
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            tr("Navigateur en direct", "Live Browser"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            tr(
                                "Aussi accessible directement dans le fil quand Ruzu navigue",
                                "Also available directly in the thread when Ruzu browses"
                            ),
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
            val frictionInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    haptics.tick()
                    onOpenFrictionReport()
                },
                interactionSource = frictionInteraction,
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .ruzuPressScale(frictionInteraction, pressedScale = 0.98f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    RuzuTonalIconBadge(
                        icon = Icons.Rounded.BugReport,
                        tint = DotAmber,
                        containerColor = RuzuAccentSoft,
                        borderColor = DotAmber.copy(alpha = 0.3f),
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            tr("Signaler une friction", "Report feedback"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi
                        )
                        Text(
                            tr(
                                "Enregistre une note privée sur ton serveur pour les prochaines versions",
                                "Save a private note on your server for upcoming improvements"
                            ),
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

            // ---- AI Engine Selector + Installer & API Keys ----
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
                        tr("Ton IA", "Your AI"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSwitchingEngine || isSavingEngineCredentials) {
                        RuzuMorphingLoader(
                            size = 18.dp,
                            color = DotEmerald
                        )
                    }
                }
                Text(
                    tr(
                        "L'IA de ton choix (Gemini, Claude, ChatGPT…) sur ton serveur privé. Clés API chiffrées localement.",
                        "Your AI of choice (Gemini, Claude, ChatGPT…) on your private server. API keys are encrypted locally."
                    ),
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
                tr("Connexion à ton serveur privé", "Private server connection"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
            )

            Button(
                onClick = {
                    haptics.tap()
                    onScanQr()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = RuzuTextHi,
                    contentColor = RuzuOnInk
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Scanner un QR code d'appairage", "Scan pairing QR code"), fontWeight = FontWeight.SemiBold)
            }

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
                label = { Text(tr("Jeton d'accès (optionnel sur Tailscale)", "Access token (optional on Tailscale)")) },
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
                                health.push.relayConfigured -> tr(
                                    "Notifications temps réel chiffrées actives (push.ruzu.me)",
                                    "Encrypted real-time notifications active (push.ruzu.me)"
                                )
                                pushActive -> tr(
                                    "Notifications push temps réel actives",
                                    "Real-time push notifications active"
                                )
                                else -> tr(
                                    "Notifications actives dès que l'app est ouverte",
                                    "Notifications active while the app is open"
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pushActive) DotEmerald else DotTextMuted
                        )
                    }
                }
            }

            if (!testStatus.isNullOrBlank()) {
                val isSuccess = testStatus.startsWith("Connexion réussie") || testStatus.startsWith("Connected")
                val color = if (isSuccess) DotEmerald else DotTextMuted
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
                        disabledContainerColor = DotSurfaceVariant,
                        disabledContentColor = DotTextMuted
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("Enregistrer", "Save"), fontWeight = FontWeight.SemiBold)
                }
            }

            OutlinedButton(
                onClick = onOpenChromeSync,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Synchronisation Chrome (avancé)", "Chrome Sync (advanced)"))
            }

            OutlinedButton(
                onClick = onSwitchVm,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Changer de serveur (écran d'accueil)", "Switch server (welcome screen)"))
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
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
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
            .clickable(enabled = canTap) {
                haptics.confirm()
                onSelect()
            }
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
                                    text = engine.credentialHint?.let { tr("Clé · $it", "Key · $it") } ?: tr("Clé API ✓", "API Key ✓"),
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
                                    tr("Actif", "Active"),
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
                    isSelectable -> {
                        Surface(
                            color = DotSurface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, DotBorder)
                        ) {
                            Text(
                                if (engine.installed) tr("Installé", "Installed") else tr("Par défaut", "Default"),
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
            if (showInstallButton || supportsApiKey) {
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
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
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
                                Text(tr("Installer", "Install"), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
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
                                if (engine.hasCredentials) tr("Clé API · Modifier", "API Key · Edit") else tr("Clé API", "API Key"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showApiKeyForm,
                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                if (apiKeyInput.isNotBlank()) {
                                    haptics.confirm()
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
                            Text(tr("Enregistrer la clé", "Save key"), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                        }
                        if (engine.hasCredentials) {
                            TextButton(
                                onClick = {
                                    haptics.reject()
                                    onDeleteCredentials()
                                    showApiKeyForm = false
                                },
                                enabled = !isSavingCredentials
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = tr("Supprimer la clé", "Delete key"),
                                    tint = DotError,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(tr("Supprimer", "Remove"), color = DotError, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
