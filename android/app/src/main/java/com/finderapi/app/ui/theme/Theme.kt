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
    primary = Color(0xFFEA580C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC8),
    onPrimaryContainer = Color(0xFF3A1400),
    secondary = Color(0xFF85573F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBC8),
    onSecondaryContainer = Color(0xFF341206),
    tertiary = Color(0xFFB26A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE3B0),
    onTertiaryContainer = Color(0xFF3B2400),
    background = Color(0xFFFFFBF8),
    onBackground = Color(0xFF1F130C),
    surface = Color(0xFFFFFBF8),
    onSurface = Color(0xFF1F130C),
    surfaceVariant = Color(0xFFF5DDD0),
    onSurfaceVariant = Color(0xFF55433A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF4ED),
    surfaceContainer = Color(0xFFFCEEE5),
    surfaceContainerHigh = Color(0xFFF7E6DC),
    surfaceContainerHighest = Color(0xFFF1DFD4),
    outline = Color(0xFF8A7A70),
    outlineVariant = Color(0xFFDCC5B9),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB68A),
    onPrimary = Color(0xFF532200),
    primaryContainer = Color(0xFF7A3400),
    onPrimaryContainer = Color(0xFFFFDBC8),
    secondary = Color(0xFFE8BDA4),
    onSecondary = Color(0xFF442A18),
    secondaryContainer = Color(0xFF5D3F2C),
    onSecondaryContainer = Color(0xFFFFDBC8),
    tertiary = Color(0xFFFFC86B),
    onTertiary = Color(0xFF432C00),
    tertiaryContainer = Color(0xFF5E4200),
    onTertiaryContainer = Color(0xFFFFDEA6),
    background = Color(0xFF1A120D),
    onBackground = Color(0xFFF5DED2),
    surface = Color(0xFF1A120D),
    onSurface = Color(0xFFF5DED2),
    surfaceVariant = Color(0xFF55433A),
    onSurfaceVariant = Color(0xFFDCC5B9),
    surfaceContainerLowest = Color(0xFF140D09),
    surfaceContainerLow = Color(0xFF221813),
    surfaceContainer = Color(0xFF271C16),
    surfaceContainerHigh = Color(0xFF32251E),
    surfaceContainerHighest = Color(0xFF3E2F27),
    outline = Color(0xFFA39086),
    outlineVariant = Color(0xFF55433A),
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
