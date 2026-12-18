package com.samyak.iptvminepro.ui.screens.settings

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.theme.AppThemeMode
import com.samyak.iptvminepro.ui.theme.ColorPrimary
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.ui.theme.ThemePreferenceManager

@Composable
fun ThemeSettingsScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val systemDark = isSystemInDarkTheme()
    val reducedMotion = rememberThemeReducedMotion()

    val selectedMode by ThemePreferenceManager.observeThemeMode(context)
    val isBlackThemePref by ThemePreferenceManager.observeBlackTheme(context)

    val pageBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> Color(0xFFF2F2F7)
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val cardBorder = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }

    val resolvedDark = when (selectedMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val effectiveBlack = resolvedDark && isBlackThemePref

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Live theme preview reflecting System / Light / Dark / AMOLED Black in real time
        ThemePreviewCard(
            selectedMode = selectedMode,
            resolvedDark = resolvedDark,
            effectiveBlack = effectiveBlack,
            cardBackground = cardBackground,
            cardBorder = cardBorder,
            isDarkSurface = isDarkSurface,
            reducedMotion = reducedMotion
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = stringResource(R.string.theme_section_appearance).uppercase(),
            fontSize = 12.sp,
            letterSpacing = 0.6.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(start = 6.dp, bottom = 8.dp)
                .semantics { heading() }
        )

        // Inset-grouped 3 appearance options: System, Light, Dark
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBackground,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val modes = AppThemeMode.entries
                modes.forEachIndexed { index, mode ->
                    val isSelected = selectedMode == mode
                    val (icon, tint, subtitle) = when (mode) {
                        AppThemeMode.SYSTEM -> Triple(
                            Icons.Filled.BrightnessMedium,
                            ColorPrimary,
                            stringResource(R.string.theme_option_system_desc)
                        )
                        AppThemeMode.LIGHT -> Triple(
                            Icons.Filled.LightMode,
                            Color(0xFFFF9500),
                            stringResource(R.string.theme_option_light_desc)
                        )
                        AppThemeMode.DARK -> Triple(
                            Icons.Filled.DarkMode,
                            Color(0xFF5856D6),
                            stringResource(R.string.theme_option_dark_desc)
                        )
                    }

                    ThemeModeOptionRow(
                        title = mode.label,
                        subtitle = subtitle,
                        icon = icon,
                        iconTint = tint,
                        isSelected = isSelected,
                        reducedMotion = reducedMotion,
                        onClick = {
                            if (!isSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                ThemePreferenceManager.setThemeMode(context, mode)
                            }
                        }
                    )

                    if (index < modes.lastIndex) {
                        HorizontalDivider(
                            color = cardBorder.copy(alpha = 0.8f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = stringResource(R.string.theme_section_oled).uppercase(),
            fontSize = 12.sp,
            letterSpacing = 0.6.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(start = 6.dp, bottom = 8.dp)
                .semantics { heading() }
        )

        ThemeBlackToggleCard(
            title = stringResource(R.string.setting_material_black_theme),
            subtitle = stringResource(R.string.desc_material_black_theme),
            checked = isBlackThemePref,
            cardBackground = cardBackground,
            cardBorder = cardBorder,
            isDarkSurface = isDarkSurface,
            reducedMotion = reducedMotion,
            onCheckedChange = { checked ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                ThemePreferenceManager.setBlackTheme(context, checked)
                if (checked && !resolvedDark) {
                    ThemePreferenceManager.setThemeMode(context, AppThemeMode.DARK)
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.theme_amoled_note),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 6.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun ThemePreviewCard(
    selectedMode: AppThemeMode,
    resolvedDark: Boolean,
    effectiveBlack: Boolean,
    cardBackground: Color,
    cardBorder: Color,
    isDarkSurface: Boolean,
    reducedMotion: Boolean
) {
    val colorSpec = if (reducedMotion) {
        tween<Color>(durationMillis = 120)
    } else {
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    }

    val previewCanvas by animateColorAsState(
        targetValue = when {
            effectiveBlack -> Color(0xFF000000)
            resolvedDark -> Color(0xFF0F0F12)
            else -> Color(0xFFF2F2F7)
        },
        animationSpec = colorSpec,
        label = "previewCanvas"
    )
    val previewSurface by animateColorAsState(
        targetValue = when {
            effectiveBlack -> Color(0xFF141416)
            resolvedDark -> Color(0xFF1C1C1E)
            else -> Color.White
        },
        animationSpec = colorSpec,
        label = "previewSurface"
    )
    val previewTopBar by animateColorAsState(
        targetValue = when {
            effectiveBlack -> Color.Black
            resolvedDark -> Color(0xFF141416)
            else -> ColorPrimary
        },
        animationSpec = colorSpec,
        label = "previewTopBar"
    )
    val previewText by animateColorAsState(
        targetValue = if (resolvedDark) Color.White else Color(0xFF111827),
        animationSpec = colorSpec,
        label = "previewText"
    )

    val activeLabel = when {
        effectiveBlack -> "${selectedMode.label} • AMOLED Black"
        resolvedDark -> "${selectedMode.label} • Dark"
        else -> "${selectedMode.label} • Light"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBackground,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = if (isDarkSurface) 0.dp else 1.5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(previewCanvas)
                    .border(0.5.dp, cardBorder, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Mini TopBar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(previewTopBar)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "IPTVMine Pro",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = Color.White.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = activeLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // Mini Content Cards
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = previewSurface,
                            border = BorderStroke(0.5.dp, previewText.copy(alpha = 0.08f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ColorPrimary)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.55f)
                                            .height(7.dp)
                                            .clip(CircleShape)
                                            .background(previewText.copy(alpha = 0.8f))
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.35f)
                                            .height(5.dp)
                                            .clip(CircleShape)
                                            .background(previewText.copy(alpha = 0.35f))
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = ColorPrimary.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ColorPrimary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(3) { index ->
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = previewSurface,
                                    border = BorderStroke(0.5.dp, previewText.copy(alpha = 0.08f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.5f)
                                                .height(5.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (index == 0) ColorPrimary
                                                    else previewText.copy(alpha = 0.35f)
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
    }
}

@Composable
private fun ThemeModeOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    isSelected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "themeOptionScale"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.05f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 50 else 150),
        label = "themeOptionHighlight"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = highlightAlpha))
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                        shape = CircleShape
                    )
            )
        }
    }
}

@Composable
private fun ThemeBlackToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    cardBackground: Color,
    cardBorder: Color,
    isDarkSurface: Boolean,
    reducedMotion: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "blackToggleScale"
    )

    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> MaterialTheme.colorScheme.primary
            isDarkSurface -> Color(0xFF39393D)
            else -> Color(0xFFD1D1D6)
        },
        animationSpec = if (reducedMotion) tween(120) else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "blackSwitchTrack"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isPressed && !reducedMotion) 29.dp else 25.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "blackSwitchThumbWidth"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 50.dp - 2.dp - thumbWidth else 2.dp,
        animationSpec = if (reducedMotion) tween(100) else spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "blackSwitchThumbOffset"
    )

    val cardShape = RoundedCornerShape(16.dp)
    Surface(
        shape = cardShape,
        color = cardBackground,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(cardShape)
            .semantics { stateDescription = if (checked) "On" else "Off" }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF5856D6)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.DarkMode,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(29.dp)
                    .clip(CircleShape)
                    .background(trackColor),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .width(thumbWidth)
                        .height(25.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
    }
}

@Composable
private fun rememberThemeReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            AndroidSettings.Global.getFloat(
                context.contentResolver,
                AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}
