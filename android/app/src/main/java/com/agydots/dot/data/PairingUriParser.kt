package com.agydots.dot.data

import java.net.URI
import java.net.URLDecoder

data class ParsedPairingUri(
    val serverUrl: String,
    val bootstrapToken: String
)

object PairingUriParser {
    fun parse(raw: String): ParsedPairingUri? {
        val trimmed = raw.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty().trimEnd('/')

        val isValidPairingRoute = when (scheme) {
            "ruzu" -> host == "pair" || path.equals("/pair", ignoreCase = true)
            "https" -> (host == "ruzu.me" || host == "www.ruzu.me") &&
                (path.equals("/pair", ignoreCase = true) || path.equals("/open/pair", ignoreCase = true))
            else -> false
        }
        if (!isValidPairingRoute) return null

        val query = uri.rawQuery.orEmpty()
        if (query.isBlank()) return null

        val params = mutableMapOf<String, String>()
        query.split("&").forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(part.substring(0, idx), "UTF-8").trim() }.getOrDefault("")
                val v = runCatching { URLDecoder.decode(part.substring(idx + 1), "UTF-8").trim() }.getOrDefault("")
                if (k.isNotEmpty()) params[k] = v
            }
        }

        val rawUrl = params["u"] ?: params["url"] ?: ""
        val token = params["t"] ?: params["token"] ?: ""
        if (rawUrl.isBlank() || token.isBlank()) return null

        val normalizedUrl = HubApiClient.normalizeBaseUrl(rawUrl)
        if (!isValidVmUrl(normalizedUrl)) return null

        return ParsedPairingUri(
            serverUrl = normalizedUrl,
            bootstrapToken = token
        )
    }

    fun isValidVmUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (host.isBlank()) return false
        if (scheme == "https") {
            return host == "localhost" || host.contains('.')
        }
        // Allow plain HTTP strictly on local/private test addresses
        if (scheme == "http") {
            return host == "localhost" ||
                host == "127.0.0.1" ||
                host.startsWith("10.") ||
                host.startsWith("192.168.") ||
                host.startsWith("100.")
        }
        return false
    }
}
