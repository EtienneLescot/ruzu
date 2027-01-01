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
import com.agydots.dot.ui.theme.RuzuLineStrong
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class SchedulePreset(val label: String, val cron: String)

private fun schedulePresets(locale: Locale = Locale.getDefault()): List<SchedulePreset> = listOf(
    SchedulePreset(L10n.tr("Toutes les 15 min", "Every 15 min", locale), "*/15 * * * *"),
    SchedulePreset(L10n.tr("Toutes les 4h", "Every 4h", locale), "0 */4 * * *"),
    SchedulePreset(L10n.tr("Tous les matins 8h", "Every morning 8 AM", locale), "0 8 * * *"),
    SchedulePreset(L10n.tr("Jours ouvrés 8h30", "Weekdays 8:30 AM", locale), "30 8 * * 1-5"),
    SchedulePreset(L10n.tr("Chaque soir 19h", "Every evening 7 PM", locale), "0 19 * * *"),
    SchedulePreset(L10n.tr("Lundi 9h", "Mondays 9 AM", locale), "0 9 * * 1")
)

private fun fallbackRoutinePresets(locale: Locale = Locale.getDefault()): List<RoutinePreset> = listOf(
    RoutinePreset(
        id = "proactive_inbox",
        name = L10n.tr("Veille Emails importants", "Important Emails Watcher", locale),
        description = L10n.tr(
            "Vérifie tes emails non lus toutes les 15 min et alerte uniquement si urgent.",
            "Checks unread emails every 15 min and alerts you only when urgent.",
            locale
        ),
        kind = "watcher",
        cron = "*/15 * * * *",
        notifyOnlyIfRelevant = true,
        prompt = L10n.tr(
            "Vérifie mes emails non lus récents. Alerte-moi uniquement s'il y a un email urgent ou actionnable avec un résumé court, sinon réponds [NOTHING_NEW].",
            "Check my recent unread emails. Alert me only if there is an urgent or actionable email with a short summary, otherwise reply [NOTHING_NEW].",
            locale
        ),
        icon = "mail"
    ),
    RoutinePreset(
        id = "calendar_heads_up",
        name = L10n.tr("Rappel Agenda imminent", "Upcoming Calendar Heads-Up", locale),
        description = L10n.tr(
            "Te prévient avant chaque rendez-vous imminent avec un bref mémo de préparation.",
            "Notifies you before upcoming meetings with a quick prep brief.",
            locale
        ),
        kind = "watcher",
        cron = "*/15 * * * *",
        notifyOnlyIfRelevant = true,
        prompt = L10n.tr(
            "Vérifie mes rendez-vous dans les 60 prochaines minutes. Si un événement approche et n'a pas encore été signalé, prépare un court brief. Sinon réponds [NOTHING_NEW].",
            "Check my calendar events in the next 60 minutes. If one is coming up and hasn't been flagged yet, prepare a short brief. Otherwise reply [NOTHING_NEW].",
            locale
        ),
        icon = "event"
    ),
    RoutinePreset(
        id = "morning_brief",
        name = L10n.tr("Brief matinal", "Morning Brief", locale),
        description = L10n.tr(
            "Chaque matin ouvré à 8h : emails prioritaires, agenda et rappels clés.",
            "Every weekday at 8 AM: priority emails, calendar, and key reminders.",
            locale
        ),
        kind = "recurring",
        cron = "0 8 * * 1-5",
        notifyOnlyIfRelevant = false,
        prompt = L10n.tr(
            "Prépare mon brief matinal : emails importants, rendez-vous du jour et priorités.",
            "Prepare my morning brief: important emails, today's meetings, and priorities.",
            locale
        ),
        icon = "wb_sunny"
    ),
    RoutinePreset(
        id = "web_watcher",
        name = L10n.tr("Veille page web / prix", "Web / Price Watcher", locale),
        description = L10n.tr(
            "Surveille un tarif ou une page toutes les 4h et n'alerte qu'en cas de changement.",
            "Watches a price or page every 4h and alerts you only when it changes.",
            locale
        ),
        kind = "watcher",
        cron = "0 */4 * * *",
        notifyOnlyIfRelevant = true,
        prompt = L10n.tr(
            "Vérifie la page suivie et compare avec l'état précédent. Alerte-moi uniquement si le prix ou le contenu a changé, sinon réponds [NOTHING_NEW].",
            "Check the tracked page and compare with the previous state. Alert me only if the price or content changed, otherwise reply [NOTHING_NEW].",
            locale
        ),
        icon = "travel_explore"
    )
)

fun describeCronHuman(cron: String, locale: Locale = Locale.getDefault()): String {
    val clean = cron.trim()
    schedulePresets(locale).firstOrNull { it.cron == clean }?.let { return it.label }
    return when (clean) {
        "0 8 * * 1-5" -> L10n.tr("Jours ouvrés à 8h00", "Weekdays at 8:00 AM", locale)
        "0 9 * * *" -> L10n.tr("Tous les jours à 9h00", "Daily at 9:00 AM", locale)
        "0 * * * *" -> L10n.tr("Toutes les heures", "Every hour", locale)
        "*/30 * * * *" -> L10n.tr("Toutes les 30 min", "Every 30 min", locale)
        "0 */6 * * *" -> L10n.tr("Toutes les 6h", "Every 6h", locale)
        "" -> L10n.tr("Planification personnalisée", "Custom schedule", locale)
        else -> L10n.tr("Planification · $clean", "Schedule · $clean", locale)
    }
}

private fun formatRunAtHuman(runAt: Long?, locale: Locale = Locale.getDefault()): String {
    if (runAt == null || runAt <= 0L) return L10n.tr("Rappel programmé", "Scheduled reminder", locale)
    val pattern = if (L10n.isFr(locale)) "dd MMM · HH:mm" else "MMM d · HH:mm"
    val fmt = SimpleDateFormat(pattern, L10n.localeFor(locale))
    return L10n.tr("Prévu le ${fmt.format(Date(runAt))}", "Scheduled for ${fmt.format(Date(runAt))}", locale)
}

private fun formatHourMinute(hour: Int, minute: Int, locale: Locale = Locale.getDefault()): String {
    val pattern = if (L10n.isFr(locale)) "%02dh%02d" else "%02d:%02d"
    return String.format(L10n.numberLocale(locale), pattern, hour.coerceIn(0, 23), minute.coerceIn(0, 59))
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
    val uiLocale = currentUiLocale()
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val currentSchedulePresets = remember(uiLocale) { schedulePresets(uiLocale) }
    var showCreateForm by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf("recurring") }
    var name by rememberSaveable { mutableStateOf("") }
    var cron by rememberSaveable { mutableStateOf("0 8 * * *") }
    var quickDelayId by rememberSaveable { mutableStateOf("in_1h") }
    var prompt by rememberSaveable { mutableStateOf("") }

    var editingRoutineId by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editCron by remember { mutableStateOf("") }
    var editPrompt by remember { mutableStateOf("") }
    var editNotifyOnly by remember { mutableStateOf(false) }
    var expandedHistoryIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val effectivePresets = remember(presets, uiLocale) {
        presets.ifEmpty { fallbackRoutinePresets(uiLocale) }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.Schedule,
                    tint = DotEmerald,
                    containerColor = RuzuPositiveTint,
                    borderColor = DotEmerald.copy(alpha = 0.3f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("Veille & Routines", "Watchers & Routines"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            Text(
                tr(
                    "Demande directement dans le chat pour créer ou ajuster une automatisation. Cet écran te permet de voir, mettre en pause ou couper ce qui tourne en fond.",
                    "Ask directly in chat to create or adjust an automation. Use this screen to review, pause, or turn off background tasks."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = DotTextMuted
            )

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
                    tr("Veille proactive (1 tap)", "Proactive Watchers (1 tap)"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
                Text(
                    tr(
                        "Ruzu surveille en silence sur ton serveur privé et ne te notifie que s'il y a du nouveau important.",
                        "Ruzu watches quietly on your private server and notifies you only when something important happens."
                    ),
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
                                            append(describeCronHuman(preset.cron, uiLocale))
                                            if (preset.notifyOnlyIfRelevant) append(tr(" · Silencieuse", " · Silent"))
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
                                                tr("Actif", "Active"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = DotEmerald
                                            )
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            haptics.confirm()
                                            onActivatePreset(preset)
                                        },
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
                                            tr("Activer", "Enable"),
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
                    tr("Actives (${routines.size})", "Active (${routines.size})"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DotTextMuted
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    routines.forEach { item ->
                        val (badgeText, badgeBg, badgeFg) = when {
                            item.kind == "once" -> Triple(tr("Rappel ponctuel", "One-time reminder"), RuzuAccentSoft, DotAmber)
                            item.kind == "watcher" || item.notifyOnlyIfRelevant ->
                                Triple(tr("Veille silencieuse", "Silent watcher"), RuzuPositiveTint, DotEmerald)
                            else -> Triple(tr("Récurrent", "Recurring"), DotSurface, DotTextMuted)
                        }
                        val scheduleText = if (item.kind == "once") {
                            formatRunAtHuman(item.runAt, uiLocale)
                        } else {
                            describeCronHuman(item.cron, uiLocale)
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
                                        onCheckedChange = {
                                            haptics.tick()
                                            onToggle(item.id, it)
                                        },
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
                                        label = { Text(tr("Nom", "Name")) },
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
                                            currentSchedulePresets.forEach { sp ->
                                                FilterChip(
                                                    selected = editCron == sp.cron,
                                                    onClick = { editCron = sp.cron },
                                                    colors = chipColors,
                                                    label = { Text(sp.label, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = editPrompt,
                                        onValueChange = { editPrompt = it },
                                        label = { Text(tr("Instruction", "Instruction")) },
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
                                            tr("Notifier uniquement si important", "Notify only when important"),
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
                                            Text(tr("Annuler", "Cancel"))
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
                                            Text(tr("Enregistrer", "Save"), fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                } else {
                                    Text(
                                        item.prompt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DotTextMuted
                                    )

                                    // Compact toolbar: Run, Edit, Snooze (+15 min / +1 h / Tomorrow 9 AM), Delete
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
                                                contentDescription = tr("Lancer maintenant", "Run now"),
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
                                                contentDescription = tr("Modifier", "Edit"),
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
                                                label = tr("Demain 9h", "Tomorrow 9 AM"),
                                                onClick = { onSnoozeRoutine(item.id, null, true) }
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.reject()
                                                onDelete(item.id)
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = tr("Supprimer", "Delete"),
                                                tint = DotError,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // Expandable check history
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
                                            tr(
                                                "${st.total} vérif. · ${st.silent} silencieuses · ${st.alerts} alertes",
                                                "${st.total} checks · ${st.silent} silent · ${st.alerts} alerts"
                                            )
                                        } ?: tr("Historique des vérifications", "Check history")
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

                                    AnimatedVisibility(
                                        visible = isHistoryOpen,
                                        enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                                        exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                                    ) {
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
                                                        RuzuMorphingLoader(
                                                            size = 16.dp,
                                                            color = DotEmerald
                                                        )
                                                        Text(
                                                            tr("Chargement de l'historique…", "Loading history…"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = DotTextMuted
                                                        )
                                                    }
                                                } else if (runsData == null || runsData.runs.isEmpty()) {
                                                    Text(
                                                        tr("Aucune vérification enregistrée pour l'instant.", "No checks recorded yet."),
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
                                                            run.status.equals("error", ignoreCase = true) -> tr("Erreur", "Error")
                                                            run.suppressed || run.status.equals("silent", ignoreCase = true) -> tr("Silencieuse", "Silent")
                                                            else -> tr("Alerte", "Alert")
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
                                                                    val histPattern = if (L10n.isFr(uiLocale)) "dd MMM HH:mm" else "MMM d HH:mm"
                                                                    Text(
                                                                        text = SimpleDateFormat(histPattern, L10n.localeFor(uiLocale))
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
                onClick = {
                    haptics.tick()
                    showCreateForm = !showCreateForm
                },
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
                    if (showCreateForm) {
                        tr("Masquer le formulaire", "Hide form")
                    } else {
                        tr("Créer une routine ou un rappel", "Create a routine or reminder")
                    },
                    fontWeight = FontWeight.Medium
                )
            }

            AnimatedVisibility(
                visible = showCreateForm,
                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
            ) {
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
                            tr("Type d'automatisation", "Automation type"),
                            style = MaterialTheme.typography.labelMedium,
                            color = DotTextMuted
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RoutineModePill(
                                label = tr("Récurrent", "Recurring"),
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
                                label = tr("Veille", "Watcher"),
                                selected = kind == "watcher",
                                accent = DotEmerald,
                                tint = RuzuPositiveTint,
                                onClick = {
                                    kind = "watcher"
                                    cron = "*/15 * * * *"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            RoutineModePill(
                                label = tr("Rappel", "Reminder"),
                                selected = kind == "once",
                                accent = DotAmber,
                                tint = RuzuAccentSoft,
                                onClick = { kind = "once" },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (kind == "watcher") {
                            Text(
                                tr(
                                    "Veille silencieuse : Ruzu vérifie en arrière-plan et ne te dérange que s'il y a quelque chose d'important.",
                                    "Silent watcher: Ruzu checks in the background and only notifies you when something important comes up."
                                ),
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
                                        "once" -> tr("Nom du rappel (ex: Appeler le notaire)", "Reminder name (e.g. Call the lawyer)")
                                        "watcher" -> tr("Nom de la veille (ex: Prix billet Tokyo)", "Watcher name (e.g. Tokyo flight price)")
                                        else -> tr("Nom (ex: Brief matinal)", "Name (e.g. Morning brief)")
                                    }
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (kind == "once") {
                            Text(
                                tr("Déclenchement", "Trigger"),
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
                                    "in_1h" to tr("Dans 1h", "In 1h"),
                                    "tonight_19h" to tr("Ce soir 19h", "Tonight 7 PM"),
                                    "tomorrow_9h" to tr("Demain 9h", "Tomorrow 9 AM")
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
                                text = formatRunAtHuman(computedRunAt, uiLocale),
                                style = MaterialTheme.typography.labelSmall,
                                color = DotAmber
                            )
                        } else {
                            Text(
                                tr("Fréquence", "Schedule"),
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
                                currentSchedulePresets.forEach { preset ->
                                    FilterChip(
                                        selected = cron == preset.cron,
                                        onClick = {
                                            cron = preset.cron
                                        },
                                        colors = chipColors,
                                        label = { Text(preset.label) }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            label = { Text(tr("Instruction envoyée à Ruzu", "Instruction sent to Ruzu")) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val canSubmit = name.isNotBlank() &&
                            prompt.isNotBlank() &&
                            (kind == "once" || cron.isNotBlank())

                        Button(
                            onClick = {
                                if (canSubmit) {
                                    haptics.confirm()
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
                                    "once" -> tr("Programmer le rappel", "Schedule reminder")
                                    "watcher" -> tr("Activer la veille silencieuse", "Enable silent watcher")
                                    else -> tr("Enregistrer la routine", "Save routine")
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
    val uiLocale = currentUiLocale()
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var enabled by remember(config) { mutableStateOf(config.enabled) }
    var startHour by remember(config) { mutableIntStateOf(config.startHour) }
    var startMinute by remember(config) { mutableIntStateOf(config.startMinute) }
    var endHour by remember(config) { mutableIntStateOf(config.endHour) }
    var endMinute by remember(config) { mutableIntStateOf(config.endMinute) }
    var allowSentinelUrgent by remember(config) { mutableStateOf(config.allowSentinelUrgent) }

    val windowLabel = "${formatHourMinute(startHour, startMinute, uiLocale)} – ${formatHourMinute(endHour, endMinute, uiLocale)}"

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
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.Bedtime,
                    tint = if (enabled) DotEmerald else DotTextMuted,
                    containerColor = if (enabled) RuzuPositiveTint else DotSurface,
                    borderColor = if (enabled) DotEmerald.copy(alpha = 0.3f) else DotBorder,
                    size = 34.dp,
                    iconSize = 18.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = tr("Heures calmes & Digest matinal", "Quiet Hours & Morning Digest"),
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
                                    text = tr("${config.digestPendingCount} en attente", "${config.digestPendingCount} pending"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotAmber,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (enabled) {
                            tr("Actives · $windowLabel", "Active · $windowLabel")
                        } else {
                            tr("Désactivées · alertes 24h/24", "Off · alerts 24/7")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (enabled) DotEmerald else DotTextMuted
                    )
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) tr("Réduire", "Collapse") else tr("Configurer", "Configure"),
                    tint = DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("Activer les heures calmes", "Enable quiet hours"),
                                style = MaterialTheme.typography.labelLarge,
                                color = RuzuTextHi
                            )
                            Text(
                                tr(
                                    "Les veilles nocturnes sont regroupées dans un seul digest le matin.",
                                    "Overnight alerts are bundled into a single morning digest."
                                ),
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
                            Triple(tr("22h – 7h", "22:00 – 07:00"), 22 to 0, 7 to 0),
                            Triple(tr("22h30 – 7h30", "22:30 – 07:30"), 22 to 30, 7 to 30),
                            Triple(tr("23h – 8h", "23:00 – 08:00"), 23 to 0, 8 to 0)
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
                            title = tr("Début", "Start"),
                            value = formatHourMinute(startHour, startMinute, uiLocale),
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
                            title = tr("Fin (Digest)", "End (Digest)"),
                            value = formatHourMinute(endHour, endMinute, uiLocale),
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
                                tr("Laisser passer Sentinel urgent", "Allow urgent Sentinel alerts"),
                                style = MaterialTheme.typography.labelLarge,
                                color = RuzuTextHi
                            )
                            Text(
                                tr(
                                    "Validations 2FA et sécurité immédiates même la nuit.",
                                    "Immediate 2FA and security approvals even overnight."
                                ),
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
                            haptics.confirm()
                            onSave(enabled, startHour, startMinute, endHour, endMinute, allowSentinelUrgent)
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
                            RuzuInlineSpinner(size = 15.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Enregistrement…", "Saving…"), fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Enregistrer les heures calmes", "Save quiet hours"), fontWeight = FontWeight.SemiBold)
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
