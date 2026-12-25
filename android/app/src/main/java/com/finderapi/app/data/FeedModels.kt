package com.finderapi.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class FeedDto(
    @SerialName("schema_version") val schemaVersion: Int = 0,
    @SerialName("generated_at") val generatedAt: String? = null,
    val sources: List<String> = emptyList(),
    val stats: FeedStatsDto = FeedStatsDto(),
    val deals: List<DealDto> = emptyList(),
)

@Serializable
data class FeedStatsDto(
    @SerialName("deal_count") val dealCount: Int = 0,
    @SerialName("verified_count") val verifiedCount: Int = 0,
    @SerialName("by_source") val bySource: Map<String, SourceStatsDto> = emptyMap(),
)

@Serializable
data class SourceStatsDto(
    @SerialName("deal_count") val dealCount: Int = 0,
    @SerialName("verified_count") val verifiedCount: Int = 0,
)

@Serializable
data class HistoryPointDto(
    val at: String = "",
    val price: Double = 0.0,
    @SerialName("old_price") val oldPrice: Double? = null,
    @SerialName("discount_pct") val discountPct: Double? = null,
    val verified: Boolean = false,
)

@Serializable
data class DealAnalysisDto(
    @SerialName("all_time_low") val allTimeLow: Double? = null,
    @SerialName("all_time_high") val allTimeHigh: Double? = null,
    @SerialName("avg_price") val avgPrice: Double? = null,
    @SerialName("discount_count") val discountCount: Int = 0,
    @SerialName("max_discount_pct") val maxDiscountPct: Double? = null,
    @SerialName("active_discount") val activeDiscount: Boolean = false,
    @SerialName("last_discount_at") val lastDiscountAt: String? = null,
)

@Serializable
data class DealDto(
    val source: String = "",
    val id: String = "",
    val name: String = "",
    val brand: String = "",
    val category: String = "",
    val url: String = "",
    val price: Double = 0.0,
    @SerialName("old_price") val oldPrice: Double? = null,
    @SerialName("discount_pct") val discountPct: Double = 0.0,
    val images: List<String> = emptyList(),
    val description: String = "",
    val verified: Boolean = false,
    @SerialName("trust_signals") val trustSignals: List<String> = emptyList(),
    val rating: Double? = null,
    @SerialName("rating_count") val ratingCount: Int = 0,
    @SerialName("lowest_price") val lowestPrice: Double? = null,
    @SerialName("previous_price") val previousPrice: Double? = null,
    val merchant: String? = null,
    val stale: Boolean = false,
    @SerialName("stale_since") val staleSince: String? = null,
    val history: List<HistoryPointDto> = emptyList(),
    val analysis: DealAnalysisDto? = null,
) {
    val key: String get() = "$source:$id"
}
