package com.agydots.dot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.agydots.dot.ui.components.DomainAutofillWebView
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuMascot
import com.agydots.dot.ui.components.RuzuMascotState
import com.agydots.dot.ui.components.RuzuSentinelPulse
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccent
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuJade
import com.agydots.dot.ui.theme.RuzuJadeOnBadge
import com.agydots.dot.ui.theme.RuzuJadeTint
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.vault.VaultApprovalRequest
import com.agydots.dot.vault.VaultPreviewField

@Composable
fun VaultApprovalDialog(
    approval: VaultApprovalRequest,
    step: String,
    promptHint: String?,
    feedbackMessage: String?,
    isSubmitting: Boolean,
    onReject: () -> Unit,
    onApproveWithGpmBiometrics: (email: String?) -> Unit,
    onApproveWithNativeAuthBiometrics: (username: String, password: String) -> Unit,
    onSubmit2faCode: (code: String) -> Unit,
    onConfirmPush: () -> Unit,
    onSelectChoice: (choiceId: String) -> Unit,
    onOpenBrowserFallback: () -> Unit
) {
    val isSignup = approval.kind == "signup"
    val isChoice = approval.kind == "choice" || step == "choice"
    val isSentinel = isChoice && (approval.domain == "sentinel" || !approval.previewFields.isNullOrEmpty())
    val showGpmPrimary = (approval.kind == "login" && approval.gpmEnabled && step == "credentials" && feedbackMessage.isNullOrBlank())

    var useManualCredentials by remember(approval.domain, approval.kind) {
        mutableStateOf(!showGpmPrimary)
    }
    var username by rememberSaveable(approval.id, approval.domain) { mutableStateOf(approval.suggestedEmail.orEmpty()) }
    var password by remember(approval.id, approval.domain) { mutableStateOf("") }
    var otpCode by rememberSaveable(approval.id, step) { mutableStateOf("") }
    val keyboardController = LocalSoftwareKeyboardController.current
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    LaunchedEffect(approval.id, isChoice) {
        if (isChoice || showGpmPrimary) {
            keyboardController?.hide()
        }
    }

    AlertDialog(
        // Never auto-reject on window dismiss so switching to Google Authenticator / SMS / multitasking
        // keeps the modal alive until the user explicitly completes it or taps "Annuler".
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        containerColor = DotSurface,
        titleContentColor = DotText,
        textContentColor = DotText,
        icon = {
            RuzuMascot(
                size = 46.dp,
                state = RuzuMascotState.Shield,
                showSealBackground = isSentinel
            )
        },
        title = {
            Text(
                when {
                    isChoice -> approval.title?.takeIf { it.isNotBlank() } ?: tr("Fais ton choix", "Make your choice")
                    isSignup -> tr("Créer un compte · ${approval.domain}", "Create account · ${approval.domain}")
                    step == "2fa_code" -> tr("Code de vérification · ${approval.domain}", "Verification code · ${approval.domain}")
                    step == "2fa_push" -> tr("Validation · ${approval.domain}", "Approval · ${approval.domain}")
                    step == "captcha" -> tr("Vérification requise · ${approval.domain}", "Verification required · ${approval.domain}")
                    else -> tr("Connexion · ${approval.domain}", "Sign in · ${approval.domain}")
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            KeepDarkSystemBars()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val subtitle = when {
                    isChoice -> promptHint ?: approval.reason.ifBlank { tr("Choisis une option :", "Choose an option:") }
                    isSignup -> tr(
                        "Un mot de passe sécurisé sera créé et enregistré.",
                        "A strong password will be created and saved."
                    )
                    step == "2fa_code" -> promptHint ?: tr(
                        "Saisis le code reçu par SMS, email ou Authenticator.",
                        "Enter the code received by SMS, email, or Authenticator."
                    )
                    step == "2fa_push" -> promptHint ?: tr(
                        "Approuve la demande sur ton téléphone — Ruzu attend en arrière-plan.",
                        "Approve the prompt on your phone — Ruzu is waiting in the background."
                    )
                    step == "captcha" -> promptHint ?: tr(
                        "Un CAPTCHA ou blocage imprévu demande une action manuelle.",
                        "A CAPTCHA or unexpected check requires manual action."
                    )
                    else -> tr(
                        "Tes mots de passe restent privés — Ruzu n'y a jamais accès.",
                        "Your passwords stay private — Ruzu never sees them."
                    )
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )

                if (!feedbackMessage.isNullOrBlank()) {
                    Text(
                        feedbackMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DotAmber
                    )
                }

                when {
                    isChoice -> {
                        val previewFields = approval.previewFields.orEmpty()
                        val options = approval.choices.orEmpty()
                        val primaryOptions = options.filter { !it.secondary }.ifEmpty { options }
                        val secondaryOptions = if (primaryOptions.size < options.size) {
                            options.filter { it.secondary }
                        } else {
                            emptyList()
                        }
                        var showSecondary by remember(approval.id) { mutableStateOf(false) }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (previewFields.isNotEmpty()) {
                                SentinelPreviewCard(fields = previewFields)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                primaryOptions.forEachIndexed { idx, opt ->
                                    ChoiceOptionCard(
                                        label = opt.label,
                                        description = opt.description,
                                        highlighted = idx == 0,
                                        isSubmitting = isSubmitting,
                                        onClick = {
                                            haptics.confirm()
                                            onSelectChoice(opt.id)
                                        }
                                    )
                                }

                                if (secondaryOptions.isNotEmpty()) {
                                    val secChevron by animateFloatAsState(
                                        targetValue = if (showSecondary) 180f else 0f,
                                        animationSpec = RuzuMotion.spatialFast(reduceMotion),
                                        label = "vaultSecondaryChevron"
                                    )
                                    TextButton(
                                        onClick = {
                                            haptics.tick()
                                            showSecondary = !showSecondary
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            approval.secondaryLabel?.takeIf { it.isNotBlank() }
                                                ?: tr("Autres moyens de se connecter", "Other sign-in options"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = DotTextMuted
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = DotTextMuted,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .rotate(secChevron)
                                        )
                                    }
                                    AnimatedVisibility(
                                        visible = showSecondary,
                                        enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                                        exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            secondaryOptions.forEach { opt ->
                                                ChoiceOptionCard(
                                                    label = opt.label,
                                                    description = opt.description,
                                                    highlighted = false,
                                                    isSubmitting = isSubmitting,
                                                    onClick = {
                                                        haptics.confirm()
                                                        onSelectChoice(opt.id)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    isSignup -> {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text(tr("Adresse email", "Email address")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentType = ContentType.EmailAddress }
                        )
                        if (useManualCredentials) {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(tr("Mot de passe personnalisé (optionnel)", "Custom password (optional)")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentType = ContentType.NewPassword }
                            )
                        }
                    }

                    step == "2fa_code" -> {
                        val digitsCount = approval.digits ?: 6
                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { otpCode = it.take(16) },
                            label = { Text(tr("Code à $digitsCount chiffres", "$digitsCount-digit code")) },
                            placeholder = { Text("123456") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (!isSubmitting && otpCode.trim().isNotEmpty()) {
                                        onSubmit2faCode(otpCode.trim())
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentType = ContentType.SmsOtpCode }
                        )
                    }

                    step == "2fa_push" -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!approval.matchCode.isNullOrBlank()) {
                                Surface(
                                    color = DotSurfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp)
                                    ) {
                                        Text(
                                            tr("Nombre à sélectionner", "Number to tap"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DotTextMuted
                                        )
                                        Text(
                                            approval.matchCode,
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = DotEmerald
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RuzuSentinelPulse(
                                    size = 26.dp,
                                    color = DotEmerald,
                                    accentColor = RuzuAccent
                                )
                                Text(
                                    tr(
                                        "Valide sur ton téléphone puis appuie sur « C'est validé ».",
                                        "Approve on your phone, then tap \"Approved\"."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DotText
                                )
                            }
                        }
                    }

                    step == "captcha" -> {
                        OutlinedButton(
                            onClick = onOpenBrowserFallback,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Ouvrir le navigateur pour débloquer", "Open browser to complete check"))
                        }
                    }

                    else -> {
                        if (approval.gpmEnabled && !useManualCredentials) {
                            TextButton(onClick = { useManualCredentials = true }) {
                                Text(tr("Utiliser un autre identifiant", "Use another account"))
                            }
                        } else {
                            DomainAutofillWebView(
                                domain = approval.domain,
                                usernameLabel = tr("Identifiant ou email", "Username or email"),
                                usernamePlaceholder = tr("nom@exemple.com", "name@example.com"),
                                passwordLabel = tr("Mot de passe", "Password"),
                                passwordPlaceholder = "••••••••",
                                initialUsername = username,
                                isEmail = true,
                                isNewPassword = false,
                                onCredentialsChanged = { u, p ->
                                    username = u
                                    password = p
                                },
                                onSubmit = { u, p ->
                                    username = u
                                    password = p
                                    if (!isSubmitting && u.isNotBlank() && p.isNotBlank()) {
                                        onApproveWithNativeAuthBiometrics(u, p)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                isChoice -> Unit

                isSignup -> {
                    Button(
                        onClick = {
                            haptics.confirm()
                            if (useManualCredentials && password.isNotBlank()) {
                                onApproveWithNativeAuthBiometrics(username, password)
                            } else {
                                onApproveWithGpmBiometrics(username)
                            }
                        },
                        enabled = !isSubmitting && username.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurfaceVariant,
                            disabledContentColor = DotTextMuted
                        )
                    ) {
                        if (isSubmitting) {
                            RuzuInlineSpinner(size = 16.dp)
                        } else {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Créer le compte", "Create account"), fontWeight = FontWeight.Bold)
                    }
                }

                step == "2fa_code" -> {
                    Button(
                        onClick = {
                            haptics.confirm()
                            onSubmit2faCode(otpCode.trim())
                        },
                        enabled = !isSubmitting && otpCode.trim().isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurfaceVariant,
                            disabledContentColor = DotTextMuted
                        )
                    ) {
                        if (isSubmitting) {
                            RuzuInlineSpinner(size = 16.dp)
                        } else {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Valider", "Verify"), fontWeight = FontWeight.Bold)
                    }
                }

                step == "2fa_push" -> {
                    Button(
                        onClick = {
                            haptics.confirm()
                            onConfirmPush()
                        },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurfaceVariant,
                            disabledContentColor = DotTextMuted
                        )
                    ) {
                        if (isSubmitting) {
                            RuzuInlineSpinner(size = 16.dp)
                        } else {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(tr("C'est validé", "Approved"), fontWeight = FontWeight.Bold)
                    }
                }

                step == "captcha" -> {
                    Button(
                        onClick = {
                            haptics.tap()
                            onOpenBrowserFallback()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RuzuTextHi,
                            contentColor = RuzuOnInk
                        )
                    ) {
                        Text(tr("Prendre la main", "Take over"), fontWeight = FontWeight.Bold)
                    }
                }

                approval.gpmEnabled && !useManualCredentials -> {
                    Button(
                        onClick = {
                            haptics.confirm()
                            onApproveWithGpmBiometrics(null)
                        },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DotEmerald,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurfaceVariant,
                            disabledContentColor = DotTextMuted
                        )
                    ) {
                        if (isSubmitting) {
                            RuzuInlineSpinner(size = 16.dp)
                        } else {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Continuer", "Continue"), fontWeight = FontWeight.Bold)
                    }
                }

                else -> {
                    Button(
                        onClick = {
                            haptics.confirm()
                            onApproveWithNativeAuthBiometrics(username, password)
                        },
                        enabled = !isSubmitting && username.isNotBlank() && password.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RuzuTextHi,
                            contentColor = RuzuOnInk,
                            disabledContainerColor = DotSurfaceVariant,
                            disabledContentColor = DotTextMuted
                        )
                    ) {
                        if (isSubmitting) {
                            RuzuInlineSpinner(size = 16.dp)
                        } else {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Se connecter", "Sign in"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        dismissButton = {
            if (!isChoice || approval.allowCancel) {
                OutlinedButton(
                    onClick = {
                        haptics.reject()
                        onReject()
                    },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                    border = BorderStroke(1.dp, DotBorder)
                ) {
                    Text(tr("Annuler", "Cancel"))
                }
            }
        }
    )
}

@Composable
private fun SentinelPreviewCard(fields: List<VaultPreviewField>) {
    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, RuzuAccent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = RuzuAccentSoft,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    tr("Vérification Sentinel", "Sentinel check"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuAccent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            fields.forEach { field ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        field.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DotTextMuted
                    )
                    Text(
                        field.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = RuzuTextHi,
                        maxLines = 5
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceOptionCard(
    label: String,
    description: String?,
    highlighted: Boolean,
    isSubmitting: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlighted) RuzuJadeTint else DotSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (highlighted) RuzuTextHi.copy(alpha = 0.28f) else DotBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isSubmitting, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (highlighted) {
                    Surface(
                        color = RuzuTextHi,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            tr("Recommandé", "Recommended"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuJadeOnBadge,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (isSubmitting) {
                RuzuInlineSpinner(
                    size = 16.dp,
                    color = DotPrimary
                )
            } else {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = if (highlighted) RuzuJade else DotTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
