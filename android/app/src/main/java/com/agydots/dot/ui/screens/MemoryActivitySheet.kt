package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.ActivityLogRecord
import com.agydots.dot.data.ArtifactRecord
import com.agydots.dot.data.MemoryRecord
import com.agydots.dot.data.UserProfile
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.components.RuzuInlineSpinner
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
import com.agydots.dot.ui.theme.RuzuLineStrong
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun memoryCategories(locale: Locale): List<Pair<String, String>> = listOf(
    "preference" to L10n.tr("Préférence", "Preference", locale),
    "fact" to L10n.tr("Fait", "Fact", locale),
    "instruction" to L10n.tr("Consigne", "Instruction", locale),
    "contact" to L10n.tr("Contact", "Contact", locale),
    "goal" to L10n.tr("Objectif", "Goal", locale)
)

private fun activityCategories(locale: Locale): List<Pair<String, String>> = listOf(
    "all" to L10n.tr("Toutes", "All", locale),
    "sentinel" to "Sentinel",
    "connector" to L10n.tr("Connecteur", "Connector", locale),
    "browser" to L10n.tr("Navigateur", "Browser", locale),
    "routine" to L10n.tr("Veille", "Watcher", locale),
    "memory" to L10n.tr("Mémoire", "Memory", locale),
    "channel" to L10n.tr("Canal", "Channel", locale),
    "workspace" to "Workspace",
    "vault" to L10n.tr("Coffre", "Vault", locale)
)

private fun activityStatuses(locale: Locale): List<Pair<String, String>> = listOf(
    "all" to L10n.tr("Tous", "All", locale),
    "ok" to L10n.tr("Exécuté", "Completed", locale),
    "approved" to L10n.tr("Validé", "Approved", locale),
    "denied" to L10n.tr("Refusé / Bloqué", "Denied / Blocked", locale),
    "error" to L10n.tr("Erreur", "Error", locale)
)

private fun toneQuickOptions(locale: Locale): List<String> = listOf(
    L10n.tr("Direct et concis", "Direct and concise", locale),
    L10n.tr("Professionnel", "Professional", locale),
    L10n.tr("Chaleureux", "Warm", locale),
    L10n.tr("Technique", "Technical", locale)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryActivitySheet(
    memories: List<MemoryRecord>,
    userProfile: UserProfile = UserProfile(),
    isSavingProfile: Boolean = false,
    profileStatusMessage: String? = null,
    isConsolidatingMemories: Boolean = false,
    memoryStatusMessage: String? = null,
    activityLog: List<ActivityLogRecord>,
    artifacts: List<ArtifactRecord>,
    downloadingArtifactId: String?,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onSaveProfile: (
        displayName: String,
        tone: String,
        emailSignature: String,
        workContext: String,
        preferencesSummary: String
    ) -> Unit = { _, _, _, _, _ -> },
    onAddMemory: (content: String, category: String) -> Unit,
    onUpdateMemory: (id: String, content: String?, category: String?, pinned: Boolean?) -> Unit = { _, _, _, _ -> },
    onConsolidateMemories: () -> Unit = {},
    onExportMemories: (format: String) -> Unit = {},
    onDeleteMemory: (id: String) -> Unit,
    onExportActivityCsv: () -> Unit = {},
    onJumpToThread: (threadId: String) -> Unit = {},
    onOpenArtifact: (ArtifactRecord) -> Unit,
    onDeleteArtifact: (id: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uiLocale = currentUiLocale()
    val haptics = rememberRuzuHaptics()
    val memCategories = remember(uiLocale) { memoryCategories(uiLocale) }
    val actCategories = remember(uiLocale) { activityCategories(uiLocale) }
    val actStatuses = remember(uiLocale) { activityStatuses(uiLocale) }
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, 2)
    }

    // Memory tab state
    var newMemoryText by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("preference") }
    var memorySearchQuery by rememberSaveable { mutableStateOf("") }
    var memoryFilterCategory by rememberSaveable { mutableStateOf("all") }

    // Activity tab state
    var activitySearchQuery by rememberSaveable { mutableStateOf("") }
    var activityFilterCategory by rememberSaveable { mutableStateOf("all") }
    var activityFilterStatus by rememberSaveable { mutableStateOf("all") }

    val filteredMemories = remember(memories, memorySearchQuery, memoryFilterCategory) {
        val q = memorySearchQuery.trim().lowercase()
        memories.filter { mem ->
            val catOk = when (memoryFilterCategory) {
                "all" -> true
                "pinned" -> mem.pinned
                else -> mem.category.equals(memoryFilterCategory, ignoreCase = true)
            }
            val queryOk = q.isEmpty() ||
                mem.content.lowercase().contains(q) ||
                mem.category.lowercase().contains(q)
            catOk && queryOk
        }.sortedWith(compareByDescending<MemoryRecord> { it.pinned }.thenByDescending { it.updatedAt })
    }

    val filteredActivity = remember(activityLog, activitySearchQuery, activityFilterCategory, activityFilterStatus) {
        val q = activitySearchQuery.trim().lowercase()
        activityLog.filter { entry ->
            val catOk = activityFilterCategory == "all" ||
                entry.category.equals(activityFilterCategory, ignoreCase = true)
            val statusOk = when (activityFilterStatus) {
                "all" -> true
                "denied" -> entry.status.equals("denied", ignoreCase = true) ||
                    entry.status.equals("blocked", ignoreCase = true)
                "ok" -> entry.status.equals("ok", ignoreCase = true) ||
                    entry.status.equals("draft", ignoreCase = true)
                else -> entry.status.equals(activityFilterStatus, ignoreCase = true)
            }
            val queryOk = q.isEmpty() ||
                entry.title.lowercase().contains(q) ||
                entry.detail.lowercase().contains(q) ||
                entry.toolName.lowercase().contains(q) ||
                entry.category.lowercase().contains(q) ||
                (entry.engineId?.lowercase()?.contains(q) == true)
            catOk && statusOk && queryOk
        }
    }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                RuzuTonalIconBadge(
                    icon = when (selectedTab) {
                        0 -> Icons.Rounded.Psychology
                        1 -> Icons.Rounded.History
                        else -> Icons.Rounded.FolderOpen
                    },
                    tint = DotEmerald,
                    containerColor = RuzuPositiveTint,
                    borderColor = DotEmerald.copy(alpha = 0.3f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    when (selectedTab) {
                        0 -> tr("Ta mémoire privée", "Your private memory")
                        1 -> tr("Journal d'activité", "Activity log")
                        else -> tr("Fichiers & livrables", "Files & deliverables")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            // Segmented 3-tab selector: Memory · Activity · Files
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TabPillButton(
                    label = tr("Mémoire (${memories.size})", "Memory (${memories.size})"),
                    selected = selectedTab == 0,
                    onClick = {
                        haptics.tick()
                        selectedTab = 0
                    },
                    modifier = Modifier.weight(1f)
                )
                TabPillButton(
                    label = tr("Activité (${activityLog.size})", "Activity (${activityLog.size})"),
                    selected = selectedTab == 1,
                    onClick = {
                        haptics.tick()
                        selectedTab = 1
                    },
                    modifier = Modifier.weight(1f)
                )
                TabPillButton(
                    label = tr("Fichiers (${artifacts.size})", "Files (${artifacts.size})"),
                    selected = selectedTab == 2,
                    onClick = {
                        haptics.tick()
                        selectedTab = 2
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            when (selectedTab) {
                0 -> {
                    Text(
                        tr(
                            "Dis simplement à Ruzu dans le chat ce qu'il doit retenir, modifier ou oublier. Ici tu peux consulter, effacer ou exporter.",
                            "Just tell Ruzu in chat what to remember, update, or forget. Here you can inspect, delete, or export."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted
                    )

                    // Quick action toolbar: Consolidate + Export MD / JSON
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptics.confirm()
                                onConsolidateMemories()
                            },
                            enabled = !isConsolidatingMemories && memories.isNotEmpty(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DotEmerald),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            if (isConsolidatingMemories) {
                                RuzuInlineSpinner(
                                    size = 14.dp,
                                    color = DotEmerald
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Compress,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr("Consolider", "Consolidate"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = { onExportMemories("md") },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                            border = BorderStroke(1.dp, DotBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                tint = DotEmerald,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                tr("Export MD", "Export MD"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = { onExportMemories("json") },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                            border = BorderStroke(1.dp, DotBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(0.95f)
                        ) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = null,
                                tint = DotTextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "JSON",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    if (!memoryStatusMessage.isNullOrBlank()) {
                        Surface(
                            color = RuzuPositiveTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = memoryStatusMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = DotEmerald,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // Search bar + category filter chips
                    OutlinedTextField(
                        value = memorySearchQuery,
                        onValueChange = { memorySearchQuery = it },
                        singleLine = true,
                        placeholder = { Text(tr("Rechercher dans la mémoire…", "Search memory…"), color = DotTextMuted) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = DotTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (memorySearchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { memorySearchQuery = "" },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = tr("Effacer", "Clear"),
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = DotEmerald,
                            unfocusedBorderColor = RuzuLineStrong,
                            focusedTextColor = DotText,
                            unfocusedTextColor = DotText,
                            focusedContainerColor = DotSurfaceVariant,
                            unfocusedContainerColor = DotSurfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            containerColor = DotSurfaceVariant,
                            labelColor = DotTextMuted,
                            selectedContainerColor = RuzuPositiveTint,
                            selectedLabelColor = DotEmerald
                        )
                        listOf("all" to tr("Toutes", "All"), "pinned" to tr("Épinglées", "Pinned"))
                            .plus(memCategories)
                            .forEach { (key, label) ->
                                FilterChip(
                                    selected = memoryFilterCategory == key,
                                    onClick = { memoryFilterCategory = key },
                                    colors = chipColors,
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                    }

                    if (filteredMemories.isEmpty()) {
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    if (memories.isEmpty()) {
                                        tr("Aucune mémoire enregistrée", "No memories saved yet")
                                    } else {
                                        tr("Aucun souvenir correspondant", "No matching memories")
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (memories.isEmpty()) {
                                        tr(
                                            "Dis simplement à Ruzu dans la conversation ce qu'il doit retenir (ex. « Retiens que je préfère les vols le matin »).",
                                            "Just tell Ruzu in chat what to remember (e.g. \"Remember I prefer morning flights\")."
                                        )
                                    } else {
                                        tr(
                                            "Essaie un autre mot-clé ou réinitialise le filtre de catégorie.",
                                            "Try another keyword or reset the category filter."
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            filteredMemories.forEach { mem ->
                                MemoryItemCard(
                                    mem = mem,
                                    onTogglePin = {
                                        haptics.tick()
                                        onUpdateMemory(mem.id, null, null, !mem.pinned)
                                    },
                                    onSaveEdit = { newContent, newCat ->
                                        haptics.confirm()
                                        onUpdateMemory(mem.id, newContent, newCat, null)
                                    },
                                    onDelete = {
                                        haptics.reject()
                                        onDeleteMemory(mem.id)
                                    }
                                )
                            }
                        }
                    }
                }

                1 -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            tr(
                                "Audit transparent des actions, validations Sentinel, navigation et routines.",
                                "Transparent log of actions, Sentinel approvals, browsing, and routines."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onExportActivityCsv,
                            enabled = activityLog.isNotEmpty(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DotEmerald),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                tr("Exporter CSV", "Export CSV"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Search input
                    OutlinedTextField(
                        value = activitySearchQuery,
                        onValueChange = { activitySearchQuery = it },
                        singleLine = true,
                        placeholder = { Text(tr("Rechercher dans le journal…", "Search activity log…"), color = DotTextMuted) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = DotTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (activitySearchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { activitySearchQuery = "" },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = tr("Effacer", "Clear"),
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = DotEmerald,
                            unfocusedBorderColor = RuzuLineStrong,
                            focusedTextColor = DotText,
                            unfocusedTextColor = DotText,
                            focusedContainerColor = DotSurfaceVariant,
                            unfocusedContainerColor = DotSurfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Category filter chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            containerColor = DotSurfaceVariant,
                            labelColor = DotTextMuted,
                            selectedContainerColor = RuzuPositiveTint,
                            selectedLabelColor = DotEmerald
                        )
                        actCategories.forEach { (key, label) ->
                            FilterChip(
                                selected = activityFilterCategory == key,
                                onClick = { activityFilterCategory = key },
                                colors = chipColors,
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    // Status filter chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            containerColor = DotSurfaceVariant,
                            labelColor = DotTextMuted,
                            selectedContainerColor = RuzuAccentSoft,
                            selectedLabelColor = DotAmber
                        )
                        actStatuses.forEach { (key, label) ->
                            FilterChip(
                                selected = activityFilterStatus == key,
                                onClick = { activityFilterStatus = key },
                                colors = chipColors,
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    if (filteredActivity.isEmpty()) {
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    if (activityLog.isEmpty()) {
                                        tr("Aucune activité récente", "No recent activity")
                                    } else {
                                        tr("Aucune action correspondante", "No matching actions")
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (activityLog.isEmpty()) {
                                        tr(
                                            "Dès que Ruzu lit une page web, consulte un connecteur ou demande une validation Sentinel, l'action apparaît ici.",
                                            "Whenever Ruzu reads a web page, uses a service, or requests a Sentinel approval, it appears here."
                                        )
                                    } else {
                                        tr(
                                            "Essaie d'élargir les filtres de catégorie ou de statut.",
                                            "Try broadening your category or status filters."
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            filteredActivity.forEach { entry ->
                                ActivityItemCard(
                                    entry = entry,
                                    onJumpToThread = onJumpToThread
                                )
                            }
                        }
                    }
                }

                else -> {
                    Text(
                        tr(
                            "Rapports, tableaux CSV, synthèses et fichiers créés par Ruzu sur ton serveur privé — prêts à ouvrir ou partager.",
                            "Reports, CSV spreadsheets, summaries, and files created by Ruzu on your private server — ready to open or share."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted
                    )

                    if (artifacts.isEmpty()) {
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    tr("Aucun fichier disponible", "No files yet"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    tr(
                                        "Demande à Ruzu de préparer un comparatif CSV, un compte-rendu ou un rapport et retrouve-le ici.",
                                        "Ask Ruzu to create a CSV comparison, summary, or report and find it here."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            artifacts.forEach { artifact ->
                                ArtifactItemCard(
                                    artifact = artifact,
                                    isDownloading = downloadingArtifactId == artifact.id,
                                    onOpen = {
                                        haptics.tap()
                                        onOpenArtifact(artifact)
                                    },
                                    onDelete = {
                                        haptics.reject()
                                        onDeleteArtifact(artifact.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun UserProfileStyleCard(
    profile: UserProfile,
    isSaving: Boolean,
    statusMessage: String?,
    onSave: (
        displayName: String,
        tone: String,
        emailSignature: String,
        workContext: String,
        preferencesSummary: String
    ) -> Unit
) {
    val uiLocale = currentUiLocale()
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val toneOptions = remember(uiLocale) { toneQuickOptions(uiLocale) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var displayName by remember(profile) { mutableStateOf(profile.displayName) }
    var tone by remember(profile) { mutableStateOf(profile.tone) }
    var emailSignature by remember(profile) { mutableStateOf(profile.emailSignature) }
    var workContext by remember(profile) { mutableStateOf(profile.workContext) }
    var preferencesSummary by remember(profile) { mutableStateOf(profile.preferencesSummary) }

    val summaryLine = remember(profile, uiLocale) {
        listOf(profile.displayName, profile.tone, profile.workContext)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank {
                L10n.tr(
                    "Personnalise ton nom, ton style et ta signature",
                    "Customize your name, tone, and email signature",
                    uiLocale
                )
            }
    }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, if (expanded) DotEmerald.copy(alpha = 0.6f) else DotBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp)
            ) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    tint = DotEmerald,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Mon Profil & Style", "My Profile & Style"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi
                    )
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = DotTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) tr("Réduire", "Collapse") else tr("Ouvrir", "Expand"),
                    tint = DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DotEmerald,
                        unfocusedBorderColor = RuzuLineStrong,
                        focusedTextColor = DotText,
                        unfocusedTextColor = DotText
                    )
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text(tr("Prénom / Nom", "Name")) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tone,
                        onValueChange = { tone = it },
                        label = { Text(tr("Ton préféré", "Preferred tone")) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            containerColor = DotSurface,
                            labelColor = DotTextMuted,
                            selectedContainerColor = RuzuPositiveTint,
                            selectedLabelColor = DotEmerald
                        )
                        toneOptions.forEach { preset ->
                            FilterChip(
                                selected = tone.equals(preset, ignoreCase = true),
                                onClick = { tone = preset },
                                colors = chipColors,
                                label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = emailSignature,
                        onValueChange = { emailSignature = it },
                        label = { Text(tr("Signature email", "Email signature")) },
                        minLines = 2,
                        maxLines = 3,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = workContext,
                        onValueChange = { workContext = it },
                        label = { Text(tr("Contexte pro / perso", "Work / personal context")) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = preferencesSummary,
                        onValueChange = { preferencesSummary = it },
                        label = { Text(tr("Préférences clés", "Key preferences")) },
                        minLines = 2,
                        maxLines = 3,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!statusMessage.isNullOrBlank()) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = DotEmerald
                        )
                    }

                    Button(
                        onClick = {
                            haptics.confirm()
                            onSave(displayName, tone, emailSignature, workContext, preferencesSummary)
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RuzuTextHi,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurface,
                            disabledContentColor = DotTextMuted
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSaving) {
                            RuzuInlineSpinner(size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Enregistrement…", "Saving…"), fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Enregistrer le profil", "Save profile"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabPillButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) RuzuPositiveTint else DotSurfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) DotEmerald else DotBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) DotEmerald else DotTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ArtifactItemCard(
    artifact: ArtifactRecord,
    isDownloading: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val uiLocale = currentUiLocale()
    val icon = remember(artifact.mimeType, artifact.filename) {
        artifactIconFor(artifact.mimeType, artifact.filename)
    }
    val sizeText = remember(artifact.sizeBytes, uiLocale) { formatFileSize(artifact.sizeBytes, uiLocale) }
    val timeText = remember(artifact.createdAt, uiLocale) { formatRelativeTimestamp(artifact.createdAt, uiLocale) }
    val displayTitle = artifact.title.ifBlank { artifact.filename }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = DotEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            artifact.filename.takeIf { it != displayTitle },
                            sizeText.takeIf { it.isNotBlank() },
                            timeText.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = DotTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = tr("Supprimer le fichier", "Delete file"),
                        tint = DotError,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = onOpen,
                enabled = !isDownloading,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = RuzuTextHi,
                    disabledContentColor = DotTextMuted
                ),
                border = BorderStroke(1.dp, DotBorder),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isDownloading) {
                    RuzuInlineSpinner(
                        size = 16.dp,
                        color = DotEmerald
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Téléchargement…", "Downloading…"), style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = null,
                        tint = DotEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Ouvrir / Partager", "Open / Share"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun artifactIconFor(mimeType: String, filename: String): ImageVector {
    val lowerMime = mimeType.lowercase()
    val lowerName = filename.lowercase()
    return when {
        lowerMime.contains("csv") || lowerMime.contains("spreadsheet") ||
            lowerName.endsWith(".csv") || lowerName.endsWith(".xlsx") -> Icons.Rounded.TableChart
        lowerMime.contains("pdf") || lowerName.endsWith(".pdf") -> Icons.Rounded.PictureAsPdf
        lowerMime.startsWith("image/") || lowerName.endsWith(".png") ||
            lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") -> Icons.Rounded.Image
        lowerMime.contains("markdown") || lowerMime.startsWith("text/") ||
            lowerName.endsWith(".md") || lowerName.endsWith(".txt") -> Icons.Rounded.Description
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }
}

fun formatFileSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
    if (bytes <= 0L) return ""
    val numLoc = L10n.numberLocale(locale)
    return when {
        bytes < 1024L -> L10n.tr("$bytes o", "$bytes B", locale)
        bytes < 1024L * 1024L -> String.format(numLoc, L10n.tr("%.1f Ko", "%.1f KB", locale), bytes / 1024.0)
        else -> String.format(numLoc, L10n.tr("%.1f Mo", "%.1f MB", locale), bytes / (1024.0 * 1024.0))
    }
}

@Composable
private fun MemoryItemCard(
    mem: MemoryRecord,
    onTogglePin: () -> Unit,
    onSaveEdit: (content: String, category: String) -> Unit,
    onDelete: () -> Unit
) {
    val uiLocale = currentUiLocale()
    val memCategories = remember(uiLocale) { memoryCategories(uiLocale) }
    val categoryLabel = memCategories.firstOrNull { it.first == mem.category }?.second ?: tr("Fait", "Fact")
    var isEditing by remember(mem.id) { mutableStateOf(false) }
    var editDraft by remember(mem.id, mem.content) { mutableStateOf(mem.content) }
    var editCategory by remember(mem.id, mem.category) { mutableStateOf(mem.category) }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (mem.pinned) DotAmber.copy(alpha = 0.55f) else DotBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (mem.pinned) {
                            Surface(
                                color = RuzuAccentSoft,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = tr("Épinglé", "Pinned"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DotAmber,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Surface(
                            color = RuzuPositiveTint,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = categoryLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = DotEmerald,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = if (mem.source == "user") tr("Toi", "You") else "Ruzu",
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                    }
                    if (!isEditing) {
                        Text(
                            text = mem.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DotText
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onTogglePin, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = if (mem.pinned) tr("Désépingler", "Unpin") else tr("Épingler", "Pin"),
                            tint = if (mem.pinned) DotAmber else DotTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (isEditing) {
                                isEditing = false
                            } else {
                                editDraft = mem.content
                                editCategory = mem.category
                                isEditing = true
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            if (isEditing) Icons.Rounded.Close else Icons.Rounded.Edit,
                            contentDescription = if (isEditing) tr("Annuler", "Cancel") else tr("Modifier", "Edit"),
                            tint = DotTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = tr("Oublier", "Forget"),
                            tint = DotError,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (isEditing) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    OutlinedTextField(
                        value = editDraft,
                        onValueChange = { editDraft = it },
                        minLines = 2,
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = DotEmerald,
                            unfocusedBorderColor = RuzuLineStrong,
                            focusedTextColor = DotText,
                            unfocusedTextColor = DotText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            containerColor = DotSurface,
                            labelColor = DotTextMuted,
                            selectedContainerColor = RuzuPositiveTint,
                            selectedLabelColor = DotEmerald
                        )
                        memCategories.forEach { (key, label) ->
                            FilterChip(
                                selected = editCategory == key,
                                onClick = { editCategory = key },
                                colors = chipColors,
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val clean = editDraft.trim()
                            if (clean.isNotEmpty()) {
                                onSaveEdit(clean, editCategory)
                                isEditing = false
                            }
                        },
                        enabled = editDraft.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Enregistrer", "Save"), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityItemCard(
    entry: ActivityLogRecord,
    onJumpToThread: (String) -> Unit
) {
    val uiLocale = currentUiLocale()
    val (statusLabel, statusBg, statusFg, icon) = when (entry.status) {
        "approved" -> Quad(tr("Validé Sentinel", "Sentinel Approved"), RuzuPositiveTint, DotEmerald, Icons.Rounded.Shield)
        "draft" -> Quad(tr("Brouillon", "Draft"), RuzuPositiveTint, DotEmerald, Icons.Rounded.CheckCircle)
        "denied" -> Quad(tr("Refusé", "Denied"), RuzuAccentSoft, DotAmber, Icons.Rounded.Shield)
        "blocked" -> Quad(tr("Bloqué", "Blocked"), RuzuAccentSoft, DotAmber, Icons.Rounded.Shield)
        "error" -> Quad(tr("Erreur", "Error"), DotError.copy(alpha = 0.16f), DotError, Icons.Rounded.ErrorOutline)
        else -> Quad(tr("Exécuté", "Completed"), RuzuPositiveTint, DotEmerald, Icons.Rounded.AutoAwesome)
    }

    val timeLabel = remember(entry.createdAt, uiLocale) { formatRelativeTimestamp(entry.createdAt, uiLocale) }
    val durationLabel = remember(entry.durationMs, uiLocale) { formatActivityDuration(entry.durationMs, uiLocale) }
    val threadId = entry.threadId?.takeIf { it.isNotBlank() }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (threadId != null) {
                    Modifier.clickable { onJumpToThread(threadId) }
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(icon, contentDescription = null, tint = statusFg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(color = statusBg, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusFg,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (timeLabel.isNotBlank()) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = DotTextMuted.copy(alpha = 0.8f)
                    )
                }
                if (durationLabel != null) {
                    Surface(
                        color = DotSurface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, DotBorder)
                    ) {
                        Text(
                            text = durationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                val engineLabel = entry.engineId?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
                if (engineLabel != null) {
                    Surface(
                        color = DotSurface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, DotBorder)
                    ) {
                        Text(
                            text = engineLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = DotEmerald,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (threadId != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = tr("Voir le fil", "Open thread"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DotEmerald
                        )
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = DotEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatActivityDuration(durationMs: Long?, locale: Locale = Locale.getDefault()): String? {
    if (durationMs == null || durationMs <= 0L) return null
    return if (durationMs < 1_000L) {
        "${durationMs} ms"
    } else {
        String.format(L10n.numberLocale(locale), "%.1f s", durationMs / 1000.0)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private fun formatRelativeTimestamp(ts: Long, locale: Locale = Locale.getDefault()): String {
    if (ts <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - ts).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    return when {
        mins < 1L -> L10n.tr("À l'instant", "Just now", locale)
        mins < 60L -> L10n.tr("Il y a ${mins} min", "${mins} min ago", locale)
        mins < 24L * 60L -> L10n.tr("Il y a ${mins / 60L} h", "${mins / 60L} h ago", locale)
        else -> {
            val pattern = if (L10n.isFr(locale)) "dd MMM · HH:mm" else "MMM d · HH:mm"
            SimpleDateFormat(pattern, L10n.localeFor(locale)).format(Date(ts))
        }
    }
}
