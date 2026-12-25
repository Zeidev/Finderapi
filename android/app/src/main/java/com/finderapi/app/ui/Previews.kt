package com.finderapi.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.finderapi.app.data.DealAnalysisDto
import com.finderapi.app.data.DealDto
import com.finderapi.app.data.FeedDto
import com.finderapi.app.data.FeedStatsDto
import com.finderapi.app.data.HistoryPointDto
import com.finderapi.app.data.SourceStatsDto
import com.finderapi.app.data.ThemeMode
import com.finderapi.app.data.local.WatchedDealEntity
import com.finderapi.app.ui.theme.FinderApiTheme

private fun previewDeals(): List<DealDto> = listOf(
    DealDto(
        source = "trendyol",
        id = "1",
        name = "Kablosuz Kulaklık Pro Aktif Gürültü Engelleme",
        brand = "SoundCore",
        category = "Kulaklık",
        url = "https://example.com/1",
        price = 1299.0,
        oldPrice = 2499.0,
        discountPct = 48.0,
        verified = true,
        rating = 4.6,
        ratingCount = 120,
        lowestPrice = 1249.0,
        previousPrice = 1499.0,
        history = listOf(
            HistoryPointDto(at = "2026-12-20T10:00:00", price = 1699.0),
            HistoryPointDto(at = "2026-12-23T10:00:00", price = 1499.0),
            HistoryPointDto(at = "2026-12-25T10:00:00", price = 1299.0),
        ),
        analysis = DealAnalysisDto(allTimeLow = 1249.0, avgPrice = 1599.0, discountCount = 3),
    ),
    DealDto(
        source = "hepsiburada",
        id = "2",
        name = "Robot Süpürge 13.000 Pa Islak Kuru",
        brand = "Roborock",
        category = "Robot Süpürge",
        url = "https://example.com/2",
        price = 8999.0,
        oldPrice = 13999.0,
        discountPct = 36.0,
        verified = false,
        rating = 4.4,
        lowestPrice = 8999.0,
        stale = true,
    ),
    DealDto(
        source = "trendyolmilla",
        id = "3",
        name = "Oversize Kapüşonlu Sweatshirt",
        brand = "Trendyolmilla",
        category = "Sweatshirt",
        url = "https://example.com/3",
        price = 349.0,
        oldPrice = 749.0,
        discountPct = 53.0,
        verified = true,
        rating = 4.2,
    ),
    DealDto(
        source = "trendyol",
        id = "4",
        name = "Erkek Deri Görünümlü Bot",
        brand = "Lumberjack",
        category = "Bot",
        url = "https://example.com/4",
        price = 899.0,
        oldPrice = 1599.0,
        discountPct = 44.0,
        verified = false,
    ),
)

private fun previewState(): FeedScreenState {
    val deals = previewDeals()
    val counts = deals.groupingBy { it.categoryGroup().id }.eachCount()
    return FeedScreenState(
        loading = false,
        refreshing = false,
        feed = FeedDto(
            schemaVersion = 3,
            generatedAt = "2026-12-25T13:07:53+00:00",
            sources = listOf("trendyol", "hepsiburada", "trendyolmilla"),
            stats = FeedStatsDto(
                dealCount = 99,
                verifiedCount = 58,
                bySource = mapOf(
                    "trendyol" to SourceStatsDto(dealCount = 71, verifiedCount = 58),
                    "hepsiburada" to SourceStatsDto(dealCount = 27, verifiedCount = 0),
                    "trendyolmilla" to SourceStatsDto(dealCount = 1, verifiedCount = 1),
                ),
            ),
            deals = deals,
        ),
        deals = deals,
        categoryCounts = counts,
        availableCategories = listOf(DealCategory.ALL) +
            DealCategory.filters.filter { it.id != DealCategory.ALL.id && counts.containsKey(it.id) },
        filters = Filters(),
    )
}

private fun previewWatched(): List<WatchedDealEntity> = listOf(
    WatchedDealEntity(
        key = "trendyol:1",
        source = "trendyol",
        dealId = "1",
        name = "Kablosuz Kulaklık Pro Aktif Gürültü Engelleme",
        brand = "SoundCore",
        url = "https://example.com/1",
        image = null,
        watchedPrice = 1499.0,
        lastPrice = 1299.0,
        lowestPrice = 1249.0,
        lastCheckedAt = 0L,
    ),
    WatchedDealEntity(
        key = "hepsiburada:2",
        source = "hepsiburada",
        dealId = "2",
        name = "Robot Süpürge 13.000 Pa Islak Kuru",
        brand = "Roborock",
        url = "https://example.com/2",
        image = null,
        watchedPrice = 8999.0,
        lastPrice = 8999.0,
        lowestPrice = 8999.0,
        lastCheckedAt = 0L,
    ),
)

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
            state = previewState(),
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
            state = previewState(),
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
            state = previewState().copy(deals = emptyList()),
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
        WatchlistScreen(watched = previewWatched(), onRemove = {}, onOpenUrl = {})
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
            state = previewState(),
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
            state = previewState(),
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
