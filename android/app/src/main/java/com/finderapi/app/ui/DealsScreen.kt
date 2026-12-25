package com.finderapi.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.finderapi.app.data.DealDto
import com.finderapi.app.data.FeedDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(
    state: FeedScreenState,
    viewModel: FeedViewModel,
    watchedKeys: Set<String>,
    onDealClick: (DealDto) -> Unit,
) {
    when {
        state.loading && state.feed == null -> DealsSkeleton()
        state.error != null && state.feed == null -> FeedErrorState(state.error, onRetry = viewModel::refresh)
        else -> PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            DealsList(state, viewModel, watchedKeys, onDealClick)
        }
    }
}

@Composable
private fun DealsList(
    state: FeedScreenState,
    viewModel: FeedViewModel,
    watchedKeys: Set<String>,
    onDealClick: (DealDto) -> Unit,
) {
    val groups = remember(state.deals, state.filters.category, state.filters.query) {
        if (state.filters.category == DealCategory.ALL.id && state.filters.query.isBlank()) {
            state.deals.groupBy { it.categoryGroup() }
                .toList()
                .sortedBy { DealCategory.filters.indexOf(it.first) }
        } else {
            listOf(DealCategory.ALL to state.deals)
        }
    }
    val topDiscount = remember(state.deals) { state.deals.maxOfOrNull { it.discountPct } ?: 0.0 }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "hero") { HeroHeader(state.feed, topDiscount) }
        item(key = "search") {
            SearchField(
                query = state.filters.query,
                onQueryChange = { value -> viewModel.updateFilters { it.copy(query = value) } },
            )
        }
        item(key = "categories") { CategoryRow(state, viewModel) }
        item(key = "filters") { FilterRow(state, viewModel) }
        state.error?.let { message ->
            item(key = "error-banner") { InlineError(message) }
        }
        if (state.deals.isEmpty()) {
            item(key = "empty") {
                EmptyResults(
                    onClearFilters = { viewModel.updateFilters { Filters() } },
                )
            }
        }
        groups.forEach { (category, deals) ->
            if (category != DealCategory.ALL) {
                item(key = "section-${category.id}") {
                    SectionHeader(category, deals.size, Modifier.animateItem())
                }
            }
            items(deals, key = { it.key }) { deal ->
                DealCard(
                    deal = deal,
                    isWatched = deal.key in watchedKeys,
                    onToggleWatch = { viewModel.toggleWatch(deal) },
                    onClick = { onDealClick(deal) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (state.deals.isNotEmpty()) {
            item(key = "footer") { ListFooter(state.deals.size, state.feed) }
        }
    }
}

@Composable
private fun HeroHeader(feed: FeedDto?, topDiscount: Double) {
    val gradient = Brush.linearGradient(
        colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(gradient)
            .padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 26.dp),
    ) {
        Column {
            Text(
                "Fırsatlar",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                feed?.generatedAt?.let { "Güncelleme: ${prettyDateTime(it)}" } ?: "Veriler yükleniyor…",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatPill("${feed?.stats?.dealCount ?: 0}", "fırsat")
                StatPill("${feed?.stats?.verifiedCount ?: 0}", "doğrulanmış")
                if (topDiscount >= 1.0) {
                    StatPill("%${formatPercent(topDiscount)}", "en yüksek")
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        placeholder = { Text("Ürün veya marka ara…") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Aramayı temizle")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(22.dp),
    )
}

@Composable
private fun CategoryRow(state: FeedScreenState, viewModel: FeedViewModel) {
    val total = state.categoryCounts.values.sum()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.availableCategories, key = { it.id }) { category ->
            val count = if (category == DealCategory.ALL) total else state.categoryCounts[category.id] ?: 0
            FilterChip(
                selected = state.filters.category == category.id,
                onClick = { viewModel.updateFilters { it.copy(category = category.id) } },
                label = { Text(if (count > 0) "${category.label} · $count" else category.label) },
                leadingIcon = { Icon(category.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
    }
}

@Composable
private fun FilterRow(state: FeedScreenState, viewModel: FeedViewModel) {
    val filters = state.filters
    val sources = state.feed?.sources.orEmpty()
    var sortMenu by remember { mutableStateOf(false) }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "sort") {
            Box {
                FilterChip(
                    selected = filters.sort != SortOption.RECOMMENDED,
                    onClick = { sortMenu = true },
                    label = { Text(filters.sort.label) },
                    leadingIcon = { Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null) },
                )
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                sortMenu = false
                                viewModel.updateFilters { it.copy(sort = option) }
                            },
                            leadingIcon = {
                                if (option == filters.sort) {
                                    Icon(Icons.Rounded.Check, contentDescription = null)
                                } else {
                                    Spacer(Modifier.size(24.dp))
                                }
                            },
                        )
                    }
                }
            }
        }
        item(key = "verified") {
            FilterChip(
                selected = filters.onlyVerified,
                onClick = { viewModel.updateFilters { it.copy(onlyVerified = !filters.onlyVerified) } },
                label = { Text("Doğrulanmış") },
                leadingIcon = { Icon(Icons.Rounded.Verified, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
        item(key = "discount-20") {
            FilterChip(
                selected = filters.minDiscount >= 20.0 && filters.minDiscount < 40.0,
                onClick = {
                    viewModel.updateFilters {
                        it.copy(minDiscount = if (it.minDiscount == 20.0) 0.0 else 20.0)
                    }
                },
                label = { Text("%20+ indirim") },
            )
        }
        item(key = "discount-40") {
            FilterChip(
                selected = filters.minDiscount >= 40.0,
                onClick = {
                    viewModel.updateFilters {
                        it.copy(minDiscount = if (it.minDiscount == 40.0) 0.0 else 40.0)
                    }
                },
                label = { Text("%40+ indirim") },
            )
        }
        item(key = "source-all") {
            FilterChip(
                selected = filters.source == "all",
                onClick = { viewModel.updateFilters { it.copy(source = "all") } },
                label = { Text("Tüm siteler") },
            )
        }
        items(sources, key = { "source-$it" }) { source ->
            FilterChip(
                selected = filters.source == source,
                onClick = { viewModel.updateFilters { it.copy(source = source) } },
                label = { Text(sourceLabel(source)) },
            )
        }
    }
}

@Composable
private fun InlineError(message: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Güncellenemedi: $message",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun EmptyResults(onClearFilters: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.FilterAltOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text("Bu filtrelerle fırsat bulunamadı", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Arama terimini değiştir ya da filtreleri sıfırla.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onClearFilters) { Text("Filtreleri temizle") }
    }
}

@Composable
private fun ListFooter(dealCount: Int, feed: FeedDto?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "$dealCount fırsat listelendi · ${feed?.sources?.joinToString(" · ") { sourceLabel(it) }.orEmpty()}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FeedErrorState(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(52.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text("Feed yüklenemedi", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "İnternet bağlantını kontrol edip yeniden dene.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Tekrar dene") }
        }
    }
}
