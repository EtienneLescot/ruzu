package com.agydots.dot.ui

import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.agydots.dot.data.AcpEngineInfo
import com.agydots.dot.data.ChatMessage
import com.agydots.dot.data.HealthResponse
import com.agydots.dot.data.HubConfig
import com.agydots.dot.data.SentinelSessionView
import com.agydots.dot.data.ToolEventRecord
import com.agydots.dot.data.WsConnectionState
import com.agydots.dot.permissions.CapabilityStatus
import com.agydots.dot.permissions.PermissionHealth
import com.agydots.dot.permissions.PermissionsSnapshot
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuLaunchReveal
import com.agydots.dot.ui.components.RuzuMascot
import com.agydots.dot.ui.components.RuzuMascotState
import com.agydots.dot.ui.components.RuzuMorphingLoader
import com.agydots.dot.ui.components.RuzuSealBadge
import com.agydots.dot.ui.components.RuzuSentinelPulse
import com.agydots.dot.ui.components.RuzuSheetDragHandle
import com.agydots.dot.ui.components.RuzuSheetShape
import com.agydots.dot.ui.components.RuzuWavyProgressBar
import com.agydots.dot.ui.screens.OnboardingScreen
import com.agydots.dot.ui.screens.SettingsSheetContent
import com.agydots.dot.ui.screens.ThreadScreen
import com.agydots.dot.ui.screens.VaultApprovalDialog
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccent
import com.agydots.dot.ui.theme.RuzuTheme
import com.agydots.dot.ui.theme.RuzuTextHi
import com.agydots.dot.vault.VaultApprovalRequest
import com.agydots.dot.vault.VaultChoiceOption
import com.agydots.dot.vault.VaultPreviewField
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private enum class VisualScene {
    OnboardingLight,
    OnboardingDarkPairing,
    ThreadLightStreaming,
    ThreadDarkStreaming,
    ThreadDarkCompletedHappy,
    VaultSentinelDark,
    MascotLoadersGallerySplit,
    MascotLoadersGalleryDarkAnim,
    SettingsAiLight,
    SettingsServerDark
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class VisualSnapshotTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var previousLocale: Locale = Locale.getDefault()

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
    }

    @Test
    fun captureVisualSnapshotsAndAnimationFrames() {
        assumeTrue(
            "Skipped unless -PruzuVisualCapture=true",
            System.getProperty("ruzu.visual.capture") == "true"
        )

        val outDir = File(
            System.getProperty("ruzu.visual.outputDir")
                ?: "/tmp/ruzu-android-snapshots"
        ).apply { mkdirs() }
        val framesDir = File(outDir, "frames").apply {
            deleteRecursively()
            mkdirs()
        }

        composeTestRule.mainClock.autoAdvance = false

        var scene by mutableStateOf(VisualScene.OnboardingLight)
        var launchRevealKey by mutableIntStateOf(0)
        var wavyProgress by mutableFloatStateOf(0.55f)
        var darkSending by mutableStateOf(true)
        var darkVaultNonce by mutableIntStateOf(0)

        val sampleNow = 1_736_000_000_000L
        val sampleMessages = listOf(
            ChatMessage(
                id = 101L,
                role = "user",
                text = "Summarize today's urgent emails and check my Kyoto flight watch.",
                createdAt = sampleNow - 180_000L
            ),
            ChatMessage(
                id = 102L,
                role = "assistant",
                text = "Here is your morning digest:\n\n• **Flight CDG → KIX** dropped to **€784** (-€96 vs yesterday).\n• **2 urgent emails**: contract signature from Studio Koto and dentist reminder at 16:30.\n\nWant me to draft a reply to Studio Koto?",
                toolEvents = listOf(
                    ToolEventRecord(
                        id = "t1",
                        name = "gmail_list",
                        status = "done",
                        durationMs = 640L,
                        summary = "Checked unread emails"
                    ),
                    ToolEventRecord(
                        id = "t2",
                        name = "watcher_check",
                        status = "done",
                        durationMs = 1120L,
                        summary = "Checked Kyoto flight watcher"
                    )
                ),
                createdAt = sampleNow - 120_000L
            ),
            ChatMessage(
                id = 103L,
                role = "user",
                text = "Yes, check direct seats on Air France and prepare the draft.",
                createdAt = sampleNow - 30_000L
            )
        )

        val lightThreadState = DotUiState(
            config = HubConfig(
                serverUrl = "https://home.ruzu.me",
                authToken = "demo",
                isConfigured = true,
                isDemoMode = false
            ),
            wsState = WsConnectionState.CONNECTED,
            health = HealthResponse(ok = true, acpReady = true, browserReady = true, serverVersion = "1.8.0"),
            messages = sampleMessages,
            hasLoadedMessages = true,
            isSending = true,
            streamingThought = "Checking live direct seat availability on airfrance.com before composing the email draft…",
            streamingTools = listOf(
                ToolEventRecord(
                    id = "s1",
                    name = "gmail_read",
                    status = "done",
                    durationMs = 420L,
                    summary = "Read Studio Koto thread"
                ),
                ToolEventRecord(
                    id = "s2",
                    name = "browser_navigate",
                    status = "running",
                    url = "https://www.airfrance.com",
                    summary = "Checking direct fares on airfrance.com…"
                )
            ),
            streamingText = "Checking Air France direct availability for May 14–24…"
        )

        val darkStreamingBaseState = DotUiState(
            config = HubConfig(
                serverUrl = "https://home.ruzu.me",
                authToken = "demo",
                isConfigured = true,
                isDemoMode = false
            ),
            wsState = WsConnectionState.CONNECTED,
            health = HealthResponse(ok = true, acpReady = true, browserReady = true, serverVersion = "1.8.0"),
            messages = sampleMessages,
            hasLoadedMessages = true,
            sentinelSessions = listOf(
                SentinelSessionView(
                    connectorId = "google_workspace",
                    displayName = "Gmail",
                    remainingSeconds = 720
                )
            ),
            isSending = true,
            streamingThought = "Preparing concise reply draft with Sentinel review enabled…",
            streamingTools = listOf(
                ToolEventRecord(
                    id = "d1",
                    name = "memory_search",
                    status = "done",
                    durationMs = 280L,
                    summary = "Checked travel preferences"
                ),
                ToolEventRecord(
                    id = "d2",
                    name = "gmail_create_draft",
                    status = "running",
                    summary = "Preparing email draft for Studio Koto…"
                )
            ),
            streamingText = "Drafting your reply with preferred morning flight times…"
        )

        val darkCompletedMessages = sampleMessages + ChatMessage(
            id = 104L,
            role = "assistant",
            text = "All set — direct seat **14A** is available at **€784**, and your reply draft to Studio Koto is ready for your approval.",
            toolEvents = listOf(
                ToolEventRecord(
                    id = "d1",
                    name = "memory_search",
                    status = "done",
                    durationMs = 280L,
                    summary = "Checked travel preferences"
                ),
                ToolEventRecord(
                    id = "d2",
                    name = "gmail_create_draft",
                    status = "done",
                    durationMs = 540L,
                    summary = "Draft saved in Gmail"
                )
            ),
            createdAt = sampleNow
        )

        val sentinelApproval = VaultApprovalRequest(
            id = "sentinel_preview_1",
            kind = "choice",
            domain = "sentinel",
            title = "Approve email send",
            reason = "Sentinel paused this action for your confirmation:",
            previewFields = listOf(
                VaultPreviewField("To", "kenji@studiokoto.jp"),
                VaultPreviewField("Subject", "Re: Signed agreement & May Kyoto dates"),
                VaultPreviewField("Body", "Hi Kenji, attached is the signed copy. Looking forward to meeting in Kyoto on May 15.")
            ),
            choices = listOf(
                VaultChoiceOption(
                    id = "allow_once",
                    label = "Send this email now",
                    description = "One-time approval · Gmail stays protected"
                ),
                VaultChoiceOption(
                    id = "save_draft",
                    label = "Keep as draft only",
                    description = "Save in Gmail drafts without sending"
                )
            ),
            allowCancel = true,
            hubPublicKeySpkiB64 = ""
        )

        val sampleEngines = listOf(
            AcpEngineInfo(
                id = "agy",
                name = "AGY (Antigravity)",
                command = "agy",
                installed = true,
                description = "Default AI · browsing and autonomous tasks",
                hasCredentials = true,
                credentialHint = "Google ✓",
                authMethod = "oauth",
                supportsOAuth = true,
                oauthLabel = "Google Account (AGY)"
            ),
            AcpEngineInfo(
                id = "codex",
                name = "Codex CLI",
                command = "codex",
                installed = true,
                description = "ChatGPT / Codex (OpenAI) · automation",
                installable = true,
                envKeyName = "OPENAI_API_KEY",
                hasCredentials = false,
                authMethod = "none",
                supportsOAuth = true,
                oauthLabel = "ChatGPT (Plus / Pro)"
            ),
            AcpEngineInfo(
                id = "claude",
                name = "Claude Code",
                command = "claude",
                installed = false,
                description = "Claude (Anthropic) · analysis and coding",
                installable = true,
                envKeyName = "ANTHROPIC_API_KEY",
                hasCredentials = false,
                authMethod = "none",
                supportsOAuth = true,
                oauthLabel = "Claude Account"
            ),
            AcpEngineInfo(
                id = "opencode",
                name = "OpenCode",
                command = "opencode",
                installed = false,
                description = "Open-source multi-model AI",
                installable = true,
                envKeyName = "OPENROUTER_API_KEY",
                hasCredentials = false,
                authMethod = "none",
                supportsOAuth = false,
                oauthLabel = null
            )
        )

        fun sampleCap(id: String, active: Boolean) = CapabilityStatus(
            id = id,
            title = id,
            subtitle = "",
            detail = "",
            stateLabel = if (active) "Active" else "Needed",
            health = if (active) PermissionHealth.ACTIVE else PermissionHealth.ACTION_NEEDED
        )

        val samplePermissions = PermissionsSnapshot(
            notifications = sampleCap("notifications", true),
            microphone = sampleCap("microphone", true),
            biometrics = sampleCap("biometrics", true),
            appLinks = sampleCap("app_links", true),
            battery = sampleCap("battery", true),
            cameraQr = sampleCap("camera_qr", true)
        )

        composeTestRule.setContent {
            val isDark = when (scene) {
                VisualScene.OnboardingLight,
                VisualScene.ThreadLightStreaming,
                VisualScene.MascotLoadersGallerySplit,
                VisualScene.SettingsAiLight -> false
                else -> true
            }
            RuzuTheme(darkTheme = isDark) {
                CompositionLocalProvider(LocalRuzuReduceMotion provides false) {
                    when (scene) {
                        VisualScene.OnboardingLight -> {
                            androidx.compose.runtime.key(launchRevealKey) {
                                RuzuLaunchReveal { isLaunchBeat ->
                                    OnboardingScreen(
                                        initialServerUrl = "",
                                        isPairing = false,
                                        statusMessage = null,
                                        isLaunchBeat = isLaunchBeat,
                                        onScanQr = {},
                                        onConnectManual = { _, _ -> },
                                        onStartDemo = {}
                                    )
                                }
                            }
                        }

                        VisualScene.OnboardingDarkPairing -> {
                            OnboardingScreen(
                                initialServerUrl = "https://home.ruzu.me",
                                isPairing = true,
                                statusMessage = "Securely pairing with your private server…",
                                isLaunchBeat = false,
                                onScanQr = {},
                                onConnectManual = { _, _ -> },
                                onStartDemo = {}
                            )
                        }

                        VisualScene.ThreadLightStreaming -> {
                            ThreadScreen(
                                state = lightThreadState,
                                draftText = "Also check Shinkansen pass options",
                                onDraftChange = {},
                                onSend = {},
                                onCancelRun = {},
                                onPickImage = {},
                                onVoiceInput = {},
                                onRemovePendingImage = {},
                                onOpenLiveBrowser = {},
                                onOpenExtensions = {},
                                onOpenMemoryActivity = {},
                                onOpenRoutines = {},
                                onOpenSettings = {},
                                onClearError = {}
                            )
                        }

                        VisualScene.ThreadDarkStreaming,
                        VisualScene.ThreadDarkCompletedHappy -> {
                            val activeState = if (darkSending) {
                                darkStreamingBaseState
                            } else {
                                darkStreamingBaseState.copy(
                                    messages = darkCompletedMessages,
                                    isSending = false,
                                    streamingText = "",
                                    streamingThought = "",
                                    streamingTools = emptyList()
                                )
                            }
                            ThreadScreen(
                                state = activeState,
                                draftText = "",
                                vaultApprovedNonce = darkVaultNonce,
                                onDraftChange = {},
                                onSend = {},
                                onCancelRun = {},
                                onPickImage = {},
                                onVoiceInput = {},
                                onRemovePendingImage = {},
                                onOpenLiveBrowser = {},
                                onOpenExtensions = {},
                                onOpenMemoryActivity = {},
                                onOpenRoutines = {},
                                onOpenSettings = {},
                                onClearError = {}
                            )
                        }

                        VisualScene.VaultSentinelDark -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                ThreadScreen(
                                    state = darkStreamingBaseState.copy(
                                        activeVaultApproval = sentinelApproval
                                    ),
                                    draftText = "",
                                    onDraftChange = {},
                                    onSend = {},
                                    onCancelRun = {},
                                    onPickImage = {},
                                    onVoiceInput = {},
                                    onRemovePendingImage = {},
                                    onOpenLiveBrowser = {},
                                    onOpenExtensions = {},
                                    onOpenMemoryActivity = {},
                                    onOpenRoutines = {},
                                    onOpenSettings = {},
                                    onClearError = {}
                                )
                                VaultApprovalDialog(
                                    approval = sentinelApproval,
                                    step = "choice",
                                    promptHint = "Sentinel paused this action for your confirmation:",
                                    feedbackMessage = null,
                                    isSubmitting = false,
                                    onReject = {},
                                    onApproveWithGpmBiometrics = {},
                                    onApproveWithNativeAuthBiometrics = { _, _ -> },
                                    onSubmit2faCode = {},
                                    onConfirmPush = {},
                                    onSelectChoice = {},
                                    onOpenBrowserFallback = {}
                                )
                            }
                        }

                        VisualScene.MascotLoadersGallerySplit -> {
                            MascotAndLoadersSplitGallery(wavyProgress = wavyProgress)
                        }

                        VisualScene.MascotLoadersGalleryDarkAnim -> {
                            MascotAndLoadersAnimatedStage(wavyProgress = wavyProgress)
                        }

                        VisualScene.SettingsAiLight -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(DotBg)
                                    .padding(top = 36.dp)
                            ) {
                                Surface(
                                    color = DotSurface,
                                    shape = RuzuSheetShape,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        RuzuSheetDragHandle()
                                        SettingsSheetContent(
                                            config = lightThreadState.config,
                                            health = lightThreadState.health,
                                            testStatus = null,
                                            engines = sampleEngines,
                                            activeEngineId = "agy",
                                            isSwitchingEngine = false,
                                            installingEngineId = null,
                                            isSavingEngineCredentials = false,
                                            engineStatusMessage = null,
                                            permissionsSnapshot = samplePermissions,
                                            initialTab = 0,
                                            activeConnectorsCount = 2
                                        )
                                    }
                                }
                            }
                        }

                        VisualScene.SettingsServerDark -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(DotBg)
                                    .padding(top = 36.dp)
                            ) {
                                Surface(
                                    color = DotSurface,
                                    shape = RuzuSheetShape,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        RuzuSheetDragHandle()
                                        SettingsSheetContent(
                                            config = lightThreadState.config,
                                            health = lightThreadState.health,
                                            testStatus = null,
                                            engines = sampleEngines,
                                            activeEngineId = "agy",
                                            isSwitchingEngine = false,
                                            installingEngineId = null,
                                            isSavingEngineCredentials = false,
                                            engineStatusMessage = null,
                                            permissionsSnapshot = samplePermissions,
                                            initialTab = 3,
                                            activeConnectorsCount = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        var frameIndex = 0
        fun pump(ms: Long) {
            composeTestRule.mainClock.advanceTimeBy(ms)
            ShadowLooper.idleMainLooper()
        }

        fun capturePng(filename: String) {
            composeTestRule.waitForIdle()
            ShadowLooper.idleMainLooper()
            var bmp: Bitmap? = null
            composeTestRule.runOnUiThread {
                bmp = captureWindowBitmap(composeTestRule.activity)
            }
            val bitmap = requireNotNull(bmp)
            val file = File(outDir, filename)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            assertTrue("Expected non-empty PNG: ${file.name}", file.exists() && file.length() > 1024L)
        }

        fun captureVideoFrames(count: Int, stepMs: Long = 42L, onStep: ((Int) -> Unit)? = null) {
            for (i in 0 until count) {
                onStep?.invoke(i)
                pump(stepMs)
                frameIndex += 1
                var bmp: Bitmap? = null
                composeTestRule.runOnUiThread {
                    bmp = captureWindowBitmap(composeTestRule.activity)
                }
                val bitmap = requireNotNull(bmp)
                val file = File(framesDir, String.format(Locale.US, "frame_%04d.jpg", frameIndex))
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                }
                bitmap.recycle()
            }
        }

        // ---- 1. Full Cartoon Kawaii Launch Reveal (0.00s -> 1.35s) + Onboarding Light ----
        scene = VisualScene.OnboardingLight
        launchRevealKey += 1
        pump(16L)
        // 60 frames @ 42ms = 2.52s: captures full 0.00-0.22s squish, 0.22-0.82s high hop + ^ ^ eyes
        // + open D smile + 4-pt stars, 0.82-1.12s jelly landing + blink, 1.12-1.35s dissolve into Onboarding!
        captureVideoFrames(count = 60, stepMs = 42L)
        capturePng("android_01_onboarding_light.png")

        // ---- 2. Onboarding Dark Pairing (PNG) ----
        scene = VisualScene.OnboardingDarkPairing
        pump(320L)
        capturePng("android_02_onboarding_dark.png")

        // ---- 3. Mascot 8-State + 4-Tier Loaders Gallery (Split Light/Dark PNG + Animated Matsu Dark clip) ----
        // Pump to 440ms so BOTH Launch (220..820ms apex) & Happy (120..560ms apex) showcase
        // kawaii peach cheeks, ^ ^ eyes, open D smile + peach tongue, and popping 4-point stars!
        scene = VisualScene.MascotLoadersGallerySplit
        wavyProgress = 0.64f
        pump(440L)
        capturePng("android_06_mascot_loaders_gallery.png")

        scene = VisualScene.MascotLoadersGalleryDarkAnim
        pump(80L)
        captureVideoFrames(count = 84, stepMs = 42L) { i ->
            wavyProgress = 0.18f + 0.72f * (i / 83f)
        } // 3.5s: all 8 states + morphing/inline/sentinel/wavy loaders alive!

        // ---- 4. ThreadScreen Light Streaming (PNG + 3s live browsing clip) ----
        scene = VisualScene.ThreadLightStreaming
        pump(200L)
        capturePng("android_03_thread_light.png")
        captureVideoFrames(count = 72, stepMs = 42L) // 3.0s: Browsing mascot eyes scanning + inline dots

        // ---- 5. ThreadScreen Dark Streaming -> Completion Happy Beat (PNG + 3s clip) ----
        darkSending = true
        scene = VisualScene.ThreadDarkStreaming
        pump(240L)
        capturePng("android_04_thread_dark.png")
        captureVideoFrames(count = 30, stepMs = 42L) // 1.25s live thinking
        darkSending = false
        scene = VisualScene.ThreadDarkCompletedHappy
        captureVideoFrames(count = 42, stepMs = 42L) // 1.75s: turn finishes -> header RuzuSealBadge Happy hop + sparkles!

        // ---- 6. Vault Sentinel Dialog Dark (PNG) ----
        scene = VisualScene.VaultSentinelDark
        pump(300L)
        capturePng("android_05_vault_sentinel_dark.png")

        // ---- 7. De-densified 3-Tab Settings (Light My AI + Dark Server PNGs) ----
        scene = VisualScene.SettingsAiLight
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        pump(200L)
        capturePng("android_07_settings_ai_light.png")

        scene = VisualScene.SettingsServerDark
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        pump(200L)
        capturePng("android_08_settings_server_dark.png")

        assertTrue("Expected 288 video frames", frameIndex == 288)
    }

    private fun captureWindowBitmap(activity: ComponentActivity): Bitmap {
        val decor = activity.window.decorView
        val w = decor.width.coerceAtLeast(786)
        val h = decor.height.coerceAtLeast(1704)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        decor.draw(canvas)

        // Composite any visible AlertDialog / ModalBottomSheet overlay window on top
        runCatching {
            val wmgClass = Class.forName("android.view.WindowManagerGlobal")
            val wmg = wmgClass.getMethod("getInstance").invoke(null)
            val viewsField = wmgClass.getDeclaredField("mViews").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val views = (viewsField.get(wmg) as? List<View>).orEmpty()
            views.filter { it !== decor && it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }
                .forEach { overlay ->
                    canvas.drawColor(android.graphics.Color.argb(136, 0, 0, 0))
                    val dx = ((w - overlay.width) / 2f).coerceAtLeast(0f)
                    val dy = ((h - overlay.height) / 2f).coerceAtLeast(0f)
                    canvas.save()
                    canvas.translate(dx, dy)
                    overlay.draw(canvas)
                    canvas.restore()
                }
        }
        return bmp
    }
}

@Composable
private fun MascotAndLoadersSplitGallery(wavyProgress: Float) {
    Column(modifier = Modifier.fillMaxSize()) {
        RuzuTheme(darkTheme = false) {
            CompositionLocalProvider(LocalRuzuReduceMotion provides false) {
                GalleryBand(
                    title = "Paper Light · Material 3 Expressive",
                    wavyProgress = wavyProgress,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        RuzuTheme(darkTheme = true) {
            CompositionLocalProvider(LocalRuzuReduceMotion provides false) {
                GalleryBand(
                    title = "Matsu Dark · Material 3 Expressive",
                    wavyProgress = wavyProgress,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun GalleryBand(
    title: String,
    wavyProgress: Float,
    modifier: Modifier = Modifier
) {
    val allStates = listOf(
        RuzuMascotState.Idle to "Idle",
        RuzuMascotState.Launch to "Launch",
        RuzuMascotState.Thinking to "Thinking",
        RuzuMascotState.Browsing to "Browsing",
        RuzuMascotState.Listening to "Listening",
        RuzuMascotState.Speaking to "Speaking",
        RuzuMascotState.Shield to "Shield",
        RuzuMascotState.Happy to "Happy"
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DotBg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RuzuSealBadge(size = 30.dp, state = RuzuMascotState.Idle, statusColor = DotEmerald)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = RuzuTextHi
            )
        }

        // 2 rows x 4 mascot states
        allStates.chunked(4).forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowItems.forEach { (st, label) ->
                    Surface(
                        color = DotSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DotBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                        ) {
                            RuzuMascot(
                                size = 48.dp,
                                state = st,
                                showSealBackground = false
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Branded 4-tier loaders bar
        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RuzuMorphingLoader(size = 28.dp, color = DotEmerald)
                        Text("Morphing", style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RuzuInlineSpinner(size = 22.dp, color = RuzuTextHi)
                        Text("Inline", style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RuzuSentinelPulse(size = 28.dp, color = DotEmerald, accentColor = RuzuAccent)
                        Text("Sentinel", style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    }
                }
                RuzuWavyProgressBar(
                    progress = wavyProgress,
                    color = DotEmerald,
                    trackColor = DotSurface
                )
            }
        }
    }
}

@Composable
private fun MascotAndLoadersAnimatedStage(wavyProgress: Float) {
    val allStates = listOf(
        RuzuMascotState.Idle to "Idle",
        RuzuMascotState.Thinking to "Thinking",
        RuzuMascotState.Browsing to "Browsing",
        RuzuMascotState.Listening to "Listening",
        RuzuMascotState.Speaking to "Speaking",
        RuzuMascotState.Shield to "Shield",
        RuzuMascotState.Happy to "Happy",
        RuzuMascotState.Launch to "Launch"
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DotBg)
            .padding(horizontal = 20.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RuzuSealBadge(size = 34.dp, state = RuzuMascotState.Thinking, statusColor = DotEmerald, isPulsingStatus = true)
            Column {
                Text(
                    "Ruzu · Android Material 3 Expressive",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
                Text(
                    "8-state expressive mascot & branded motion loaders",
                    style = MaterialTheme.typography.labelSmall,
                    color = DotTextMuted
                )
            }
        }

        allStates.chunked(2).forEach { pair ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                pair.forEach { (st, label) ->
                    Surface(
                        color = DotSurface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, DotBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                        ) {
                            RuzuMascot(
                                size = 56.dp,
                                state = st,
                                showSealBackground = false
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = RuzuTextHi
                            )
                        }
                    }
                }
            }
        }

        Surface(
            color = DotSurfaceVariant,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DotBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuzuMorphingLoader(size = 38.dp, color = DotEmerald)
                        Text("Morphing", style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuzuInlineSpinner(size = 26.dp, color = RuzuTextHi)
                        Text("Inline", style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuzuSentinelPulse(size = 38.dp, color = DotEmerald, accentColor = RuzuAccent)
                        Text("Sentinel", style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    }
                }
                Spacer(Modifier.height(2.dp))
                RuzuWavyProgressBar(
                    progress = wavyProgress,
                    color = DotEmerald,
                    trackColor = DotSurface
                )
            }
        }
    }
}
