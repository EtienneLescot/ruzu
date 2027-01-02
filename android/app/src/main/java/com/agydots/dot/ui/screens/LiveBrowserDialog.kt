package com.agydots.dot.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agydots.dot.data.BrowserTab
import com.agydots.dot.ui.components.RuzuWavyProgressBar
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuOnInk

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveBrowserDialog(
    liveBrowserUrl: String,
    headers: Map<String, String>,
    tabs: List<BrowserTab>,
    isGoogleSignInFlow: Boolean = false,
    isEngineAuthFlow: Boolean = false,
    engineAuthTitle: String? = null,
    onDismiss: () -> Unit,
    onTakeoverDone: () -> Unit
) {
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val haptics = rememberRuzuHaptics()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        KeepDarkSystemBars()
        Surface(color = DotBg, modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Surface(color = DotSurface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Fermer", "Close"), tint = DotText)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                when {
                                    isEngineAuthFlow -> engineAuthTitle?.takeIf { it.isNotBlank() }
                                        ?: tr("Connexion au moteur IA", "AI Engine Sign-In")
                                    isGoogleSignInFlow -> tr("Connexion Google", "Google Sign-In")
                                    else -> tr("Navigateur en direct", "Live Browser")
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = DotText,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                when {
                                    isEngineAuthFlow -> tr(
                                        "Connecte-toi — validation automatique dès la redirection",
                                        "Sign in — auto-completes as soon as redirect finishes"
                                    )
                                    isGoogleSignInFlow -> tr(
                                        "Valide la double authentification puis active la synchro",
                                        "Complete 2-step verification, then turn on sync"
                                    )
                                    else -> tabs.firstOrNull()?.url ?: liveBrowserUrl
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = DotTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = tr("Recharger", "Reload"), tint = DotTextMuted)
                        }
                        Spacer(Modifier.width(4.dp))
                        Button(
                            onClick = {
                                haptics.confirm()
                                onTakeoverDone()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = RuzuOnInk
                            )
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    isEngineAuthFlow -> tr("Vérifier", "Check")
                                    isGoogleSignInFlow -> tr("Terminé", "Done")
                                    else -> tr("C'est bon", "All set")
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (isEngineAuthFlow) {
                    Surface(
                        color = DotSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            tr(
                                "Connecte-toi à ton compte ci-dessous. Ruzu détecte automatiquement la fin de connexion et ferme cette fenêtre.",
                                "Sign in to your account below. Ruzu automatically detects completion and closes this window."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                } else if (isGoogleSignInFlow) {
                    Surface(
                        color = DotSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            tr(
                                "Si Google propose une clé d'accès Bluetooth, choisis « Essayer une autre méthode » (notification téléphone ou code).",
                                "If Google asks for a Bluetooth passkey, tap \"Try another way\" (phone prompt or verification code)."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = DotTextMuted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                if (loadProgress in 1..99) {
                    RuzuWavyProgressBar(
                        progress = loadProgress / 100f,
                        color = DotEmerald,
                        trackColor = DotSurfaceVariant
                    )
                }

                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            webViewClient = WebViewClient()
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }
                            if (headers.isNotEmpty()) {
                                loadUrl(liveBrowserUrl, headers)
                            } else {
                                loadUrl(liveBrowserUrl)
                            }
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}
