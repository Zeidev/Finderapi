package com.finderapi.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watched_deals")
data class WatchedDealEntity(
    @PrimaryKey val key: String,
    val source: String,
    val dealId: String,
    val name: String,
    val brand: String,
    val url: String,
    val image: String?,
    val watchedPrice: Double,
    val lastPrice: Double,
    val lowestPrice: Double?,
    val lastCheckedAt: Long,
)
