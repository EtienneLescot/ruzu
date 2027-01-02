package com.agydots.dot

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.core.animation.doOnEnd
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.agydots.dot.data.DeepLinkRouter
import com.agydots.dot.data.HubConfig
import com.agydots.dot.data.RuzuDestination
import com.agydots.dot.notifications.DotNotifications
import com.agydots.dot.permissions.PermissionsManager
import com.agydots.dot.ui.DotViewModel
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.VoiceSpeaker
import com.agydots.dot.ui.components.RuzuLaunchReveal
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.screens.ConnectorsAndVaultContent
import com.agydots.dot.ui.screens.ExtensionsSheet
import com.agydots.dot.ui.screens.FrictionReportSheet
import com.agydots.dot.ui.screens.LiveBrowserDialog
import com.agydots.dot.ui.screens.MemoryActivitySheet
import com.agydots.dot.ui.screens.MobileWebLoginDialog
import com.agydots.dot.ui.screens.OnboardingScreen
import com.agydots.dot.ui.screens.PermissionsSheet
import com.agydots.dot.ui.screens.RoutinesSheet
import com.agydots.dot.ui.screens.SettingsSheet
import com.agydots.dot.ui.screens.ThreadScreen
import com.agydots.dot.ui.screens.ThreadsSheet
import com.agydots.dot.ui.screens.VaultApprovalDialog
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.RuzuTheme
import com.agydots.dot.vault.BiometricHelper
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : FragmentActivity() {
    private val viewModel: DotViewModel by viewModels()
    private lateinit var voiceSpeaker: VoiceSpeaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView ->
                if (!ValueAnimator.areAnimatorsEnabled()) {
                    splashView.remove()
                } else {
                    val scaleX = ObjectAnimator.ofFloat(splashView, View.SCALE_X, 1f, 1.08f)
                    val scaleY = ObjectAnimator.ofFloat(splashView, View.SCALE_Y, 1f, 1.08f)
                    val alpha = ObjectAnimator.ofFloat(splashView, View.ALPHA, 1f, 0f)
                    AnimatorSet().apply {
                        playTogether(scaleX, scaleY, alpha)
                        duration = 240L
                        interpolator = AccelerateDecelerateInterpolator()
                        doOnEnd { splashView.remove() }
                        start()
                    }
                }
            }
        }
        voiceSpeaker = VoiceSpeaker(applicationContext)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (state.config.themeMode) {
                HubConfig.THEME_MODE_LIGHT -> false
                HubConfig.THEME_MODE_DARK -> true
                else -> systemDark
            }
            RuzuTheme(darkTheme = effectiveDark) {
                val speakingMessageId by voiceSpeaker.speakingMessageId.collectAsState()
                val scope = rememberCoroutineScope()
                val lifecycleOwner = LocalLifecycleOwner.current
                var draftText by remember { mutableStateOf("") }
                var permissionsSnapshot by remember {
                    mutableStateOf(PermissionsManager.inspect(this@MainActivity, this@MainActivity))
                }
                var showNotificationRationale by remember { mutableStateOf(false) }
                var showMicRationale by remember { mutableStateOf(false) }
                var launchVoiceAfterMicGrant by remember { mutableStateOf(false) }
                var pendingVaultApprovalOutcome by remember { mutableStateOf(false) }
                var vaultApprovedNonce by remember { mutableIntStateOf(0) }

                LaunchedEffect(
                    state.activeVaultApproval,
                    state.mobileWebLoginApproval,
                    state.approvalFeedbackMessage
                ) {
                    val modalOpen = state.activeVaultApproval != null || state.mobileWebLoginApproval != null
                    if (!modalOpen && pendingVaultApprovalOutcome) {
                        pendingVaultApprovalOutcome = false
                        if (state.errorMessage == null && state.approvalFeedbackMessage.isNullOrBlank()) {
                            vaultApprovedNonce += 1
                        }
                    } else if (!state.approvalFeedbackMessage.isNullOrBlank()) {
                        pendingVaultApprovalOutcome = false
                    }
                }

                fun refreshPermissionsSnapshot() {
                    permissionsSnapshot = PermissionsManager.inspect(this@MainActivity, this@MainActivity)
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refreshPermissionsSnapshot()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val imagePicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) viewModel.addImageFromUri(uri)
                }

                val voiceLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK) {
                        val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                        val spoken = matches?.firstOrNull()?.trim().orEmpty()
                        if (spoken.isNotEmpty()) {
                            draftText = if (draftText.isBlank()) spoken else "$draftText $spoken"
                        }
                    }
                }

                fun startVoiceRecognition() {
                    voiceSpeaker.stop()
                    val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE,
                            if (L10n.isFr()) "fr-FR" else Locale.getDefault().toLanguageTag()
                        )
                        putExtra(
                            RecognizerIntent.EXTRA_PROMPT,
                            L10n.tr("Parle à Ruzu…", "Talk to Ruzu…")
                        )
                    }
                    runCatching { voiceLauncher.launch(speechIntent) }
                        .onFailure {
                            viewModel.showTransientMessage(
                                L10n.tr(
                                    "Dictée vocale indisponible sur cet appareil — utilise le clavier ou installe la reconnaissance vocale.",
                                    "Voice dictation is unavailable on this device — use the keyboard or install speech recognition."
                                )
                            )
                        }
                }

                val notificationPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    refreshPermissionsSnapshot()
                    if (granted) {
                        viewModel.refreshPushRegistration()
                    }
                }

                val micPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    refreshPermissionsSnapshot()
                    val shouldLaunchVoice = launchVoiceAfterMicGrant
                    launchVoiceAfterMicGrant = false
                    if (granted && shouldLaunchVoice) {
                        startVoiceRecognition()
                    }
                }

                fun requestNotificationsPermission() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionsManager.markNotificationRequested(this@MainActivity)
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        PermissionsManager.openNotificationSettings(this@MainActivity)
                    }
                }

                fun requestMicrophonePermission(launchVoiceOnGrant: Boolean) {
                    launchVoiceAfterMicGrant = launchVoiceOnGrant
                    PermissionsManager.markMicrophoneRequested(this@MainActivity)
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }

                LaunchedEffect(state.pendingSharedText) {
                    val shared = state.pendingSharedText
                    if (!shared.isNullOrBlank()) {
                        draftText = if (draftText.isBlank()) shared else "$draftText\n$shared"
                        viewModel.consumePendingSharedText()
                    }
                }

                LaunchedEffect(state.pendingVoiceTrigger) {
                    if (state.pendingVoiceTrigger) {
                        viewModel.consumePendingVoiceTrigger()
                        refreshPermissionsSnapshot()
                        if (PermissionsManager.isMicrophoneGranted(this@MainActivity)) {
                            startVoiceRecognition()
                        } else {
                            showMicRationale = true
                        }
                    }
                }

                LaunchedEffect(state.pendingAutoReadMessage) {
                    val msg = state.pendingAutoReadMessage ?: return@LaunchedEffect
                    voiceSpeaker.speak(msg.id, msg.text)
                    viewModel.consumePendingAutoReadMessage()
                }

                LaunchedEffect(state.pendingArtifactShare) {
                    val share = state.pendingArtifactShare ?: return@LaunchedEffect
                    viewModel.consumePendingArtifactShare()
                    runCatching {
                        val uri = FileProvider.getUriForFile(
                            this@MainActivity,
                            "${BuildConfig.APPLICATION_ID}.fileprovider",
                            share.file
                        )
                        val mime = share.mimeType.ifBlank { "*/*" }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, share.title)
                            clipData = ClipData.newRawUri(share.title, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(
                            Intent.createChooser(
                                sendIntent,
                                L10n.tr("Ouvrir ou partager ${share.title}", "Open or share ${share.title}")
                            )
                        )
                    }
                }

                // Contextual pre-permission rationale dialog ONLY once after pairing a real VM (never Onboarding or Demo)
                LaunchedEffect(state.config.isConfigured, state.config.isDemoMode) {
                    refreshPermissionsSnapshot()
                    if (state.config.isConfigured &&
                        !state.config.isDemoMode &&
                        PermissionsManager.shouldShowNotificationPrePrompt(this@MainActivity)
                    ) {
                        showNotificationRationale = true
                    }
                }

                val showOnboarding = !state.config.isConfigured && !state.config.isDemoMode
                val reduceMotion = LocalRuzuReduceMotion.current

                LaunchedEffect(showOnboarding, state.config.serverUrl, state.config.isDemoMode) {
                    if (!showOnboarding) {
                        viewModel.refreshAll()
                    }
                }

                RuzuLaunchReveal { isLaunchBeat ->
                    AnimatedContent(
                        targetState = showOnboarding,
                        transitionSpec = {
                            val enter = if (reduceMotion) {
                                fadeIn(RuzuMotion.effectsDefault(true))
                            } else {
                                fadeIn(RuzuMotion.effectsDefault(false)) + scaleIn(
                                    initialScale = 0.975f,
                                    animationSpec = RuzuMotion.spatialDefault(reduceMotion = false)
                                )
                            }
                            val exit = fadeOut(RuzuMotion.effectsFast(reduceMotion))
                            enter togetherWith exit
                        },
                        label = "rootScreenTransition"
                    ) { onboarding ->
                        if (onboarding) {
                            OnboardingScreen(
                                initialServerUrl = state.config.serverUrl,
                                isPairing = state.isPairing,
                                statusMessage = state.onboardingStatus,
                                isLaunchBeat = isLaunchBeat,
                                onScanQr = ::launchNativeQrScanner,
                                onConnectManual = viewModel::connectManualVm,
                                onStartDemo = viewModel::enterDemoMode
                            )
                        } else {
                            ThreadScreen(
                                state = state,
                                draftText = draftText,
                                speakingMessageId = speakingMessageId,
                                isLaunchBeat = isLaunchBeat,
                                vaultApprovedNonce = vaultApprovedNonce,
                                onDraftChange = { draftText = it },
                                onSend = { text ->
                                    draftText = ""
                                    viewModel.sendMessage(text)
                                },
                                onCancelRun = viewModel::cancelCurrentRun,
                                onPrioritizeQueued = viewModel::prioritizeQueuedMessage,
                                onCancelQueued = viewModel::cancelQueuedMessage,
                                onPickImage = {
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onVoiceInput = {
                                    refreshPermissionsSnapshot()
                                    if (PermissionsManager.isMicrophoneGranted(this@MainActivity)) {
                                        startVoiceRecognition()
                                    } else {
                                        showMicRationale = true
                                    }
                                },
                                onToggleAutoRead = {
                                    if (state.autoReadAloud) {
                                        voiceSpeaker.stop()
                                    }
                                    viewModel.toggleAutoReadAloud()
                                },
                                onToggleSpeakMessage = { msg ->
                                    voiceSpeaker.toggleSpeak(msg.id, msg.text)
                                },
                                onStopSpeaking = { voiceSpeaker.stop() },
                                onOpenArtifact = viewModel::downloadAndShareArtifact,
                                onRemovePendingImage = viewModel::removePendingImage,
                                onOpenThreads = { viewModel.setThreadsOpen(true) },
                                onOpenLiveBrowser = { viewModel.setLiveBrowserOpen(true) },
                                onOpenExtensions = { viewModel.setExtensionsOpen(true) },
                                onOpenMemoryActivity = { viewModel.setMemoryActivityOpen(true) },
                                onOpenRoutines = { viewModel.setRoutinesOpen(true) },
                                onOpenSettings = {
                                    refreshPermissionsSnapshot()
                                    viewModel.setSettingsOpen(true)
                                },
                                onRevokeSentinelSession = viewModel::revokeSentinelSession,
                                onFetchBrowserScreenshot = viewModel::fetchLiveBrowserScreenshotBytes,
                                onFetchRichImageBytes = viewModel::fetchRichImageBytes,
                                onLoadOlderMessages = viewModel::loadOlderMessages,
                                onExitDemoToConnect = viewModel::exitToOnboarding,
                                onReportError = { errMsg ->
                                    viewModel.openFrictionReport(tag = "Erreur", prefillNote = errMsg)
                                },
                                onConnectRequiredEngine = viewModel::openEngineSignInFromBanner,
                                onFallbackToAgy = viewModel::fallbackToAgyEngine,
                                onDismissEngineAuthBanner = viewModel::dismissEngineAuthBanner,
                                onClearError = viewModel::clearError
                            )
                        }
                    }
                }

                if (showNotificationRationale) {
                    AlertDialog(
                        onDismissRequest = {
                            PermissionsManager.markNotificationPrePromptShown(this@MainActivity)
                            showNotificationRationale = false
                        },
                        containerColor = DotSurface,
                        titleContentColor = RuzuTextHi,
                        textContentColor = DotTextMuted,
                        title = {
                            KeepDarkSystemBars()
                            Text(
                                tr("Activer les notifications Ruzu", "Enable Ruzu notifications"),
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        text = {
                            Text(
                                tr(
                                    "Reçois en temps réel les alertes de veille, les validations Sentinel (envoi d'email, 2FA) et tes briefs — chiffrés de bout en bout entre ton serveur privé et ce téléphone.",
                                    "Get real-time watcher alerts, Sentinel approvals (sending email, 2FA), and your briefs — end-to-end encrypted between your private server and this phone."
                                )
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showNotificationRationale = false
                                    requestNotificationsPermission()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DotEmerald,
                                    contentColor = RuzuOnInk
                                )
                            ) {
                                Text(
                                    tr("Activer les notifications", "Enable notifications"),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    PermissionsManager.markNotificationPrePromptShown(this@MainActivity)
                                    showNotificationRationale = false
                                }
                            ) {
                                Text(tr("Plus tard", "Later"), color = DotText)
                            }
                        }
                    )
                }

                if (showMicRationale) {
                    val micPermanentlyDenied = PermissionsManager.isMicrophonePermanentlyDenied(
                        this@MainActivity,
                        this@MainActivity
                    )
                    AlertDialog(
                        onDismissRequest = { showMicRationale = false },
                        containerColor = DotSurface,
                        titleContentColor = RuzuTextHi,
                        textContentColor = DotTextMuted,
                        title = {
                            KeepDarkSystemBars()
                            Text(
                                tr("Dictée vocale Ruzu", "Ruzu voice dictation"),
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        text = {
                            Text(
                                if (micPermanentlyDenied) {
                                    tr(
                                        "L'accès au microphone a été refusé dans Android. Ouvre les réglages de l'application pour autoriser la dictée vocale.",
                                        "Microphone access was denied in Android. Open app settings to allow voice dictation."
                                    )
                                } else {
                                    tr(
                                        "Autorise le microphone pour dicter tes demandes à voix haute directement dans le fil Ruzu.",
                                        "Allow microphone access to dictate messages out loud directly in your Ruzu thread."
                                    )
                                }
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showMicRationale = false
                                    if (micPermanentlyDenied) {
                                        PermissionsManager.openAppDetailsSettings(this@MainActivity)
                                    } else {
                                        requestMicrophonePermission(launchVoiceOnGrant = true)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DotEmerald,
                                    contentColor = RuzuOnInk
                                )
                            ) {
                                Text(
                                    if (micPermanentlyDenied) {
                                        tr("Ouvrir Réglages", "Open Settings")
                                    } else {
                                        tr("Autoriser le micro", "Allow microphone")
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showMicRationale = false }) {
                                Text(tr("Annuler", "Cancel"), color = DotText)
                            }
                        }
                    )
                }

                if (state.isThreadsOpen) {
                    ThreadsSheet(
                        threads = state.threads,
                        activeThreadId = state.activeThreadId,
                        searchQuery = state.crossThreadSearchQuery,
                        searchResults = state.crossThreadSearchResults,
                        isSearching = state.isSearchingThreads,
                        initialOpenCreateGoal = state.threadsOpenCreateGoal,
                        onSearchQueryChange = viewModel::searchMessagesCrossThread,
                        onClearSearch = viewModel::clearCrossThreadSearch,
                        onDismiss = { viewModel.setThreadsOpen(false) },
                        onSelectThread = { threadId ->
                            voiceSpeaker.stop()
                            viewModel.selectThread(threadId)
                        },
                        onCreateThread = { title, kind, goalSummary ->
                            voiceSpeaker.stop()
                            viewModel.createThread(title, kind, goalSummary)
                        },
                        onRenameThread = viewModel::renameThread,
                        onDeleteThread = viewModel::deleteThread
                    )
                }

                if (state.isLiveBrowserOpen) {
                    val authEngineLabel = state.engineAuthSession?.engineId?.let { eid ->
                        state.engines.firstOrNull { it.id == eid }?.let { eng ->
                            eng.oauthLabel?.takeIf { it.isNotBlank() } ?: eng.name
                        }
                    }
                    LiveBrowserDialog(
                        liveBrowserUrl = viewModel.apiClient.buildLiveBrowserUrl(),
                        headers = viewModel.apiClient.buildLiveBrowserHeaders(),
                        tabs = state.browserTabs,
                        isGoogleSignInFlow = state.isGoogleSignInFlow,
                        isEngineAuthFlow = state.isEngineAuthBrowserFlow,
                        engineAuthTitle = authEngineLabel?.let { L10n.tr("Connexion $it", "$it Sign-In") },
                        onDismiss = { viewModel.setLiveBrowserOpen(false) },
                        onTakeoverDone = {
                            when {
                                state.isEngineAuthBrowserFlow -> viewModel.finishEngineAuthBrowserFlow()
                                state.isGoogleSignInFlow -> viewModel.finishGoogleSignIn()
                                else -> viewModel.notifyTakeoverDone()
                            }
                        }
                    )
                }

                LaunchedEffect(state.pendingOAuthLaunchUrl) {
                    val launchUrl = state.pendingOAuthLaunchUrl
                    if (!launchUrl.isNullOrBlank()) {
                        viewModel.consumePendingOAuthLaunchUrl()
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(launchUrl)))
                        }
                    }
                }

                if (state.isExtensionsOpen) {
                    ExtensionsSheet(
                        serverUrl = state.config.serverUrl,
                        connectors = state.connectors,
                        emailPresets = state.emailPresets,
                        remoteMcpPresets = state.remoteMcpPresets,
                        isBusyConnector = state.isBusyConnector,
                        externalChannels = state.externalChannels,
                        isBusyChannel = state.isBusyChannel,
                        lastCreatedWebhookSecret = state.lastCreatedWebhookSecret,
                        gpmConfig = state.gpmConfig,
                        isActivatingGpm = state.isConnectingGoogle,
                        connectedSites = state.connectedSites,
                        statusMessage = state.extensionStatusMessage,
                        onDismiss = { viewModel.setExtensionsOpen(false) },
                        onSetupTelegram = viewModel::setupTelegramChannel,
                        onRegenerateTelegramPairingCode = viewModel::regenerateTelegramPairingCode,
                        onSetupWebhook = viewModel::setupWebhookChannel,
                        onUpdateChannel = viewModel::updateChannel,
                        onDeleteChannel = viewModel::deleteChannel,
                        onStartGoogleOAuth = viewModel::startGoogleConnector,
                        onConfigureEmailImap = viewModel::configureEmailImap,
                        onAddRemoteMcp = viewModel::addRemoteMcpConnector,
                        onStartMcpOAuth = viewModel::startMcpOAuth,
                        onRefreshRemoteMcp = viewModel::refreshRemoteMcpConnector,
                        onUpdateConnector = viewModel::updateConnector,
                        onDisconnectConnector = viewModel::disconnectConnector,
                        gatewayOverview = state.gatewayOverview,
                        onBridgeEngineMcp = viewModel::bridgeEngineMcp,
                        onRemoveBridgedStdio = viewModel::removeBridgedStdio,
                        onActivateGpm = viewModel::activateGooglePasswordManager,
                        onToggleGpmAuthorized = viewModel::setGpmAuthorized,
                        onDisconnectSite = viewModel::disconnectSite
                    )
                }

                state.mobileWebLoginApproval?.let { approval ->
                    MobileWebLoginDialog(
                        approval = approval,
                        feedbackMessage = state.approvalFeedbackMessage,
                        isSubmitting = state.isFulfillingApproval,
                        onCancel = {
                            pendingVaultApprovalOutcome = false
                            viewModel.rejectVaultRequest(approval)
                        },
                        onSessionCaptured = { captured ->
                            scope.launch {
                                val auth = BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = L10n.tr("Connexion à ${approval.domain}", "Sign in to ${approval.domain}"),
                                    subtitle = L10n.tr("Confirme avec ton empreinte", "Confirm with biometrics")
                                )
                                auth.onSuccess {
                                    pendingVaultApprovalOutcome = true
                                    viewModel.fulfillApprovalWithMobileSession(approval, captured)
                                }
                            }
                        }
                    )
                }

                state.activeVaultApproval?.let { approval ->
                    VaultApprovalDialog(
                        approval = approval,
                        step = state.approvalStep,
                        promptHint = state.approvalPromptHint,
                        feedbackMessage = state.approvalFeedbackMessage,
                        isSubmitting = state.isFulfillingApproval,
                        onReject = {
                            pendingVaultApprovalOutcome = false
                            viewModel.rejectVaultRequest(approval)
                        },
                        onApproveWithGpmBiometrics = { email ->
                            scope.launch {
                                val auth = BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = if (approval.kind == "signup") {
                                        L10n.tr("Créer un compte sur ${approval.domain}", "Create account on ${approval.domain}")
                                    } else {
                                        L10n.tr("Connexion à ${approval.domain}", "Sign in to ${approval.domain}")
                                    },
                                    subtitle = L10n.tr("Confirme avec ton empreinte", "Confirm with biometrics")
                                )
                                auth.onSuccess {
                                    pendingVaultApprovalOutcome = true
                                    viewModel.approveVaultWithGpm(approval, email)
                                }
                            }
                        },
                        onApproveWithNativeAuthBiometrics = { user, pass ->
                            scope.launch {
                                val auth = BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = L10n.tr("Connexion à ${approval.domain}", "Sign in to ${approval.domain}"),
                                    subtitle = L10n.tr("Confirme avec ton empreinte", "Confirm with biometrics")
                                )
                                auth.onSuccess {
                                    pendingVaultApprovalOutcome = true
                                    viewModel.fulfillApprovalWithNativeAuth(approval, user, pass)
                                }
                            }
                        },
                        onSubmit2faCode = { code ->
                            pendingVaultApprovalOutcome = true
                            viewModel.submit2faCode(approval, code)
                        },
                        onConfirmPush = {
                            pendingVaultApprovalOutcome = true
                            viewModel.confirmPushApproval(approval)
                        },
                        onSelectChoice = { choiceId ->
                            pendingVaultApprovalOutcome = true
                            viewModel.submitChoice(approval, choiceId)
                        },
                        onOpenBrowserFallback = {
                            pendingVaultApprovalOutcome = false
                            viewModel.openBrowserFallbackForApproval(approval)
                        }
                    )
                }

                if (state.isMemoryActivityOpen) {
                    MemoryActivitySheet(
                        memories = state.memories,
                        userProfile = state.userProfile,
                        isSavingProfile = state.isSavingProfile,
                        profileStatusMessage = state.profileStatusMessage,
                        isConsolidatingMemories = state.isConsolidatingMemories,
                        memoryStatusMessage = state.memoryStatusMessage,
                        activityLog = state.activityLog,
                        artifacts = state.artifacts,
                        downloadingArtifactId = state.downloadingArtifactId,
                        initialTab = state.memoryInitialTab,
                        onDismiss = { viewModel.setMemoryActivityOpen(false) },
                        onSaveProfile = viewModel::saveUserProfile,
                        onAddMemory = viewModel::addMemory,
                        onUpdateMemory = viewModel::updateMemory,
                        onConsolidateMemories = viewModel::consolidateMemories,
                        onExportMemories = viewModel::exportMemories,
                        onDeleteMemory = viewModel::deleteMemory,
                        onExportActivityCsv = viewModel::exportActivityCsv,
                        onJumpToThread = { threadId ->
                            voiceSpeaker.stop()
                            viewModel.jumpToThreadFromActivity(threadId)
                        },
                        onOpenArtifact = viewModel::downloadAndShareArtifact,
                        onDeleteArtifact = viewModel::deleteArtifact
                    )
                }

                if (state.isRoutinesOpen) {
                    RoutinesSheet(
                        routines = state.routines,
                        presets = state.routinePresets,
                        quietHours = state.quietHours,
                        isSavingQuietHours = state.isSavingQuietHours,
                        quietHoursStatusMessage = state.quietHoursStatusMessage,
                        routineRunsById = state.routineRunsById,
                        loadingRoutineRunsId = state.loadingRoutineRunsId,
                        onDismiss = { viewModel.setRoutinesOpen(false) },
                        onSaveQuietHours = viewModel::saveQuietHours,
                        onActivatePreset = viewModel::activateRoutinePreset,
                        onCreate = viewModel::createRoutine,
                        onUpdateRoutine = { id, name, cron, prompt, notifyOnly ->
                            viewModel.updateRoutine(
                                id = id,
                                name = name,
                                cron = cron,
                                prompt = prompt,
                                notifyOnlyIfRelevant = notifyOnly
                            )
                        },
                        onSnoozeRoutine = viewModel::snoozeRoutine,
                        onLoadRoutineRuns = viewModel::loadRoutineRuns,
                        onToggle = viewModel::toggleRoutine,
                        onRunNow = viewModel::runRoutineNow,
                        onDelete = viewModel::deleteRoutine
                    )
                }

                if (state.isSettingsOpen) {
                    val activeConnCount = state.connectors.count { it.id != "web_fetch" && it.connected && it.enabled } +
                        state.connectedSites.size
                    SettingsSheet(
                        config = state.config,
                        health = state.health,
                        testStatus = state.settingsTestStatus,
                        engines = state.engines,
                        activeEngineId = state.activeEngineId,
                        isSwitchingEngine = state.isSwitchingEngine,
                        installingEngineId = state.installingEngineId,
                        isSavingEngineCredentials = state.isSavingEngineCredentials,
                        engineStatusMessage = state.engineStatusMessage,
                        permissionsSnapshot = permissionsSnapshot,
                        initialTab = state.settingsInitialTab,
                        activeConnectorsCount = activeConnCount,
                        focusEngines = state.settingsFocusEngines,
                        engineAuthSheetEngineId = state.engineAuthSheetEngineId,
                        engineAuthSession = state.engineAuthSession,
                        isStartingEngineAuth = state.isStartingEngineAuth,
                        isCompletingEngineAuth = state.isCompletingEngineAuth,
                        isLiveBrowserOpen = state.isLiveBrowserOpen,
                        engineAuthSuccessNonce = state.engineAuthSuccessNonce,
                        onSelectThemeMode = viewModel::setThemeMode,
                        onOpenPermissions = {
                            refreshPermissionsSnapshot()
                            viewModel.setSettingsOpen(false)
                            viewModel.setPermissionsOpen(true)
                        },
                        onSelectEngine = viewModel::selectEngine,
                        onInstallEngine = viewModel::installEngine,
                        onSaveEngineCredentials = { engineId, apiKey ->
                            viewModel.saveEngineCredentials(engineId, apiKey, activate = true)
                        },
                        onDeleteEngineCredentials = viewModel::deleteEngineCredentials,
                        onOpenEngineAuth = viewModel::openEngineAuth,
                        onDismissEngineAuth = viewModel::dismissEngineAuth,
                        onStartEngineOAuth = viewModel::startEngineOAuth,
                        onReopenEngineAuthUrl = viewModel::reopenEngineAuthUrl,
                        onReopenEngineAuthLiveBrowser = viewModel::reopenEngineAuthLiveBrowser,
                        onCompleteEngineOAuth = viewModel::completeEngineOAuth,
                        onDismiss = { viewModel.setSettingsOpen(false) },
                        onTest = viewModel::testConnection,
                        onSave = viewModel::saveSettings,
                        onScanQr = {
                            viewModel.setSettingsOpen(false)
                            launchNativeQrScanner()
                        },
                        onResetThread = viewModel::resetThread,
                        onSwitchVm = {
                            viewModel.setSettingsOpen(false)
                            viewModel.exitToOnboarding()
                        },
                        onOpenChromeSync = {
                            viewModel.setSettingsOpen(false)
                            viewModel.openGoogleSignInInLiveBrowser()
                        },
                        authAndVaultContent = {
                            ConnectorsAndVaultContent(
                                serverUrl = state.config.serverUrl,
                                connectors = state.connectors,
                                emailPresets = state.emailPresets,
                                remoteMcpPresets = state.remoteMcpPresets,
                                isBusyConnector = state.isBusyConnector,
                                externalChannels = state.externalChannels,
                                isBusyChannel = state.isBusyChannel,
                                lastCreatedWebhookSecret = state.lastCreatedWebhookSecret,
                                gpmConfig = state.gpmConfig,
                                isActivatingGpm = state.isConnectingGoogle,
                                connectedSites = state.connectedSites,
                                statusMessage = state.extensionStatusMessage,
                                onSetupTelegram = viewModel::setupTelegramChannel,
                                onRegenerateTelegramPairingCode = viewModel::regenerateTelegramPairingCode,
                                onSetupWebhook = viewModel::setupWebhookChannel,
                                onUpdateChannel = viewModel::updateChannel,
                                onDeleteChannel = viewModel::deleteChannel,
                                onStartGoogleOAuth = viewModel::startGoogleConnector,
                                onConfigureEmailImap = viewModel::configureEmailImap,
                                onAddRemoteMcp = viewModel::addRemoteMcpConnector,
                                onStartMcpOAuth = viewModel::startMcpOAuth,
                                onRefreshRemoteMcp = viewModel::refreshRemoteMcpConnector,
                                onUpdateConnector = viewModel::updateConnector,
                                onDisconnectConnector = viewModel::disconnectConnector,
                                gatewayOverview = state.gatewayOverview,
                                onBridgeEngineMcp = viewModel::bridgeEngineMcp,
                                onRemoveBridgedStdio = viewModel::removeBridgedStdio,
                                onActivateGpm = viewModel::activateGooglePasswordManager,
                                onToggleGpmAuthorized = viewModel::setGpmAuthorized,
                                onDisconnectSite = viewModel::disconnectSite
                            )
                        }
                    )
                }

                if (state.isPermissionsOpen) {
                    PermissionsSheet(
                        snapshot = permissionsSnapshot,
                        isSendingTestPush = state.isSendingTestPush,
                        pushTestStatus = state.pushTestStatus,
                        onDismiss = { viewModel.setPermissionsOpen(false) },
                        onRequestNotifications = ::requestNotificationsPermission,
                        onOpenNotificationSettings = { PermissionsManager.openNotificationSettings(this@MainActivity) },
                        onRequestMicrophone = { requestMicrophonePermission(launchVoiceOnGrant = false) },
                        onOpenAppDetailsSettings = { PermissionsManager.openAppDetailsSettings(this@MainActivity) },
                        onOpenBiometricSettings = { PermissionsManager.openBiometricSettings(this@MainActivity) },
                        onOpenAppLinksSettings = { PermissionsManager.openAppLinksSettings(this@MainActivity) },
                        onSendTestPush = viewModel::sendTestPush
                    )
                }

                if (state.isFrictionSheetOpen) {
                    FrictionReportSheet(
                        initialTag = state.frictionInitialTag,
                        initialNote = state.frictionInitialNote,
                        activeScreenLabel = viewModel.currentActiveScreenLabel(),
                        isSubmitting = state.isSubmittingFriction,
                        statusMessage = state.frictionStatusMessage,
                        onDismiss = viewModel::closeFrictionReport,
                        onSubmit = viewModel::submitFrictionReport
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.isAppInForeground = true
        viewModel.refreshAll()
    }

    override fun onStop() {
        viewModel.isAppInForeground = false
        super.onStop()
    }

    override fun onDestroy() {
        if (::voiceSpeaker.isInitialized) {
            voiceSpeaker.shutdown()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
            val combinedText = when {
                !sharedSubject.isNullOrBlank() && !sharedText.isNullOrBlank() && !sharedText.contains(sharedSubject) ->
                    "$sharedSubject\n$sharedText"
                !sharedText.isNullOrBlank() -> sharedText
                else -> sharedSubject
            }
            val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            }?.filterNotNull().orEmpty().ifEmpty {
                val clip = intent.clipData
                if (clip != null) {
                    (0 until clip.itemCount).mapNotNull { clip.getItemAt(it)?.uri }
                } else {
                    emptyList()
                }
            }
            if (!combinedText.isNullOrBlank() || uris.isNotEmpty()) {
                viewModel.receiveSharedMultiple(combinedText, uris, intent.type)
                return
            }
        }

        if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
            val combinedText = when {
                !sharedSubject.isNullOrBlank() && !sharedText.isNullOrBlank() && !sharedText.contains(sharedSubject) ->
                    "$sharedSubject\n$sharedText"
                !sharedText.isNullOrBlank() -> sharedText
                else -> sharedSubject
            }
            val sharedStreamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
            if (sharedStreamUri != null) {
                viewModel.receiveSharedMultiple(combinedText, listOf(sharedStreamUri), intent.type)
                return
            }
            if (!combinedText.isNullOrBlank()) {
                viewModel.receiveSharedContent(combinedText, null)
                return
            }
        }

        val notificationDeepLink = intent.getStringExtra(DotNotifications.EXTRA_DEEP_LINK)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: intent.getStringExtra("deepLink")?.trim()?.takeIf { it.isNotEmpty() }
        if (notificationDeepLink != null) {
            DeepLinkRouter.parse(notificationDeepLink)?.let { dest ->
                viewModel.handleDeepLink(dest)
                return
            }
        }

        val dataUri = intent.dataString?.trim()
        if (!dataUri.isNullOrBlank()) {
            val destination = DeepLinkRouter.parse(dataUri)
            if (destination != null) {
                viewModel.handleDeepLink(destination)
                return
            }
        }

        val fcmApprovalId = intent.getStringExtra("approvalId")?.trim()
        if (!fcmApprovalId.isNullOrBlank()) {
            viewModel.handleDeepLink(RuzuDestination.Approval(fcmApprovalId))
            return
        }

        val fcmThreadId = intent.getStringExtra("threadId")?.trim()
        if (!fcmThreadId.isNullOrBlank()) {
            viewModel.handleDeepLink(RuzuDestination.Thread(fcmThreadId))
            return
        }

        if (intent.getBooleanExtra(DotNotifications.EXTRA_OPEN_BROWSER, false) ||
            intent.getStringExtra("type") == "takeover"
        ) {
            viewModel.handleDeepLink(RuzuDestination.LiveBrowser)
        }
    }

    private fun launchNativeQrScanner() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    viewModel.pairFromQrPayload(raw)
                }
            }
            .addOnFailureListener { err ->
                val msg = err.localizedMessage ?: L10n.tr(
                    "Scanner QR indisponible — utilise « Entrer l'adresse du serveur ».",
                    "QR scanner unavailable — use \"Enter server URL\"."
                )
                viewModel.pairFromQrPayload("invalid:$msg")
            }
    }
}
