package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.CrossThreadSearchHit
import com.agydots.dot.data.ThreadRecord
import com.agydots.dot.ui.L10n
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadsSheet(
    threads: List<ThreadRecord>,
    activeThreadId: String,
    searchQuery: String = "",
    searchResults: List<CrossThreadSearchHit> = emptyList(),
    isSearching: Boolean = false,
    initialOpenCreateGoal: Boolean = false,
    onSearchQueryChange: (String) -> Unit = {},
    onClearSearch: () -> Unit = {},
    onDismiss: () -> Unit,
    onSelectThread: (String) -> Unit,
    onCreateThread: (title: String, kind: String, goalSummary: String) -> Unit,
    onRenameThread: (id: String, newTitle: String) -> Unit,
    onDeleteThread: (id: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    var showCreateForm by rememberSaveable { mutableStateOf(initialOpenCreateGoal) }
    var newKind by rememberSaveable { mutableStateOf(if (initialOpenCreateGoal) "goal" else "chat") }
    var newTitle by rememberSaveable { mutableStateOf("") }
    var newGoalSummary by rememberSaveable { mutableStateOf("") }
    var renamingThreadId by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    LaunchedEffect(initialOpenCreateGoal) {
        if (initialOpenCreateGoal) {
            showCreateForm = true
            newKind = "goal"
        }
    }

    val uiLocale = currentUiLocale()
    val effectiveThreads = remember(threads, uiLocale) {
        if (threads.isEmpty()) {
            listOf(
                ThreadRecord(
                    id = "main",
                    title = L10n.tr("Fil principal", "Main thread", uiLocale),
                    kind = "chat",
                    pinned = true
                )
            )
        } else {
            threads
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.Forum,
                    tint = DotEmerald,
                    containerColor = RuzuPositiveTint,
                    borderColor = DotEmerald.copy(alpha = 0.3f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("Fils & Objectifs", "Threads & Goals"),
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
                    Text(
                        "${effectiveThreads.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DotEmerald,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                tr(
                    "Sépare tes discussions et crée des objectifs autonomes que Ruzu suit en parallèle sur ton serveur privé.",
                    "Organize your conversations and create autonomous goals Ruzu tracks in parallel on your private server."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = DotTextMuted
            )

            // Quick cross-thread search (FTS5 episodic search)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = { Text(tr("Rechercher dans tous les fils…", "Search across all threads…"), color = DotTextMuted) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    when {
                        isSearching -> RuzuMorphingLoader(
                            size = 18.dp,
                            color = DotEmerald
                        )
                        searchQuery.isNotEmpty() -> IconButton(
                            onClick = onClearSearch,
                            modifier = Modifier.size(32.dp)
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
                shape = RoundedCornerShape(14.dp),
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

            if (searchQuery.trim().length >= 2) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (searchResults.isEmpty() && !isSearching) {
                            tr(
                                "Aucun message trouvé pour « ${searchQuery.trim()} »",
                                "No messages found for \"${searchQuery.trim()}\""
                            )
                        } else {
                            tr("Résultats (${searchResults.size})", "Results (${searchResults.size})")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DotEmerald
                    )
                    searchResults.forEach { hit ->
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(13.dp),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onClearSearch()
                                    onSelectThread(hit.threadId)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = hit.threadTitle.ifBlank { hit.threadId },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RuzuTextHi,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = RuzuPositiveTint,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = if (hit.role == "user") tr("Toi", "You") else "Ruzu",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DotEmerald,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = hit.snippet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotTextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                effectiveThreads.forEach { thread ->
                    val isSelected = thread.id == activeThreadId
                    val isGoal = thread.kind == "goal"
                    val isRenaming = renamingThreadId == thread.id

                    Surface(
                        color = DotSurfaceVariant,
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) DotEmerald else DotBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isRenaming) { onSelectThread(thread.id) }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    if (isGoal) Icons.Rounded.Flag else Icons.Rounded.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = if (isGoal) DotAmber else DotEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = thread.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = RuzuTextHi,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isGoal) {
                                            Surface(
                                                color = RuzuAccentSoft,
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    tr("Objectif", "Goal"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = DotAmber,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (isSelected) {
                                            Surface(
                                                color = RuzuPositiveTint,
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    tr("Actif", "Active"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = DotEmerald,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    val countLabel = when (thread.messageCount) {
                                        0 -> tr("Aucun message", "No messages")
                                        1 -> tr("1 message", "1 message")
                                        else -> tr("${thread.messageCount} messages", "${thread.messageCount} messages")
                                    }
                                    Text(
                                        text = countLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotTextMuted
                                    )
                                }
                                if (thread.id != "main") {
                                    IconButton(
                                        onClick = {
                                            if (isRenaming) {
                                                renamingThreadId = null
                                            } else {
                                                renamingThreadId = thread.id
                                                renameDraft = thread.title
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            if (isRenaming) Icons.Rounded.Close else Icons.Rounded.Edit,
                                            contentDescription = tr("Renommer", "Rename"),
                                            tint = DotTextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            haptics.reject()
                                            if (isRenaming) renamingThreadId = null
                                            onDeleteThread(thread.id)
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = tr("Supprimer", "Delete"),
                                            tint = DotError,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            if (isRenaming) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = renameDraft,
                                        onValueChange = { renameDraft = it },
                                        singleLine = true,
                                        placeholder = { Text(tr("Nouveau titre", "New title"), color = DotTextMuted) },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = DotEmerald,
                                            unfocusedBorderColor = RuzuLineStrong,
                                            focusedTextColor = DotText,
                                            unfocusedTextColor = DotText
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val clean = renameDraft.trim()
                                            if (clean.isNotEmpty()) {
                                                haptics.confirm()
                                                onRenameThread(thread.id, clean)
                                                renamingThreadId = null
                                            }
                                        },
                                        enabled = renameDraft.isNotBlank()
                                    ) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = tr("Valider", "Save"),
                                            tint = DotEmerald
                                        )
                                    }
                                }
                            } else {
                                if (thread.goalSummary.isNotBlank()) {
                                    Text(
                                        text = thread.goalSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RuzuTextHi.copy(alpha = 0.88f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (thread.lastMessagePreview.isNotBlank()) {
                                    Text(
                                        text = thread.lastMessagePreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DotTextMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
                        tr("Nouvelle discussion ou objectif", "New thread or goal")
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ThreadKindPill(
                                label = tr("Discussion", "Chat"),
                                selected = newKind == "chat",
                                accent = DotEmerald,
                                tint = RuzuPositiveTint,
                                onClick = {
                                    haptics.tick()
                                    newKind = "chat"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ThreadKindPill(
                                label = tr("Objectif autonome", "Autonomous goal"),
                                selected = newKind == "goal",
                                accent = DotAmber,
                                tint = RuzuAccentSoft,
                                onClick = {
                                    haptics.tick()
                                    newKind = "goal"
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = {
                                Text(
                                    if (newKind == "goal") {
                                        tr("Nom de l'objectif (ex: Voyage Japon)", "Goal name (e.g. Japan trip)")
                                    } else {
                                        tr("Titre de la discussion", "Thread title")
                                    }
                                )
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DotEmerald,
                                unfocusedBorderColor = RuzuLineStrong,
                                focusedTextColor = DotText,
                                unfocusedTextColor = DotText
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (newKind == "goal") {
                            OutlinedTextField(
                                value = newGoalSummary,
                                onValueChange = { newGoalSummary = it },
                                label = { Text(tr("Brief de l'objectif (optionnel)", "Goal brief (optional)")) },
                                placeholder = {
                                    Text(
                                        tr(
                                            "Ex: Surveiller les vols Paris-Tokyo sous 850€ et comparer les hôtels.",
                                            "e.g. Watch direct Paris–Tokyo flights under €850 and compare hotels."
                                        ),
                                        color = DotTextMuted
                                    )
                                },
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
                        }

                        Button(
                            onClick = {
                                if (newTitle.isNotBlank()) {
                                    haptics.confirm()
                                    onCreateThread(
                                        newTitle.trim(),
                                        newKind,
                                        if (newKind == "goal") newGoalSummary.trim() else ""
                                    )
                                    newTitle = ""
                                    newGoalSummary = ""
                                    showCreateForm = false
                                }
                            },
                            enabled = newTitle.isNotBlank(),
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
                                if (newKind == "goal") tr("Créer l'objectif", "Create goal") else tr("Créer la discussion", "Create thread"),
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
private fun ThreadKindPill(
    label: String,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) tint else DotSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) accent else DotBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) accent else DotTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
