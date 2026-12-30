package com.finderapi.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.finderapi.app.data.DealDto
import com.finderapi.app.data.FeedDto
import com.finderapi.app.data.FeedRepository
import com.finderapi.app.data.local.AppDatabase
import com.finderapi.app.data.local.WatchedDealEntity
import com.finderapi.app.work.SyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class SortOption(val label: String) {
    RECOMMENDED("Önerilen"),
    DISCOUNT("En yüksek indirim"),
    PRICE_ASC("Fiyat: artan"),
    PRICE_DESC("Fiyat: azalan"),
}

data class Filters(
    val source: String = "all",
    val category: String = DealCategory.ALL.id,
    val query: String = "",
    val minDiscount: Double = 0.0,
    val onlyVerified: Boolean = false,
    val sort: SortOption = SortOption.RECOMMENDED,
)

data class FeedScreenState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val feed: FeedDto? = null,
    val deals: List<DealDto> = emptyList(),
    val categoryCounts: Map<String, Int> = emptyMap(),
    val availableCategories: List<DealCategory> = DealCategory.filters,
    val filters: Filters = Filters(),
)

class FeedViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FeedRepository()
    private val dao = AppDatabase.get(application).watchedDealDao()

    private val _state = MutableStateFlow(FeedScreenState())
    val state: StateFlow<FeedScreenState> = _state.asStateFlow()

    val watched: StateFlow<List<WatchedDealEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        val hasFeed = _state.value.feed != null
        _state.update { it.copy(loading = !hasFeed, refreshing = hasFeed, error = null) }
        viewModelScope.launch {
            try {
                val feed = repository.load()
                _state.update { current ->
                    val deals = visibleDeals(feed.deals, current.filters)
                    current.copy(
                        loading = false,
                        refreshing = false,
                        error = null,
                        feed = feed,
                        deals = deals,
                        categoryCounts = categoryCounts(feed.deals, current.filters),
                        availableCategories = categoriesIn(feed.deals),
                    )
                }
            } catch (exc: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = exc.message ?: "Bağlantı hatası",
                    )
                }
            }
        }
    }

    fun updateFilters(transform: (Filters) -> Filters) {
        _state.update { current ->
            val filters = transform(current.filters)
            current.copy(
                filters = filters,
                deals = visibleDeals(current.feed?.deals.orEmpty(), filters),
                categoryCounts = categoryCounts(current.feed?.deals.orEmpty(), filters),
            )
        }
    }

    fun syncNow() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(getApplication()).enqueue(request)
        refresh()
    }

    fun toggleWatch(deal: DealDto) {
        viewModelScope.launch {
            if (dao.get(deal.key) == null) {
                dao.upsert(
                    WatchedDealEntity(
                        key = deal.key,
                        source = deal.source,
                        dealId = deal.id,
                        name = deal.name,
                        brand = deal.brand,
                        url = deal.url,
                        image = deal.images.firstOrNull(),
                        watchedPrice = deal.price,
                        lastPrice = deal.price,
                        lowestPrice = deal.lowestPrice ?: deal.price,
                        lastCheckedAt = System.currentTimeMillis(),
                    ),
                )
            } else {
                dao.delete(deal.key)
            }
        }
    }

    fun removeWatch(key: String) {
        viewModelScope.launch { dao.delete(key) }
    }
}

private fun normalizeForSearch(text: String): String = text
    .lowercase(Locale("tr", "TR"))
    .map { char ->
        when (char) {
            'ı', 'İ', 'i' -> 'i'
            'ü', 'Ü', 'u' -> 'u'
            'ö', 'Ö', 'o' -> 'o'
            'ş', 'Ş', 's' -> 's'
            'ğ', 'Ğ', 'g' -> 'g'
            'ç', 'Ç', 'c' -> 'c'
            'â', 'Â', 'a' -> 'a'
            else -> char
        }
    }
    .joinToString("")

private fun visibleDeals(deals: List<DealDto>, filters: Filters): List<DealDto> {
    val needle = normalizeForSearch(filters.query.trim())
    val filtered = deals.filter { deal ->
        (filters.source == "all" || deal.source == filters.source) &&
            (filters.category == DealCategory.ALL.id || deal.categoryGroup().id == filters.category) &&
            (!filters.onlyVerified || deal.verified) &&
            deal.discountPct >= filters.minDiscount &&
            (needle.isEmpty() || normalizeForSearch(deal.name).contains(needle) ||
                normalizeForSearch(deal.brand).contains(needle) ||
                normalizeForSearch(deal.category).contains(needle))
    }
    return when (filters.sort) {
        SortOption.RECOMMENDED -> filtered.sortedWith(
            compareBy<DealDto> { !it.verified }.thenByDescending { it.discountPct },
        )
        SortOption.DISCOUNT -> filtered.sortedByDescending { it.discountPct }
        SortOption.PRICE_ASC -> filtered.sortedBy { it.price }
        SortOption.PRICE_DESC -> filtered.sortedByDescending { it.price }
    }
}

private fun categoryCounts(deals: List<DealDto>, filters: Filters): Map<String, Int> {
    val base = deals.filter { deal ->
        (filters.source == "all" || deal.source == filters.source) &&
            (!filters.onlyVerified || deal.verified) &&
            deal.discountPct >= filters.minDiscount
    }
    val counts = mutableMapOf<String, Int>()
    base.forEach { deal -> counts[deal.categoryGroup().id] = (counts[deal.categoryGroup().id] ?: 0) + 1 }
    return counts
}

private fun categoriesIn(deals: List<DealDto>): List<DealCategory> {
    val present = deals.map { it.categoryGroup() }.toSet()
    return listOf(DealCategory.ALL) + DealCategory.filters.filter { it in present }
}
