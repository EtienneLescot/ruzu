package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.CircularProgressIndicator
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
import com.agydots.dot.ui.theme.RuzuLineStrong
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MEMORY_CATEGORIES = listOf(
    "preference" to "Préférence",
    "fact" to "Fait",
    "instruction" to "Consigne",
    "contact" to "Contact",
    "goal" to "Objectif"
)

private val ACTIVITY_CATEGORIES = listOf(
    "all" to "Toutes",
    "sentinel" to "Sentinel",
    "connector" to "Connecteur",
    "browser" to "Navigateur",
    "routine" to "Veille",
    "memory" to "Mémoire",
    "channel" to "Canal",
    "workspace" to "Workspace",
    "vault" to "Vault"
)

private val ACTIVITY_STATUSES = listOf(
    "all" to "Tous",
    "ok" to "Exécuté",
    "approved" to "Validé",
    "denied" to "Refusé / Bloqué",
    "error" to "Erreur"
)

private val TONE_QUICK_OPTIONS = listOf(
    "Direct et concis",
    "Professionnel",
    "Chaleureux",
    "Technique"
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
                Icon(
                    when (selectedTab) {
                        0 -> Icons.Rounded.Psychology
                        1 -> Icons.Rounded.History
                        else -> Icons.Rounded.FolderOpen
                    },
                    contentDescription = null,
                    tint = DotEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    when (selectedTab) {
                        0 -> "Mémoire souveraine"
                        1 -> "Journal d'activité"
                        else -> "Fichiers & livrables"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            // Segmented 3-tab selector: Mémoire · Activité · Fichiers
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TabPillButton(
                    label = "Mémoire (${memories.size})",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                TabPillButton(
                    label = "Activité (${activityLog.size})",
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.weight(1f)
                )
                TabPillButton(
                    label = "Fichiers (${artifacts.size})",
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    modifier = Modifier.weight(1f)
                )
            }

            when (selectedTab) {
                0 -> {
                    // Collapsible "Mon Profil & Style" card
                    UserProfileStyleCard(
                        profile = userProfile,
                        isSaving = isSavingProfile,
                        statusMessage = profileStatusMessage,
                        onSave = onSaveProfile
                    )

                    // Quick action toolbar: Consolidate + Export MD / JSON
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onConsolidateMemories,
                            enabled = !isConsolidatingMemories && memories.isNotEmpty(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DotEmerald),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            if (isConsolidatingMemories) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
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
                                "Consolider",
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
                                "Export MD",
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
                        placeholder = { Text("Rechercher dans la mémoire…", color = DotTextMuted) },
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
                                        contentDescription = "Effacer",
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
                        listOf("all" to "Toutes", "pinned" to "Épinglées")
                            .plus(MEMORY_CATEGORIES)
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
                                    if (memories.isEmpty()) "Aucune mémoire enregistrée" else "Aucun souvenir correspondant",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (memories.isEmpty()) {
                                        "Dis simplement à Ruzu ce qu'il doit retenir dans le fil (ex : « Retiens que j'habite à Lyon ») ou ajoute une note ci-dessous."
                                    } else {
                                        "Essaie un autre mot-clé ou réinitialise le filtre de catégorie."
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
                                    onTogglePin = { onUpdateMemory(mem.id, null, null, !mem.pinned) },
                                    onSaveEdit = { newContent, newCat ->
                                        onUpdateMemory(mem.id, newContent, newCat, null)
                                    },
                                    onDelete = { onDeleteMemory(mem.id) }
                                )
                            }
                        }
                    }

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
                            OutlinedTextField(
                                value = newMemoryText,
                                onValueChange = { newMemoryText = it },
                                placeholder = {
                                    Text(
                                        "Ajouter : ex. Je préfère les vols directs le matin",
                                        color = DotTextMuted
                                    )
                                },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp),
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
                                MEMORY_CATEGORIES.forEach { (key, label) ->
                                    FilterChip(
                                        selected = selectedCategory == key,
                                        onClick = { selectedCategory = key },
                                        colors = chipColors,
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    if (newMemoryText.isNotBlank()) {
                                        onAddMemory(newMemoryText.trim(), selectedCategory)
                                        newMemoryText = ""
                                    }
                                },
                                enabled = newMemoryText.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RuzuTextHi,
                                    contentColor = RuzuOnInk,
                                    disabledContainerColor = DotSurface,
                                    disabledContentColor = DotTextMuted
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mémoriser", fontWeight = FontWeight.SemiBold)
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
                            "Audit transparent des actions, validations Sentinel, navigation et routines.",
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
                                "Exporter CSV",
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
                        placeholder = { Text("Rechercher dans le journal…", color = DotTextMuted) },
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
                                        contentDescription = "Effacer",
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
                        ACTIVITY_CATEGORIES.forEach { (key, label) ->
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
                        ACTIVITY_STATUSES.forEach { (key, label) ->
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
                                    if (activityLog.isEmpty()) "Aucune activité récente" else "Aucune action correspondante",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (activityLog.isEmpty()) {
                                        "Dès que Ruzu lit une page web, consulte un connecteur ou demande une validation Sentinel, l'action apparaît ici."
                                    } else {
                                        "Essaie d'élargir les filtres de catégorie ou de statut."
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
                        "Rapports, tableaux CSV, synthèses et fichiers publiés par Ruzu depuis ta VM — prêts à ouvrir ou partager.",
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
                                    "Aucun fichier disponible",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "Demande à Ruzu de préparer un comparatif CSV, un compte-rendu ou un rapport et retrouve-le ici.",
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
                                    onOpen = { onOpenArtifact(artifact) },
                                    onDelete = { onDeleteArtifact(artifact.id) }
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
    var expanded by rememberSaveable { mutableStateOf(false) }
    var displayName by remember(profile) { mutableStateOf(profile.displayName) }
    var tone by remember(profile) { mutableStateOf(profile.tone) }
    var emailSignature by remember(profile) { mutableStateOf(profile.emailSignature) }
    var workContext by remember(profile) { mutableStateOf(profile.workContext) }
    var preferencesSummary by remember(profile) { mutableStateOf(profile.preferencesSummary) }

    val summaryLine = remember(profile) {
        listOf(profile.displayName, profile.tone, profile.workContext)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "Personnalise ton nom, ton style et ta signature" }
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
                        text = "Mon Profil & Style",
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
                    contentDescription = if (expanded) "Réduire" else "Ouvrir",
                    tint = DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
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
                        label = { Text("Prénom / Nom") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tone,
                        onValueChange = { tone = it },
                        label = { Text("Ton préféré") },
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
                        TONE_QUICK_OPTIONS.forEach { preset ->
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
                        label = { Text("Signature email") },
                        minLines = 2,
                        maxLines = 3,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = workContext,
                        onValueChange = { workContext = it },
                        label = { Text("Contexte pro / perso") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = preferencesSummary,
                        onValueChange = { preferencesSummary = it },
                        label = { Text("Préférences clés") },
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
                            onSave(displayName, tone, emailSignature, workContext, preferencesSummary)
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RuzuTextHi,
                            contentColor = RuzuOnInk
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = RuzuOnInk
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Enregistrement…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enregistrer le profil", fontWeight = FontWeight.SemiBold)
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
    val icon = remember(artifact.mimeType, artifact.filename) {
        artifactIconFor(artifact.mimeType, artifact.filename)
    }
    val sizeText = remember(artifact.sizeBytes) { formatFileSize(artifact.sizeBytes) }
    val timeText = remember(artifact.createdAt) { formatRelativeTimestamp(artifact.createdAt) }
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
                        contentDescription = "Supprimer le fichier",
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
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = DotEmerald
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Téléchargement…", style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = null,
                        tint = DotEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Ouvrir / Partager", fontWeight = FontWeight.SemiBold)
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

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes < 1024L -> "$bytes o"
        bytes < 1024L * 1024L -> String.format(Locale.FRANCE, "%.1f Ko", bytes / 1024.0)
        else -> String.format(Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024.0))
    }
}

@Composable
private fun MemoryItemCard(
    mem: MemoryRecord,
    onTogglePin: () -> Unit,
    onSaveEdit: (content: String, category: String) -> Unit,
    onDelete: () -> Unit
) {
    val categoryLabel = MEMORY_CATEGORIES.firstOrNull { it.first == mem.category }?.second ?: "Fait"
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
                                    text = "Épinglé",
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
                            text = if (mem.source == "user") "Toi" else "Ruzu",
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
                            contentDescription = if (mem.pinned) "Désépingler" else "Épingler",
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
                            contentDescription = if (isEditing) "Annuler" else "Modifier",
                            tint = DotTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Oublier",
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
                        MEMORY_CATEGORIES.forEach { (key, label) ->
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
                        Text("Enregistrer", fontWeight = FontWeight.SemiBold)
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
    val (statusLabel, statusBg, statusFg, icon) = when (entry.status) {
        "approved" -> Quad("Validé Sentinel", RuzuPositiveTint, DotEmerald, Icons.Rounded.Shield)
        "draft" -> Quad("Brouillon", RuzuPositiveTint, DotEmerald, Icons.Rounded.CheckCircle)
        "denied" -> Quad("Refusé", RuzuAccentSoft, DotAmber, Icons.Rounded.Shield)
        "blocked" -> Quad("Bloqué", RuzuAccentSoft, DotAmber, Icons.Rounded.Shield)
        "error" -> Quad("Erreur", DotError.copy(alpha = 0.16f), DotError, Icons.Rounded.ErrorOutline)
        else -> Quad("Exécuté", RuzuPositiveTint, DotEmerald, Icons.Rounded.AutoAwesome)
    }

    val timeLabel = remember(entry.createdAt) { formatRelativeTimestamp(entry.createdAt) }
    val durationLabel = remember(entry.durationMs) { formatActivityDuration(entry.durationMs) }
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
                            text = "Voir le fil",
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

private fun formatActivityDuration(durationMs: Long?): String? {
    if (durationMs == null || durationMs <= 0L) return null
    return if (durationMs < 1_000L) {
        "${durationMs} ms"
    } else {
        String.format(Locale.FRANCE, "%.1f s", durationMs / 1000.0)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private fun formatRelativeTimestamp(ts: Long): String {
    if (ts <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - ts).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    return when {
        mins < 1L -> "À l'instant"
        mins < 60L -> "Il y a ${mins} min"
        mins < 24L * 60L -> "Il y a ${mins / 60L} h"
        else -> SimpleDateFormat("dd MMM · HH:mm", Locale.FRENCH).format(Date(ts))
    }
}
