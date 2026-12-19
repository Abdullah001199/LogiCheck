package com.abdullahaziz.logicheck.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.abdullahaziz.logicheck.data.ThemeMode

data class LogiCheckColors(
    val border: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val elevated: Color
)

val LocalLogiCheckColors = staticCompositionLocalOf {
    LogiCheckColors(
        border = DarkBorder,
        success = AccentGreen,
        successContainer = Color(0xFF102A1E),
        warning = AccentAmber,
        warningContainer = Color(0xFF2D210B),
        danger = AccentRed,
        elevated = DarkSurfaceElevated
    )
}

private val DarkScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF062030),
    primaryContainer = Color(0xFF0C344D),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = AccentGreen,
    onSecondary = Color(0xFF052E16),
    background = DarkBg,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    error = AccentRed,
    onError = Color.White
)

private val LightScheme = lightColorScheme(
    primary = AccentCyanDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = AccentGreenDark,
    onSecondary = Color.White,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    error = AccentRed,
    onError = Color.White
)

@Composable
fun LogiCheckTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDark) DarkScheme else LightScheme
    val extras = if (useDark) {
        LogiCheckColors(
            border = DarkBorder,
            success = AccentGreen,
            successContainer = Color(0xFF0E291C),
            warning = AccentAmber,
            warningContainer = Color(0xFF2B1F0A),
            danger = AccentRed,
            elevated = DarkSurfaceElevated
        )
    } else {
        LogiCheckColors(
            border = LightBorder,
            success = AccentGreenDark,
            successContainer = Color(0xFFDCFCE7),
            warning = AccentAmberDark,
            warningContainer = Color(0xFFFEF3C7),
            danger = AccentRed,
            elevated = LightSurfaceElevated
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = colorScheme.background.toArgb()
                window.navigationBarColor = colorScheme.surface.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalLogiCheckColors provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LogiCheckTypography,
            content = content
        )
    }
}
