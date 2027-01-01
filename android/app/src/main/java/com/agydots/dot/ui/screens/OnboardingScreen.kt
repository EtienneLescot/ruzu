package com.agydots.dot.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agydots.dot.BuildConfig
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuMascot
import com.agydots.dot.ui.components.RuzuMascotState
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuBg
import com.agydots.dot.ui.theme.RuzuCard
import com.agydots.dot.ui.theme.RuzuCeladon
import com.agydots.dot.ui.theme.RuzuElevated
import com.agydots.dot.ui.theme.RuzuError
import com.agydots.dot.ui.theme.RuzuJade
import com.agydots.dot.ui.theme.RuzuLineStrong
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuText
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.RuzuTextMuted
import com.agydots.dot.ui.theme.ruzuPressScale

@Composable
fun OnboardingScreen(
    initialServerUrl: String,
    isPairing: Boolean,
    statusMessage: String?,
    isLaunchBeat: Boolean = false,
    onScanQr: () -> Unit,
    onConnectManual: (urlOrPairUri: String, authToken: String) -> Unit,
    onStartDemo: () -> Unit
) {
    var showManualForm by rememberSaveable { mutableStateOf(false) }
    var urlInput by rememberSaveable { mutableStateOf(initialServerUrl) }
    var tokenInput by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val qrInteraction = remember { MutableInteractionSource() }

    val heroMascotState = when {
        isPairing -> RuzuMascotState.Thinking
        isLaunchBeat -> RuzuMascotState.Launch
        else -> RuzuMascotState.Idle
    }

    Surface(
        color = RuzuBg,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                RuzuMascot(
                    size = 84.dp,
                    state = heroMascotState,
                    showSealBackground = false,
                    interactiveTapWiggle = true
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "ruzu",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp,
                    color = RuzuTextHi
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = tr("Connecte ton Ruzu", "Connect your Ruzu"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = tr(
                        "Ton gardien IA · Ta maison numérique privée.\nScanne le QR code affiché sur ton serveur privé.",
                        "Your AI Keeper · Your private digital home.\nScan the QR code shown on your private server."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RuzuTextMuted,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedVisibility(
                    visible = !statusMessage.isNullOrBlank(),
                    enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                    exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                ) {
                    val safeMsg = statusMessage.orEmpty()
                    val isProgress = safeMsg.startsWith("Couplage") ||
                        safeMsg.startsWith("Vérification") ||
                        safeMsg.startsWith("Pairing") ||
                        safeMsg.startsWith("Securely pairing") ||
                        safeMsg.startsWith("Checking")
                    val isErr = !isProgress
                    Surface(
                        color = RuzuCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isErr) RuzuError.copy(alpha = 0.55f) else RuzuJade.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = safeMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErr) RuzuError else RuzuCeladon,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showManualForm,
                    enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                    exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                ) {
                    Surface(
                        color = RuzuCard,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, RuzuLineStrong),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = tr("Adresse du serveur ou lien ruzu://pair", "Server URL or ruzu://pair link"),
                                style = MaterialTheme.typography.labelLarge,
                                color = RuzuTextHi,
                                fontWeight = FontWeight.Medium
                            )
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                placeholder = { Text("https://203-0-113-42.sslip.io", color = RuzuTextMuted) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = RuzuJade,
                                    unfocusedBorderColor = RuzuLineStrong,
                                    focusedContainerColor = RuzuElevated,
                                    unfocusedContainerColor = RuzuElevated,
                                    focusedTextColor = RuzuTextHi,
                                    unfocusedTextColor = RuzuText
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (!urlInput.trim().startsWith("ruzu://", ignoreCase = true)) {
                                OutlinedTextField(
                                    value = tokenInput,
                                    onValueChange = { tokenInput = it },
                                    placeholder = {
                                        Text(
                                            tr("Jeton d'accès (optionnel sur Tailscale)", "Access token (optional on Tailscale)"),
                                            color = RuzuTextMuted
                                        )
                                    },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = RuzuJade,
                                        unfocusedBorderColor = RuzuLineStrong,
                                        focusedContainerColor = RuzuElevated,
                                        unfocusedContainerColor = RuzuElevated,
                                        focusedTextColor = RuzuTextHi,
                                        unfocusedTextColor = RuzuText
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onConnectManual(urlInput, tokenInput)
                                },
                                enabled = !isPairing && urlInput.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RuzuTextHi,
                                    contentColor = RuzuOnInk,
                                    disabledContainerColor = RuzuElevated,
                                    disabledContentColor = RuzuTextMuted
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                if (isPairing) {
                                    RuzuInlineSpinner(size = 18.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(tr("Connecter mon serveur", "Connect my server"), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        haptics.confirm()
                        onScanQr()
                    },
                    enabled = !isPairing,
                    interactionSource = qrInteraction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuzuTextHi,
                        contentColor = RuzuOnInk,
                        disabledContainerColor = RuzuElevated,
                        disabledContentColor = RuzuTextMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .ruzuPressScale(qrInteraction, pressedScale = 0.97f)
                ) {
                    if (isPairing && !showManualForm) {
                        RuzuInlineSpinner(size = 18.dp)
                    } else {
                        Icon(
                            Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (isPairing && !showManualForm) {
                            tr("Couplage en cours…", "Pairing…")
                        } else {
                            tr("Scanner le QR code", "Scan QR code")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptics.tick()
                        showManualForm = !showManualForm
                    },
                    enabled = !isPairing,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, RuzuLineStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = if (showManualForm) {
                            tr("Masquer la saisie manuelle", "Hide manual setup")
                        } else {
                            tr("Entrer l'adresse du serveur", "Enter server URL")
                        },
                        color = RuzuText,
                        fontWeight = FontWeight.Medium
                    )
                }

                TextButton(
                    onClick = {
                        haptics.tap()
                        onStartDemo()
                    },
                    enabled = !isPairing
                ) {
                    Text(
                        text = tr("Essayer la démo", "Try the demo"),
                        color = RuzuTextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ruzu.me")))
                        }
                    },
                    enabled = !isPairing
                ) {
                    Text(
                        text = tr("Pas encore de serveur privé ? Guide sur ruzu.me →", "No private server yet? Setup guide on ruzu.me →"),
                        color = RuzuTextMuted.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Text(
                    text = "Ruzu v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    color = RuzuTextMuted.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
