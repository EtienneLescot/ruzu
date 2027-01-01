package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agydots.dot.BuildConfig
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuSheetDragHandle
import com.agydots.dot.ui.components.RuzuSheetShape
import com.agydots.dot.ui.components.RuzuTonalIconBadge
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.ruzuPressScale

private val FRICTION_TAGS = listOf(
    "Lent",
    "Erreur",
    "Notif",
    "Navigateur",
    "Réponse IA",
    "UX"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrictionReportSheet(
    initialTag: String = "UX",
    initialNote: String = "",
    activeScreenLabel: String,
    isSubmitting: Boolean,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (tag: String, note: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = rememberRuzuHaptics()
    val submitInteraction = remember { MutableInteractionSource() }
    var selectedTag by remember(initialTag) {
        mutableStateOf(if (initialTag in FRICTION_TAGS) initialTag else "UX")
    }
    var note by remember(initialNote) { mutableStateOf(initialNote) }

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
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.BugReport,
                    tint = DotAmber,
                    containerColor = RuzuAccentSoft,
                    borderColor = DotAmber.copy(alpha = 0.3f)
                )
                Text(
                    tr("Signaler une friction", "Report feedback"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }

            Text(
                tr(
                    "Enregistré localement sur ton serveur privé (zéro envoi externe).",
                    "Saved privately on your own server (nothing sent externally)."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = DotTextMuted
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FRICTION_TAGS.forEach { tag ->
                    val active = selectedTag == tag
                    val displayLabel = when (tag) {
                        "Lent" -> tr("Lent", "Slow")
                        "Erreur" -> tr("Erreur", "Error")
                        "Notif" -> tr("Notif", "Alerts")
                        "Navigateur" -> tr("Navigateur", "Browser")
                        "Réponse IA" -> tr("Réponse IA", "AI Reply")
                        else -> tag
                    }
                    Surface(
                        color = if (active) RuzuAccentSoft else DotSurfaceVariant,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, if (active) DotAmber else DotBorder),
                        modifier = Modifier.clickable {
                            haptics.tick()
                            selectedTag = tag
                        }
                    ) {
                        Text(
                            text = displayLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) DotAmber else DotText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = {
                    Text(
                        tr(
                            "Ex. trop lent sur Gmail, bouton peu lisible, notif non reçue…",
                            "e.g., slow on Gmail, hard-to-read button, missed notification…"
                        ),
                        color = DotTextMuted
                    )
                },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = DotEmerald,
                    unfocusedBorderColor = DotBorder,
                    focusedContainerColor = DotSurfaceVariant,
                    unfocusedContainerColor = DotSurfaceVariant,
                    focusedTextColor = DotText,
                    unfocusedTextColor = DotText
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = tr(
                    "Contexte auto : $activeScreenLabel · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    "Auto context: $activeScreenLabel · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = DotTextMuted
            )

            if (!statusMessage.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = DotEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DotEmerald
                    )
                }
            }

            Button(
                onClick = {
                    haptics.confirm()
                    onSubmit(selectedTag, note.trim())
                },
                enabled = !isSubmitting && note.trim().isNotEmpty(),
                interactionSource = submitInteraction,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RuzuTextHi,
                    contentColor = RuzuOnInk,
                    disabledContainerColor = DotSurfaceVariant,
                    disabledContentColor = DotTextMuted
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .ruzuPressScale(submitInteraction, pressedScale = 0.97f)
            ) {
                if (isSubmitting) {
                    RuzuInlineSpinner(size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(tr("Enregistrer sur mon serveur", "Save to my server"), fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}
