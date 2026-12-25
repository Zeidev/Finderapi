package com.finderapi.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.finderapi.app.data.ThemeMode
import com.finderapi.app.ui.theme.FinderApiTheme

@Composable
private fun PreviewFrame(dark: Boolean, content: @Composable () -> Unit) {
    FinderApiTheme(darkTheme = dark) {
        Surface(modifier = Modifier.fillMaxSize()) { content() }
    }
}

@Preview(name = "Fırsatlar • Açık", showBackground = true, widthDp = 390, heightDp = 860)
@Composable
private fun DealsLightPreview() {
    PreviewFrame(dark = false) {
        DealsScreen(
            state = sampleFeedState(),
            watchedKeys = setOf("trendyol:1"),
            onRefresh = {},
            onFiltersChange = {},
            onToggleWatch = {},
            onDealClick = {},
        )
    }
}

@Preview(
    name = "Fırsatlar • Koyu",
    showBackground = true,
    widthDp = 390,
    heightDp = 860,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DealsDarkPreview() {
    PreviewFrame(dark = true) {
        DealsScreen(
            state = sampleFeedState(),
            watchedKeys = emptySet(),
            onRefresh = {},
            onFiltersChange = {},
            onToggleWatch = {},
            onDealClick = {},
        )
    }
}

@Preview(name = "Fırsatlar • Boş", showBackground = true, widthDp = 390, heightDp = 640)
@Composable
private fun DealsEmptyPreview() {
    PreviewFrame(dark = false) {
        DealsScreen(
            state = sampleFeedState().copy(deals = emptyList()),
            watchedKeys = emptySet(),
            onRefresh = {},
            onFiltersChange = {},
            onToggleWatch = {},
            onDealClick = {},
        )
    }
}

@Preview(name = "Takip • Açık", showBackground = true, widthDp = 390, heightDp = 700)
@Composable
private fun WatchlistPreview() {
    PreviewFrame(dark = false) {
        WatchlistScreen(watched = sampleWatched(), onRemove = {}, onOpenUrl = {})
    }
}

@Preview(
    name = "Takip • Koyu Boş",
    showBackground = true,
    widthDp = 390,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun WatchlistEmptyPreview() {
    PreviewFrame(dark = true) {
        WatchlistScreen(watched = emptyList(), onRemove = {}, onOpenUrl = {})
    }
}

@Preview(name = "Ayarlar • Açık", showBackground = true, widthDp = 390, heightDp = 1000)
@Composable
private fun SettingsLightPreview() {
    PreviewFrame(dark = false) {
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

@Preview(
    name = "Ayarlar • Koyu",
    showBackground = true,
    widthDp = 390,
    heightDp = 1000,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SettingsDarkPreview() {
    PreviewFrame(dark = true) {
        SettingsScreen(
            state = sampleFeedState(),
            themeMode = ThemeMode.DARK,
            dynamicColor = true,
            notifications = false,
            lastSyncAt = 0L,
            onThemeChange = {},
            onDynamicColorChange = {},
            onNotificationsChange = {},
            onSyncNow = {},
        )
    }
}
