package com.agydots.dot.ui.screens

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.agydots.dot.data.hubJson
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.components.DomainAutofillHelper
import com.agydots.dot.ui.components.RuzuInlineSpinner
import com.agydots.dot.ui.components.RuzuWavyProgressBar
import com.agydots.dot.ui.components.rememberRuzuHaptics
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.vault.CapturedMobileSession
import com.agydots.dot.vault.SessionCookieEntry
import com.agydots.dot.vault.VaultApprovalRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI

internal object MobileSessionHelper {
    fun buildInitialUrl(approval: VaultApprovalRequest): String {
        val rawTab = approval.tabUrl.trim()
        if (rawTab.startsWith("https://") || rawTab.startsWith("http://localhost")) {
            return rawTab
        }
        val safeDomain = DomainAutofillHelper.normalizeDomain(approval.domain)
        return "https://$safeDomain/"
    }

    fun isSameSite(candidateUrl: String, approvedDomain: String): Boolean {
        val expectedRoot = DomainAutofillHelper.toRegistrableDomain(approvedDomain)
        if (expectedRoot.isBlank() || expectedRoot == "localhost") return false
        val candidateRoot = DomainAutofillHelper.toRegistrableDomain(candidateUrl)
        return candidateRoot == expectedRoot
    }

    fun cleanMobileUserAgent(rawUa: String?): String {
        val ua = rawUa?.trim().orEmpty()
        if (ua.isEmpty()) return ua
        return ua.replace("; wv)", ")").replace("Version/4.0 ", "")
    }

    fun buildCookieProbeUrls(
        approvedDomain: String,
        visitedUrls: Collection<String>,
        currentUrl: String
    ): List<String> {
        val exact = DomainAutofillHelper.normalizeDomain(approvedDomain)
        val root = DomainAutofillHelper.toRegistrableDomain(exact)
        val origins = LinkedHashSet<String>()

        fun addOriginFromUrl(url: String) {
            if (!url.startsWith("https://")) return
            if (!isSameSite(url, approvedDomain)) return
            runCatching {
                val uri = URI(url)
                val host = uri.host?.lowercase()?.trim('.') ?: return@runCatching
                origins.add("https://$host/")
            }
        }

        addOriginFromUrl(currentUrl)
        visitedUrls.forEach(::addOriginFromUrl)
        if (exact.isNotBlank() && exact != "localhost") {
            origins.add("https://$exact/")
        }
        if (root.isNotBlank() && root != "localhost") {
            origins.add("https://$root/")
            origins.add("https://www.$root/")
        }
        return origins.toList()
    }

    fun parseCookieHeader(
        cookieHeader: String?,
        originUrl: String,
        rootDomain: String
    ): List<SessionCookieEntry> {
        if (cookieHeader.isNullOrBlank()) return emptyList()
        val host = runCatching { URI(originUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        val isApex = host == rootDomain
        val entries = mutableListOf<SessionCookieEntry>()

        for (rawPair in cookieHeader.split(';')) {
            val pair = rawPair.trim()
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (name.isEmpty()) continue

            if (name.startsWith("__Host-")) {
                entries.add(
                    SessionCookieEntry(
                        name = name,
                        value = value,
                        path = "/",
                        secure = true,
                        url = originUrl
                    )
                )
            } else {
                entries.add(
                    SessionCookieEntry(
                        name = name,
                        value = value,
                        domain = if (isApex && rootDomain.contains('.')) ".$rootDomain" else null,
                        path = "/",
                        secure = originUrl.startsWith("https://"),
                        url = originUrl
                    )
                )
            }
        }
        return entries
    }

    fun parseStorageDump(rawJsResult: String?): Pair<Map<String, String>, Map<String, String>> {
        if (rawJsResult.isNullOrBlank() || rawJsResult == "null") return emptyMap<String, String>() to emptyMap()
        return runCatching {
            // evaluateJavascript returns a JSON-encoded string literal when JS returns JSON.stringify(...)
            val outer = hubJson.parseToJsonElement(rawJsResult)
            val jsonText = if (outer is JsonPrimitive && outer.isString) outer.content else rawJsResult
            val obj = hubJson.parseToJsonElement(jsonText) as? JsonObject ?: return emptyMap<String, String>() to emptyMap()
            fun readMap(key: String): Map<String, String> {
                val child = obj[key] as? JsonObject ?: return emptyMap()
                val out = LinkedHashMap<String, String>()
                for ((k, v) in child.entries) {
                    if (out.size >= 80) break
                    val strVal = (v as? JsonPrimitive)?.content ?: continue
                    if (k.length <= 256 && strVal.length <= 16384) {
                        out[k] = strVal
                    }
                }
                return out
            }
            readMap("local") to readMap("session")
        }.getOrDefault(emptyMap<String, String>() to emptyMap())
    }
}

private const val EXTRACT_STORAGE_JS = """
(function() {
  var local = {};
  var session = {};
  var totalBytes = 0;
  try {
    for (var i = 0; i < window.localStorage.length && i < 80; i++) {
      var k = window.localStorage.key(i);
      if (!k) continue;
      var v = window.localStorage.getItem(k);
      if (typeof v !== 'string') continue;
      totalBytes += k.length + v.length;
      if (totalBytes > 120000) break;
      local[k] = v;
    }
  } catch (e) {}
  try {
    for (var j = 0; j < window.sessionStorage.length && j < 80; j++) {
      var sk = window.sessionStorage.key(j);
      if (!sk) continue;
      var sv = window.sessionStorage.getItem(sk);
      if (typeof sv !== 'string') continue;
      totalBytes += sk.length + sv.length;
      if (totalBytes > 120000) break;
      session[sk] = sv;
    }
  } catch (e) {}
  return JSON.stringify({ local: local, session: session });
})()
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MobileWebLoginDialog(
    approval: VaultApprovalRequest,
    feedbackMessage: String?,
    isSubmitting: Boolean,
    onCancel: () -> Unit,
    onSessionCaptured: (CapturedMobileSession) -> Unit
) {
    val initialUrl = remember(approval.id) { MobileSessionHelper.buildInitialUrl(approval) }
    val rootDomain = remember(approval.domain) { DomainAutofillHelper.toRegistrableDomain(approval.domain) }

    var currentUrl by remember(approval.id) { mutableStateOf(initialUrl) }
    var loadProgress by remember(approval.id) { mutableIntStateOf(0) }
    var canGoBack by remember(approval.id) { mutableStateOf(false) }
    var localWarning by remember(approval.id) { mutableStateOf<String?>(null) }
    var isCapturing by remember(approval.id) { mutableStateOf(false) }
    var webViewRef by remember(approval.id) { mutableStateOf<WebView?>(null) }
    val visitedUrls = remember(approval.id) { linkedSetOf(initialUrl) }
    val haptics = rememberRuzuHaptics()

    fun wipeWebViewSession(wv: WebView?) {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            wv?.clearCache(true)
            wv?.clearHistory()
            wv?.clearFormData()
        }
    }

    DisposableEffect(approval.id) {
        onDispose {
            wipeWebViewSession(webViewRef)
            runCatching {
                webViewRef?.loadUrl("about:blank")
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    fun captureAndTransfer() {
        val wv = webViewRef ?: return
        if (isSubmitting || isCapturing) return
        isCapturing = true
        localWarning = null

        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()

        val probeUrls = MobileSessionHelper.buildCookieProbeUrls(
            approvedDomain = approval.domain,
            visitedUrls = visitedUrls,
            currentUrl = currentUrl
        )
        val dedup = LinkedHashMap<String, SessionCookieEntry>()
        for (origin in probeUrls) {
            val rawHeader = cookieManager.getCookie(origin)
            val parsed = MobileSessionHelper.parseCookieHeader(rawHeader, origin, rootDomain)
            for (entry in parsed) {
                val key = "${entry.domain ?: entry.url}|${entry.name}"
                dedup[key] = entry
            }
        }
        val capturedCookies = dedup.values.toList()
        val finalUrl = if (MobileSessionHelper.isSameSite(currentUrl, approval.domain)) {
            currentUrl
        } else {
            initialUrl
        }

        val deliver: (Map<String, String>, Map<String, String>) -> Unit = { localMap, sessionMap ->
            isCapturing = false
            if (capturedCookies.isEmpty() && localMap.isEmpty() && sessionMap.isEmpty()) {
                localWarning = L10n.tr(
                    "Aucune session active détectée. Termine la connexion (et la 2FA) avant d'appuyer sur Connecté.",
                    "No active session detected. Finish signing in (including 2FA) before tapping Signed in."
                )
            } else {
                wipeWebViewSession(wv)
                onSessionCaptured(
                    CapturedMobileSession(
                        sessionUrl = finalUrl,
                        cookies = capturedCookies,
                        localStorage = localMap,
                        sessionStorage = sessionMap
                    )
                )
            }
        }

        if (MobileSessionHelper.isSameSite(currentUrl, approval.domain)) {
            wv.evaluateJavascript(EXTRACT_STORAGE_JS) { raw ->
                val (localMap, sessionMap) = MobileSessionHelper.parseStorageDump(raw)
                deliver(localMap, sessionMap)
            }
        } else {
            deliver(emptyMap(), emptyMap())
        }
    }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onCancel() },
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
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        IconButton(
                            onClick = { if (!isSubmitting) onCancel() },
                            enabled = !isSubmitting
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Fermer", "Close"), tint = DotText)
                        }
                        if (canGoBack) {
                            IconButton(onClick = { webViewRef?.goBack() }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = tr("Retour", "Back"),
                                    tint = DotTextMuted
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("Connexion · ${approval.domain}", "Sign in · ${approval.domain}"),
                                style = MaterialTheme.typography.titleSmall,
                                color = DotText,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                currentUrl,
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
                                captureAndTransfer()
                            },
                            enabled = !isSubmitting && !isCapturing,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DotEmerald,
                                contentColor = RuzuOnInk,
                                disabledContainerColor = DotSurfaceVariant,
                                disabledContentColor = DotTextMuted
                            )
                        ) {
                            if (isSubmitting || isCapturing) {
                                RuzuInlineSpinner(size = 16.dp)
                            } else {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Connecté", "Signed in"), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Surface(color = DotSurfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    val bannerText = localWarning ?: feedbackMessage
                        ?: tr(
                            "Connecte-toi avec ton gestionnaire de mots de passe et ta 2FA ici, puis appuie sur « Connecté ».",
                            "Sign in here using your password manager and 2FA, then tap \"Signed in\"."
                        )
                    val bannerColor = if (localWarning != null || !feedbackMessage.isNullOrBlank()) {
                        DotAmber
                    } else {
                        DotTextMuted
                    }
                    Text(
                        bannerText,
                        style = MaterialTheme.typography.labelSmall,
                        color = bannerColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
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
                        val cm = CookieManager.getInstance()

                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
                            isFocusable = true
                            isFocusableInTouchMode = true

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportMultipleWindows(false)
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
                                WebSettingsCompat.setWebAuthenticationSupport(
                                    settings,
                                    WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER
                                )
                            }

                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        if (MobileSessionHelper.isSameSite(url, approval.domain)) {
                                            visitedUrls.add(url)
                                        }
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    cm.flush()
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        if (MobileSessionHelper.isSameSite(url, approval.domain)) {
                                            visitedUrls.add(url)
                                        }
                                    }
                                    canGoBack = view?.canGoBack() == true
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }

                            webViewRef = this
                            // Clear stale session before starting login so the site always shows fresh auth
                            cm.removeAllCookies {
                                cm.flush()
                                post { loadUrl(initialUrl) }
                            }
                        }
                    }
                )
            }
        }
    }
}
