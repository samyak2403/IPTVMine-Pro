package com.samyak.iptvminepro.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * An animated shimmer (skeleton) gradient used as a loading placeholder, replacing the
 * plain spinner with a Netflix/Disney+ style content skeleton.
 */
@Composable
fun rememberShimmerBrush(forceDark: Boolean = false, animated: Boolean = true): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translate by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTranslate"
    )
    val isBlackTheme = com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme.current
    val shimmerColors = if (forceDark) {
        // Tuned to sit just above the dark detail background (0xFF0F0E13) without glaring.
        listOf(
            Color(0xFF1A1920),
            Color(0xFF2A2932),
            Color(0xFF1A1920)
        )
    } else if (isBlackTheme) {
        listOf(
            Color(0xFF121212),
            Color(0xFF242424),
            Color(0xFF121212)
        )
    } else {
        listOf(
            Color(0xFFE2E2E2),
            Color(0xFFF6F6F6),
            Color(0xFFE2E2E2)
        )
    }
    // Reduced motion: a still skeleton still communicates "loading" without a moving sweep.
    if (!animated) return androidx.compose.ui.graphics.SolidColor(shimmerColors[0])
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(translate - 400f, translate - 400f),
        end = Offset(translate, translate)
    )
}

/** Applies a shimmering placeholder background, clipped to [shape]. */
fun Modifier.shimmerBackground(brush: Brush, shape: Shape = RoundedCornerShape(8.dp)): Modifier =
    this.clip(shape).background(brush)

/**
 * Full-screen skeleton that mimics the home layout: a few category rows, each with a
 * title bar and a row of poster cards, all shimmering while content loads.
 */
@Composable
fun HomeShimmerPlaceholder(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        repeat(4) {
            // Category title placeholder
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .height(20.dp)
                    .fillMaxWidth(0.45f)
                    .shimmerBackground(brush)
            )
            // Row of poster card placeholders
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .width(110.dp)
                            .height(160.dp)
                            .shimmerBackground(brush, RoundedCornerShape(12.dp))
                    )
                }
            }
        }
    }
}

/**
 * Grid skeleton that mimics a poster grid (Movies / Search results): rows of poster
 * card placeholders shimmering while content loads.
 */
@Composable
fun GridShimmerPlaceholder(
    modifier: Modifier = Modifier,
    columns: Int = 3,
    rows: Int = 4
) {
    val brush = rememberShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(columns) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .shimmerBackground(brush, RoundedCornerShape(12.dp))
                        )
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(12.dp)
                                .shimmerBackground(brush)
                        )
                    }
                }
            }
        }
    }
}


/**
 * Skeleton for MovieDetailScreen. Mirrors the real layout's geometry (420dp hero, 110x160
 * poster overlapping by 90dp, capsule tabs, synopsis, link buttons) so content lands exactly
 * where its placeholder was — no layout jump when the crossfade completes.
 * The back button stays live so the user is never trapped while loading.
 */
@Composable
fun MovieDetailShimmerPlaceholder(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val reducedMotion = androidx.compose.runtime.remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    val brush = rememberShimmerBrush(forceDark = true, animated = !reducedMotion)
    val background = Color(0xFF0F0E13)

    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = "Loading details" }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Hero backdrop
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .background(brush)
            ) {
                // Same fade-to-background as the real hero so the skeleton blends identically.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.55f to Color.Transparent,
                                1.0f to background
                            )
                        )
                )
            }

            // Poster + title block, overlapping the hero like the real info row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .offset(y = (-90).dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(110.dp)
                        .height(160.dp)
                        .shimmerBackground(brush, RoundedCornerShape(12.dp))
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 64.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.9f)
                            .height(20.dp)
                            .shimmerBackground(brush, RoundedCornerShape(6.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.55f)
                            .height(20.dp)
                            .shimmerBackground(brush, RoundedCornerShape(6.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier
                                .width(64.dp)
                                .height(28.dp)
                                .shimmerBackground(brush, RoundedCornerShape(8.dp))
                        )
                        Box(
                            Modifier
                                .size(32.dp)
                                .shimmerBackground(brush, CircleShape)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .shimmerBackground(brush, RoundedCornerShape(50))
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = (-64).dp)
                    .padding(horizontal = 16.dp)
            ) {
                // Capsule tabs
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .shimmerBackground(brush, RoundedCornerShape(50))
                )
                Spacer(Modifier.height(18.dp))
                // Synopsis heading + lines
                Box(
                    Modifier
                        .width(90.dp)
                        .height(16.dp)
                        .shimmerBackground(brush, RoundedCornerShape(6.dp))
                )
                Spacer(Modifier.height(12.dp))
                listOf(1f, 1f, 0.92f, 0.6f).forEach { fraction ->
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(12.dp)
                            .shimmerBackground(brush, RoundedCornerShape(4.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(16.dp))
                // Link / season buttons
                repeat(2) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .shimmerBackground(brush, RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // Live back button at the same spot as the real hero's back button
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 4.dp, start = 12.dp)
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }
    }
}
