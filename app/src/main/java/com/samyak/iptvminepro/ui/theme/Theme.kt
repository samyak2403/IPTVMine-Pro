package com.samyak.iptvminepro.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalIsBlackTheme = staticCompositionLocalOf { false }
val LocalIsDarkTheme = staticCompositionLocalOf { false }

private val MaterialBlackColorScheme = darkColorScheme(
    primary = ColorPrimary,
    onPrimary = Color.Black,
    primaryContainer = ColorPrimaryDark,
    onPrimaryContainer = Color.White,
    secondary = ColorAccent,
    onSecondary = Color.Black,
    tertiary = CoolBlue,
    onTertiary = Color.White,
    background = MaterialPureBlack,
    onBackground = Color.White,
    surface = MaterialPureBlack,
    onSurface = MaterialBlackOnSurface,
    surfaceVariant = MaterialBlackSurfaceVariant,
    onSurfaceVariant = MaterialBlackOnSurfaceVariant,
    outline = MaterialBlackOutline,
    outlineVariant = MaterialBlackDivider
)

private val DarkColorScheme = darkColorScheme(
    primary = ColorPrimary,
    onPrimary = Color.Black,
    primaryContainer = ColorPrimaryDark,
    onPrimaryContainer = Color.White,
    secondary = Secondary,
    onSecondary = Color.Black,
    tertiary = CoolBlue,
    onTertiary = Color.White,
    background = Color(0xFF0F0F12),
    onBackground = Color.White,
    surface = Color(0xFF1C1C1E),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF9CA3AF),
    outline = Color(0xFF3A3A3C),
    outlineVariant = Color(0xFF2C2C2E)
)

private val LightColorScheme = lightColorScheme(
    primary = ColorPrimary,
    onPrimary = Color.White,
    secondary = Secondary,
    onSecondary = Color.Black,
    tertiary = CoolBlue,
    onTertiary = Color.White,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF6B7280),
    outline = Color(0xFFD1D1D6),
    outlineVariant = Color(0xFFE5E5EA)
)

@Composable
fun IPTVMineProTheme(
    themeMode: AppThemeMode = ThemePreferenceManager.getThemeMode(LocalContext.current),
    blackTheme: Boolean = ThemePreferenceManager.isBlackTheme(LocalContext.current),
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val resolvedDark = darkTheme ?: when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val effectiveBlack = blackTheme && resolvedDark

    val colorScheme = when {
        effectiveBlack -> MaterialBlackColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (resolvedDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        resolvedDark -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            when {
                effectiveBlack -> {
                    window.statusBarColor = android.graphics.Color.BLACK
                    window.navigationBarColor = android.graphics.Color.BLACK
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = false
                    }
                }
                resolvedDark -> {
                    window.statusBarColor = Color(0xFF141416).toArgb()
                    window.navigationBarColor = Color(0xFF1C1C1E).toArgb()
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = false
                    }
                }
                else -> {
                    window.statusBarColor = ColorPrimary.toArgb()
                    window.navigationBarColor = android.graphics.Color.WHITE
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = true
                    }
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalIsBlackTheme provides effectiveBlack,
        LocalIsDarkTheme provides resolvedDark
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
