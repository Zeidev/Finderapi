package com.finderapi.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFFE8590C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE2D0),
    onPrimaryContainer = Color(0xFF4A1A00),
    secondary = Color(0xFF6E5D53),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0E4DB),
    onSecondaryContainer = Color(0xFF291A12),
    tertiary = Color(0xFF2E7D5B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDEFE0),
    onTertiaryContainer = Color(0xFF04291A),
    background = Color(0xFFF6F5F4),
    onBackground = Color(0xFF1B1410),
    surface = Color(0xFFF6F5F4),
    onSurface = Color(0xFF1B1410),
    surfaceVariant = Color(0xFFEDE6E1),
    onSurfaceVariant = Color(0xFF5B4A42),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEFEDEB),
    surfaceContainerHigh = Color(0xFFE7E4E1),
    surfaceContainerHighest = Color(0xFFDFDBD7),
    outline = Color(0xFF8C7B71),
    outlineVariant = Color(0xFFDDD3CC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB68A),
    onPrimary = Color(0xFF4F2000),
    primaryContainer = Color(0xFF7A3400),
    onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFFD9C2B6),
    onSecondary = Color(0xFF3D2C24),
    secondaryContainer = Color(0xFF55423A),
    onSecondaryContainer = Color(0xFFF6E0D5),
    tertiary = Color(0xFF7FD8A8),
    onTertiary = Color(0xFF04301F),
    tertiaryContainer = Color(0xFF1E4B39),
    onTertiaryContainer = Color(0xFFB8F0D6),
    background = Color(0xFF121110),
    onBackground = Color(0xFFF2E9E4),
    surface = Color(0xFF121110),
    onSurface = Color(0xFFF2E9E4),
    surfaceVariant = Color(0xFF2A2725),
    onSurfaceVariant = Color(0xFFD3C4BC),
    surfaceContainerLowest = Color(0xFF0D0C0B),
    surfaceContainerLow = Color(0xFF1C1A18),
    surfaceContainer = Color(0xFF211F1D),
    surfaceContainerHigh = Color(0xFF2A2725),
    surfaceContainerHighest = Color(0xFF35312E),
    outline = Color(0xFF9E8E85),
    outlineVariant = Color(0xFF4A4340),
)

@Composable
fun FinderApiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
