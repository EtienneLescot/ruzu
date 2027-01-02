package com.agydots.dot.data

import java.net.URI
import java.net.URLDecoder

sealed interface RuzuDestination {
    data class Pair(val rawUri: String) : RuzuDestination
    data class OAuthCallback(
        val uri: String,
        val provider: String = "google",
        val status: String = "",
        val code: String = "",
        val state: String = "",
        val error: String = ""
    ) : RuzuDestination
    data class Thread(val threadId: String) : RuzuDestination
    data class Threads(val openCreateGoal: Boolean = false) : RuzuDestination
    data class Approval(val approvalId: String) : RuzuDestination
    data object LiveBrowser : RuzuDestination
    data object Routines : RuzuDestination
    data object Extensions : RuzuDestination
    data class Memory(val tabIndex: Int) : RuzuDestination
    data class Settings(val focusEngines: Boolean = false, val isAuthRelayReturn: Boolean = false) : RuzuDestination
    data object Permissions : RuzuDestination
    data object Voice : RuzuDestination
    data class Share(val text: String) : RuzuDestination
}

object DeepLinkRouter {
    private val APP_LINK_HOSTS = setOf("ruzu.me", "www.ruzu.me")

    fun parse(rawUri: String?): RuzuDestination? {
        val trimmed = rawUri?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val rawPath = uri.rawPath.orEmpty()
        val query = parseQueryParams(uri.rawQuery.orEmpty())

        val routeSegments: List<String> = when (scheme) {
            "ruzu" -> {
                val pathSegs = splitPathSegments(rawPath)
                if (host.isNotEmpty()) listOf(host) + pathSegs else pathSegs
            }
            "https" -> {
                if (host !in APP_LINK_HOSTS) return null
                val pathSegs = splitPathSegments(rawPath)
                if (pathSegs.isEmpty()) return null
                when (pathSegs.first().lowercase()) {
                    "open" -> pathSegs.drop(1)
                    "pair", "oauth-callback", "share" -> pathSegs
                    else -> return null
                }
            }
            else -> return null
        }

        if (routeSegments.isEmpty()) return null
        val route = routeSegments.first().lowercase()
        val secondSegment = routeSegments.getOrNull(1)?.trim().orEmpty()

        return when (route) {
            "pair" -> {
                if (PairingUriParser.parse(trimmed) != null ||
                    !query["u"].isNullOrBlank() ||
                    !query["url"].isNullOrBlank() ||
                    !query["t"].isNullOrBlank() ||
                    !query["token"].isNullOrBlank()
                ) {
                    RuzuDestination.Pair(trimmed)
                } else {
                    null
                }
            }

            "oauth-callback" -> RuzuDestination.OAuthCallback(
                uri = trimmed,
                provider = query["provider"].orEmpty().trim().ifEmpty { "google" },
                status = query["status"].orEmpty().trim(),
                code = query["code"].orEmpty().trim(),
                state = query["state"].orEmpty().trim(),
                error = query["error"].orEmpty().trim()
            )

            "thread" -> {
                val threadId = secondSegment.ifBlank { query["id"].orEmpty().trim() }
                if (threadId.isEmpty()) null else RuzuDestination.Thread(threadId)
            }

            "threads", "goals" -> {
                val threadId = secondSegment.ifBlank { query["id"].orEmpty().trim() }
                if (threadId.isNotEmpty()) {
                    RuzuDestination.Thread(threadId)
                } else {
                    val wantGoal = route == "goals" ||
                        query["new"]?.lowercase()?.trim() == "goal" ||
                        query["kind"]?.lowercase()?.trim() == "goal"
                    RuzuDestination.Threads(openCreateGoal = wantGoal)
                }
            }

            "approval", "approvals", "sentinel" -> {
                val approvalId = secondSegment.ifBlank { query["id"].orEmpty().trim() }
                if (approvalId.isEmpty()) null else RuzuDestination.Approval(approvalId)
            }

            "browser", "takeover", "live-browser" -> RuzuDestination.LiveBrowser

            "routines", "watchers" -> RuzuDestination.Routines

            "extensions", "connectors", "channels" -> RuzuDestination.Extensions

            "memory" -> {
                val tabParam = query["tab"]?.lowercase()?.trim()
                val idx = when (tabParam) {
                    "1", "activity" -> 1
                    "2", "artifacts", "files" -> 2
                    else -> 0
                }
                RuzuDestination.Memory(tabIndex = idx)
            }

            "activity" -> RuzuDestination.Memory(tabIndex = 1)

            "artifacts", "files" -> RuzuDestination.Memory(tabIndex = 2)

            "settings" -> {
                val focus = query["focus"]?.lowercase()?.trim() == "engines"
                val relay = query["auth"]?.lowercase()?.trim() == "relay"
                RuzuDestination.Settings(focusEngines = focus || relay, isAuthRelayReturn = relay)
            }

            "engines" -> {
                val relay = query["auth"]?.lowercase()?.trim() == "relay"
                RuzuDestination.Settings(focusEngines = true, isAuthRelayReturn = relay)
            }

            "permissions" -> RuzuDestination.Permissions

            "voice", "dictate", "dicter" -> RuzuDestination.Voice

            "share" -> {
                val text = query["text"].orEmpty().trim()
                val url = query["url"].orEmpty().trim()
                val combined = when {
                    text.isNotEmpty() && url.isNotEmpty() && !text.contains(url) -> "$text\n$url"
                    text.isNotEmpty() -> text
                    url.isNotEmpty() -> url
                    else -> ""
                }
                if (combined.isEmpty()) null else RuzuDestination.Share(combined)
            }

            else -> null
        }
    }

    private fun splitPathSegments(rawPath: String): List<String> {
        if (rawPath.isBlank()) return emptyList()
        return rawPath
            .split('/')
            .filter { it.isNotEmpty() }
            .map { seg ->
                runCatching {
                    URLDecoder.decode(seg.replace("+", "%2B"), "UTF-8")
                }.getOrDefault(seg)
            }
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val params = mutableMapOf<String, String>()
        rawQuery.split("&").forEach { part ->
            if (part.isEmpty()) return@forEach
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = decodeQueryPart(part.substring(0, idx)).trim()
                val v = decodeQueryPart(part.substring(idx + 1))
                if (k.isNotEmpty()) params[k] = v
            }
        }
        return params
    }

    private fun decodeQueryPart(part: String): String {
        return runCatching { URLDecoder.decode(part, "UTF-8") }.getOrDefault(part)
    }
}
