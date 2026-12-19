package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.ActivityLogRecord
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
    onDismiss: () -> Unit,
    onAddMemory: (content: String, category: String) -> Unit,
    onDeleteMemory: (id: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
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
                    if (selectedTab == 0) Icons.Rounded.Psychology else Icons.Rounded.History,
                    contentDescription = null,
                    tint = DotEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (selectedTab == 0) "Mémoire souveraine" else "Journal d'activité",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            // Segmented tab selector
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            }

            if (selectedTab == 0) {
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
            } else {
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
                .padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) DotEmerald else DotTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
