package com.samyak.iptvminepro.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

// Exact 10-step color ramp from the design reference (deep red -> yellow -> bright green)
private val WatchProgressPalette = listOf(
    Color(0xFFB80000),
    Color(0xFFFF0000),
    Color(0xFFFF4500),
    Color(0xFFFF7A00),
    Color(0xFFFFB000),
    Color(0xFFFFEE00),
    Color(0xFFAFFF00),
    Color(0xFF55FF00),
    Color(0xFF18F000),
    Color(0xFF00F000)
)

/**
 * Read-only 10-segment watch progress meter matching the 10-block design spec.
 * At 0f, all 10 slots remain unlit (dark neutral) with no color fill.
 */
@Composable
fun SegmentedWatchProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    segmentHeight: Dp = 8.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    val percent = (clamped * 100f).toInt().coerceIn(0, 100)
    val filledCount = if (clamped <= 0f) {
        0
    } else {
        ceil(clamped * WatchProgressPalette.size).toInt().coerceIn(1, WatchProgressPalette.size)
    }

    val unlitColor = Color(0xFF1C1C1E)

    Row(
        modifier = modifier
            .semantics { contentDescription = "Watch progress $percent percent" }
            .background(Color(0xFF0A0A0A), RoundedCornerShape(2.dp))
            .border(1.dp, Color(0xFF222224), RoundedCornerShape(2.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WatchProgressPalette.forEachIndexed { index, activeColor ->
            val isLit = index < filledCount
            val segmentColor by animateColorAsState(
                targetValue = if (isLit) activeColor else unlitColor,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "watchSegmentColor_$index"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(segmentHeight)
                    .background(segmentColor, RectangleShape)
            )
        }
    }
}
