package com.finderapi.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finderapi.app.data.AppSettings
import com.finderapi.app.data.ThemeMode
import com.finderapi.app.ui.FinderApp
import com.finderapi.app.ui.theme.FinderApiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by AppSettings.dynamicColor.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            FinderApiTheme(darkTheme = darkTheme, dynamicColor = dynamicColor) {
                FinderApp()
            }
        }
    }
}
