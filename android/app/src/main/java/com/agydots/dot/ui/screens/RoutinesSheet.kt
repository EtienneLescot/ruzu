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
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.RoutinePreset
import com.agydots.dot.data.RoutineRecord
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
import com.agydots.dot.ui.theme.RuzuTextHi
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class SchedulePreset(val label: String, val cron: String)

private val SCHEDULE_PRESETS = listOf(
    SchedulePreset("Toutes les 15 min", "*/15 * * * *"),
    SchedulePreset("Toutes les 4h", "0 */4 * * *"),
    SchedulePreset("Tous les matins 8h", "0 8 * * *"),
    SchedulePreset("Jours ouvrés 8h30", "30 8 * * 1-5"),
    SchedulePreset("Chaque soir 19h", "0 19 * * *"),
    SchedulePreset("Lundi 9h", "0 9 * * 1")
)

private val FALLBACK_ROUTINE_PRESETS = listOf(
    RoutinePreset(
        id = "proactive_inbox",
        name = "Veille Emails importants",
        description = "Vérifie tes emails non lus toutes les 15 min et alerte uniquement si urgent.",
        kind = "watcher",
        cron = "*/15 * * * *",
        notifyOnlyIfRelevant = true,
        prompt = "Vérifie mes emails non lus récents. Alerte-moi uniquement s'il y a un email urgent ou actionnable avec un résumé court, sinon réponds [NOTHING_NEW].",
        icon = "mail"
    ),
    RoutinePreset(
        id = "calendar_heads_up",
        name = "Rappel Agenda imminent",
        description = "Te prévient avant chaque rendez-vous imminent avec un bref mémo de préparation.",
        kind = "watcher",
        cron = "*/15 * * * *",
        notifyOnlyIfRelevant = true,
        prompt = "Vérifie mes rendez-vous dans les 60 prochaines minutes. Si un événement approche et n'a pas encore été signalé, prépare un court brief. Sinon réponds [NOTHING_NEW].",
        icon = "event"
    ),
    RoutinePreset(
        id = "morning_brief",
        name = "Brief matinal",
        description = "Chaque matin ouvré à 8h : emails prioritaires, agenda et rappels clés.",
        kind = "recurring",
        cron = "0 8 * * 1-5",
        notifyOnlyIfRelevant = false,
        prompt = "Prépare mon brief matinal : emails importants, rendez-vous du jour et priorités.",
        icon = "wb_sunny"
    ),
    RoutinePreset(
        id = "web_watcher",
        name = "Veille page web / prix",
        description = "Surveille un tarif ou une page toutes les 4h et n'alerte qu'en cas de changement.",
        kind = "watcher",
        cron = "0 */4 * * *",
        notifyOnlyIfRelevant = true,
        prompt = "Vérifie la page suivie et compare avec l'état précédent. Alerte-moi uniquement si le prix ou le contenu a changé, sinon réponds [NOTHING_NEW].",
        icon = "travel_explore"
    )
)

fun describeCronHuman(cron: String): String {
    val clean = cron.trim()
    SCHEDULE_PRESETS.firstOrNull { it.cron == clean }?.let { return it.label }
    return when (clean) {
        "0 8 * * 1-5" -> "Jours ouvrés à 8h00"
        "0 9 * * *" -> "Tous les jours à 9h00"
        "0 * * * *" -> "Toutes les heures"
        "*/30 * * * *" -> "Toutes les 30 min"
        "0 */6 * * *" -> "Toutes les 6h"
        "" -> "Planification personnalisée"
        else -> "Planification · $clean"
    }
}

private fun formatRunAtHuman(runAt: Long?): String {
    if (runAt == null || runAt <= 0L) return "Rappel programmé"
    val fmt = SimpleDateFormat("dd MMM · HH:mm", Locale.FRENCH)
    return "Prévu le ${fmt.format(Date(runAt))}"
}

private fun computeQuickReminderEpoch(option: String): Long {
    val now = Calendar.getInstance()
    return when (option) {
        "in_1h" -> now.timeInMillis + 3_600_000L
        "tonight_19h" -> {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 19)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis <= now.timeInMillis + 60_000L) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            cal.timeInMillis
        }
        "tomorrow_9h" -> {
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            cal.timeInMillis
        }
        else -> now.timeInMillis + 3_600_000L
    }
}

private fun presetIconFor(preset: RoutinePreset): ImageVector {
    val key = (preset.icon.ifBlank { preset.id }).lowercase()
    return when {
        key.contains("mail") || key.contains("inbox") -> Icons.Rounded.Email
        key.contains("event") || key.contains("calendar") -> Icons.Rounded.Event
        key.contains("sun") || key.contains("morning") -> Icons.Rounded.WbSunny
        key.contains("web") || key.contains("explore") || key.contains("price") -> Icons.Rounded.Public
        else -> Icons.Rounded.NotificationsActive
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesSheet(
    routines: List<RoutineRecord>,
    presets: List<RoutinePreset>,
    onDismiss: () -> Unit,
    onActivatePreset: (RoutinePreset) -> Unit,
    onCreate: (
        name: String,
        cron: String,
        prompt: String,
        kind: String,
        runAt: Long?,
        notifyOnlyIfRelevant: Boolean
    ) -> Unit,
    onToggle: (id: String, enabled: Boolean) -> Unit,
    onRunNow: (id: String) -> Unit,
    onDelete: (id: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateForm by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf("recurring") }
    var name by rememberSaveable { mutableStateOf("") }
    var cron by rememberSaveable { mutableStateOf("0 8 * * *") }
    var customCronMode by rememberSaveable { mutableStateOf(false) }
    var quickDelayId by rememberSaveable { mutableStateOf("in_1h") }
    var prompt by rememberSaveable { mutableStateOf("") }

    val effectivePresets = remember(presets) {
        presets.ifEmpty { FALLBACK_ROUTINE_PRESETS }
    }
    val activeNames = remember(routines) {
        routines.filter { it.enabled }.map { it.name.trim().lowercase() }.toSet()
    }
    val computedRunAt = remember(quickDelayId, kind) {
        if (kind == "once") computeQuickReminderEpoch(quickDelayId) else null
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
                    "Veille & Routines",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            // ---- Proactive Watchers (1-tap templates) ----
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Veille proactive (1 tap)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
                Text(
                    "Ruzu surveille en silence sur ta VM et ne te notifie que s'il y a du nouveau important.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    effectivePresets.forEach { preset ->
                        val alreadyActive = activeNames.contains(preset.name.trim().lowercase())
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (alreadyActive) DotEmerald.copy(alpha = 0.55f) else DotBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    presetIconFor(preset),
                                    contentDescription = null,
                                    tint = if (preset.notifyOnlyIfRelevant) DotEmerald else DotAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RuzuTextHi,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = preset.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DotTextMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(describeCronHuman(preset.cron))
                                            if (preset.notifyOnlyIfRelevant) append(" · Silencieuse")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotEmerald
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (alreadyActive) {
                                    Surface(
                                        color = RuzuPositiveTint,
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.5f))
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Check,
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
                                } else {
                                    Button(
                                        onClick = { onActivatePreset(preset) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = RuzuTextHi,
                                            contentColor = RuzuOnInk
                                        ),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                            horizontal = 12.dp,
                                            vertical = 6.dp
                                        )
                                    ) {
                                        Text(
                                            "Activer",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (routines.isNotEmpty()) {
                HorizontalDivider(color = DotBorder)

                Text(
                    "Actives (${routines.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DotTextMuted
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    routines.forEach { item ->
                        val (badgeText, badgeBg, badgeFg) = when {
                            item.kind == "once" -> Triple("Rappel ponctuel", RuzuAccentSoft, DotAmber)
                            item.kind == "watcher" || item.notifyOnlyIfRelevant ->
                                Triple("Veille silencieuse", RuzuPositiveTint, DotEmerald)
                            else -> Triple("Récurrent", DotSurface, DotTextMuted)
                        }
                        val scheduleText = if (item.kind == "once") {
                            formatRunAtHuman(item.runAt)
                        } else {
                            describeCronHuman(item.cron)
                        }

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
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            item.name,
                                            fontWeight = FontWeight.SemiBold,
                                            color = RuzuTextHi,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                color = badgeBg,
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    badgeText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = badgeFg,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                scheduleText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DotEmerald,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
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
                                if (item.lastStatus == "silent") {
                                    Text(
                                        "Dernière vérification : rien à signaler",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotTextMuted.copy(alpha = 0.8f)
                                    )
                                }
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
                    if (showCreateForm) "Masquer le formulaire" else "Créer une routine ou un rappel",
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
                        Text(
                            "Type d'automatisation",
                            style = MaterialTheme.typography.labelMedium,
                            color = DotTextMuted
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RoutineModePill(
                                label = "Récurrent",
                                selected = kind == "recurring",
                                accent = DotEmerald,
                                tint = RuzuPositiveTint,
                                onClick = {
                                    kind = "recurring"
                                    if (cron.isBlank() || cron == "*/15 * * * *") cron = "0 8 * * *"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            RoutineModePill(
                                label = "Veille",
                                selected = kind == "watcher",
                                accent = DotEmerald,
                                tint = RuzuPositiveTint,
                                onClick = {
                                    kind = "watcher"
                                    cron = "*/15 * * * *"
                                    customCronMode = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                            RoutineModePill(
                                label = "Rappel",
                                selected = kind == "once",
                                accent = DotAmber,
                                tint = RuzuAccentSoft,
                                onClick = { kind = "once" },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (kind == "watcher") {
                            Text(
                                "Veille silencieuse : Ruzu vérifie en arrière-plan et ne te dérange que s'il y a quelque chose d'important.",
                                style = MaterialTheme.typography.labelSmall,
                                color = DotEmerald
                            )
                        }

                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = {
                                Text(
                                    when (kind) {
                                        "once" -> "Nom du rappel (ex: Appeler le notaire)"
                                        "watcher" -> "Nom de la veille (ex: Prix billet Tokyo)"
                                        else -> "Nom (ex: Brief matinal)"
                                    }
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (kind == "once") {
                            Text(
                                "Déclenchement",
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
                                    selectedContainerColor = RuzuAccentSoft,
                                    selectedLabelColor = DotAmber
                                )
                                listOf(
                                    "in_1h" to "Dans 1h",
                                    "tonight_19h" to "Ce soir 19h",
                                    "tomorrow_9h" to "Demain 9h"
                                ).forEach { (id, label) ->
                                    FilterChip(
                                        selected = quickDelayId == id,
                                        onClick = { quickDelayId = id },
                                        colors = chipColors,
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Alarm,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            Text(
                                text = formatRunAtHuman(computedRunAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = DotAmber
                            )
                        } else {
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
                        }

                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            label = { Text("Instruction envoyée à Ruzu") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val canSubmit = name.isNotBlank() &&
                            prompt.isNotBlank() &&
                            (kind == "once" || cron.isNotBlank())

                        Button(
                            onClick = {
                                if (canSubmit) {
                                    onCreate(
                                        name.trim(),
                                        if (kind == "once") "" else cron.trim(),
                                        prompt.trim(),
                                        kind,
                                        if (kind == "once") computeQuickReminderEpoch(quickDelayId) else null,
                                        kind == "watcher"
                                    )
                                    name = ""
                                    prompt = ""
                                    showCreateForm = false
                                }
                            },
                            enabled = canSubmit,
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
                            Text(
                                when (kind) {
                                    "once" -> "Programmer le rappel"
                                    "watcher" -> "Activer la veille silencieuse"
                                    else -> "Enregistrer la routine"
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RoutineModePill(
    label: String,
    selected: Boolean,
    accent: Color,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) tint else DotSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else DotBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) accent else DotTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
