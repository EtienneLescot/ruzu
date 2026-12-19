package com.agydots.dot

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.agydots.dot.notifications.DotNotifications
import com.agydots.dot.ui.DotViewModel
import com.agydots.dot.ui.VoiceSpeaker
import com.agydots.dot.ui.screens.ExtensionsSheet
import com.agydots.dot.ui.screens.LiveBrowserDialog
import com.agydots.dot.ui.screens.MemoryActivitySheet
import com.agydots.dot.ui.screens.MobileWebLoginDialog
import com.agydots.dot.ui.screens.OnboardingScreen
import com.agydots.dot.ui.screens.RoutinesSheet
import com.agydots.dot.ui.screens.SettingsSheet
import com.agydots.dot.ui.screens.ThreadScreen
import com.agydots.dot.ui.screens.ThreadsSheet
import com.agydots.dot.ui.screens.VaultApprovalDialog
import com.agydots.dot.ui.theme.RuzuTheme
import com.agydots.dot.vault.BiometricHelper
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val viewModel: DotViewModel by viewModels()
    private lateinit var voiceSpeaker: VoiceSpeaker

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional permission */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voiceSpeaker = VoiceSpeaker(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        handleIncomingIntent(intent)

        setContent {
            RuzuTheme {
                val state by viewModel.uiState.collectAsState()
                val speakingMessageId by voiceSpeaker.speakingMessageId.collectAsState()
                val scope = rememberCoroutineScope()
                var draftText by remember { mutableStateOf("") }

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

                LaunchedEffect(state.pendingSharedText) {
                    val shared = state.pendingSharedText
                    if (!shared.isNullOrBlank()) {
                        draftText = if (draftText.isBlank()) shared else "$draftText\n$shared"
                        viewModel.consumePendingSharedText()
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
                        startActivity(Intent.createChooser(sendIntent, "Ouvrir ou partager ${share.title}"))
                    }
                }

                LaunchedEffect(state.config.isConfigured, state.config.isDemoMode) {
                    if (state.config.isConfigured && !state.config.isDemoMode) {
                        maybeRequestNotificationsPermission()
                    }
                }

                val showOnboarding = !state.config.isConfigured && !state.config.isDemoMode

                if (showOnboarding) {
                    OnboardingScreen(
                        initialServerUrl = state.config.serverUrl,
                        isPairing = state.isPairing,
                        statusMessage = state.onboardingStatus,
                        onScanQr = ::launchNativeQrScanner,
                        onConnectManual = viewModel::connectManualVm,
                        onStartDemo = viewModel::enterDemoMode
                    )
                } else {
                    LaunchedEffect(state.config.serverUrl, state.config.isDemoMode) {
                        viewModel.refreshAll()
                    }

                    ThreadScreen(
                        state = state,
                        draftText = draftText,
                        speakingMessageId = speakingMessageId,
                        onDraftChange = { draftText = it },
                        onSend = { text ->
                            draftText = ""
                            viewModel.sendMessage(text)
                        },
                        onCancelRun = viewModel::cancelCurrentRun,
                        onPickImage = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onVoiceInput = {
                            voiceSpeaker.stop()
                            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Parle à Ruzu…")
                            }
                            runCatching { voiceLauncher.launch(speechIntent) }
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
                        onOpenSettings = { viewModel.setSettingsOpen(true) },
                        onExitDemoToConnect = viewModel::exitToOnboarding,
                        onClearError = viewModel::clearError
                    )
                }

                if (state.isThreadsOpen) {
                    ThreadsSheet(
                        threads = state.threads,
                        activeThreadId = state.activeThreadId,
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
                    LiveBrowserDialog(
                        liveBrowserUrl = viewModel.apiClient.buildLiveBrowserUrl(),
                        headers = viewModel.apiClient.buildLiveBrowserHeaders(),
                        tabs = state.browserTabs,
                        isGoogleSignInFlow = state.isGoogleSignInFlow,
                        onDismiss = { viewModel.setLiveBrowserOpen(false) },
                        onTakeoverDone = {
                            if (state.isGoogleSignInFlow) {
                                viewModel.finishGoogleSignIn()
                            } else {
                                viewModel.notifyTakeoverDone()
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
                        gpmConfig = state.gpmConfig,
                        isActivatingGpm = state.isConnectingGoogle,
                        connectedSites = state.connectedSites,
                        statusMessage = state.extensionStatusMessage,
                        onDismiss = { viewModel.setExtensionsOpen(false) },
                        onStartGoogleOAuth = viewModel::startGoogleConnector,
                        onConfigureEmailImap = viewModel::configureEmailImap,
                        onAddRemoteMcp = viewModel::addRemoteMcpConnector,
                        onRefreshRemoteMcp = viewModel::refreshRemoteMcpConnector,
                        onUpdateConnector = viewModel::updateConnector,
                        onDisconnectConnector = viewModel::disconnectConnector,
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
                        onCancel = { viewModel.rejectVaultRequest(approval) },
                        onSessionCaptured = { captured ->
                            scope.launch {
                                val auth = BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = "Connexion à ${approval.domain}",
                                    subtitle = "Confirme avec ton empreinte"
                                )
                                auth.onSuccess {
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
                        onReject = { viewModel.rejectVaultRequest(approval) },
                        onApproveWithGpmBiometrics = { email ->
                            scope.launch {
                                val auth = BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = if (approval.kind == "signup") {
                                        "Créer un compte sur ${approval.domain}"
                                    } else {
                                        "Connexion à ${approval.domain}"
                                    },
                                    subtitle = "Confirme avec ton empreinte"
                                )
                                auth.onSuccess {
                                    viewModel.approveVaultWithGpm(approval, email)
                                }
                            }
                        },
                        onApproveWithNativeAuthBiometrics = { user, pass ->
                            scope.launch {
                                val auth = BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = "Connexion à ${approval.domain}",
                                    subtitle = "Confirme avec ton empreinte"
                                )
                                auth.onSuccess {
                                    viewModel.fulfillApprovalWithNativeAuth(approval, user, pass)
                                }
                            }
                        },
                        onSubmit2faCode = { code ->
                            viewModel.submit2faCode(approval, code)
                        },
                        onConfirmPush = {
                            viewModel.confirmPushApproval(approval)
                        },
                        onSelectChoice = { choiceId ->
                            viewModel.submitChoice(approval, choiceId)
                        },
                        onOpenBrowserFallback = {
                            viewModel.openBrowserFallbackForApproval(approval)
                        }
                    )
                }

                if (state.isMemoryActivityOpen) {
                    MemoryActivitySheet(
                        memories = state.memories,
                        activityLog = state.activityLog,
                        artifacts = state.artifacts,
                        downloadingArtifactId = state.downloadingArtifactId,
                        onDismiss = { viewModel.setMemoryActivityOpen(false) },
                        onAddMemory = viewModel::addMemory,
                        onDeleteMemory = viewModel::deleteMemory,
                        onOpenArtifact = viewModel::downloadAndShareArtifact,
                        onDeleteArtifact = viewModel::deleteArtifact
                    )
                }

                if (state.isRoutinesOpen) {
                    RoutinesSheet(
                        routines = state.routines,
                        presets = state.routinePresets,
                        onDismiss = { viewModel.setRoutinesOpen(false) },
                        onActivatePreset = viewModel::activateRoutinePreset,
                        onCreate = viewModel::createRoutine,
                        onToggle = viewModel::toggleRoutine,
                        onRunNow = viewModel::runRoutineNow,
                        onDelete = viewModel::deleteRoutine
                    )
                }

                if (state.isSettingsOpen) {
                    SettingsSheet(
                        config = state.config,
                        health = state.health,
                        testStatus = state.settingsTestStatus,
                        engines = state.engines,
                        activeEngineId = state.activeEngineId,
                        isSwitchingEngine = state.isSwitchingEngine,
                        engineStatusMessage = state.engineStatusMessage,
                        onSelectEngine = viewModel::selectEngine,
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
                        }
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
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
            val combinedText = when {
                !sharedSubject.isNullOrBlank() && !sharedText.isNullOrBlank() && !sharedText.contains(sharedSubject) ->
                    "$sharedSubject\n$sharedText"
                !sharedText.isNullOrBlank() -> sharedText
                else -> sharedSubject
            }
            val sharedImageUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
            if (!combinedText.isNullOrBlank() || sharedImageUri != null) {
                viewModel.receiveSharedContent(combinedText, sharedImageUri)
                return
            }
        }
        val data = intent?.data
        val dataUri = intent?.dataString
        if (data != null && data.scheme.equals("ruzu", ignoreCase = true) && data.host.equals("oauth-callback", ignoreCase = true)) {
            viewModel.handleOAuthCallbackUri(data)
            return
        }
        if (!dataUri.isNullOrBlank() && dataUri.startsWith("ruzu://", ignoreCase = true)) {
            viewModel.pairFromQrPayload(dataUri)
            return
        }
        if (intent?.getBooleanExtra(DotNotifications.EXTRA_OPEN_BROWSER, false) == true) {
            viewModel.setLiveBrowserOpen(true)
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
                val msg = err.localizedMessage ?: "Scanner QR indisponible — utilise « Entrer l'URL de ma VM »."
                viewModel.pairFromQrPayload("invalid:$msg")
            }
    }

    private fun maybeRequestNotificationsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
