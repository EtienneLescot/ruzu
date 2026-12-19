package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.RoutineRecord
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi

private data class SchedulePreset(val label: String, val cron: String)

private val SCHEDULE_PRESETS = listOf(
    SchedulePreset("Tous les matins 8h", "0 8 * * *"),
    SchedulePreset("Jours ouvrés 8h30", "30 8 * * 1-5"),
    SchedulePreset("Chaque soir 19h", "0 19 * * *"),
    SchedulePreset("Toutes les 6h", "0 */6 * * *"),
    SchedulePreset("Lundi 9h", "0 9 * * 1")
)

fun describeCronHuman(cron: String): String {
    val clean = cron.trim()
    SCHEDULE_PRESETS.firstOrNull { it.cron == clean }?.let { return it.label }
    return when (clean) {
        "0 8 * * 1-5" -> "Jours ouvrés à 8h00"
        "0 9 * * *" -> "Tous les jours à 9h00"
        "0 * * * *" -> "Toutes les heures"
        else -> "Planification · $clean"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesSheet(
    routines: List<RoutineRecord>,
    onDismiss: () -> Unit,
    onCreate: (name: String, cron: String, prompt: String) -> Unit,
    onToggle: (id: String, enabled: Boolean) -> Unit,
    onRunNow: (id: String) -> Unit,
    onDelete: (id: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateForm by rememberSaveable { mutableStateOf(routines.isEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var cron by rememberSaveable { mutableStateOf("0 8 * * *") }
    var customCronMode by rememberSaveable { mutableStateOf(false) }
    var prompt by rememberSaveable { mutableStateOf("") }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = DotEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Routines automatiques",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            Text(
                "Astuce : tu peux aussi demander directement à Ruzu dans le fil (ex : « Tous les matins à 8h, résume mes emails importants »).",
                style = MaterialTheme.typography.bodySmall,
                color = DotTextMuted
            )

            // Existing routines FIRST so they are immediately visible!
            if (routines.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    routines.forEach { item ->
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            item.name,
                                            fontWeight = FontWeight.SemiBold,
                                            color = RuzuTextHi
                                        )
                                        Text(
                                            describeCronHuman(item.cron),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DotEmerald
                                        )
                                    }
                                    Switch(
                                        checked = item.enabled,
                                        onCheckedChange = { onToggle(item.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = RuzuOnInk,
                                            checkedTrackColor = DotEmerald,
                                            checkedBorderColor = DotEmerald,
                                            uncheckedThumbColor = DotTextMuted,
                                            uncheckedTrackColor = DotSurface,
                                            uncheckedBorderColor = DotBorder
                                        )
                                    )
                                    IconButton(onClick = { onRunNow(item.id) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Lancer", tint = DotEmerald)
                                    }
                                    IconButton(onClick = { onDelete(item.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Supprimer", tint = DotError)
                                    }
                                }
                                Text(item.prompt, style = MaterialTheme.typography.bodySmall, color = DotTextMuted)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { showCreateForm = !showCreateForm },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                border = BorderStroke(1.dp, DotBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (showCreateForm) Icons.Rounded.ExpandLess else Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (showCreateForm) "Masquer le formulaire" else "Créer une routine",
                    fontWeight = FontWeight.Medium
                )
            }

            AnimatedVisibility(visible = showCreateForm) {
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
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Nom (ex: Brief matinal)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            "Fréquence",
                            style = MaterialTheme.typography.labelMedium,
                            color = DotTextMuted
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            val chipColors = FilterChipDefaults.filterChipColors(
                                containerColor = DotSurface,
                                labelColor = DotText,
                                selectedContainerColor = RuzuPositiveTint,
                                selectedLabelColor = DotEmerald
                            )
                            SCHEDULE_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = !customCronMode && cron == preset.cron,
                                    onClick = {
                                        customCronMode = false
                                        cron = preset.cron
                                    },
                                    colors = chipColors,
                                    label = { Text(preset.label) }
                                )
                            }
                            FilterChip(
                                selected = customCronMode,
                                onClick = { customCronMode = true },
                                colors = chipColors,
                                label = { Text("Personnalisé") }
                            )
                        }

                        if (customCronMode) {
                            OutlinedTextField(
                                value = cron,
                                onValueChange = { cron = it },
                                label = { Text("Expression Cron (ex: 0 8 * * *)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            label = { Text("Instruction envoyée à Ruzu") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                if (name.isNotBlank() && cron.isNotBlank() && prompt.isNotBlank()) {
                                    onCreate(name.trim(), cron.trim(), prompt.trim())
                                    name = ""
                                    prompt = ""
                                    showCreateForm = false
                                }
                            },
                            enabled = name.isNotBlank() && cron.isNotBlank() && prompt.isNotBlank(),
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
                            Text("Enregistrer la routine", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
