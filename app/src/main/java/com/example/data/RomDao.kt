package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RomDao {
  @Query("SELECT * FROM roms ORDER BY isFavorite DESC, lastPlayedAt DESC, addedAt DESC")
  fun observeAllRoms(): Flow<List<RomEntity>>

  @Query("SELECT * FROM roms WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): RomEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(rom: RomEntity)

  @Query("UPDATE roms SET isFavorite = :favorite WHERE id = :id")
  suspend fun setFavorite(id: String, favorite: Boolean)

  @Query("UPDATE roms SET lastPlayedAt = :timestamp, playTimeSeconds = playTimeSeconds + :deltaSeconds WHERE id = :id")
  suspend fun updatePlayStats(id: String, timestamp: Long, deltaSeconds: Long)

  @Query("DELETE FROM roms WHERE id = :id")
  suspend fun deleteById(id: String)
}
