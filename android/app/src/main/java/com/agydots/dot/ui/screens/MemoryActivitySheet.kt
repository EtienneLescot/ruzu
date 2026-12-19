package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.ActivityLogRecord
import com.agydots.dot.data.ArtifactRecord
import com.agydots.dot.data.MemoryRecord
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryActivitySheet(
    memories: List<MemoryRecord>,
    activityLog: List<ActivityLogRecord>,
    artifacts: List<ArtifactRecord>,
    downloadingArtifactId: String?,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onAddMemory: (content: String, category: String) -> Unit,
    onDeleteMemory: (id: String) -> Unit,
    onOpenArtifact: (ArtifactRecord) -> Unit,
    onDeleteArtifact: (id: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, 2)
    }
    var newMemoryText by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("preference") }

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
                    Text(
                        "Ruzu retient tes préférences et faits utiles directement sur ta VM. Tu gardes un contrôle total pour ajouter ou oublier n'importe quoi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted
                    )

                    if (memories.isEmpty()) {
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
                                    "Aucune mémoire enregistrée",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "Dis simplement à Ruzu ce qu'il doit retenir dans le fil (ex : « Retiens que j'habite à Lyon ») ou ajoute une note ci-dessous.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            memories.forEach { mem ->
                                MemoryItemCard(mem = mem, onDelete = { onDeleteMemory(mem.id) })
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
                                placeholder = { Text("Ajouter : ex. Je préfère les vols directs le matin", color = DotTextMuted) },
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
                    Text(
                        "Historique transparent des actions exécutées, validations Sentinel, routines et mises à jour de mémoire.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted
                    )

                    if (activityLog.isEmpty()) {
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
                                    "Aucune activité récente",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RuzuTextHi,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "Dès que Ruzu lit une page web, consulte un connecteur ou demande une validation Sentinel, l'action apparaît ici.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activityLog.forEach { entry ->
                                ActivityItemCard(entry = entry)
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
    onDelete: () -> Unit
) {
    val categoryLabel = MEMORY_CATEGORIES.firstOrNull { it.first == mem.category }?.second ?: "Fait"
    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                        text = if (mem.source == "user") "Ajouté par toi" else "Appris par Ruzu",
                        style = MaterialTheme.typography.labelSmall,
                        color = DotTextMuted
                    )
                }
                Text(
                    text = mem.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DotText
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Oublier",
                    tint = DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ActivityItemCard(entry: ActivityLogRecord) {
    val (statusLabel, statusBg, statusFg, icon) = when (entry.status) {
        "approved" -> Quad("Validé Sentinel", RuzuPositiveTint, DotEmerald, Icons.Rounded.Shield)
        "draft" -> Quad("Brouillon", RuzuPositiveTint, DotEmerald, Icons.Rounded.CheckCircle)
        "denied" -> Quad("Refusé", RuzuAccentSoft, DotAmber, Icons.Rounded.Shield)
        "blocked" -> Quad("Bloqué", RuzuAccentSoft, DotAmber, Icons.Rounded.Shield)
        "error" -> Quad("Erreur", DotError.copy(alpha = 0.16f), DotError, Icons.Rounded.ErrorOutline)
        else -> Quad("Exécuté", RuzuPositiveTint, DotEmerald, Icons.Rounded.AutoAwesome)
    }

    val timeLabel = remember(entry.createdAt) { formatRelativeTimestamp(entry.createdAt) }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = Modifier.fillMaxWidth()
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
            if (timeLabel.isNotBlank()) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = DotTextMuted.copy(alpha = 0.78f)
                )
            }
        }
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
