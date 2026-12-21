package com.agydots.dot.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class VoiceSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<Long?>(null)
    val speakingMessageId: StateFlow<Long?> = _speakingMessageId.asStateFlow()

    private var tts: TextToSpeech? = null
    private var activeUtterancePrefix: String? = null
    private var pendingSpeak: Pair<Long, String>? = null
    private var isShutdown = false

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (isShutdown) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@TextToSpeech
                    val preferredLocale = if (L10n.isFr()) Locale.FRENCH else Locale.US
                    val langResult = engine.setLanguage(preferredLocale)
                    if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.getDefault())
                    }
                    engine.setSpeechRate(1.02f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            val prefix = activeUtterancePrefix ?: return
                            if (utteranceId == "${prefix}_last") {
                                _speakingMessageId.value = null
                                activeUtterancePrefix = null
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId?.startsWith(activeUtterancePrefix ?: return) == true) {
                                _speakingMessageId.value = null
                                activeUtterancePrefix = null
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            if (utteranceId?.startsWith(activeUtterancePrefix ?: return) == true) {
                                _speakingMessageId.value = null
                                activeUtterancePrefix = null
                            }
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            if (!interrupted && utteranceId?.startsWith(activeUtterancePrefix ?: return) == true) {
                                _speakingMessageId.value = null
                                activeUtterancePrefix = null
                            }
                        }
                    })
                    _isReady.value = true
                    val queued = pendingSpeak
                    pendingSpeak = null
                    if (queued != null) {
                        speakInternal(queued.first, queued.second)
                    }
                }
            }
        }
    }

    fun toggleSpeak(messageId: Long, rawText: String) {
        if (_speakingMessageId.value == messageId) {
            stop()
        } else {
            speak(messageId, rawText)
        }
    }

    fun speak(messageId: Long, rawText: String) {
        if (isShutdown) return
        val cleaned = cleanTextForSpeech(rawText)
        if (cleaned.isBlank()) return
        if (!_isReady.value) {
            pendingSpeak = messageId to cleaned
            _speakingMessageId.value = messageId
            return
        }
        speakInternal(messageId, cleaned)
    }

    private fun speakInternal(messageId: Long, cleanedText: String) {
        val engine = tts ?: return
        val prefix = "ruzu_${messageId}_${System.nanoTime()}"
        activeUtterancePrefix = prefix
        _speakingMessageId.value = messageId

        val maxLen = TextToSpeech.getMaxSpeechInputLength().coerceAtLeast(1000).coerceAtMost(3500)
        val chunks = splitIntoChunks(cleanedText, maxLen)
        if (chunks.isEmpty()) {
            _speakingMessageId.value = null
            activeUtterancePrefix = null
            return
        }

        chunks.forEachIndexed { index, chunk ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = if (index == chunks.lastIndex) "${prefix}_last" else "${prefix}_$index"
            engine.speak(chunk, queueMode, null, utteranceId)
        }
    }

    fun stop() {
        pendingSpeak = null
        activeUtterancePrefix = null
        _speakingMessageId.value = null
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        isShutdown = true
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        _isReady.value = false
    }

    companion object {
        private val CODE_FENCE_REGEX = Regex("```[\\s\\S]*?```")
        private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")
        private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
        private val HEADER_REGEX = Regex("(?m)^#{1,6}\\s+")
        private val BULLET_REGEX = Regex("(?m)^\\s*[-*•+]\\s+")
        private val EMPHASIS_REGEX = Regex("[*_~]+")
        private val URL_REGEX = Regex("https?://\\S+")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun cleanTextForSpeech(raw: String, locale: Locale = Locale.getDefault()): String {
            if (raw.isBlank()) return ""
            val codePlaceholder = L10n.tr(" bloc de code. ", " code block. ", locale)
            return raw
                .replace(CODE_FENCE_REGEX, codePlaceholder)
                .replace(MARKDOWN_LINK_REGEX, "$1")
                .replace(INLINE_CODE_REGEX, "$1")
                .replace(HEADER_REGEX, "")
                .replace(BULLET_REGEX, "")
                .replace(EMPHASIS_REGEX, "")
                .replace(URL_REGEX, "")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
        }

        internal fun splitIntoChunks(text: String, maxLen: Int): List<String> {
            if (text.length <= maxLen) return listOf(text)
            val result = mutableListOf<String>()
            var remaining = text
            while (remaining.length > maxLen) {
                val window = remaining.substring(0, maxLen)
                val splitAt = maxOf(
                    window.lastIndexOf(". "),
                    window.lastIndexOf("! "),
                    window.lastIndexOf("? "),
                    window.lastIndexOf("\n")
                ).takeIf { it > maxLen / 3 }?.plus(1)
                    ?: window.lastIndexOf(' ').takeIf { it > 0 }
                    ?: maxLen
                result.add(remaining.substring(0, splitAt).trim())
                remaining = remaining.substring(splitAt).trim()
            }
            if (remaining.isNotEmpty()) result.add(remaining)
            return result.filter { it.isNotBlank() }
        }
    }
}
