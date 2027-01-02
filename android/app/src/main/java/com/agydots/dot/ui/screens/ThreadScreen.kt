package com.agydots.dot.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.ArtifactRecord
import com.agydots.dot.data.ChatMessage
import com.agydots.dot.data.EngineAuthRequiredNotice
import com.agydots.dot.data.ImageAttachment
import com.agydots.dot.data.RichBlock
import com.agydots.dot.data.SentinelSessionView
import com.agydots.dot.data.ToolEventRecord
import com.agydots.dot.data.WsConnectionState
import com.agydots.dot.ui.DotUiState
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.components.MarkdownText
import com.agydots.dot.ui.components.RichBlocksColumn
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuMascot
import com.agydots.dot.ui.components.RuzuMascotState
import com.agydots.dot.ui.components.RuzuMorphingLoader
import com.agydots.dot.ui.components.RuzuSealBadge
import com.agydots.dot.ui.components.RuzuTonalIconBadge
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.currentUiLocale
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.LocalRuzuColors
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuJadeBorder
import com.agydots.dot.ui.theme.RuzuJadeTint
import com.agydots.dot.ui.theme.RuzuLine
import com.agydots.dot.ui.theme.RuzuLineStrong
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuSeal
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.ui.theme.ruzuPressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(
    state: DotUiState,
    draftText: String,
    speakingMessageId: Long? = null,
    isLaunchBeat: Boolean = false,
    vaultApprovedNonce: Int = 0,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onCancelRun: () -> Unit,
    onPrioritizeQueued: (String) -> Unit = {},
    onCancelQueued: (String) -> Unit = {},
    onPickImage: () -> Unit,
    onVoiceInput: () -> Unit,
    onToggleAutoRead: () -> Unit = {},
    onToggleSpeakMessage: (ChatMessage) -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    onOpenArtifact: (ArtifactRecord) -> Unit = {},
    onRemovePendingImage: (Int) -> Unit,
    onOpenThreads: () -> Unit = {},
    onOpenLiveBrowser: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMemoryActivity: () -> Unit,
    onOpenRoutines: () -> Unit,
    onOpenSettings: () -> Unit,
    onRevokeSentinelSession: (String) -> Unit = {},
    onFetchBrowserScreenshot: suspend () -> ByteArray? = { null },
    onFetchRichImageBytes: suspend (String) -> ByteArray? = { null },
    onLoadOlderMessages: () -> Unit = {},
    onExitDemoToConnect: () -> Unit = {},
    onReportError: (String) -> Unit = {},
    onConnectRequiredEngine: (String) -> Unit = {},
    onFallbackToAgy: () -> Unit = {},
    onDismissEngineAuthBanner: () -> Unit = {},
    onClearError: () -> Unit
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()

    val sendAndDismissKeyboard: (String) -> Unit = { text ->
        haptics.confirm()
        keyboardController?.hide()
        focusManager.clearFocus()
        onSend(text)
        coroutineScope.launch {
            runCatching { listState.scrollToItem(0) }
        }
    }

    LaunchedEffect(state.errorMessage) {
        val msg = state.errorMessage ?: return@LaunchedEffect
        val res = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = L10n.tr("Signaler", "Report"),
            duration = SnackbarDuration.Long
        )
        onClearError()
        if (res == SnackbarResult.ActionPerformed) {
            onReportError(msg)
        }
    }

    val showScrollToBottom by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }

    val shouldLoadOlder by remember(state.hasMoreMessages, state.isLoadingOlderMessages) {
        derivedStateOf {
            if (!state.hasMoreMessages || state.isLoadingOlderMessages) return@derivedStateOf false
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) return@derivedStateOf false
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisibleIndex >= (total - 6).coerceAtLeast(0)
        }
    }

    LaunchedEffect(shouldLoadOlder) {
        if (shouldLoadOlder) {
            onLoadOlderMessages()
        }
    }

    // With reverseLayout = true, index 0 is already anchored at the bottom on frame 0.
    // Only snap to index 0 when a brand-new message arrives and the user is already near the bottom.
    val latestMessageId = state.messages.lastOrNull()?.id
    LaunchedEffect(latestMessageId, state.isSending) {
        if (!showScrollToBottom && (latestMessageId != null || state.isSending)) {
            runCatching { listState.scrollToItem(0) }
        }
    }

    var celebratingHappy by remember { mutableStateOf(false) }
    var wasSending by remember { mutableStateOf(false) }
    var lastCelebratedMsgId by remember { mutableStateOf(state.messages.lastOrNull()?.id) }
    var lastVaultNonce by remember { mutableIntStateOf(vaultApprovedNonce) }
    val hasActiveVault = state.activeVaultApproval != null || state.mobileWebLoginApproval != null

    LaunchedEffect(state.isSending, vaultApprovedNonce) {
        val lastMsg = state.messages.lastOrNull()
        val finishedTurnCleanly = wasSending && !state.isSending && state.errorMessage == null &&
            lastMsg != null && lastMsg.role != "user" && lastMsg.id != lastCelebratedMsgId
        val approvedVaultCleanly = vaultApprovedNonce > lastVaultNonce
        wasSending = state.isSending
        lastVaultNonce = vaultApprovedNonce
        if (finishedTurnCleanly && lastMsg != null) {
            lastCelebratedMsgId = lastMsg.id
        }
        if (finishedTurnCleanly || approvedVaultCleanly) {
            try {
                celebratingHappy = true
                delay(680L)
            } finally {
                celebratingHappy = false
            }
        }
    }

    val headerMascotState = when {
        isLaunchBeat -> RuzuMascotState.Launch
        hasActiveVault -> RuzuMascotState.Shield
        celebratingHappy -> RuzuMascotState.Happy
        speakingMessageId != null -> RuzuMascotState.Speaking
        state.isSending -> RuzuMascotState.Thinking
        else -> RuzuMascotState.Idle
    }
    val settingsInteraction = remember { MutableInteractionSource() }

    Scaffold(
        containerColor = DotBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DotBg,
                    titleContentColor = DotText
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    ) {
                        val indicatorColor = when {
                            state.config.isDemoMode -> DotEmerald
                            state.wsState == WsConnectionState.CONNECTED && state.health?.acpReady == true -> DotEmerald
                            state.wsState == WsConnectionState.CONNECTING -> DotAmber
                            state.wsState == WsConnectionState.CONNECTED -> DotAmber
                            else -> DotError
                        }
                        RuzuSealBadge(
                            size = 44.dp,
                            state = headerMascotState,
                            statusColor = indicatorColor,
                            isPulsingStatus = state.wsState == WsConnectionState.CONNECTING && !state.config.isDemoMode
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                "Ruzu",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium,
                                color = RuzuTextHi,
                                maxLines = 1
                            )
                            val connHint = when {
                                state.wsState == WsConnectionState.CONNECTING && !state.config.isDemoMode -> tr("Connexion…", "Connecting…")
                                state.wsState == WsConnectionState.DISCONNECTED && !state.config.isDemoMode -> tr("Hors ligne", "Offline")
                                else -> null
                            }
                            if (connHint != null) {
                                Text(
                                    connHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DotTextMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                },
                actions = {
                    Surface(
                        onClick = {
                            haptics.tick()
                            onOpenSettings()
                        },
                        interactionSource = settingsInteraction,
                        shape = CircleShape,
                        color = DotSurfaceVariant,
                        border = BorderStroke(1.dp, RuzuLine),
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .size(38.dp)
                            .ruzuPressScale(settingsInteraction, pressedScale = 0.92f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = tr("Paramètres", "Settings"),
                                tint = RuzuTextHi,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            ComposerBar(
                draftText = draftText,
                onDraftChange = onDraftChange,
                pendingImages = state.pendingImages,
                isSending = state.isSending,
                autoReadAloud = state.autoReadAloud,
                isSpeaking = speakingMessageId != null,
                onSend = { sendAndDismissKeyboard(draftText) },
                onCancelRun = onCancelRun,
                onPickImage = onPickImage,
                onVoiceInput = onVoiceInput,
                onToggleAutoRead = onToggleAutoRead,
                onStopSpeaking = onStopSpeaking,
                onRemovePendingImage = onRemovePendingImage
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.config.isDemoMode) {
                Surface(
                    color = RuzuJadeTint,
                    border = BorderStroke(1.dp, RuzuJadeBorder),
                    shape = RoundedCornerShape(12.dp),
                    onClick = onExitDemoToConnect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            tr("Mode démo interactif", "Interactive demo mode"),
                            style = MaterialTheme.typography.labelSmall,
                            color = RuzuTextHi,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tr("Connecter mon serveur →", "Connect my server →"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DotEmerald
                        )
                    }
                }

                // 1-tap Demo Discovery Chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    val chipColors = AssistChipDefaults.assistChipColors(
                        containerColor = DotSurface,
                        labelColor = RuzuTextHi
                    )
                    val demoMailPrompt = tr("Envoie un mail de test", "Send a test email")
                    AssistChip(
                        onClick = onOpenThreads,
                        colors = chipColors,
                        border = BorderStroke(1.dp, DotBorder),
                        label = { Text(tr("Fils & Objectifs", "Threads & Goals"), style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { sendAndDismissKeyboard(demoMailPrompt) },
                        colors = chipColors,
                        border = BorderStroke(1.dp, DotBorder),
                        label = { Text(tr("Mail Sentinel", "Sentinel Email"), style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = onOpenRoutines,
                        colors = chipColors,
                        border = BorderStroke(1.dp, DotBorder),
                        label = { Text(tr("Veille proactive", "Proactive Watchers"), style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = onOpenMemoryActivity,
                        colors = chipColors,
                        border = BorderStroke(1.dp, DotBorder),
                        label = { Text(tr("Mémoire & Fichiers", "Memory & Files"), style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = onOpenExtensions,
                        colors = chipColors,
                        border = BorderStroke(1.dp, DotBorder),
                        label = { Text(tr("Comptes & Apps", "Accounts & Apps"), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (state.sentinelSessions.isNotEmpty()) {
                ActiveSentinelSessionsBanner(
                    sessions = state.sentinelSessions,
                    onRevoke = onRevokeSentinelSession
                )
            }

            AnimatedVisibility(
                visible = state.engineAuthRequired != null,
                enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
            ) {
                state.engineAuthRequired?.let { notice ->
                    EngineAuthRequiredBanner(
                        notice = notice,
                        onConnect = {
                            haptics.confirm()
                            onConnectRequiredEngine(notice.engineId)
                        },
                        onFallbackAgy = {
                            haptics.tick()
                            onFallbackToAgy()
                        },
                        onDismiss = onDismissEngineAuthBanner
                    )
                }
            }

            when {
                state.messages.isEmpty() && !state.isSending && !state.hasLoadedMessages -> {
                    // Calm initial sync placeholder: never flash empty-state suggestions while loading
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RuzuMascot(
                                size = 64.dp,
                                state = RuzuMascotState.Thinking,
                                showSealBackground = false
                            )
                            Text(
                                text = tr("Synchronisation de ton fil…", "Syncing your thread…"),
                                style = MaterialTheme.typography.bodySmall,
                                color = DotTextMuted
                            )
                        }
                    }
                }
                state.messages.isEmpty() && !state.isSending -> {
                    EmptyStateWelcome(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        isLaunchBeat = isLaunchBeat,
                        onStarterPrompt = sendAndDismissKeyboard
                    )
                }
                else -> {
                    val reversedMessages = remember(state.messages) { state.messages.asReversed() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(
                            state = listState,
                            reverseLayout = true,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Bottom)
                        ) {
                            if (state.isSending) {
                                item(key = "streaming") {
                                    Box(
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = RuzuMotion.effectsDefault(reduceMotion),
                                            placementSpec = RuzuMotion.spatialDefault(reduceMotion),
                                            fadeOutSpec = RuzuMotion.effectsFast(reduceMotion)
                                        )
                                    ) {
                                        StreamingCard(
                                            text = state.streamingText,
                                            thought = state.streamingThought,
                                            activeTools = state.streamingTools,
                                            richBlocks = state.streamingRichBlocks,
                                            vaultApprovalActive = state.activeVaultApproval != null || state.mobileWebLoginApproval != null,
                                            onFetchBrowserScreenshot = onFetchBrowserScreenshot,
                                            onFetchRichImageBytes = onFetchRichImageBytes,
                                            onOpenLiveBrowser = onOpenLiveBrowser
                                        )
                                    }
                                }
                            }

                            itemsIndexed(
                                items = reversedMessages,
                                key = { _, msg -> msg.id }
                            ) { revIdx, msg ->
                                val chronIdx = state.messages.lastIndex - revIdx
                                val prevMsg = state.messages.getOrNull(chronIdx - 1)
                                val showDayHeader = msg.createdAt > 0L &&
                                    (prevMsg == null || prevMsg.createdAt <= 0L || !isSameCalendarDay(prevMsg.createdAt, msg.createdAt))

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(
                                            fadeInSpec = RuzuMotion.effectsDefault(reduceMotion),
                                            placementSpec = RuzuMotion.spatialDefault(reduceMotion),
                                            fadeOutSpec = RuzuMotion.effectsFast(reduceMotion)
                                        )
                                ) {
                                    if (showDayHeader) {
                                        ConversationDaySeparator(timestampMs = msg.createdAt)
                                        Spacer(Modifier.height(14.dp))
                                    }
                                    if (msg.role == "user") {
                                        val queueEntry = state.queuedMessages.firstOrNull { q ->
                                            q.messageId == msg.id ||
                                                (!msg.clientMessageId.isNullOrBlank() && q.clientMessageId == msg.clientMessageId)
                                        }
                                        UserMessageBubble(
                                            msg = msg,
                                            queueEntry = queueEntry,
                                            onPrioritizeQueued = onPrioritizeQueued,
                                            onCancelQueued = onCancelQueued
                                        )
                                    } else {
                                        AssistantMessageCard(
                                            msg = msg,
                                            isSpeaking = speakingMessageId == msg.id,
                                            onToggleSpeak = { onToggleSpeakMessage(msg) },
                                            onOpenArtifact = onOpenArtifact,
                                            onFetchRichImageBytes = onFetchRichImageBytes,
                                            onOpenLiveBrowser = onOpenLiveBrowser
                                        )
                                    }
                                }
                            }

                            if (state.isLoadingOlderMessages) {
                                item(key = "older_loading") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                fadeInSpec = RuzuMotion.effectsDefault(reduceMotion),
                                                placementSpec = RuzuMotion.spatialDefault(reduceMotion),
                                                fadeOutSpec = RuzuMotion.effectsFast(reduceMotion)
                                            )
                                            .padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RuzuMorphingLoader(
                                            size = 18.dp,
                                            color = DotEmerald
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            tr("Chargement des messages précédents…", "Loading earlier messages…"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DotTextMuted
                                        )
                                    }
                                }
                            } else if (!state.hasMoreMessages && state.messages.size >= 15) {
                                item(key = "conversation_start") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            tr("Début de la conversation", "Start of conversation"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DotTextMuted
                                        )
                                    }
                                }
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showScrollToBottom,
                            enter = fadeIn(RuzuMotion.effectsFast(reduceMotion)) +
                                scaleIn(initialScale = 0.84f, animationSpec = RuzuMotion.spatialFast(reduceMotion)),
                            exit = fadeOut(RuzuMotion.effectsFast(reduceMotion)) +
                                scaleOut(targetScale = 0.84f, animationSpec = RuzuMotion.spatialFast(reduceMotion)),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 14.dp, bottom = 12.dp)
                        ) {
                            Surface(
                                onClick = {
                                    haptics.tick()
                                    coroutineScope.launch {
                                        runCatching { listState.animateScrollToItem(0) }
                                    }
                                },
                                shape = CircleShape,
                                color = DotSurface,
                                border = BorderStroke(1.dp, DotBorder),
                                shadowElevation = 4.dp
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowDownward,
                                    contentDescription = tr("Revenir en bas", "Scroll to bottom"),
                                    tint = RuzuTextHi,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineAuthRequiredBanner(
    notice: EngineAuthRequiredNotice,
    onConnect: () -> Unit,
    onFallbackAgy: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = RuzuAccentSoft,
        border = BorderStroke(1.dp, DotAmber.copy(alpha = 0.50f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                RuzuTonalIconBadge(
                    icon = Icons.Rounded.Key,
                    tint = DotAmber,
                    containerColor = DotSurface,
                    borderColor = DotAmber.copy(alpha = 0.35f),
                    size = 32.dp,
                    iconSize = 16.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(
                            "${notice.engineName} nécessite une connexion",
                            "${notice.engineName} requires sign-in"
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (notice.engineId != "agy") {
                            tr(
                                "Connecte ton compte pour continuer, ou reviens sur AGY en un geste.",
                                "Sign in to continue, or switch back to AGY in one tap."
                            )
                        } else {
                            tr(
                                "Connecte ton compte pour reprendre la discussion.",
                                "Sign in to your account to continue chatting."
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = DotTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = tr("Fermer", "Dismiss"),
                        tint = DotTextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onConnect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuzuTextHi,
                        contentColor = RuzuOnInk
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = tr("Connecter ${notice.engineName}", "Sign in to ${notice.engineName}"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (notice.engineId != "agy") {
                    OutlinedButton(
                        onClick = onFallbackAgy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RuzuTextHi),
                        border = BorderStroke(1.dp, DotBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = tr("Revenir sur AGY", "Switch to AGY"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationDaySeparator(timestampMs: Long) {
    val uiLocale = currentUiLocale()
    val label = remember(timestampMs, uiLocale) { formatConversationDayLabel(timestampMs, uiLocale) }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = DotTextMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }
}

private fun isSameCalendarDay(tsA: Long, tsB: Long): Boolean {
    val calA = Calendar.getInstance().apply { timeInMillis = tsA }
    val calB = Calendar.getInstance().apply { timeInMillis = tsB }
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
        calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

private fun formatConversationDayLabel(timestampMs: Long, locale: Locale = Locale.getDefault()): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    if (sameYear && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
        return L10n.tr("Aujourd'hui", "Today", locale)
    }
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (yesterday.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    ) {
        return L10n.tr("Hier", "Yesterday", locale)
    }
    val pattern = if (L10n.isFr(locale)) {
        if (sameYear) "d MMM" else "d MMM yyyy"
    } else {
        if (sameYear) "MMM d" else "MMM d, yyyy"
    }
    return SimpleDateFormat(pattern, L10n.localeFor(locale)).format(Date(timestampMs))
}

@Composable
private fun EmptyStateWelcome(
    modifier: Modifier = Modifier,
    isLaunchBeat: Boolean = false,
    onStarterPrompt: (String) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val starters = listOf(
        tr("Connecte-moi à ElevenLabs", "Connect me to ElevenLabs"),
        tr("Résume mes emails importants du jour", "Summarize today's important emails"),
        tr("Retiens mes préférences de voyage", "Remember my travel preferences")
    )
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RuzuMascot(
            size = 92.dp,
            state = if (isLaunchBeat) RuzuMascotState.Launch else RuzuMascotState.Idle,
            showSealBackground = false,
            interactiveTapWiggle = true
        )
        Spacer(Modifier.height(16.dp))
        Text(
            tr("Ruzu est prêt", "Ruzu is ready"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = RuzuTextHi
        )
        Spacer(Modifier.height(6.dp))
        Text(
            tr(
                "Ton gardien IA dans ta maison numérique privée. Connecte tes services et garde toujours le contrôle.",
                "Your AI Keeper in your private digital home. Connect your services and always stay in control."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = DotTextMuted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        starters.forEachIndexed { idx, prompt ->
            val cardAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
            val cardShiftY = remember { Animatable(if (reduceMotion) 0f else 18f) }
            LaunchedEffect(reduceMotion) {
                if (reduceMotion) {
                    cardAlpha.snapTo(1f)
                    cardShiftY.snapTo(0f)
                } else {
                    delay(idx * 55L)
                    launch { cardAlpha.animateTo(1f, RuzuMotion.effectsDefault(false)) }
                    cardShiftY.animateTo(0f, RuzuMotion.spatialDefault(false))
                }
            }
            val interaction = remember { MutableInteractionSource() }
            OutlinedCard(
                onClick = {
                    haptics.tick()
                    onStarterPrompt(prompt)
                },
                interactionSource = interaction,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .graphicsLayer {
                        alpha = cardAlpha.value
                        translationY = cardShiftY.value
                    }
                    .ruzuPressScale(interaction, pressedScale = 0.97f),
                border = BorderStroke(1.dp, DotBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Text(
                        prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DotText,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = DotTextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UserMessageBubble(
    msg: ChatMessage,
    queueEntry: com.agydots.dot.data.QueuedMessageItem? = null,
    onPrioritizeQueued: (String) -> Unit = {},
    onCancelQueued: (String) -> Unit = {}
) {
    val delivery = queueEntry?.status ?: msg.deliveryStatus
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                if (msg.images.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        items(msg.images) { img ->
                            Base64Thumbnail(img, sizeDp = 92)
                        }
                    }
                }
                Text(
                    msg.text,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = DotText
                )
            }
        }
        if (delivery in setOf("sending", "steered", "queued", "held_approval", "cancelled")) {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val (label, pillColor) = when (delivery) {
                    "sending" -> tr("Envoi…", "Sending…") to DotTextMuted
                    "steered" -> tr("⚡ Transmis en direct", "⚡ Sent live") to DotEmerald
                    "queued" -> tr("En file · au tour suivant", "Queued · next turn") to RuzuTextHi
                    "held_approval" -> tr("En attente de ta validation Sentinel", "Waiting for Sentinel approval") to DotTextMuted
                    "cancelled" -> tr("Annulé", "Cancelled") to DotTextMuted
                    else -> "" to DotTextMuted
                }
                if (label.isNotEmpty()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = pillColor
                    )
                }
                if (delivery == "queued" && queueEntry != null) {
                    Surface(
                        onClick = { onPrioritizeQueued(queueEntry.id) },
                        shape = RoundedCornerShape(999.dp),
                        color = DotSurfaceVariant,
                        border = BorderStroke(1.dp, DotBorder)
                    ) {
                        Text(
                            text = tr("Prioriser", "Prioritize"),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = RuzuTextHi
                        )
                    }
                    Surface(
                        onClick = { onCancelQueued(queueEntry.id) },
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, DotBorder)
                    ) {
                        Text(
                            text = "×",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageCard(
    msg: ChatMessage,
    isSpeaking: Boolean,
    onToggleSpeak: () -> Unit,
    onOpenArtifact: (ArtifactRecord) -> Unit,
    onFetchRichImageBytes: suspend (String) -> ByteArray?,
    onOpenLiveBrowser: () -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    var copied by remember(msg.id) { mutableStateOf(false) }
    var showTools by remember(msg.id) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            RuzuMascot(
                size = 30.dp,
                state = if (isSpeaking) RuzuMascotState.Speaking else RuzuMascotState.Idle,
                showSealBackground = false
            )
            Text(
                text = if (msg.role == "routine") "Ruzu · Routine" else "Ruzu",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (msg.role == "routine") DotEmerald else DotTextMuted
            )
        }

        MarkdownText(
            text = msg.text,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp)
        )

        if (msg.images.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(msg.images) { img ->
                    Base64Thumbnail(img, sizeDp = 160)
                }
            }
        }

        if (msg.richBlocks.isNotEmpty()) {
            RichBlocksColumn(
                blocks = msg.richBlocks,
                onFetchImageBytes = onFetchRichImageBytes,
                onOpenLiveBrowser = onOpenLiveBrowser
            )
        }

            if (msg.artifacts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    msg.artifacts.forEach { artifact ->
                        Surface(
                            onClick = {
                                haptics.tap()
                                onOpenArtifact(artifact)
                            },
                            color = DotSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = DotEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = artifact.title.ifBlank { artifact.filename },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = RuzuTextHi,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = tr("Ouvrir", "Open"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotEmerald
                                )
                            }
                        }
                    }
                }
            }

            if (msg.toolEvents.isNotEmpty()) {
                val uiLocale = currentUiLocale()
                val stepItems = remember(msg.toolEvents, uiLocale) {
                    msg.toolEvents.map { ev ->
                        val label = ev.summary?.takeIf { it.isNotBlank() } ?: humanToolAction(ev, finished = true, locale = uiLocale)
                        val dur = formatToolDuration(ev.durationMs, uiLocale)
                        if (dur != null) "$label ($dur)" else label
                    }.distinct()
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showTools = !showTools }
                            .padding(vertical = 2.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = DotEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (stepItems.size == 1) {
                                stepItems.first()
                            } else {
                                tr("${stepItems.size} étapes effectuées", "${stepItems.size} steps completed")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                        if (stepItems.size > 1) {
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (showTools) 180f else 0f,
                                animationSpec = RuzuMotion.spatialFast(reduceMotion),
                                label = "toolStepsChevron"
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = DotTextMuted,
                                modifier = Modifier
                                    .size(14.dp)
                                    .rotate(chevronRotation)
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = showTools && stepItems.size > 1,
                        enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
                        exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            stepItems.forEach { label ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = DotEmerald,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotTextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val hasRichBrowserAction = msg.richBlocks.any { it.openBrowser }
            if (msg.takeoverRequested || (!msg.browserUrl.isNullOrBlank() && !hasRichBrowserAction)) {
                val isTakeover = msg.takeoverRequested
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = if (isTakeover) BorderStroke(1.dp, DotAmber) else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Language,
                                contentDescription = null,
                                tint = if (isTakeover) DotAmber else DotEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = msg.browserUrl?.takeUnless { it == "live" }
                                    ?: if (isTakeover) {
                                        tr("Action requise sur la page", "Action required on page")
                                    } else {
                                        tr("Page ouverte dans le navigateur", "Page open in browser")
                                    },
                                style = MaterialTheme.typography.labelMedium,
                                color = DotText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = onOpenLiveBrowser,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isTakeover) DotAmber else RuzuTextHi,
                                contentColor = RuzuOnInk
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                if (isTakeover) Icons.Rounded.TouchApp else Icons.Rounded.Language,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isTakeover) tr("Prendre la main", "Take over") else tr("Ouvrir le navigateur", "Open browser"),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Subtle Listen, Copy & Share actions
            if (msg.text.isNotBlank()) {
                val shareChooserLabel = tr("Partager", "Share")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptics.tap()
                                onToggleSpeak()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) tr("Arrêter la lecture", "Stop reading") else tr("Écouter", "Listen"),
                            tint = if (isSpeaking) DotEmerald else DotTextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isSpeaking) tr("Arrêter", "Stop") else tr("Écouter", "Listen"),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSpeaking) DotEmerald else DotTextMuted
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptics.confirm()
                                clipboard.setText(AnnotatedString(msg.text))
                                copied = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = tr("Copier", "Copy"),
                            tint = if (copied) DotEmerald else DotTextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (copied) tr("Copié", "Copied") else tr("Copier", "Copy"),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) DotEmerald else DotTextMuted
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptics.tap()
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, msg.text)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(sendIntent, shareChooserLabel))
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = shareChooserLabel,
                            tint = DotTextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = shareChooserLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted
                        )
                    }
                }
            }
    }
}

@Composable
private fun ActiveSentinelSessionsBanner(
    sessions: List<SentinelSessionView>,
    onRevoke: (String) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sessions) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(RuzuMotion.spatialDefault(reduceMotion))
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 2.dp)
    ) {
        sessions.forEach { session ->
            val minsLeft = if (session.expiresAt > 0L) {
                (((session.expiresAt - nowMs) + 59_999L) / 60_000L).coerceAtLeast(1L).toInt()
            } else {
                ((session.remainingSeconds + 59) / 60).coerceAtLeast(1)
            }
            val label = session.displayName.ifBlank { session.connectorId }

            Surface(
                color = RuzuAccentSoft,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DotAmber.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = DotAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tr("$label autorisé · $minsLeft min", "$label allowed · $minsLeft min"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = RuzuTextHi,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = {
                            haptics.reject()
                            onRevoke(session.connectorId)
                        },
                        color = RuzuSeal,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = tr("Révoquer", "Revoke"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingCard(
    text: String,
    thought: String = "",
    activeTools: List<ToolEventRecord>,
    richBlocks: List<RichBlock> = emptyList(),
    vaultApprovalActive: Boolean = false,
    onFetchBrowserScreenshot: suspend () -> ByteArray? = { null },
    onFetchRichImageBytes: suspend (String) -> ByteArray? = { null },
    onOpenLiveBrowser: () -> Unit = {}
) {
    var timelineExpanded by remember { mutableStateOf(true) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var elapsedSec by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1_000L)
            elapsedSec += 1
        }
    }

    // Keep live browser thumbnail active throughout the turn once any browser/CUA step has run
    val hasBrowserActivity = remember(activeTools) {
        activeTools.any { tool ->
            val n = tool.name.lowercase()
            n.startsWith("browser_") ||
                n.contains("browser") ||
                n.contains("playwright") ||
                n.contains("navigate") ||
                n.contains("cua")
        }
    }

    LaunchedEffect(hasBrowserActivity, vaultApprovalActive) {
        if (!hasBrowserActivity || vaultApprovalActive) {
            previewBitmap = null
            return@LaunchedEffect
        }
        while (isActive) {
            val bytes = runCatching { onFetchBrowserScreenshot() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                val decoded = withContext(Dispatchers.Default) {
                    runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
                previewBitmap = decoded
            } else {
                previewBitmap = null
            }
            delay(2_500L)
        }
    }

    val uiLocale = currentUiLocale()
    val reduceMotion = LocalRuzuReduceMotion.current
    val haptics = rememberRuzuHaptics()
    val cleanedThought = remember(thought) { sanitizeLiveThought(thought) }
    val hasDetails = activeTools.isNotEmpty() || cleanedThought.isNotEmpty()
    val streamingMascotState = when {
        vaultApprovalActive -> RuzuMascotState.Shield
        hasBrowserActivity -> RuzuMascotState.Browsing
        else -> RuzuMascotState.Thinking
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (timelineExpanded) 180f else 0f,
        animationSpec = RuzuMotion.spatialFast(reduceMotion),
        label = "streamTimelineChevron"
    )

    val liveStatusLabel = remember(activeTools, cleanedThought, text, uiLocale) {
        val current = activeTools.lastOrNull {
            it.status.equals("running", ignoreCase = true) ||
                it.status.equals("pending", ignoreCase = true) ||
                it.status.equals("in_progress", ignoreCase = true) ||
                it.status.equals("waiting_sentinel", ignoreCase = true)
        } ?: activeTools.lastOrNull()
        when {
            current != null -> current.summary?.takeIf { it.isNotBlank() } ?: humanToolAction(current, finished = false, locale = uiLocale)
            text.isNotBlank() -> L10n.tr("Rédaction de la réponse…", "Writing reply…", uiLocale)
            cleanedThought.isNotEmpty() -> L10n.tr("Analyse en cours…", "Analyzing…", uiLocale)
            else -> L10n.tr("Ruzu réfléchit…", "Ruzu is thinking…", uiLocale)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = hasDetails) {
                    haptics.tick()
                    timelineExpanded = !timelineExpanded
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            RuzuMascot(
                size = 48.dp,
                state = streamingMascotState,
                showSealBackground = false
            )
            AnimatedContent(
                targetState = liveStatusLabel,
                transitionSpec = {
                    fadeIn(RuzuMotion.effectsFast(reduceMotion)) togetherWith
                        fadeOut(RuzuMotion.effectsFast(reduceMotion))
                },
                label = "liveStatusLabel",
                modifier = Modifier.weight(1f)
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = RuzuTextHi,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (elapsedSec > 0) {
                Text(
                    text = "${elapsedSec} s",
                    style = MaterialTheme.typography.labelSmall,
                    color = DotTextMuted
                )
            }
            if (activeTools.isNotEmpty()) {
                val doneCount = activeTools.count {
                    it.status.equals("done", ignoreCase = true) ||
                        it.status.equals("completed", ignoreCase = true)
                }
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "$doneCount/${activeTools.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DotEmerald,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (hasDetails) {
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = if (timelineExpanded) tr("Réduire", "Collapse") else tr("Détails", "Details"),
                    tint = DotTextMuted,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        AnimatedVisibility(
            visible = timelineExpanded && hasDetails,
            enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
            exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(
                            ((activeTools.size * 24) + (if (cleanedThought.isNotEmpty()) 44 else 0))
                                .coerceIn(24, 180).dp
                        )
                        .clip(RoundedCornerShape(999.dp))
                        .background(RuzuLine)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (cleanedThought.isNotEmpty()) {
                        Text(
                            text = cleanedThought,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontStyle = FontStyle.Italic,
                                lineHeight = 18.sp
                            ),
                            color = DotTextMuted,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    activeTools.forEach { step ->
                        val st = step.status.lowercase()
                        val isDone = st == "done" || st == "completed"
                        val isSentinelWait = st == "waiting_sentinel"
                        val isErr = st == "error" || st == "failed"
                        val stepLabel = step.summary?.takeIf { it.isNotBlank() }
                            ?: humanToolAction(step, finished = isDone, locale = uiLocale)
                        val durationLabel = formatToolDuration(step.durationMs, uiLocale)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(16.dp)
                            ) {
                                when {
                                    isSentinelWait -> Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = DotAmber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    isErr -> Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = DotError,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    isDone -> Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = DotEmerald,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    else -> RuzuInlineSpinner(
                                        size = 11.dp,
                                        color = RuzuTextHi
                                    )
                                }
                            }
                            Text(
                                text = stepLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDone) DotTextMuted else RuzuTextHi,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (durationLabel != null) {
                                Text(
                                    text = durationLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DotTextMuted.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }

        previewBitmap?.let { bmp ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, DotEmerald.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenLiveBrowser)
            ) {
                Image(
                    bitmap = bmp,
                    contentDescription = tr("Aperçu navigateur en direct", "Live browser preview"),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Language,
                            contentDescription = null,
                            tint = DotEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = tr("Direct · Ouvrir", "Live · Open"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        if (richBlocks.isNotEmpty()) {
            RichBlocksColumn(
                blocks = richBlocks,
                onFetchImageBytes = onFetchRichImageBytes,
                onOpenLiveBrowser = onOpenLiveBrowser
            )
        }

        if (text.isNotBlank()) {
            MarkdownText(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp)
            )
        }
    }
}

private fun sanitizeLiveThought(raw: String): String {
    if (raw.isBlank()) return ""
    val cleaned = raw
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`[^`]*`"), " ")
        .replace(Regex("\\b(?:mcp_[a-z0-9_]+|browser_[a-z_]+|vault_[a-z_]+|gpm_[a-z_]+|gmail_[a-z_]+|gcal_[a-z_]+|memory_[a-z_]+|routine_[a-z_]+|watcher_[a-z_]+)\\b", RegexOption.IGNORE_CASE), "")
        .replace(Regex("[*_#]+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (cleaned.length <= 180) return cleaned
    val tail = cleaned.takeLast(180)
    val spaceIdx = tail.indexOf(' ')
    return if (spaceIdx in 1..24) "…" + tail.substring(spaceIdx + 1) else "…$tail"
}

private fun formatToolDuration(durationMs: Long?, locale: Locale = Locale.getDefault()): String? {
    if (durationMs == null || durationMs <= 0L) return null
    return if (durationMs < 1_000L) {
        "${durationMs} ms"
    } else {
        String.format(L10n.numberLocale(locale), "%.1f s", durationMs / 1000.0)
    }
}

private fun humanToolAction(
    tool: ToolEventRecord,
    finished: Boolean,
    locale: Locale = Locale.getDefault()
): String {
    val n = tool.name.lowercase()
    val host = tool.url?.let { raw ->
        runCatching { android.net.Uri.parse(raw).host?.removePrefix("www.") }.getOrNull()
    }?.takeIf { it.isNotBlank() }

    return when {
        n.contains("web_fetch") ->
            if (finished) {
                L10n.tr(
                    "Page web lue${host?.let { " ($it)" } ?: ""}",
                    "Web page read${host?.let { " ($it)" } ?: ""}",
                    locale
                )
            } else {
                L10n.tr(
                    "Lecture de ${host ?: "la page web"}…",
                    "Reading ${host ?: "web page"}…",
                    locale
                )
            }
        n.contains("gmail_send") || n.contains("email_send") ->
            if (finished) {
                L10n.tr("Envoi d'email traité", "Email sending handled", locale)
            } else {
                L10n.tr("Préparation de l'envoi d'email…", "Preparing to send email…", locale)
            }
        n.contains("gmail_create_draft") || n.contains("email_create_draft") ->
            if (finished) {
                L10n.tr("Brouillon enregistré", "Draft saved", locale)
            } else {
                L10n.tr("Enregistrement du brouillon…", "Saving draft…", locale)
            }
        n.contains("gmail_") || n.contains("email_") ->
            if (finished) {
                L10n.tr("Emails consultés", "Emails checked", locale)
            } else {
                L10n.tr("Consultation de tes emails…", "Checking your emails…", locale)
            }
        n.contains("gcal_create") ->
            if (finished) {
                L10n.tr("Événement ajouté à l'agenda", "Event added to calendar", locale)
            } else {
                L10n.tr("Ajout à ton agenda…", "Adding to your calendar…", locale)
            }
        n.contains("gcal_") ->
            if (finished) {
                L10n.tr("Agenda consulté", "Calendar checked", locale)
            } else {
                L10n.tr("Vérification de ton agenda…", "Checking your calendar…", locale)
            }
        n.contains("gdrive_") ->
            if (finished) {
                L10n.tr("Google Drive consulté", "Google Drive checked", locale)
            } else {
                L10n.tr("Recherche dans Google Drive…", "Searching Google Drive…", locale)
            }
        n.contains("gdocs_") ->
            if (finished) {
                L10n.tr("Google Doc traité", "Google Doc processed", locale)
            } else {
                L10n.tr("Lecture / écriture Google Doc…", "Reading / updating Google Doc…", locale)
            }
        n.contains("gsheets_") ->
            if (finished) {
                L10n.tr("Google Sheets mis à jour", "Google Sheets updated", locale)
            } else {
                L10n.tr("Consultation de Google Sheets…", "Checking Google Sheets…", locale)
            }
        n.contains("memory_save") ->
            if (finished) {
                L10n.tr("Mémoire mise à jour", "Memory updated", locale)
            } else {
                L10n.tr("Mise à jour de ta mémoire…", "Updating your memory…", locale)
            }
        n.contains("memory_delete") ->
            if (finished) {
                L10n.tr("Souvenir oublié", "Memory removed", locale)
            } else {
                L10n.tr("Mise à jour de ta mémoire…", "Updating your memory…", locale)
            }
        n.contains("memory_") ->
            if (finished) {
                L10n.tr("Mémoire consultée", "Memory checked", locale)
            } else {
                L10n.tr("Consultation de ta mémoire…", "Checking your memory…", locale)
            }
        n.contains("artifact_") ->
            if (finished) {
                L10n.tr("Fichier prêt", "File ready", locale)
            } else {
                L10n.tr("Préparation du fichier…", "Preparing file…", locale)
            }
        n.contains("reminder_") ->
            if (finished) {
                L10n.tr("Rappel programmé", "Reminder scheduled", locale)
            } else {
                L10n.tr("Programmation du rappel…", "Scheduling reminder…", locale)
            }
        n.contains("watcher_") ->
            if (finished) {
                L10n.tr("Veille mise à jour", "Watcher updated", locale)
            } else {
                L10n.tr("Vérification de veille…", "Checking watcher…", locale)
            }
        n.startsWith("mcp_") ->
            if (finished) {
                L10n.tr("App connectée utilisée", "Connected app action completed", locale)
            } else {
                L10n.tr("Appel d'une app connectée…", "Running connected app action…", locale)
            }
        n.contains("routine_") ->
            if (finished) {
                L10n.tr("Routine mise à jour", "Routine updated", locale)
            } else {
                L10n.tr("Planification de routine…", "Scheduling routine…", locale)
            }
        n.contains("vault_") || n.contains("gpm_") || n.contains("ask_user_choice") ->
            if (finished) {
                L10n.tr("Validation sécurisée", "Secure verification completed", locale)
            } else {
                L10n.tr("Vérification sécurisée…", "Verifying securely…", locale)
            }
        n.contains("browser") || n.contains("playwright") || n.contains("navigate") || n.contains("cua") ->
            if (finished) {
                L10n.tr(
                    "Navigation web${host?.let { " ($it)" } ?: ""}",
                    "Web browsing${host?.let { " ($it)" } ?: ""}",
                    locale
                )
            } else {
                L10n.tr(
                    "Navigation${host?.let { " sur $it" } ?: " sur le web"}…",
                    "Browsing${host?.let { " $it" } ?: " the web"}…",
                    locale
                )
            }
        else ->
            if (finished) {
                L10n.tr("Action effectuée", "Action completed", locale)
            } else {
                L10n.tr("Ruzu travaille…", "Ruzu is working…", locale)
            }
    }
}

@Composable
private fun ComposerBar(
    draftText: String,
    onDraftChange: (String) -> Unit,
    pendingImages: List<ImageAttachment>,
    isSending: Boolean,
    autoReadAloud: Boolean,
    isSpeaking: Boolean,
    onSend: () -> Unit,
    onCancelRun: () -> Unit,
    onPickImage: () -> Unit,
    onVoiceInput: () -> Unit,
    onToggleAutoRead: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRemovePendingImage: (Int) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val isDark = LocalRuzuColors.current.isDark
    val haptics = rememberRuzuHaptics()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DotBg)
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
    ) {
        AnimatedVisibility(
            visible = autoReadAloud || isSpeaking,
            enter = expandVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeIn(RuzuMotion.effectsFast(reduceMotion)),
            exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
        ) {
            Surface(
                color = RuzuPositiveTint,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, DotEmerald.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = DotEmerald,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isSpeaking) {
                                tr("Lecture vocale en cours…", "Reading aloud…")
                            } else {
                                tr("Mode Voix actif · lecture auto", "Voice Mode active · auto-read")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = DotEmerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isSpeaking) {
                        Text(
                            text = tr("Arrêter", "Stop"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RuzuTextHi,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    haptics.tap()
                                    onStopSpeaking()
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = pendingImages.isNotEmpty(),
            enter = expandVertically(RuzuMotion.spatialDefault(reduceMotion)) + fadeIn(RuzuMotion.effectsDefault(reduceMotion)),
            exit = shrinkVertically(RuzuMotion.spatialFast(reduceMotion)) + fadeOut(RuzuMotion.effectsFast(reduceMotion))
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                itemsIndexed(pendingImages) { idx, img ->
                    Box {
                        Base64Thumbnail(img, sizeDp = 64)
                        FilledIconButton(
                            onClick = {
                                haptics.tap()
                                onRemovePendingImage(idx)
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(20.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.78f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Retirer", "Remove"), modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }
        }

        // Expressive tonal floating pill dock (continuous messaging — NO Stop button)
        val dockBorderColor by animateColorAsState(
            targetValue = when {
                autoReadAloud || isSpeaking -> DotEmerald.copy(alpha = 0.45f)
                isDark -> RuzuLine
                else -> RuzuLineStrong
            },
            animationSpec = RuzuMotion.effectsFast(reduceMotion),
            label = "composerDockBorder"
        )
        Surface(
            color = if (isDark) DotSurfaceVariant else DotSurface,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.dp, dockBorderColor),
            shadowElevation = if (isDark) 0.dp else 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
            ) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onPickImage()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        Icons.Rounded.AddPhotoAlternate,
                        contentDescription = tr("Ajouter une image", "Attach image"),
                        tint = DotTextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 9.dp)
                ) {
                    if (draftText.isEmpty()) {
                        Text(
                            text = tr("Écrire à Ruzu…", "Message Ruzu…"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DotTextMuted
                        )
                    }
                    BasicTextField(
                        value = draftText,
                        onValueChange = onDraftChange,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = DotText),
                        cursorBrush = SolidColor(RuzuTextHi),
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (draftText.isNotBlank() || pendingImages.isNotEmpty()) {
                                    onSend()
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                IconButton(
                    onClick = {
                        haptics.gestureStart()
                        onVoiceInput()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = tr("Dictée vocale", "Voice dictation"),
                        tint = DotTextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tick()
                        onToggleAutoRead()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        Icons.Rounded.RecordVoiceOver,
                        contentDescription = tr("Mode Voix (lecture auto)", "Voice Mode (auto-read)"),
                        tint = if (autoReadAloud) DotEmerald else DotTextMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }

                val canSend = draftText.isNotBlank() || pendingImages.isNotEmpty()
                val sendScale by animateFloatAsState(
                    targetValue = if (canSend) 1f else 0.86f,
                    animationSpec = RuzuMotion.spatialFast(reduceMotion),
                    label = "composerSendScale"
                )
                val sendContainer by animateColorAsState(
                    targetValue = if (canSend) RuzuTextHi else Color.Transparent,
                    animationSpec = RuzuMotion.effectsFast(reduceMotion),
                    label = "composerSendBg"
                )
                val sendContent by animateColorAsState(
                    targetValue = if (canSend) RuzuOnInk else DotTextMuted.copy(alpha = 0.45f),
                    animationSpec = RuzuMotion.effectsFast(reduceMotion),
                    label = "composerSendFg"
                )
                FilledIconButton(
                    onClick = onSend,
                    enabled = canSend,
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = sendScale
                            scaleY = sendScale
                        },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = sendContainer,
                        contentColor = sendContent,
                        disabledContainerColor = sendContainer,
                        disabledContentColor = sendContent
                    )
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = tr("Envoyer", "Send"), modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun Base64Thumbnail(img: ImageAttachment, sizeDp: Int) {
    val bitmap: Bitmap? = remember(img.data) {
        runCatching {
            val bytes = Base64.decode(img.data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = tr("Image jointe", "Attached image"),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, DotBorder, RoundedCornerShape(10.dp))
        )
    }
}
