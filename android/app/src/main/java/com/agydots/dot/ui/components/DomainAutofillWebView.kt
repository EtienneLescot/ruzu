package com.agydots.dot.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotPrimary
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.LocalRuzuColors
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.concurrent.atomic.AtomicReference

internal object DomainAutofillHelper {
    private val DOMAIN_REGEX = Regex("^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?$")
    private val IPV4_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")

    // Multi-part public suffixes and shared app-hosting domains that must not be collapsed.
    private val MULTI_PART_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "com.br", "net.br", "org.br", "gov.br",
        "com.mx", "org.mx", "gob.mx",
        "com.cn", "net.cn", "org.cn", "com.hk", "com.tw", "com.sg",
        "co.in", "net.in", "org.in", "co.nz", "co.za", "co.kr", "co.il",
        "com.tr", "com.ar", "com.pl", "com.ua", "com.es", "com.pt", "com.it",
        "gouv.fr", "asso.fr", "nom.fr",
        "github.io", "gitlab.io", "vercel.app", "netlify.app",
        "pages.dev", "workers.dev", "herokuapp.com", "appspot.com",
        "web.app", "firebaseapp.com", "azurewebsites.net",
        "cloudfront.net", "amazonaws.com", "onrender.com",
        "fly.dev", "railway.app", "ts.net", "ngrok.io", "ngrok-free.app"
    )

    fun normalizeDomain(raw: String): String {
        val trimmed = raw.trim().lowercase()
        if (trimmed.isEmpty()) return "localhost"
        val host = try {
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            URI(withScheme).host?.lowercase()
        } catch (_: Exception) {
            null
        } ?: trimmed
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringBefore(":")
        val cleaned = host.trim('.').removePrefix("www.")
        return if (cleaned.isNotEmpty() && cleaned.length <= 253 && DOMAIN_REGEX.matches(cleaned)) {
            cleaned
        } else {
            "localhost"
        }
    }

    /**
     * Returns the registrable root domain (eTLD+1) for broader Google Password Manager matching
     * (e.g. `accounts.google.com` -> `google.com`, `signin.amazon.fr` -> `amazon.fr`), while
     * preserving multi-part TLDs (`example.co.uk`) and shared app hosts (`app.github.io`).
     */
    fun toRegistrableDomain(raw: String): String {
        val host = normalizeDomain(raw)
        if (host == "localhost" || IPV4_REGEX.matches(host)) return host
        val parts = host.split('.')
        if (parts.size <= 2) return host
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in MULTI_PART_SUFFIXES) {
            if (parts.size >= 3) {
                "${parts[parts.size - 3]}.$lastTwo"
            } else {
                host
            }
        } else {
            lastTwo
        }
    }

    fun buildSyntheticLoginUrl(domain: String, path: String = "/login"): String {
        val safeHost = normalizeDomain(domain)
        val safePath = if (path.startsWith("/")) path else "/$path"
        return "https://$safeHost$safePath"
    }

    fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun buildFormHtml(
        actionUrl: String,
        usernameLabel: String,
        usernamePlaceholder: String,
        passwordLabel: String,
        passwordPlaceholder: String,
        initialUsername: String,
        isEmail: Boolean,
        isNewPassword: Boolean,
        isDark: Boolean = true
    ): String {
        val safeAction = escapeHtml(actionUrl)
        val safeUserLabel = escapeHtml(usernameLabel)
        val safeUserPlaceholder = escapeHtml(usernamePlaceholder)
        val safePassLabel = escapeHtml(passwordLabel)
        val safePassPlaceholder = escapeHtml(passwordPlaceholder)
        val safeInitialUser = escapeHtml(initialUsername)
        val userType = if (isEmail) "email" else "text"
        val userAutocomplete = if (isEmail) "username email" else "username"
        val passAutocomplete = if (isNewPassword) "new-password" else "current-password"
        val textHex = if (isDark) "#EEF0E6" else "#181816"
        val labelHex = if (isDark) "#ACB5A6" else "#5D5B54"
        val inputBg = if (isDark) "#101A12" else "#F4F3EF"
        val autofillBg = if (isDark) "#18241B" else "#ECEBE6"
        val borderHex = if (isDark) "rgba(236, 240, 228, 0.16)" else "rgba(27, 26, 24, 0.18)"
        val focusHex = if (isDark) "#A8C69C" else "#1F7446"
        val placeholderHex = if (isDark) "#7E8879" else "#817E76"
        val htmlLang = if (L10n.isFr()) "fr" else "en"
        val showPwLabel = L10n.tr("Afficher le mot de passe", "Show password")
        val hidePwLabel = L10n.tr("Masquer le mot de passe", "Hide password")

        return """
<!DOCTYPE html>
<html lang="$htmlLang">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  html, body {
    margin: 0;
    padding: 0;
    background: transparent;
    color: $textHex;
    font-family: -apple-system, BlinkMacSystemFont, "Roboto", "Segoe UI", sans-serif;
    overflow: hidden;
  }
  form {
    display: flex;
    flex-direction: column;
    gap: 10px;
    padding: 2px 1px 4px 1px;
  }
  .field {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  label {
    font-size: 12px;
    font-weight: 500;
    color: $labelHex;
    padding-left: 2px;
  }
  .input-wrap {
    position: relative;
    display: flex;
    align-items: center;
  }
  input {
    width: 100%;
    height: 48px;
    padding: 0 14px;
    border-radius: 12px;
    border: 1px solid $borderHex;
    background: $inputBg;
    color: $textHex;
    font-size: 15px;
    outline: none;
    transition: border-color 0.15s ease;
  }
  input.has-toggle {
    padding-right: 44px;
  }
  input:focus {
    border-color: $focusHex;
  }
  input::placeholder {
    color: $placeholderHex;
  }
  input:-webkit-autofill,
  input:-webkit-autofill:focus {
    -webkit-text-fill-color: $textHex !important;
    -webkit-box-shadow: 0 0 0 1000px $autofillBg inset !important;
    border-color: $focusHex !important;
  }
  .eye-btn {
    position: absolute;
    right: 6px;
    width: 36px;
    height: 36px;
    border: none;
    border-radius: 8px;
    background: transparent;
    color: $labelHex;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 0;
    cursor: pointer;
  }
  .eye-btn:active {
    color: $textHex;
  }
</style>
</head>
<body>
<form id="dot-auth-form" method="post" action="$safeAction" autocomplete="on" novalidate>
  <div class="field">
    <label for="username">$safeUserLabel</label>
    <input
      id="username"
      name="username"
      type="$userType"
      autocomplete="$userAutocomplete"
      autocapitalize="none"
      autocorrect="off"
      spellcheck="false"
      inputmode="email"
      enterkeyhint="next"
      placeholder="$safeUserPlaceholder"
      value="$safeInitialUser"
    />
  </div>
  <div class="field">
    <label for="password">$safePassLabel</label>
    <div class="input-wrap">
      <input
        id="password"
        name="password"
        class="has-toggle"
        type="password"
        autocomplete="$passAutocomplete"
        autocapitalize="none"
        autocorrect="off"
        spellcheck="false"
        enterkeyhint="done"
        placeholder="$safePassPlaceholder"
      />
      <button type="button" id="toggle-pw" class="eye-btn" aria-label="$showPwLabel">
        <svg id="eye-icon" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/>
          <circle cx="12" cy="12" r="3"/>
        </svg>
      </button>
    </div>
  </div>
</form>
<script>
(function() {
  const form = document.getElementById('dot-auth-form');
  const u = document.getElementById('username');
  const p = document.getElementById('password');
  const toggleBtn = document.getElementById('toggle-pw');
  let lastU = u.value;
  let lastP = p.value;

  function emitChange(force) {
    if (!window.DotAuthBridge) return;
    const cu = u.value || '';
    const cp = p.value || '';
    if (force || cu !== lastU || cp !== lastP) {
      lastU = cu;
      lastP = cp;
      window.DotAuthBridge.onChanged(cu, cp);
    }
  }

  function reportHeight() {
    if (!window.DotAuthBridge) return;
    const h = Math.ceil(document.body.scrollHeight);
    if (h > 0) window.DotAuthBridge.onHeight(h);
  }

  ['input', 'change', 'keyup', 'blur'].forEach(function(evt) {
    u.addEventListener(evt, function() { emitChange(false); });
    p.addEventListener(evt, function() { emitChange(false); });
  });

  u.addEventListener('keydown', function(e) {
    if (e.key === 'Enter') {
      e.preventDefault();
      p.focus();
    }
  });

  p.addEventListener('keydown', function(e) {
    if (e.key === 'Enter') {
      e.preventDefault();
      emitChange(true);
      if (window.DotAuthBridge) window.DotAuthBridge.onSubmit(u.value || '', p.value || '');
    }
  });

  form.addEventListener('submit', function(e) {
    e.preventDefault();
    emitChange(true);
    if (window.DotAuthBridge) window.DotAuthBridge.onSubmit(u.value || '', p.value || '');
  });

  toggleBtn.addEventListener('click', function() {
    const show = p.type === 'password';
    p.type = show ? 'text' : 'password';
    toggleBtn.setAttribute('aria-label', show ? '$hidePwLabel' : '$showPwLabel');
  });

  window.__dotClearPassword = function() {
    p.value = '';
    emitChange(true);
  };

  // Poll lightly to catch silent Android Autofill mutations that don't always dispatch input.
  const poll = setInterval(function() { emitChange(false); }, 200);
  window.addEventListener('pagehide', function() { clearInterval(poll); });
  window.addEventListener('load', function() {
    reportHeight();
    emitChange(true);
  });
  setTimeout(reportHeight, 80);
})();
</script>
</body>
</html>
        """.trimIndent()
    }
}

private class DotAuthJsBridge(
    private val mainHandler: Handler,
    private val onChangedCallback: () -> ((String, String) -> Unit),
    private val onSubmitCallback: () -> ((String, String) -> Unit),
    private val onHeightCallback: () -> ((Int) -> Unit)
) {
    @JavascriptInterface
    fun onChanged(username: String, password: String) {
        mainHandler.post { onChangedCallback().invoke(username, password) }
    }

    @JavascriptInterface
    fun onSubmit(username: String, password: String) {
        mainHandler.post { onSubmitCallback().invoke(username, password) }
    }

    @JavascriptInterface
    fun onHeight(heightCssPx: Int) {
        mainHandler.post { onHeightCallback().invoke(heightCssPx) }
    }
}

/**
 * Embedded dark-styled Chromium WebView bound to `https://<domain><path>` via in-memory
 * `shouldInterceptRequest` (zero network traffic). Chromium's AutofillProvider sets `webDomain`
 * to `<domain>` so Google Password Manager can suggest matching credentials for that website.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun DomainAutofillWebView(
    domain: String,
    modifier: Modifier = Modifier,
    loginPath: String = "/login",
    usernameLabel: String = tr("Identifiant ou email", "Username or email"),
    usernamePlaceholder: String = tr("nom@exemple.com", "name@example.com"),
    passwordLabel: String = tr("Mot de passe", "Password"),
    passwordPlaceholder: String = "••••••••",
    initialUsername: String = "",
    isEmail: Boolean = true,
    isNewPassword: Boolean = false,
    clearPasswordSignal: Int = 0,
    onCredentialsChanged: (username: String, password: String) -> Unit,
    onSubmit: (username: String, password: String) -> Unit = { _, _ -> }
) {
    val exactDomain = remember(domain) { DomainAutofillHelper.normalizeDomain(domain) }
    val rootDomain = remember(exactDomain) { DomainAutofillHelper.toRegistrableDomain(exactDomain) }
    val hasSubdomain = exactDomain != rootDomain
    var useExactSubdomain by remember(exactDomain) { mutableStateOf(false) }
    val activeDomain = if (hasSubdomain && useExactSubdomain) exactDomain else rootDomain
    val effectivePath = if (activeDomain == exactDomain) loginPath else "/login"

    val targetUrl = remember(activeDomain, effectivePath) {
        DomainAutofillHelper.buildSyntheticLoginUrl(activeDomain, effectivePath)
    }
    val isDark = LocalRuzuColors.current.isDark
    var latestUsername by remember(exactDomain) { mutableStateOf(initialUsername) }
    val htmlPayload = remember(
        targetUrl,
        usernameLabel,
        usernamePlaceholder,
        passwordLabel,
        passwordPlaceholder,
        latestUsername,
        isEmail,
        isNewPassword,
        isDark
    ) {
        DomainAutofillHelper.buildFormHtml(
            actionUrl = targetUrl,
            usernameLabel = usernameLabel,
            usernamePlaceholder = usernamePlaceholder,
            passwordLabel = passwordLabel,
            passwordPlaceholder = passwordPlaceholder,
            initialUsername = latestUsername,
            isEmail = isEmail,
            isNewPassword = isNewPassword,
            isDark = isDark
        ).toByteArray(Charsets.UTF_8)
    }

    val currentOnChanged by rememberUpdatedState<(String, String) -> Unit> { u, p ->
        latestUsername = u
        onCredentialsChanged(u, p)
    }
    val currentOnSubmit by rememberUpdatedState(onSubmit)
    var heightDp by remember { mutableIntStateOf(158) }
    val currentOnHeight by rememberUpdatedState<(Int) -> Unit> { h ->
        val clamped = (h + 6).coerceIn(146, 240)
        if (clamped != heightDp) heightDp = clamped
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val activeDocRef = remember { AtomicReference(activeDomain to htmlPayload) }
    activeDocRef.set(activeDomain to htmlPayload)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedKey by remember { mutableStateOf("") }
    var lastClearSignal by remember { mutableIntStateOf(clearPasswordSignal) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.evaluateJavascript("if(window.__dotClearPassword)window.__dotClearPassword();", null)
                    wv.removeJavascriptInterface("DotAuthBridge")
                    wv.stopLoading()
                    wv.clearHistory()
                    wv.clearCache(true)
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (hasSubdomain) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            ) {
                FilterChip(
                    selected = !useExactSubdomain,
                    onClick = { useExactSubdomain = false },
                    label = { Text(rootDomain, style = MaterialTheme.typography.labelSmall) },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = DotSurfaceVariant,
                        labelColor = DotTextMuted,
                        selectedContainerColor = DotPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = DotText
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = !useExactSubdomain,
                        borderColor = DotBorder,
                        selectedBorderColor = DotPrimary
                    )
                )
                FilterChip(
                    selected = useExactSubdomain,
                    onClick = { useExactSubdomain = true },
                    label = { Text(exactDomain, style = MaterialTheme.typography.labelSmall) },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = DotSurfaceVariant,
                        labelColor = DotTextMuted,
                        selectedContainerColor = DotPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = DotText
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = useExactSubdomain,
                        borderColor = DotBorder,
                        selectedBorderColor = DotPrimary
                    )
                )
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(Color.TRANSPARENT)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    isFocusable = true
                    isFocusableInTouchMode = true
                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES

                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false

                    setOnTouchListener { v, event ->
                        if ((event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_UP) && !v.hasFocus()) {
                            v.requestFocus()
                        }
                        false
                    }

                    addJavascriptInterface(
                        DotAuthJsBridge(
                            mainHandler = mainHandler,
                            onChangedCallback = { currentOnChanged },
                            onSubmitCallback = { currentOnSubmit },
                            onHeightCallback = { currentOnHeight }
                        ),
                        "DotAuthBridge"
                    )

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse {
                            val (expectedHost, docBytes) = activeDocRef.get()
                            val reqUrl = request?.url
                            if (request?.isForMainFrame == true &&
                                reqUrl?.scheme.equals("https", ignoreCase = true) &&
                                reqUrl?.host.equals(expectedHost, ignoreCase = true)
                            ) {
                                return WebResourceResponse(
                                    "text/html",
                                    "UTF-8",
                                    200,
                                    "OK",
                                    mapOf(
                                        "Cache-Control" to "no-store, max-age=0",
                                        "X-Content-Type-Options" to "nosniff"
                                    ),
                                    ByteArrayInputStream(docBytes)
                                )
                            }
                            return WebResourceResponse(
                                "text/plain",
                                "UTF-8",
                                204,
                                "No Content",
                                emptyMap(),
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean = true
                    }

                    webViewRef = this
                    lastLoadedKey = targetUrl
                    loadUrl(targetUrl)
                }
            },
            update = { wv ->
                activeDocRef.set(activeDomain to htmlPayload)
                if (lastLoadedKey != targetUrl) {
                    lastLoadedKey = targetUrl
                    wv.loadUrl(targetUrl)
                }
                if (lastClearSignal != clearPasswordSignal) {
                    lastClearSignal = clearPasswordSignal
                    wv.evaluateJavascript("if(window.__dotClearPassword)window.__dotClearPassword();", null)
                }
            }
        )
    }
}
