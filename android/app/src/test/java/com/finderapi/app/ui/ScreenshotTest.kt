package com.finderapi.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.finderapi.app.data.ThemeMode
import com.finderapi.app.ui.theme.FinderApiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi", application = android.app.Application::class)
class ScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent {
            FinderApiTheme(darkTheme = dark) {
                Surface(modifier = Modifier.fillMaxSize()) { content() }
            }
        }
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("user.dir"), "screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun dealsLight() = shot("deals-light", dark = false) {
        DealsScreen(
            state = sampleFeedState(),
            watchedKeys = setOf("trendyol:1"),
            onRefresh = {},
            onFiltersChange = {},
            onToggleWatch = {},
            onDealClick = {},
        )
    }

    @Test
    fun dealsDark() = shot("deals-dark", dark = true) {
        DealsScreen(
            state = sampleFeedState(),
            watchedKeys = emptySet(),
            onRefresh = {},
            onFiltersChange = {},
            onToggleWatch = {},
            onDealClick = {},
        )
    }

    @Test
    fun watchlistLight() = shot("watchlist-light", dark = false) {
        WatchlistScreen(watched = sampleWatched(), onRemove = {}, onOpenUrl = {})
    }

    @Test
    fun settingsLight() = shot("settings-light", dark = false) {
        SettingsScreen(
            state = sampleFeedState(),
            themeMode = ThemeMode.SYSTEM,
            dynamicColor = false,
            notifications = true,
            lastSyncAt = 0L,
            onThemeChange = {},
            onDynamicColorChange = {},
            onNotificationsChange = {},
            onSyncNow = {},
        )
    }
}
