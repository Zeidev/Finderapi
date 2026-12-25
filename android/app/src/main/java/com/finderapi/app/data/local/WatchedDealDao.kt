package com.finderapi.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchedDealDao {
    @Query("SELECT * FROM watched_deals ORDER BY key")
    fun observeAll(): Flow<List<WatchedDealEntity>>

    @Query("SELECT * FROM watched_deals")
    suspend fun getAll(): List<WatchedDealEntity>

    @Query("SELECT * FROM watched_deals WHERE key = :key")
    suspend fun get(key: String): WatchedDealEntity?

    @Upsert
    suspend fun upsert(entity: WatchedDealEntity)

    @Query("DELETE FROM watched_deals WHERE key = :key")
    suspend fun delete(key: String)
}
