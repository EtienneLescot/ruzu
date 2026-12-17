package com.agydots.dot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.GpmExtensionConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsSheet(
    gpmConfig: GpmExtensionConfig,
    isActivatingGpm: Boolean,
    connectedSites: List<ConnectedSiteRecord>,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onActivateGpm: () -> Unit,
    onToggleGpmAuthorized: (Boolean) -> Unit,
    onDisconnectSite: (domain: String) -> Unit
) {
    val gpmFullyActive = gpmConfig.enabled && gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled
    val googleSignedInOnly = gpmConfig.googleConnected && !gpmFullyActive

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DotSurface,
        contentColor = DotText
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = DotPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Coffres & Connexions",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DotAmber.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DotAmber,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Text(
                "Gestionnaires de mots de passe",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
            )

            Surface(
                color = DotSurfaceVariant,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    when {
                        gpmFullyActive -> DotEmerald.copy(alpha = 0.6f)
                        googleSignedInOnly -> DotAmber.copy(alpha = 0.6f)
                        else -> DotBorder
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Rounded.Key,
                            contentDescription = null,
                            tint = if (gpmFullyActive) DotEmerald else DotPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Google Password Manager",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DotText
                            )
                            val subtitle = when {
                                gpmFullyActive -> "Actif · ${gpmConfig.accountHint ?: "Compte Google"}"
                                googleSignedInOnly && gpmConfig.passwordsSyncEnabled ->
                                    "Compte Google connecté (${gpmConfig.accountHint ?: ""}) · en pause"
                                googleSignedInOnly ->
                                    "Compte Google connecté (${gpmConfig.accountHint ?: ""}) · synchro à activer"
                                else ->
                                    "Non activé · connexion Google + autorisation requise"
                            }
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    gpmFullyActive -> DotEmerald
                                    googleSignedInOnly -> DotAmber
                                    else -> DotTextMuted
                                }
                            )
                        }
                        if (gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled) {
                            Switch(
                                checked = gpmConfig.enabled,
                                onCheckedChange = onToggleGpmAuthorized
                            )
                        }
                    }

                    if (!gpmFullyActive && !(gpmConfig.googleConnected && gpmConfig.passwordsSyncEnabled)) {
                        Text(
                            if (googleSignedInOnly) {
                                "Ton compte Google est déjà connecté. Appuie ci-dessous pour activer la synchronisation et autoriser Ruzu."
                            } else {
                                "Permet à Ruzu de remplir tes mots de passe automatiquement, sans jamais les voir."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DotTextMuted
                        )
                        Button(
                            onClick = onActivateGpm,
                            enabled = !isActivatingGpm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = Color(0xFF052E1C)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isActivatingGpm) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                "Activer Google Password Manager",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Text(
                "Autres gestionnaires bientôt disponibles (1Password, Bitwarden, Microsoft, Apple).",
                style = MaterialTheme.typography.labelSmall,
                color = DotTextMuted
            )

            HorizontalDivider(color = DotBorder)

            Text(
                "Sites connectés",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = DotTextMuted
            )

            if (connectedSites.isEmpty()) {
                Text(
                    "Aucun site connecté pour le moment. Demande simplement à Ruzu de se connecter dans le fil.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    connectedSites.forEach { site ->
                        Surface(
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DotBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = DotEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    site.domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(onClick = { onDisconnectSite(site.domain) }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Déconnecter",
                                        tint = DotTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}
