package com.finderapi.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.finderapi.app.data.DealDto
import com.finderapi.app.data.FeedDto
import com.finderapi.app.data.FeedRepository
import com.finderapi.app.data.local.AppDatabase
import com.finderapi.app.data.local.WatchedDealEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class Filters(
    val source: String = "all",
    val query: String = "",
    val minDiscount: Double = 0.0,
    val onlyVerified: Boolean = false,
)

data class FeedScreenState(
    val loading: Boolean = true,
    val error: String? = null,
    val feed: FeedDto? = null,
    val deals: List<DealDto> = emptyList(),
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
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val feed = repository.load()
                _state.update { current ->
                    current.copy(
                        loading = false,
                        error = null,
                        feed = feed,
                        deals = applyFilters(feed.deals, current.filters),
                    )
                }
            } catch (exc: Exception) {
                _state.update {
                    it.copy(loading = false, error = exc.message ?: "Bağlantı hatası")
                }
            }
        }
    }

    fun updateFilters(transform: (Filters) -> Filters) {
        _state.update { current ->
            val filters = transform(current.filters)
            current.copy(
                filters = filters,
                deals = applyFilters(current.feed?.deals.orEmpty(), filters),
            )
        }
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

private fun applyFilters(deals: List<DealDto>, filters: Filters): List<DealDto> {
    val needle = filters.query.trim().lowercase(Locale.ROOT)
    return deals.filter { deal ->
        (filters.source == "all" || deal.source == filters.source) &&
            (!filters.onlyVerified || deal.verified) &&
            deal.discountPct >= filters.minDiscount &&
            (needle.isEmpty() || deal.name.lowercase(Locale.ROOT).contains(needle) ||
                deal.brand.lowercase(Locale.ROOT).contains(needle))
    }
}
