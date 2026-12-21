package com.agydots.dot.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agydots.dot.data.RichBlock
import com.agydots.dot.ui.L10n
import com.agydots.dot.ui.currentUiLocale
import com.agydots.dot.ui.tr
import com.agydots.dot.ui.theme.DotAmber
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.DotBorder
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurface
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.DotText
import com.agydots.dot.ui.theme.DotTextMuted
import com.agydots.dot.ui.theme.KeepDarkSystemBars
import com.agydots.dot.ui.theme.LocalRuzuColors
import com.agydots.dot.ui.theme.RuzuAccentSoft
import com.agydots.dot.ui.theme.RuzuLine
import com.agydots.dot.ui.theme.RuzuOnInk
import com.agydots.dot.ui.theme.RuzuPositiveTint
import com.agydots.dot.ui.theme.RuzuTextHi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun RichBlocksColumn(
    blocks: List<RichBlock>,
    onFetchImageBytes: suspend (String) -> ByteArray?,
    onOpenLiveBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (blocks.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block.kind.lowercase()) {
                "image" -> RichImageCard(
                    block = block,
                    onFetchImageBytes = onFetchImageBytes,
                    onOpenLiveBrowser = onOpenLiveBrowser
                )
                "metrics" -> RichMetricsCard(block = block)
                "table" -> RichTableCard(block = block)
                "chart" -> RichChartCard(block = block, onOpenLiveBrowser = onOpenLiveBrowser)
                "html" -> RichHtmlWidgetCard(block = block)
                else -> RichSummaryCard(block = block, onOpenLiveBrowser = onOpenLiveBrowser)
            }
        }
    }
}

@Composable
private fun RichBlockHeader(
    title: String?,
    subtitle: String?,
    badge: String?,
    trailing: (@Composable () -> Unit)? = null
) {
    if (title.isNullOrBlank() && subtitle.isNullOrBlank() && badge.isNullOrBlank() && trailing == null) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RuzuTextHi
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DotTextMuted
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            Surface(
                color = RuzuPositiveTint,
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DotEmerald,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun RichBlockActionFooter(
    actionLabel: String?,
    actionUrl: String?,
    openBrowser: Boolean,
    caption: String?,
    onOpenLiveBrowser: () -> Unit
) {
    val context = LocalContext.current
    if (!caption.isNullOrBlank()) {
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall,
            color = DotTextMuted
        )
    }
    val hasUrl = !actionUrl.isNullOrBlank() &&
        (actionUrl.startsWith("https://", ignoreCase = true) || actionUrl.startsWith("http://", ignoreCase = true))
    if (openBrowser || hasUrl) {
        Button(
            onClick = {
                if (openBrowser) {
                    onOpenLiveBrowser()
                } else if (hasUrl) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(actionUrl)))
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (openBrowser) RuzuTextHi else DotSurface,
                contentColor = if (openBrowser) RuzuOnInk else RuzuTextHi
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                if (openBrowser) Icons.Rounded.Language else Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = actionLabel?.takeIf { it.isNotBlank() }
                    ?: if (openBrowser) {
                        tr("Ouvrir le navigateur", "Open browser")
                    } else {
                        tr("Ouvrir le lien", "Open link")
                    },
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun RichImageCard(
    block: RichBlock,
    onFetchImageBytes: suspend (String) -> ByteArray?,
    onOpenLiveBrowser: () -> Unit
) {
    val url = block.imageUrl.orEmpty()
    val isDark = LocalRuzuColors.current.isDark
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var svgMarkup by remember(url) { mutableStateOf<String?>(null) }
    var isLoading by remember(url) { mutableStateOf(url.isNotBlank()) }
    var fullscreen by remember(block.id) { mutableStateOf(false) }

    LaunchedEffect(url) {
        if (url.isBlank()) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        val bytes = runCatching { onFetchImageBytes(url) }.getOrNull()
        if (bytes != null && bytes.isNotEmpty()) {
            val isSvg = block.mimeType.equals("image/svg+xml", ignoreCase = true) ||
                url.endsWith(".svg", ignoreCase = true) ||
                runCatching {
                    val head = bytes.copyOfRange(0, minOf(bytes.size, 256)).decodeToString().trimStart()
                    head.startsWith("<svg", ignoreCase = true) || head.contains("<svg", ignoreCase = true)
                }.getOrDefault(false)
            if (isSvg) {
                svgMarkup = bytes.decodeToString()
                bitmap = null
            } else {
                svgMarkup = null
                bitmap = withContext(Dispatchers.Default) {
                    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
                }
            }
        } else {
            bitmap = null
            svgMarkup = null
        }
        isLoading = false
    }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RichBlockHeader(title = block.title, subtitle = block.subtitle, badge = block.badge)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 300.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DotSurface)
                    .clickable(enabled = bitmap != null) { fullscreen = true }
            ) {
                when {
                    bitmap != null -> {
                        Image(
                            bitmap = bitmap!!,
                            contentDescription = block.title ?: block.caption ?: tr("Image Ruzu", "Ruzu image"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Fullscreen,
                                contentDescription = tr("Agrandir", "Expand"),
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                    svgMarkup != null -> {
                        val svgDoc = remember(svgMarkup, isDark) {
                            buildSandboxedWidgetDocument(
                                "<div style=\"display:flex;align-items:center;justify-content:center;width:100%;\">${svgMarkup!!}</div>",
                                isDark
                            )
                        }
                        SandboxedHtmlWebView(
                            htmlDoc = svgDoc,
                            onOpenExternalUrl = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                    }
                    isLoading -> {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(28.dp)
                                .size(24.dp),
                            strokeWidth = 2.dp,
                            color = DotEmerald
                        )
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, tint = DotTextMuted)
                            Text(
                                tr("Aperçu image indisponible", "Image preview unavailable"),
                                style = MaterialTheme.typography.bodySmall,
                                color = DotTextMuted
                            )
                        }
                    }
                }
            }

            RichBlockActionFooter(
                actionLabel = block.actionLabel,
                actionUrl = block.actionUrl,
                openBrowser = block.openBrowser,
                caption = block.caption,
                onOpenLiveBrowser = onOpenLiveBrowser
            )
        }
    }

    if (fullscreen && bitmap != null) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            KeepDarkSystemBars()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { fullscreen = false }
            ) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = block.title ?: "Image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
                IconButton(
                    onClick = { fullscreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = tr("Fermer", "Close"), tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun RichMetricsCard(block: RichBlock) {
    val metrics = block.metrics
    if (metrics.isEmpty()) return
    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RichBlockHeader(title = block.title, subtitle = block.subtitle, badge = block.badge)
            metrics.chunked(2).forEach { pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    pair.forEach { m ->
                        val toneColor = when (m.tone) {
                            "positive" -> DotEmerald
                            "accent" -> DotAmber
                            else -> DotTextMuted
                        }
                        val toneBg = when (m.tone) {
                            "positive" -> RuzuPositiveTint
                            "accent" -> RuzuAccentSoft
                            else -> DotSurfaceVariant
                        }
                        Surface(
                            color = DotSurface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = m.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DotTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = m.value,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = RuzuTextHi,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!m.delta.isNullOrBlank()) {
                                    Surface(color = toneBg, shape = RoundedCornerShape(999.dp)) {
                                        Text(
                                            text = m.delta,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = toneColor,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            if (!block.caption.isNullOrBlank()) {
                Text(block.caption, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
            }
        }
    }
}

@Composable
private fun RichTableCard(block: RichBlock) {
    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RichBlockHeader(title = block.title, subtitle = block.subtitle, badge = block.badge)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                if (block.headers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DotSurface)
                            .padding(vertical = 8.dp, horizontal = 6.dp)
                    ) {
                        block.headers.forEach { header ->
                            Text(
                                text = header,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = RuzuTextHi,
                                modifier = Modifier
                                    .widthIn(min = 84.dp, max = 160.dp)
                                    .padding(horizontal = 6.dp)
                            )
                        }
                    }
                }
                block.rows.forEachIndexed { idx, row ->
                    if (idx > 0) HorizontalDivider(color = RuzuLine)
                    Row(modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
                        row.forEachIndexed { cIdx, cell ->
                            Text(
                                text = cell,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (cIdx == 0) FontWeight.Medium else FontWeight.Normal,
                                color = if (cIdx == 0) RuzuTextHi else DotText,
                                modifier = Modifier
                                    .widthIn(min = 84.dp, max = 160.dp)
                                    .padding(horizontal = 6.dp)
                            )
                        }
                    }
                }
            }
            if (!block.caption.isNullOrBlank()) {
                Text(block.caption, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
            }
        }
    }
}

@Composable
private fun RichChartCard(
    block: RichBlock,
    onOpenLiveBrowser: () -> Unit
) {
    val series = block.series
    if (series.isEmpty()) return
    val unit = block.unit.orEmpty()
    val maxVal = (series.maxOfOrNull { kotlin.math.abs(it.value) } ?: 1.0).coerceAtLeast(0.0001)
    val positiveColor = DotEmerald
    val accentColor = DotAmber
    val neutralColor = DotTextMuted
    val lineTrack = RuzuLine
    val uiLocale = currentUiLocale()

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RichBlockHeader(title = block.title, subtitle = block.subtitle, badge = block.badge)

            if (block.chartType == "line" && series.size >= 2) {
                val minY = series.minOf { it.value }
                val maxY = series.maxOf { it.value }
                val span = (maxY - minY).takeIf { it > 0.0001 } ?: 1.0
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(vertical = 6.dp)
                ) {
                    val padX = 12f
                    val padY = 14f
                    val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                    val pts = series.mapIndexed { idx, pt ->
                        val x = padX + (usableW * idx / (series.size - 1).coerceAtLeast(1))
                        val norm = ((pt.value - minY) / span).toFloat().coerceIn(0f, 1f)
                        val y = padY + usableH * (1f - norm)
                        Offset(x, y)
                    }
                    // Horizontal grid guides
                    for (g in 0..2) {
                        val gy = padY + usableH * (g / 2f)
                        drawLine(lineTrack, Offset(padX, gy), Offset(size.width - padX, gy), strokeWidth = 1.5f)
                    }
                    val strokePath = Path().apply {
                        pts.forEachIndexed { idx, p ->
                            if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                    }
                    drawPath(
                        path = strokePath,
                        color = positiveColor,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    pts.forEach { p ->
                        drawCircle(color = positiveColor, radius = 7f, center = p)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(series.first().label, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                    Text(
                        "${formatChartVal(minY, uiLocale)}$unit – ${formatChartVal(maxY, uiLocale)}$unit",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = DotEmerald
                    )
                    Text(series.last().label, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    series.forEach { pt ->
                        val barColor = when (pt.color) {
                            "accent" -> accentColor
                            "neutral" -> neutralColor
                            else -> positiveColor
                        }
                        val fraction = (kotlin.math.abs(pt.value) / maxVal).toFloat().coerceIn(0.03f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = pt.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DotText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${formatChartVal(pt.value, uiLocale)}$unit",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RuzuTextHi
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(DotSurface)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(barColor)
                                )
                            }
                        }
                    }
                }
            }

            RichBlockActionFooter(
                actionLabel = block.actionLabel,
                actionUrl = block.actionUrl,
                openBrowser = block.openBrowser,
                caption = block.caption,
                onOpenLiveBrowser = onOpenLiveBrowser
            )
        }
    }
}

@Composable
private fun RichSummaryCard(
    block: RichBlock,
    onOpenLiveBrowser: () -> Unit
) {
    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RichBlockHeader(title = block.title, subtitle = block.subtitle, badge = block.badge)

            if (block.items.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    block.items.forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = RuzuLine)
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (item.checked != null) {
                                Icon(
                                    if (item.checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (item.checked) DotEmerald else DotTextMuted,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(16.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = RuzuTextHi
                                )
                                if (!item.detail.isNullOrBlank()) {
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotTextMuted
                                    )
                                }
                            }
                            if (!item.value.isNullOrBlank()) {
                                Text(
                                    text = item.value,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DotEmerald
                                )
                            } else if (!item.badge.isNullOrBlank()) {
                                Surface(color = DotSurface, shape = RoundedCornerShape(999.dp)) {
                                    Text(
                                        text = item.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DotTextMuted,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            RichBlockActionFooter(
                actionLabel = block.actionLabel,
                actionUrl = block.actionUrl,
                openBrowser = block.openBrowser,
                caption = block.caption,
                onOpenLiveBrowser = onOpenLiveBrowser
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RichHtmlWidgetCard(block: RichBlock) {
    val rawHtml = block.html.orEmpty()
    if (rawHtml.isBlank()) return
    val isDark = LocalRuzuColors.current.isDark
    val context = LocalContext.current
    var fullscreen by remember(block.id) { mutableStateOf(false) }
    val heightDp = (block.height ?: 260).coerceIn(140, 520)

    val wrappedDoc = remember(rawHtml, isDark) {
        buildSandboxedWidgetDocument(rawHtml, isDark)
    }

    Surface(
        color = DotSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RichBlockHeader(
                title = block.title,
                subtitle = block.subtitle,
                badge = block.badge,
                trailing = {
                    IconButton(onClick = { fullscreen = true }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.Fullscreen,
                            contentDescription = tr("Agrandir le visuel", "Expand visual"),
                            tint = DotTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
            SandboxedHtmlWebView(
                htmlDoc = wrappedDoc,
                onOpenExternalUrl = { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            if (!block.caption.isNullOrBlank()) {
                Text(block.caption, style = MaterialTheme.typography.labelSmall, color = DotTextMuted)
            }
        }
    }

    if (fullscreen) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            if (isDark) KeepDarkSystemBars()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DotBg)
                    .statusBarsPadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = block.title?.takeIf { it.isNotBlank() } ?: tr("Visuel interactif", "Interactive visual"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = RuzuTextHi,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { fullscreen = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = tr("Fermer", "Close"), tint = DotText)
                    }
                }
                SandboxedHtmlWebView(
                    htmlDoc = wrappedDoc,
                    onOpenExternalUrl = { url ->
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedHtmlWebView(
    htmlDoc: String,
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    databaseEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    loadWithOverviewMode = true
                    useWideViewPort = true
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val target = request?.url?.toString().orEmpty()
                        if (target.startsWith("https://") || target.startsWith("http://")) {
                            onOpenExternalUrl(target)
                        }
                        return true
                    }
                }
                tag = htmlDoc
                loadDataWithBaseURL("https://ruzu.invalid/", htmlDoc, "text/html", "UTF-8", null)
            }
        },
        update = { wv ->
            if (wv.tag != htmlDoc) {
                wv.tag = htmlDoc
                wv.loadDataWithBaseURL("https://ruzu.invalid/", htmlDoc, "text/html", "UTF-8", null)
            }
        }
    )
}

private fun buildSandboxedWidgetDocument(fragment: String, isDark: Boolean): String {
    val bg = if (isDark) "#18241B" else "#FFFFFF"
    val surface = if (isDark) "#202E23" else "#F0EFEA"
    val text = if (isDark) "#EEF0E6" else "#181816"
    val muted = if (isDark) "#ACB5A6" else "#5D5B54"
    val line = if (isDark) "rgba(236,240,228,0.14)" else "rgba(27,26,24,0.14)"
    val accent = if (isDark) "#F26E52" else "#C2452B"
    val positive = if (isDark) "#A8C69C" else "#1F7446"
    val htmlLang = if (L10n.isFr()) "fr" else "en"
    return """
<!doctype html>
<html lang="$htmlLang">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: https:; font-src data:;">
<style>
  :root {
    --bg: $bg;
    --surface: $surface;
    --surface-raised: $surface;
    --text: $text;
    --muted: $muted;
    --line: $line;
    --accent: $accent;
    --positive: $positive;
  }
  * { box-sizing: border-box; }
  html, body {
    margin: 0;
    padding: 12px;
    background: var(--bg);
    color: var(--text);
    font-family: -apple-system, BlinkMacSystemFont, "Roboto", system-ui, sans-serif;
    font-size: 14px;
    line-height: 1.45;
  }
  svg { max-width: 100%; height: auto; }
  table { width: 100%; border-collapse: collapse; }
  th, td { padding: 6px 8px; border-bottom: 1px solid var(--line); text-align: left; }
</style>
</head>
<body>$fragment</body>
</html>
""".trimIndent()
}

private fun formatChartVal(value: Double, locale: Locale = Locale.getDefault()): String {
    return if (value == kotlin.math.floor(value)) {
        value.toLong().toString()
    } else {
        String.format(L10n.numberLocale(locale), "%.1f", value)
    }
}
