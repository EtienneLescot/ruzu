package com.agydots.dot.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agydots.dot.data.ChatMessage
import com.agydots.dot.data.ImageAttachment
import com.agydots.dot.data.WsConnectionState
import com.agydots.dot.ui.DotUiState
import com.agydots.dot.ui.components.MarkdownText
import com.agydots.dot.ui.components.RuzuOrb
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotError
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.RuzuJadeBorder
import com.agydots.dot.ui.theme.RuzuJadeTint
import com.agydots.dot.ui.theme.RuzuLine
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuShell
import com.agydots.dot.ui.theme.RuzuTextHi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(
    state: DotUiState,
    draftText: String,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onCancelRun: () -> Unit,
    onPickImage: () -> Unit,
    onVoiceInput: () -> Unit,
    onRemovePendingImage: (Int) -> Unit,
    onOpenLiveBrowser: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenRoutines: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitDemoToConnect: () -> Unit = {},
    onClearError: () -> Unit
) {
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.errorMessage) {
        val msg = state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearError()
    }

    LaunchedEffect(state.messages.size, state.streamingText.length, state.isSending) {
        val targetIndex = (state.messages.size + if (state.isSending) 1 else 0) - 1
        if (targetIndex >= 0) {
            runCatching { listState.animateScrollToItem(targetIndex) }
        }
    }

    Scaffold(
        containerColor = DotBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DotSurface,
                    titleContentColor = DotText
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val indicatorColor = when {
                            state.config.isDemoMode -> DotEmerald
                            state.wsState == WsConnectionState.CONNECTED && state.health?.acpReady == true -> DotEmerald
                            state.wsState == WsConnectionState.CONNECTING -> DotAmber
                            state.wsState == WsConnectionState.CONNECTED -> DotAmber
                            else -> DotError
                        }
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(indicatorColor)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Ruzu", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, color = RuzuTextHi)
                            val subtitle = when {
                                state.config.isDemoMode -> "Démo interactive"
                                state.wsState == WsConnectionState.CONNECTING -> "Connexion…"
                                state.wsState == WsConnectionState.DISCONNECTED -> "Hors ligne"
                                state.health?.acpReady == true -> "En ligne"
                                else -> "Initialisation…"
                            }
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenLiveBrowser) {
                        BadgedBox(
                            badge = {
                                if (state.browserTabs.isNotEmpty()) {
                                    Badge(
                                        containerColor = DotPrimary,
                                        contentColor = RuzuOnInk
                                    ) {
                                        Text("${state.browserTabs.size}", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = "Navigateur en direct")
                        }
                    }
                    IconButton(onClick = onOpenExtensions) {
                        BadgedBox(
                            badge = {
                                if (state.connectedSites.isNotEmpty()) {
                                    Badge(
                                        containerColor = DotEmerald,
                                        contentColor = RuzuOnInk
                                    ) {
                                        Text("${state.connectedSites.size}", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = "Connexions")
                        }
                    }
                    IconButton(onClick = onOpenRoutines) {
                        Icon(Icons.Rounded.Schedule, contentDescription = "Routines")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Réglages")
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
                onSend = { onSend(draftText) },
                onCancelRun = onCancelRun,
                onPickImage = onPickImage,
                onVoiceInput = onVoiceInput,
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
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Mode démo · Essaie « Connecte-moi à ElevenLabs »",
                            style = MaterialTheme.typography.labelSmall,
                            color = RuzuTextHi,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Connecter ma VM →",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DotEmerald
                        )
                    }
                }
            }

            if (state.messages.isEmpty() && !state.isSending) {
                EmptyStateWelcome(
                    modifier = Modifier.fillMaxSize(),
                    onStarterPrompt = { onSend(it) }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        if (msg.role == "user") {
                            UserMessageBubble(msg)
                        } else {
                            AssistantMessageCard(msg = msg, onOpenLiveBrowser = onOpenLiveBrowser)
                        }
                    }

                    if (state.isSending) {
                        item(key = "streaming") {
                            StreamingCard(
                                text = state.streamingText,
                                onCancel = onCancelRun
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateWelcome(
    modifier: Modifier = Modifier,
    onStarterPrompt: (String) -> Unit
) {
    val starters = listOf(
        "Connecte-moi à ElevenLabs",
        "Résume les actualités tech du jour",
        "Ouvre un site et prépare une recherche"
    )
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RuzuOrb(size = 64.dp, thinking = false, showSealBackground = false)
        Spacer(Modifier.height(16.dp))
        Text(
            "Ruzu est prêt",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = RuzuTextHi
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Connecte tes services, automatise tes tâches et garde toujours le contrôle.",
            style = MaterialTheme.typography.bodySmall,
            color = DotTextMuted
        )
        Spacer(Modifier.height(20.dp))
        starters.forEach { prompt ->
            OutlinedCard(
                onClick = { onStarterPrompt(prompt) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                border = BorderStroke(1.dp, DotBorder)
            ) {
                Text(
                    prompt,
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DotText
                )
            }
        }
    }
}

@Composable
private fun UserMessageBubble(msg: ChatMessage) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = DotText)
            }
        }
    }
}

@Composable
private fun AssistantMessageCard(
    msg: ChatMessage,
    onOpenLiveBrowser: () -> Unit
) {
    Surface(
        color = DotSurface,
        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (msg.role == "routine") {
                AssistChip(
                    onClick = {},
                    label = { Text("Routine automatique", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = DotSurfaceVariant,
                        labelColor = DotEmerald,
                        leadingIconContentColor = DotEmerald
                    )
                )
            }

            MarkdownText(text = msg.text)

            if (msg.takeoverRequested) {
                Surface(
                    color = DotSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DotAmber),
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
                                tint = DotAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = msg.browserUrl?.takeUnless { it == "live" }
                                    ?: "Action requise sur la page",
                                style = MaterialTheme.typography.labelMedium,
                                color = DotText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = onOpenLiveBrowser,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotAmber,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Rounded.TouchApp,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Prendre la main", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingCard(
    text: String,
    onCancel: () -> Unit
) {
    Surface(
        color = DotSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DotBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RuzuOrb(size = 24.dp, thinking = true, showSealBackground = false)
                    Text(
                        "Ruzu réfléchit…",
                        style = MaterialTheme.typography.bodySmall,
                        color = DotTextMuted,
                        fontWeight = FontWeight.Medium
                    )
                }
                FilledIconButton(
                    onClick = onCancel,
                    modifier = Modifier.size(28.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = DotError,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Arrêter", modifier = Modifier.size(16.dp))
                }
            }
            if (text.isNotBlank()) {
                MarkdownText(text = text)
            }
        }
    }
}

@Composable
private fun ComposerBar(
    draftText: String,
    onDraftChange: (String) -> Unit,
    pendingImages: List<ImageAttachment>,
    isSending: Boolean,
    onSend: () -> Unit,
    onCancelRun: () -> Unit,
    onPickImage: () -> Unit,
    onVoiceInput: () -> Unit,
    onRemovePendingImage: (Int) -> Unit
) {
    Surface(
        color = DotSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            HorizontalDivider(thickness = 1.dp, color = RuzuLine)
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (pendingImages.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    itemsIndexed(pendingImages) { idx, img ->
                        Box {
                            Base64Thumbnail(img, sizeDp = 64)
                            FilledIconButton(
                                onClick = { onRemovePendingImage(idx) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(20.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.78f),
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Retirer", modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onPickImage) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Image", tint = DotTextMuted)
                }
                IconButton(onClick = onVoiceInput) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Dictée vocale", tint = DotTextMuted)
                }

                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    placeholder = { Text("Écrire à Ruzu…", color = DotTextMuted) },
                    maxLines = 5,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(22.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (!isSending && (draftText.isNotBlank() || pendingImages.isNotEmpty())) {
                                onSend()
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DotPrimary,
                        unfocusedBorderColor = RuzuLine,
                        focusedTextColor = DotText,
                        unfocusedTextColor = DotText,
                        focusedContainerColor = DotSurfaceVariant,
                        unfocusedContainerColor = DotSurfaceVariant
                    )
                )

                if (isSending) {
                    FilledIconButton(
                        onClick = onCancelRun,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = DotError,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop")
                    }
                } else {
                    val canSend = draftText.isNotBlank() || pendingImages.isNotEmpty()
                    FilledIconButton(
                        onClick = onSend,
                        enabled = canSend,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = RuzuTextHi,
                            contentColor = RuzuShell,
                            disabledContainerColor = DotSurfaceVariant,
                            disabledContentColor = DotTextMuted
                        )
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Envoyer")
                    }
                }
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
            contentDescription = "Image jointe",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, DotBorder, RoundedCornerShape(10.dp))
        )
    }
}
