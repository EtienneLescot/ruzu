package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.RoutineRecord
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi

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
    var name by remember { mutableStateOf("") }
    var cron by remember { mutableStateOf("0 8 * * *") }
    var prompt by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DotSurface,
        contentColor = DotText
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Routines automatiques",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nom (ex: Brief matinal)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = cron,
                onValueChange = { cron = it },
                label = { Text("Cron (ex: 0 8 * * *)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chipColors = FilterChipDefaults.filterChipColors(
                    containerColor = DotSurfaceVariant,
                    labelColor = DotText,
                    selectedContainerColor = RuzuPositiveTint,
                    selectedLabelColor = DotEmerald
                )
                FilterChip(
                    selected = cron == "0 8 * * *",
                    onClick = { cron = "0 8 * * *" },
                    colors = chipColors,
                    label = { Text("Tous les matins 8h") }
                )
                FilterChip(
                    selected = cron == "0 */6 * * *",
                    onClick = { cron = "0 */6 * * *" },
                    colors = chipColors,
                    label = { Text("Toutes les 6h") }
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
                    }
                },
                enabled = name.isNotBlank() && cron.isNotBlank() && prompt.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RuzuTextHi,
                    contentColor = RuzuOnInk,
                    disabledContainerColor = DotSurfaceVariant,
                    disabledContentColor = DotTextMuted
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Créer la routine")
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
            ) {
                items(routines, key = { it.id }) { item ->
                    Surface(
                        color = DotSurfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, DotBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.SemiBold, color = DotText)
                                    Text(item.cron, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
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
            Spacer(Modifier.height(16.dp))
        }
    }
}
