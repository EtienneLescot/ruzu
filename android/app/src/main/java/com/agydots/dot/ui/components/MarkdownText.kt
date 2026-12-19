package com.agydots.dot.ui.components

import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.LocalRuzuColors

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = DotText,
    style: TextStyle = MaterialTheme.typography.bodyMedium
) {
    val uriHandler = LocalUriHandler.current
    val isDark = LocalRuzuColors.current.isDark
    val codeBackground = DotSurfaceVariant
    val linkColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
    val codeTextColor = if (isDark) Color(0xFFC7D2FE) else Color(0xFF1E3A5F)

    val annotated = remember(text, color, linkColor, codeBackground, codeTextColor) {
        buildMarkdownAnnotatedString(text, color, linkColor, codeBackground, codeTextColor)
    }

    @Suppress("DEPRECATION")
    ClickableText(
        text = annotated,
        style = style.copy(color = color),
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()
                ?.let { ann -> runCatching { uriHandler.openUri(ann.item) } }
        }
    )
}

private fun buildMarkdownAnnotatedString(
    raw: String,
    textColor: Color,
    linkColor: Color,
    codeBackground: Color,
    codeTextColor: Color
): AnnotatedString {
    return buildAnnotatedString {
        val lines = raw.replace("\r\n", "\n").split("\n")
        var inCodeBlock = false

        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                if (idx < lines.lastIndex) append("\n")
                return@forEachIndexed
            }

            if (inCodeBlock) {
                val start = length
                append(line)
                addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                        color = codeTextColor
                    ),
                    start,
                    length
                )
            } else {
                val normalized = when {
                    trimmed.startsWith("# ") -> "**${trimmed.removePrefix("# ")}**"
                    trimmed.startsWith("## ") -> "**${trimmed.removePrefix("## ")}**"
                    trimmed.startsWith("### ") -> "**${trimmed.removePrefix("### ")}**"
                    trimmed.startsWith("- ") -> "• ${trimmed.removePrefix("- ")}"
                    trimmed.startsWith("* ") -> "• ${trimmed.removePrefix("* ")}"
                    else -> line
                }
                appendInlineMarkdown(normalized, textColor, linkColor, codeBackground, codeTextColor)
            }

            if (idx < lines.lastIndex) {
                append("\n")
            }
        }
    }
}

private val INLINE_TOKEN_REGEX = Regex(
    """(`[^`]+`|\*\*[^*]+\*\*|\*[^*\n]+\*|https?://[^\s)\]>]+)"""
)

private fun AnnotatedString.Builder.appendInlineMarkdown(
    line: String,
    textColor: Color,
    linkColor: Color,
    codeBackground: Color,
    codeTextColor: Color
) {
    var cursor = 0
    for (match in INLINE_TOKEN_REGEX.findAll(line)) {
        if (match.range.first > cursor) {
            append(line.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                val start = length
                append(token.substring(1, token.length - 1))
                addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                        color = codeTextColor
                    ),
                    start,
                    length
                )
            }

            token.startsWith("**") && token.endsWith("**") && token.length >= 4 -> {
                val start = length
                append(token.substring(2, token.length - 2))
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = textColor), start, length)
            }

            token.startsWith("*") && token.endsWith("*") && token.length >= 2 -> {
                val start = length
                append(token.substring(1, token.length - 1))
                addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = textColor), start, length)
            }

            token.startsWith("http://") || token.startsWith("https://") -> {
                val start = length
                append(token)
                addStyle(
                    SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                    start,
                    length
                )
                addStringAnnotation("URL", token, start, length)
            }

            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < line.length) {
        append(line.substring(cursor))
    }
}
