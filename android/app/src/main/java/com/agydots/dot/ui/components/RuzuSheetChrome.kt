package com.agydots.dot.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.RuzuLine
import com.agydots.dot.ui.theme.RuzuLineStrong

/**
 * Shared Material 3 Expressive top-corner radius for Ruzu modal bottom sheets.
 */
val RuzuSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * Cohesive pill drag handle for all Ruzu modal bottom sheets.
 */
@Composable
fun RuzuSheetDragHandle(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(RuzuLineStrong)
        )
    }
}

/**
 * Tonal rounded-squircle icon badge for sheet headers and navigation cards.
 */
@Composable
fun RuzuTonalIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    containerColor: Color = DotSurfaceVariant,
    borderColor: Color? = RuzuLine,
    size: Dp = 36.dp,
    iconSize: Dp = 19.dp
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        border = borderColor?.let { BorderStroke(1.dp, it) },
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
