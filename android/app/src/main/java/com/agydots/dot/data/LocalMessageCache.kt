package com.agydots.dot.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

@Serializable
data class CachedMessageSnapshot(
    val serverUrl: String = "",
    val threadId: String = "main",
    val messages: List<ChatMessage> = emptyList(),
    val hasMore: Boolean = false,
    val nextBeforeId: Long? = null,
    val savedAt: Long = 0L
)

/**
 * Lightweight on-device snapshot of the most recent conversation window so reopening Ruzu
 * renders the live thread on frame 0 with zero empty-state flash or scroll jump.
 */
class LocalMessageCache(context: Context) {
    private val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
    private val lock = Any()

    fun load(serverUrl: String, threadId: String = "main"): CachedMessageSnapshot? {
        val cleanUrl = normalizeKey(serverUrl)
        val cleanTid = threadId.ifBlank { "main" }
        if (cleanUrl.isEmpty()) return null
        return synchronized(lock) {
            runCatching {
                if (!cacheFile.exists() || cacheFile.length() <= 0L || cacheFile.length() > MAX_CACHE_BYTES) {
                    return@runCatching null
                }
                val raw = cacheFile.readText(Charsets.UTF_8)
                val snap = hubJson.decodeFromString<CachedMessageSnapshot>(raw)
                if (normalizeKey(snap.serverUrl) == cleanUrl && snap.threadId == cleanTid) {
                    snap
                } else {
                    null
                }
            }.getOrNull()
        }
    }

    fun save(
        serverUrl: String,
        threadId: String,
        messages: List<ChatMessage>,
        hasMore: Boolean,
        nextBeforeId: Long?
    ) {
        val cleanUrl = normalizeKey(serverUrl)
        val cleanTid = threadId.ifBlank { "main" }
        if (cleanUrl.isEmpty()) return

        // Persist the latest window (up to MAX_CACHED_MESSAGES) with large inline base64 payloads stripped
        // so cold-start deserialization stays instantaneous (< 5 ms).
        val tail = messages.takeLast(MAX_CACHED_MESSAGES).map { msg ->
            if (msg.images.isEmpty()) {
                msg
            } else {
                val slimImages = msg.images.filter { it.data.length <= MAX_INLINE_IMAGE_CHARS }
                if (slimImages.size == msg.images.size) msg else msg.copy(images = slimImages)
            }
        }
        val effectiveHasMore = hasMore || messages.size > tail.size
        val effectiveNextBefore = if (effectiveHasMore) {
            tail.firstOrNull()?.id ?: nextBeforeId
        } else {
            null
        }
        val snapshot = CachedMessageSnapshot(
            serverUrl = cleanUrl,
            threadId = cleanTid,
            messages = tail,
            hasMore = effectiveHasMore,
            nextBeforeId = effectiveNextBefore,
            savedAt = System.currentTimeMillis()
        )
        synchronized(lock) {
            runCatching {
                val encoded = hubJson.encodeToString(snapshot)
                val tmp = File(cacheFile.parentFile, "$CACHE_FILE_NAME.tmp")
                tmp.writeText(encoded, Charsets.UTF_8)
                if (!tmp.renameTo(cacheFile)) {
                    cacheFile.writeText(encoded, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            runCatching {
                if (cacheFile.exists()) cacheFile.delete()
            }
        }
    }

    private fun normalizeKey(url: String): String = url.trim().trimEnd('/').lowercase()

    companion object {
        private const val CACHE_FILE_NAME = "ruzu_message_cache_v1.json"
        private const val MAX_CACHED_MESSAGES = 50
        private const val MAX_INLINE_IMAGE_CHARS = 131_072
        private const val MAX_CACHE_BYTES = 4L * 1024L * 1024L
    }
}
