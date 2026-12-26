package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@Composable
fun GridLayoutSettingsScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val scrollState = rememberScrollState()

    val tvColumns by GridLayoutPreferenceManager.observeTvColumns(context)
    val movieColumns by GridLayoutPreferenceManager.observeMovieColumns(context)
    val categoryCardStyle by GridLayoutPreferenceManager.observeCategoryCardStyle(context)

    val screenBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> MaterialTheme.colorScheme.background
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }
        val accentIndigo = Color(0xFF5856D6)
    val accentTeal = Color(0xFF26A69A)
    val accentOrange = Color(0xFFFF9500)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        // Overview Card
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentIndigo.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.GridView,
                        contentDescription = null,
                        tint = accentIndigo,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cards Per Row",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Choose how many TV channel cards and movie poster cards appear per row across grids.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // TV Channels Section (1, 2, 3, 4)
        GridCountSelectorCard(
            sectionLabel = "TV CHANNELS",
            title = "TV Channels Per Row",
            subtitle = "Applies to Live TV grids across Home, TV, Categories, and Search.",
            icon = Icons.Filled.LiveTv,
            accentColor = accentTeal,
            options = listOf(1, 2, 3, 4),
            selectedCount = tvColumns,
            previewAspectRatio = 1f,
            isBlackTheme = isDarkSurface,
            cardBackground = cardBackground,
            cardBorderColor = cardBorderColor,
            onSelect = { count ->
                if (count != tvColumns) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    GridLayoutPreferenceManager.setTvColumns(context, count)
                }
            }
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Movies Section (1, 2, 3)
        GridCountSelectorCard(
            sectionLabel = "MOVIES",
            title = "Movies Per Row",
            subtitle = "Applies to Movies, Category Movies, Movie Search, and Watch History grids.",
            icon = Icons.Filled.Movie,
            accentColor = accentIndigo,
            options = listOf(1, 2, 3),
            selectedCount = movieColumns,
            previewAspectRatio = 0.7f,
            isBlackTheme = isDarkSurface,
            cardBackground = cardBackground,
            cardBorderColor = cardBorderColor,
            onSelect = { count ->
                if (count != movieColumns) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    GridLayoutPreferenceManager.setMovieColumns(context, count)
                }
            }
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Category Banner Section (Color by default, or Banner)
        CategoryBannerStyleCard(
            sectionLabel = "CATEGORY BANNER",
            title = "Category Card Style",
            subtitle = "Show gradient color cards by default, or load movie banners on category cards.",
            icon = Icons.Filled.Image,
            accentColor = accentOrange,
            selectedStyle = categoryCardStyle,
            isBlackTheme = isDarkSurface,
            cardBackground = cardBackground,
            cardBorderColor = cardBorderColor,
            onSelect = { style ->
                if (style != categoryCardStyle) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    GridLayoutPreferenceManager.setCategoryCardStyle(context, style)
                }
            }
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun GridCountSelectorCard(
    sectionLabel: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    options: List<Int>,
    selectedCount: Int,
    previewAspectRatio: Float,
    isBlackTheme: Boolean,
    cardBackground: Color,
    cardBorderColor: Color,
    onSelect: (Int) -> Unit
) {
    Text(
        text = sectionLabel,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )

    Surface(
        color = cardBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, cardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            AppleSegmentedControl(
                options = options,
                selectedValue = selectedCount,
                labelFor = { "$it" },
                isBlackTheme = isBlackTheme,
                onSelect = onSelect
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Compact live preview of 1 row with the selected card count
            val previewSurface = if (isBlackTheme) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
            val previewCardFill = accentColor.copy(alpha = if (isBlackTheme) 0.24f else 0.18f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(previewSurface)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(selectedCount) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 72.dp)
                                    .aspectRatio(previewAspectRatio, matchHeightConstraintsFirst = true)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(previewCardFill)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryBannerStyleCard(
    sectionLabel: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    selectedStyle: CategoryCardStyle,
    isBlackTheme: Boolean,
    cardBackground: Color,
    cardBorderColor: Color,
    onSelect: (CategoryCardStyle) -> Unit
) {
    Text(
        text = sectionLabel,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )

    Surface(
        color = cardBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, cardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            AppleSegmentedControl(
                options = listOf(CategoryCardStyle.COLOR, CategoryCardStyle.BANNER),
                selectedValue = selectedStyle,
                labelFor = { style ->
                    when (style) {
                        CategoryCardStyle.COLOR -> "Color"
                        CategoryCardStyle.BANNER -> "Banner"
                    }
                },
                isBlackTheme = isBlackTheme,
                onSelect = onSelect
            )

            Spacer(modifier = Modifier.height(14.dp))

            val previewSurface = if (isBlackTheme) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
            val isBannerMode = selectedStyle == CategoryCardStyle.BANNER
            val previews = remember(isBlackTheme, isBannerMode) {
                if (isBannerMode) {
                    listOf(
                        Brush.linearGradient(listOf(Color(0xFF1A3A4A), Color(0xFF2D6A7B), Color(0xFF0E1D26))),
                        Brush.linearGradient(listOf(Color(0xFF4A2535), Color(0xFF8C433B), Color(0xFF1E1218)))
                    )
                } else if (isBlackTheme) {
                    listOf(
                        Brush.linearGradient(listOf(Color(0xFF141414), Color(0xFF1E1E1E))),
                        Brush.linearGradient(listOf(Color(0xFF141414), Color(0xFF1E1E1E)))
                    )
                } else {
                    listOf(
                        Brush.linearGradient(listOf(Color(0xFFE0F2F1), Color(0xFFB2DFDB))),
                        Brush.linearGradient(listOf(Color(0xFFFFF8E1), Color(0xFFFFECB3)))
                    )
                }
            }
            val colorAccents = remember { listOf(Color(0xFF00796B), Color(0xFFF57C00)) }
            val scrim = remember {
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.25f),
                    0.45f to Color.Black.copy(alpha = 0.08f),
                    1f to Color.Black.copy(alpha = 0.80f)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(previewSurface)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    previews.forEachIndexed { index, cardBrush ->
                        val tint = if (isBannerMode) Color.White else colorAccents[index]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.35f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardBrush)
                        ) {
                            if (isBannerMode) {
                                Icon(
                                    imageVector = Icons.Filled.Image,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.24f),
                                    modifier = Modifier
                                        .size(30.dp)
                                        .align(Alignment.Center)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(scrim)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isBannerMode) Color.Black.copy(alpha = 0.45f)
                                                else tint.copy(alpha = 0.16f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Movie,
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(34.dp)
                                            .height(12.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (isBannerMode) Color.Black.copy(alpha = 0.45f)
                                                else tint.copy(alpha = 0.20f)
                                            )
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(if (index == 0) 0.58f else 0.44f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(
                                            when {
                                                isBannerMode -> Color.White.copy(alpha = 0.9f)
                                                isBlackTheme -> Color.White.copy(alpha = 0.78f)
                                                else -> Color(0xFF212121).copy(alpha = 0.72f)
                                            }
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> AppleSegmentedControl(
    options: List<T>,
    selectedValue: T,
    labelFor: (T) -> String,
    isBlackTheme: Boolean,
    onSelect: (T) -> Unit
) {
    val trackColor = if (isBlackTheme) Color(0xFF1C1C1E) else Color(0x1F767680)
    val thumbColor = if (isBlackTheme) Color(0xFF3A3A3C) else Color.White
    val selectedIndex = options.indexOf(selectedValue).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(trackColor)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "segmentedControlIndicator"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = if (isBlackTheme) 0.dp else 2.dp,
                    shape = RoundedCornerShape(7.dp),
                    ambientColor = Color.Black.copy(alpha = 0.08f),
                    spotColor = Color.Black.copy(alpha = 0.12f)
                )
                .clip(RoundedCornerShape(7.dp))
                .background(thumbColor)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { option ->
                val isSelected = option == selectedValue
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.94f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
                    label = "segmentedOptionPressScale"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .scale(pressScale)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(option) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelFor(option),
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
