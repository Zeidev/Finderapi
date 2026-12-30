package com.finderapi.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.finderapi.app.data.DealDto

private const val PAGE_SIZE = 12

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(
    state: FeedScreenState,
    watchedKeys: Set<String>,
    onRefresh: () -> Unit,
    onFiltersChange: (Filters) -> Unit,
    onToggleWatch: (DealDto) -> Unit,
    onDealClick: (DealDto) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Fırsatlar",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "${state.feed?.stats?.dealCount ?: 0} fırsat · " +
                                "${state.feed?.stats?.verifiedCount ?: 0} doğrulanmış",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) onFiltersChange(state.filters.copy(query = ""))
                        },
                    ) {
                        Icon(
                            if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchOpen) "Aramayı kapat" else "Ara",
                        )
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { inner ->
        when {
            state.loading && state.feed == null -> Column(
                Modifier.fillMaxSize().padding(inner),
            ) {
                DealsSkeleton()
            }
            state.error != null && state.feed == null -> Box(
                Modifier.fillMaxSize().padding(inner),
                contentAlignment = Alignment.Center,
            ) {
                FeedErrorState(state.error, onRetry = onRefresh)
            }
            else -> Column(Modifier.fillMaxSize().padding(inner).imePadding()) {
                AnimatedVisibility(
                    visible = searchOpen,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    SearchField(
                        query = state.filters.query,
                        onQueryChange = { value -> onFiltersChange(state.filters.copy(query = value)) },
                    )
                }
                FilterBar(
                    state = state,
                    onCategoryChange = { id -> onFiltersChange(state.filters.copy(category = id)) },
                    onOpenFilters = { showFilters = true },
                    onClearFilters = {
                        onFiltersChange(
                            state.filters.copy(
                                source = "all",
                                onlyVerified = false,
                                minDiscount = 0.0,
                                sort = SortOption.RECOMMENDED,
                            ),
                        )
                    },
                )
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    DealsList(
                        state = state,
                        watchedKeys = watchedKeys,
                        onToggleWatch = onToggleWatch,
                        onDealClick = onDealClick,
                        onClearFilters = {
                            onFiltersChange(Filters(category = state.filters.category))
                        },
                    )
                }
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            state = state,
            onFiltersChange = onFiltersChange,
            onDismiss = { showFilters = false },
        )
    }
}

@Composable
private fun DealsList(
    state: FeedScreenState,
    watchedKeys: Set<String>,
    onToggleWatch: (DealDto) -> Unit,
    onDealClick: (DealDto) -> Unit,
    onClearFilters: () -> Unit,
) {
    var page by rememberSaveable(state.filters) { mutableIntStateOf(1) }
    val visibleDeals = state.deals.take(page * PAGE_SIZE)
    val featured = remember(state.deals) {
        state.deals.sortedByDescending { it.discountPct }.take(4)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (featured.isNotEmpty() && state.filters.query.isBlank()) {
            item(key = "featured-title") { FeaturedTitle() }
            item(key = "featured-row") {
                FeaturedRow(featured, onDealClick = onDealClick)
            }
        }
        state.error?.let { message ->
            item(key = "error-banner") { InlineError(message) }
        }
        if (state.deals.isEmpty()) {
            item(key = "empty") { EmptyResults(onClearFilters = onClearFilters) }
        }
        items(visibleDeals, key = { it.key }) { deal ->
            DealCard(
                deal = deal,
                isWatched = deal.key in watchedKeys,
                onToggleWatch = { onToggleWatch(deal) },
                onClick = { onDealClick(deal) },
                modifier = Modifier.animateItem(),
            )
        }
        if (visibleDeals.size < state.deals.size) {
            item(key = "load-more") {
                LoadMoreFooter(
                    shown = visibleDeals.size,
                    total = state.deals.size,
                    onMore = { page += 1 },
                )
            }
        }
    }
}

@Composable
private fun FeaturedTitle() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.LocalFireDepartment,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Öne Çıkanlar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Text(
            "en yüksek indirim",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FeaturedRow(deals: List<DealDto>, onDealClick: (DealDto) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(deals, key = { "featured-${it.key}" }) { deal ->
            FeaturedCard(deal = deal, onClick = { onDealClick(deal) })
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .focusRequester(focusRequester),
        placeholder = { Text("Ürün veya marka ara…") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Aramayı temizle")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
    )
}

@Composable
private fun FilterBar(
    state: FeedScreenState,
    onCategoryChange: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onClearFilters: () -> Unit,
) {
    val activeFilters = activeFilterCount(state.filters)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CategoryDropdown(state = state, onCategoryChange = onCategoryChange)
        AssistChip(
            onClick = onOpenFilters,
            label = { Text("Filtreler") },
            leadingIcon = {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            trailingIcon = {
                if (activeFilters > 0) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$activeFilters",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = if (activeFilters > 0) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                },
                labelColor = if (activeFilters > 0) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            ),
        )
        if (activeFilters > 0) {
            TextButton(onClick = onClearFilters, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Temizle")
            }
        }
    }
}

@Composable
private fun CategoryDropdown(state: FeedScreenState, onCategoryChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = state.availableCategories.firstOrNull { it.id == state.filters.category } ?: DealCategory.ALL

    Box {
        AssistChip(
            onClick = { expanded = true },
            label = { Text(current.label) },
            leadingIcon = { Icon(current.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = { Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.availableCategories.forEach { category ->
                val count = if (category == DealCategory.ALL) {
                    state.categoryCounts.values.sum()
                } else {
                    state.categoryCounts[category.id] ?: 0
                }
                DropdownMenuItem(
                    text = { Text(category.label) },
                    leadingIcon = { Icon(category.icon, contentDescription = null) },
                    trailingIcon = {
                        when {
                            category.id == state.filters.category -> Icon(Icons.Rounded.Check, contentDescription = null)
                            count > 0 -> Text(
                                "$count",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onCategoryChange(category.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun LoadMoreFooter(shown: Int, total: Int, onMore: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "$shown / $total gösteriliyor",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FilledTonalButton(onClick = onMore) { Text("Daha fazla göster") }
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
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.FilterAltOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("Bu filtrelerle fırsat bulunamadı", style = MaterialTheme.typography.titleMedium)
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
private fun FeedErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    state: FeedScreenState,
    onFiltersChange: (Filters) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val filters = state.filters

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filtreler", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        onFiltersChange(
                            filters.copy(
                                source = "all",
                                onlyVerified = false,
                                minDiscount = 0.0,
                                sort = SortOption.RECOMMENDED,
                            ),
                        )
                    },
                ) {
                    Text("Sıfırla")
                }
            }

            SheetSection("Sıralama")
            ChipRow {
                SortOption.entries.forEach { option ->
                    FilterChip(
                        selected = filters.sort == option,
                        onClick = { onFiltersChange(filters.copy(sort = option)) },
                        label = { Text(option.label) },
                    )
                }
            }

            SheetSection("Minimum indirim")
            ChipRow {
                listOf(0.0, 10.0, 20.0, 30.0, 40.0).forEach { threshold ->
                    FilterChip(
                        selected = filters.minDiscount == threshold,
                        onClick = { onFiltersChange(filters.copy(minDiscount = threshold)) },
                        label = { Text(if (threshold == 0.0) "Tümü" else "%${threshold.toInt()}+") },
                    )
                }
            }

            SheetSection("Kaynak")
            ChipRow {
                FilterChip(
                    selected = filters.source == "all",
                    onClick = { onFiltersChange(filters.copy(source = "all")) },
                    label = { Text("Tümü") },
                )
                state.feed?.sources.orEmpty().forEach { source ->
                    FilterChip(
                        selected = filters.source == source,
                        onClick = { onFiltersChange(filters.copy(source = source)) },
                        label = { Text(sourceLabel(source)) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Sadece doğrulanmış indirimler", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Pazar yerinin kendi indirim etiketi olan ürünler",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = filters.onlyVerified,
                    onCheckedChange = { checked -> onFiltersChange(filters.copy(onlyVerified = checked)) },
                )
            }

            Spacer(Modifier.height(18.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Tamam")
            }
        }
    }
}

@Composable
private fun SheetSection(title: String) {
    Spacer(Modifier.height(14.dp))
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        content()
    }
}

private fun activeFilterCount(filters: Filters): Int {
    var count = 0
    if (filters.source != "all") count++
    if (filters.onlyVerified) count++
    if (filters.minDiscount > 0.0) count++
    if (filters.sort != SortOption.RECOMMENDED) count++
    return count
}
