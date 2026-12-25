package com.finderapi.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.finderapi.app.BuildConfig
import com.finderapi.app.data.DealDto
import com.finderapi.app.data.FeedDto
import com.finderapi.app.data.HistoryPointDto
import com.finderapi.app.data.local.WatchedDealEntity
import java.text.NumberFormat
import java.util.Locale

@Composable
fun FinderApp(viewModel: FeedViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val watched by viewModel.watched.collectAsStateWithLifecycle()
    val watchedKeys = remember(watched) { watched.map { it.key }.toSet() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedDeal by remember { mutableStateOf<DealDto?>(null) }
    val context = LocalContext.current

    RequestNotificationPermissionOnce()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.LocalOffer, contentDescription = null) },
                    label = { Text("Fırsatlar") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.Bookmark, contentDescription = null) },
                    label = { Text("Takip") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    label = { Text("Ayarlar") },
                )
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (tab) {
                0 -> DealsScreen(
                    state = state,
                    viewModel = viewModel,
                    watchedKeys = watchedKeys,
                    onDealClick = { selectedDeal = it },
                )
                1 -> WatchlistScreen(
                    watched = watched,
                    onRemove = viewModel::removeWatch,
                    onOpenUrl = { url ->
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    },
                )
                else -> SettingsScreen(state)
            }
        }
    }

    selectedDeal?.let { deal ->
        DealDetailSheet(
            deal = deal,
            isWatched = deal.key in watchedKeys,
            onToggleWatch = { viewModel.toggleWatch(deal) },
            onDismiss = { selectedDeal = null },
        )
    }
}

@Composable
private fun RequestNotificationPermissionOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!asked && !granted) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun DealsScreen(
    state: FeedScreenState,
    viewModel: FeedViewModel,
    watchedKeys: Set<String>,
    onDealClick: (DealDto) -> Unit,
) {
    when {
        state.loading && state.feed == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        state.error != null && state.feed == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text("Feed yüklenemedi", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = viewModel::refresh) { Text("Tekrar dene") }
            }
        }
        else -> DealsContent(state, viewModel, watchedKeys, onDealClick)
    }
}

@Composable
private fun DealsContent(
    state: FeedScreenState,
    viewModel: FeedViewModel,
    watchedKeys: Set<String>,
    onDealClick: (DealDto) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { HeroHeader(state.feed, onRefresh = viewModel::refresh, isRefreshing = state.loading) }
        item {
            OutlinedTextField(
                value = state.filters.query,
                onValueChange = { value -> viewModel.updateFilters { it.copy(query = value) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Ürün veya marka ara…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
            )
        }
        item { SourceChips(state, viewModel) }
        item { QuickFilters(state, viewModel) }
        if (state.deals.isEmpty() && !state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Bu filtrelerle fırsat bulunamadı", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(state.deals, key = { "${it.source}:${it.id}" }) { deal ->
            DealCard(
                deal = deal,
                isWatched = deal.key in watchedKeys,
                onToggleWatch = { viewModel.toggleWatch(deal) },
                onClick = { onDealClick(deal) },
            )
        }
        if (state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun HeroHeader(feed: FeedDto?, onRefresh: () -> Unit, isRefreshing: Boolean) {
    val gradient = Brush.linearGradient(
        colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(gradient)
            .padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 24.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Fırsatlar",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    feed?.generatedAt?.let {
                        Text(
                            "Güncelleme: ${prettyDate(it)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
                IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Yenile", tint = Color.White)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatPill("${feed?.stats?.dealCount ?: 0}", "fırsat")
                StatPill("${feed?.stats?.verifiedCount ?: 0}", "doğrulanmış")
            }
        }
    }
}

@Composable
private fun StatPill(value: String, label: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.9f))
    }
}

@Composable
private fun SourceChips(state: FeedScreenState, viewModel: FeedViewModel) {
    val sources = state.feed?.sources ?: emptyList()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = state.filters.source == "all",
                onClick = { viewModel.updateFilters { it.copy(source = "all") } },
                label = { Text("Tümü") },
            )
        }
        items(sources) { source ->
            FilterChip(
                selected = state.filters.source == source,
                onClick = { viewModel.updateFilters { it.copy(source = source) } },
                label = { Text(sourceLabel(source)) },
            )
        }
    }
}

@Composable
private fun QuickFilters(state: FeedScreenState, viewModel: FeedViewModel) {
    val filters = state.filters
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = filters.onlyVerified,
                onClick = { viewModel.updateFilters { it.copy(onlyVerified = !filters.onlyVerified) } },
                label = { Text("Doğrulanmış") },
                leadingIcon = { Icon(Icons.Rounded.Verified, contentDescription = null, Modifier.size(18.dp)) },
            )
        }
        item {
            FilterChip(
                selected = filters.minDiscount >= 20.0,
                onClick = {
                    viewModel.updateFilters {
                        it.copy(minDiscount = if (filters.minDiscount >= 20.0) 0.0 else 20.0)
                    }
                },
                label = { Text("%20+ indirim") },
            )
        }
        item {
            FilterChip(
                selected = filters.minDiscount >= 40.0,
                onClick = {
                    viewModel.updateFilters {
                        it.copy(minDiscount = if (filters.minDiscount >= 40.0) 0.0 else 40.0)
                    }
                },
                label = { Text("%40+ indirim") },
            )
        }
    }
}

@Composable
private fun DealCard(
    deal: DealDto,
    isWatched: Boolean,
    onToggleWatch: () -> Unit,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (deal.images.isNotEmpty()) {
                    AsyncImage(
                        model = deal.images.first(),
                        contentDescription = deal.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        if (deal.brand.isNotBlank()) {
                            Text(
                                deal.brand.uppercase(Locale("tr", "TR")),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            deal.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onToggleWatch, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (isWatched) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isWatched) "Takipten çıkar" else "Takip et",
                            tint = if (isWatched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatPrice(deal.price),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    deal.oldPrice?.let { old ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            formatPrice(old),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TagChip(
                        text = "%${formatPercent(deal.discountPct)}",
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                    )
                    if (deal.verified) {
                        TagChip(
                            text = "Doğrulanmış",
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    if (deal.rating != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                formatPercent(deal.rating),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TagChip(text: String, container: Color, content: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = content, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DealDetailSheet(
    deal: DealDto,
    isWatched: Boolean,
    onToggleWatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            if (deal.images.isNotEmpty()) {
                AsyncImage(
                    model = deal.images.first(),
                    contentDescription = deal.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.height(16.dp))
            }
            if (deal.brand.isNotBlank()) {
                Text(
                    deal.brand.uppercase(Locale("tr", "TR")),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(deal.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatPrice(deal.price),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                deal.oldPrice?.let { old ->
                    Spacer(Modifier.width(10.dp))
                    Text(
                        formatPrice(old),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = TextDecoration.LineThrough,
                    )
                }
                Spacer(Modifier.width(10.dp))
                TagChip(
                    text = "%${formatPercent(deal.discountPct)} indirim",
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                )
            }
            if (deal.trustSignals.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    deal.trustSignals.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (deal.history.size >= 2) {
                Spacer(Modifier.height(14.dp))
                Text("Fiyat geçmişi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                PriceHistoryChart(deal.history)
                deal.analysis?.let { analysis ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        buildString {
                            analysis.allTimeLow?.let { append("En düşük: ${formatPrice(it)}  ") }
                            analysis.avgPrice?.let { append("Ortalama: ${formatPrice(it)}") }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (deal.description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))
                Text(
                    deal.description.take(800),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deal.url))) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Ürüne git")
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                OutlinedButton(onClick = onToggleWatch) {
                    Icon(
                        imageVector = if (isWatched) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isWatched) "Takibi bırak" else "Takip et")
                }
            }
        }
    }
}

@Composable
private fun PriceHistoryChart(points: List<HistoryPointDto>, modifier: Modifier = Modifier) {
    val prices = points.map { it.price }
    val lineColor = MaterialTheme.colorScheme.primary
    val dotColor = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier.fillMaxWidth().height(110.dp)) {
        val minPrice = prices.min()
        val maxPrice = prices.max()
        val range = (maxPrice - minPrice).takeIf { it > 0.0 } ?: (maxPrice * 0.1).coerceAtLeast(1.0)
        val horizontalStep = size.width / (prices.size - 1).coerceAtLeast(1)

        val path = Path()
        prices.forEachIndexed { index, price ->
            val x = index * horizontalStep
            val y = (size.height - ((price - minPrice) / range) * size.height).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        prices.forEachIndexed { index, price ->
            val x = index * horizontalStep
            val y = (size.height - ((price - minPrice) / range) * size.height).toFloat()
            drawCircle(color = dotColor, radius = 3.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
        }
    }
}

@Composable
private fun WatchlistScreen(
    watched: List<WatchedDealEntity>,
    onRemove: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Takip listesi", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Fiyatı düşünce bildirim alırsın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (watched.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Henüz takip ettiğin ürün yok.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(watched, key = { it.key }) { item ->
            ElevatedCard(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        if (item.image != null) {
                            AsyncImage(
                                model = item.image,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatPrice(item.lastPrice), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "takip: ${formatPrice(item.watchedPrice)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.lastPrice < item.watchedPrice) {
                            Spacer(Modifier.height(4.dp))
                            TagChip(
                                text = "Fiyat düştü",
                                container = MaterialTheme.colorScheme.primaryContainer,
                                content = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    IconButton(onClick = { onRemove(item.key) }) {
                        Icon(Icons.Rounded.Bookmark, contentDescription = "Takipten çıkar")
                    }
                }
                Row(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                    FilledTonalButton(onClick = { onOpenUrl(item.url) }) { Text("Ürüne git") }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(state: FeedScreenState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
    ) {
        Text("Ayarlar", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Text("Feed adresi", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(BuildConfig.FEED_URL, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        Text("İstatistikler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Toplam fırsat: ${state.feed?.stats?.dealCount ?: 0}", style = MaterialTheme.typography.bodyMedium)
        Text("Doğrulanmış: ${state.feed?.stats?.verifiedCount ?: 0}", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        state.feed?.stats?.bySource?.forEach { (source, stats) ->
            Text(
                "${sourceLabel(source)}: ${stats.dealCount} fırsat / ${stats.verifiedCount} doğrulanmış",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun sourceLabel(source: String): String = when (source) {
    "trendyol" -> "Trendyol"
    "hepsiburada" -> "Hepsiburada"
    "trendyolmilla" -> "Trendyolmilla"
    else -> source.replaceFirstChar { it.uppercase() }
}

private fun prettyDate(iso: String): String {
    val date = iso.take(10)
    val parts = date.split("-")
    return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else date
}

private fun formatPercent(value: Double): String {
    val format = NumberFormat.getNumberInstance(Locale("tr", "TR"))
    format.minimumFractionDigits = 0
    format.maximumFractionDigits = if (value % 1.0 == 0.0) 0 else 1
    return format.format(value)
}

fun formatPrice(value: Double): String {
    val format = NumberFormat.getNumberInstance(Locale("tr", "TR"))
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    return "${format.format(value)} ₺"
}
