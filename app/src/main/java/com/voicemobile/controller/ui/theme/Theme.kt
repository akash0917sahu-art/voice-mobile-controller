package com.voicemobile.controller.ui.theme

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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.voicemobile.controller.data.AppThemeMode

@Immutable
data class JarvisExtendedColors(
    val isDark: Boolean,
    val backgroundTop: Color,
    val backgroundMid: Color,
    val backgroundBottom: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorder: Color,
    val cyanGlow: Color,
    val electricAccent: Color,
    val indigoAccent: Color,
    val hudGridLine: Color,
    val navBarBg: Color
) {
    val backgroundBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(backgroundTop, backgroundMid, backgroundBottom)
        )
}

private val DarkJarvisExtended = JarvisExtendedColors(
    isDark = true,
    backgroundTop = JarvisVoidBlack,
    backgroundMid = JarvisDeepNavy,
    backgroundBottom = Color(0xFF060B18),
    glassSurface = Color(0xB80E172E),
    glassSurfaceElevated = Color(0xCC152242),
    glassBorder = Color(0x5238BDF8),
    cyanGlow = JarvisNeonCyan,
    electricAccent = JarvisSkyCyan,
    indigoAccent = JarvisIndigo,
    hudGridLine = Color(0x1438BDF8),
    navBarBg = Color(0xEB070D1D)
)

private val LightJarvisExtended = JarvisExtendedColors(
    isDark = false,
    backgroundTop = Color(0xFFF3F8FF),
    backgroundMid = Color(0xFFE6F0FF),
    backgroundBottom = Color(0xFFDCEAFF),
    glassSurface = Color(0xE0FFFFFF),
    glassSurfaceElevated = Color(0xF2F8FBFF),
    glassBorder = Color(0x550284C7),
    cyanGlow = JarvisCobalt,
    electricAccent = JarvisElectricBlue,
    indigoAccent = JarvisIndigo,
    hudGridLine = Color(0x120284C7),
    navBarBg = Color(0xF0FFFFFF)
)

val LocalJarvisColors = staticCompositionLocalOf { DarkJarvisExtended }

object JarvisTheme {
    val colors: JarvisExtendedColors
        @Composable
        get() = LocalJarvisColors.current
}

private val DarkColors = darkColorScheme(
    primary = JarvisSkyCyan,
    onPrimary = Color(0xFF031426),
    primaryContainer = Color(0xFF102A4C),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = JarvisNeonCyan,
    onSecondary = Color(0xFF021A24),
    secondaryContainer = Color(0xFF0B2C42),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = JarvisVioletGlow,
    onTertiary = Color(0xFF0B102E),
    background = JarvisVoidBlack,
    onBackground = JarvisTextPrimary,
    surface = JarvisDeepNavy,
    onSurface = JarvisTextPrimary,
    surfaceVariant = JarvisNavyElevated,
    onSurfaceVariant = JarvisTextSecondary,
    outline = Color(0x5238BDF8),
    error = StatusRed,
    onError = Color.White
)

private val LightColors = lightColorScheme(
    primary = JarvisCobalt,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EAFF),
    onPrimaryContainer = Color(0xFF001D36),
    secondary = JarvisElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF082F49),
    tertiary = JarvisIndigo,
    onTertiary = Color.White,
    background = JarvisIceBg,
    onBackground = JarvisTextDark,
    surface = Color.White,
    onSurface = JarvisTextDark,
    surfaceVariant = JarvisIceSurface,
    onSurfaceVariant = JarvisTextMutedLight,
    outline = Color(0x660284C7),
    error = StatusRed,
    onError = Color.White
)

@Composable
fun VoiceMobileControllerTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK_SCI_FI,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.DARK_SCI_FI -> true
        AppThemeMode.LIGHT_HOLO -> false
        AppThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> DarkColors
        else -> LightColors
    }

    val extendedColors = if (useDark) DarkJarvisExtended else LightJarvisExtended

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = extendedColors.backgroundTop.toArgb()
                window.navigationBarColor = extendedColors.navBarBg.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalJarvisColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
