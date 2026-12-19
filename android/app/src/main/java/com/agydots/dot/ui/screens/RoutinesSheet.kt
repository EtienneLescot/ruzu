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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.QuietHoursConfig
import com.agydots.dot.data.RoutinePreset
import com.agydots.dot.data.RoutineRecord
import com.agydots.dot.data.RoutineRunsResponse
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

private fun formatHourMinute(hour: Int, minute: Int): String =
    String.format(Locale.FRANCE, "%02dh%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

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
    quietHours: QuietHoursConfig = QuietHoursConfig(),
    isSavingQuietHours: Boolean = false,
    quietHoursStatusMessage: String? = null,
    routineRunsById: Map<String, RoutineRunsResponse> = emptyMap(),
    loadingRoutineRunsId: String? = null,
    onDismiss: () -> Unit,
    onSaveQuietHours: (
        enabled: Boolean,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        allowSentinelUrgent: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    onActivatePreset: (RoutinePreset) -> Unit,
    onCreate: (
        name: String,
        cron: String,
        prompt: String,
        kind: String,
        runAt: Long?,
        notifyOnlyIfRelevant: Boolean
    ) -> Unit,
    onUpdateRoutine: (
        id: String,
        name: String,
        cron: String,
        prompt: String,
        notifyOnlyIfRelevant: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    onSnoozeRoutine: (id: String, minutes: Int?, untilTomorrowMorning: Boolean) -> Unit = { _, _, _ -> },
    onLoadRoutineRuns: (id: String) -> Unit = {},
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

    var editingRoutineId by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editCron by remember { mutableStateOf("") }
    var editPrompt by remember { mutableStateOf("") }
    var editNotifyOnly by remember { mutableStateOf(false) }
    var expandedHistoryIds by remember { mutableStateOf<Set<String>>(emptySet()) }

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

            // Collapsible Quiet Hours & Morning Digest card
            QuietHoursDigestCard(
                config = quietHours,
                isSaving = isSavingQuietHours,
                statusMessage = quietHoursStatusMessage,
                onSave = onSaveQuietHours
            )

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
                                        contentPadding = PaddingValues(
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

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        val isEditing = editingRoutineId == item.id
                        val isHistoryOpen = item.id in expandedHistoryIds
                        val runsData = routineRunsById[item.id]
                        val isLoadingRuns = loadingRoutineRunsId == item.id

                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isEditing) DotEmerald.copy(alpha = 0.6f) else DotBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                }

                                if (isEditing) {
                                    val fieldColors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = DotEmerald,
                                        unfocusedBorderColor = RuzuLineStrong,
                                        focusedTextColor = DotText,
                                        unfocusedTextColor = DotText
                                    )
                                    OutlinedTextField(
                                        value = editName,
                                        onValueChange = { editName = it },
                                        label = { Text("Nom") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (item.kind != "once") {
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
                                            SCHEDULE_PRESETS.forEach { sp ->
                                                FilterChip(
                                                    selected = editCron == sp.cron,
                                                    onClick = { editCron = sp.cron },
                                                    colors = chipColors,
                                                    label = { Text(sp.label, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                        OutlinedTextField(
                                            value = editCron,
                                            onValueChange = { editCron = it },
                                            label = { Text("Expression Cron") },
                                            singleLine = true,
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    OutlinedTextField(
                                        value = editPrompt,
                                        onValueChange = { editPrompt = it },
                                        label = { Text("Instruction") },
                                        minLines = 2,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            "Notifier uniquement si important",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DotText
                                        )
                                        Switch(
                                            checked = editNotifyOnly,
                                            onCheckedChange = { editNotifyOnly = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = RuzuOnInk,
                                                checkedTrackColor = DotEmerald
                                            )
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = { editingRoutineId = null },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DotTextMuted),
                                            border = BorderStroke(1.dp, DotBorder),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Annuler")
                                        }
                                        Button(
                                            onClick = {
                                                onUpdateRoutine(
                                                    item.id,
                                                    editName.trim(),
                                                    editCron.trim(),
                                                    editPrompt.trim(),
                                                    editNotifyOnly
                                                )
                                                editingRoutineId = null
                                            },
                                            enabled = editName.isNotBlank() && editPrompt.isNotBlank(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = DotEmerald,
                                                contentColor = RuzuOnInk
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Enregistrer", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                } else {
                                    Text(
                                        item.prompt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DotTextMuted
                                    )

                                    // Compact toolbar: Run, Edit, Snooze (+15 min / +1 h / Demain 9h), Delete
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        IconButton(
                                            onClick = { onRunNow(item.id) },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.PlayArrow,
                                                contentDescription = "Lancer maintenant",
                                                tint = DotEmerald,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingRoutineId = item.id
                                                editName = item.name
                                                editCron = item.cron
                                                editPrompt = item.prompt
                                                editNotifyOnly = item.notifyOnlyIfRelevant
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = "Modifier",
                                                tint = DotTextMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .weight(1f)
                                                .horizontalScroll(rememberScrollState())
                                        ) {
                                            Icon(
                                                Icons.Rounded.Snooze,
                                                contentDescription = null,
                                                tint = DotAmber,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            SnoozeMiniChip(
                                                label = "+15 min",
                                                onClick = { onSnoozeRoutine(item.id, 15, false) }
                                            )
                                            SnoozeMiniChip(
                                                label = "+1 h",
                                                onClick = { onSnoozeRoutine(item.id, 60, false) }
                                            )
                                            SnoozeMiniChip(
                                                label = "Demain 9h",
                                                onClick = { onSnoozeRoutine(item.id, null, true) }
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDelete(item.id) },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = "Supprimer",
                                                tint = DotError,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // Expandable Historique des vérifications
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                if (isHistoryOpen) {
                                                    expandedHistoryIds = expandedHistoryIds - item.id
                                                } else {
                                                    expandedHistoryIds = expandedHistoryIds + item.id
                                                    onLoadRoutineRuns(item.id)
                                                }
                                            }
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = DotTextMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        val statsSummary = runsData?.stats?.let { st ->
                                            "${st.total} vérif. · ${st.silent} silencieuses · ${st.alerts} alertes"
                                        } ?: "Historique des vérifications"
                                        Text(
                                            text = statsSummary,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DotTextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            if (isHistoryOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = DotTextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    AnimatedVisibility(visible = isHistoryOpen) {
                                        Surface(
                                            color = DotSurface,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, DotBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (isLoadingRuns) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(14.dp),
                                                            strokeWidth = 2.dp,
                                                            color = DotEmerald
                                                        )
                                                        Text(
                                                            "Chargement de l'historique…",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = DotTextMuted
                                                        )
                                                    }
                                                } else if (runsData == null || runsData.runs.isEmpty()) {
                                                    Text(
                                                        "Aucune vérification enregistrée pour l'instant.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = DotTextMuted
                                                    )
                                                } else {
                                                    runsData.runs.take(8).forEach { run ->
                                                        val runFg = when {
                                                            run.status.equals("error", ignoreCase = true) -> DotError
                                                            run.suppressed || run.status.equals("silent", ignoreCase = true) -> DotTextMuted
                                                            else -> DotEmerald
                                                        }
                                                        val runBadge = when {
                                                            run.status.equals("error", ignoreCase = true) -> "Erreur"
                                                            run.suppressed || run.status.equals("silent", ignoreCase = true) -> "Silencieuse"
                                                            else -> "Alerte"
                                                        }
                                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Text(
                                                                    text = runBadge,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = runFg
                                                                )
                                                                if (run.durationMs != null && run.durationMs > 0L) {
                                                                    Text(
                                                                        text = "· ${run.durationMs} ms",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = DotTextMuted
                                                                    )
                                                                }
                                                                Spacer(Modifier.weight(1f))
                                                                if (run.createdAt > 0L) {
                                                                    Text(
                                                                        text = SimpleDateFormat("dd MMM HH:mm", Locale.FRENCH)
                                                                            .format(Date(run.createdAt)),
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = DotTextMuted.copy(alpha = 0.78f)
                                                                    )
                                                                }
                                                            }
                                                            if (run.summary.isNotBlank()) {
                                                                Text(
                                                                    text = run.summary,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = DotText.copy(alpha = 0.88f),
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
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
private fun QuietHoursDigestCard(
    config: QuietHoursConfig,
    isSaving: Boolean,
    statusMessage: String?,
    onSave: (
        enabled: Boolean,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        allowSentinelUrgent: Boolean
    ) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var enabled by remember(config) { mutableStateOf(config.enabled) }
    var startHour by remember(config) { mutableIntStateOf(config.startHour) }
    var startMinute by remember(config) { mutableIntStateOf(config.startMinute) }
    var endHour by remember(config) { mutableIntStateOf(config.endHour) }
    var endMinute by remember(config) { mutableIntStateOf(config.endMinute) }
    var allowSentinelUrgent by remember(config) { mutableStateOf(config.allowSentinelUrgent) }

    val windowLabel = "${formatHourMinute(startHour, startMinute)} – ${formatHourMinute(endHour, endMinute)}"

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) DotEmerald.copy(alpha = 0.55f) else DotBorder
        ),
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
                    Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = if (enabled) DotEmerald else DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Heures calmes & Digest matinal",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (config.digestPendingCount > 0) {
                            Surface(
                                color = RuzuAccentSoft,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "${config.digestPendingCount} en attente",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotAmber,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (enabled) "Actives · $windowLabel" else "Désactivées · alertes 24h/24",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (enabled) DotEmerald else DotTextMuted
                    )
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Réduire" else "Configurer",
                    tint = DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Activer les heures calmes",
                                style = MaterialTheme.typography.labelLarge,
                                color = RuzuTextHi
                            )
                            Text(
                                "Les veilles nocturnes sont regroupées dans un seul digest le matin.",
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { enabled = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = RuzuOnInk,
                                checkedTrackColor = DotEmerald
                            )
                        )
                    }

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
                        listOf(
                            Triple("22h – 7h", 22 to 0, 7 to 0),
                            Triple("22h30 – 7h30", 22 to 30, 7 to 30),
                            Triple("23h – 8h", 23 to 0, 8 to 0)
                        ).forEach { (label, s, e) ->
                            FilterChip(
                                selected = startHour == s.first && startMinute == s.second &&
                                    endHour == e.first && endMinute == e.second,
                                onClick = {
                                    startHour = s.first
                                    startMinute = s.second
                                    endHour = e.first
                                    endMinute = e.second
                                },
                                colors = chipColors,
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        HourStepperBox(
                            title = "Début",
                            value = formatHourMinute(startHour, startMinute),
                            onDecrement = {
                                val total = (startHour * 60 + startMinute - 30 + 1440) % 1440
                                startHour = total / 60
                                startMinute = total % 60
                            },
                            onIncrement = {
                                val total = (startHour * 60 + startMinute + 30) % 1440
                                startHour = total / 60
                                startMinute = total % 60
                            },
                            modifier = Modifier.weight(1f)
                        )
                        HourStepperBox(
                            title = "Fin (Digest)",
                            value = formatHourMinute(endHour, endMinute),
                            onDecrement = {
                                val total = (endHour * 60 + endMinute - 30 + 1440) % 1440
                                endHour = total / 60
                                endMinute = total % 60
                            },
                            onIncrement = {
                                val total = (endHour * 60 + endMinute + 30) % 1440
                                endHour = total / 60
                                endMinute = total % 60
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Laisser passer Sentinel urgent",
                                style = MaterialTheme.typography.labelLarge,
                                color = RuzuTextHi
                            )
                            Text(
                                "Validations 2FA et sécurité immédiates même la nuit.",
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted
                            )
                        }
                        Switch(
                            checked = allowSentinelUrgent,
                            onCheckedChange = { allowSentinelUrgent = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = RuzuOnInk,
                                checkedTrackColor = DotAmber
                            )
                        )
                    }

                    if (!statusMessage.isNullOrBlank()) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = DotEmerald
                        )
                    }

                    Button(
                        onClick = {
                            onSave(enabled, startHour, startMinute, endHour, endMinute, allowSentinelUrgent)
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
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = RuzuOnInk
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Enregistrement…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enregistrer les heures calmes", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourStepperBox(
    title: String,
    value: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DotSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    onClick = onDecrement,
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DotBorder)
                ) {
                    Text(
                        "−",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = RuzuTextHi,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DotEmerald
                )
                Surface(
                    onClick = onIncrement,
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DotBorder)
                ) {
                    Text(
                        "+",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = RuzuTextHi,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SnoozeMiniChip(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = DotSurface,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, DotBorder)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = RuzuTextHi,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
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
