package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "roms")
data class RomEntity(
  @PrimaryKey val id: String,
  val title: String,
  val fileName: String,
  val gameCode: String,
  val makerCode: String,
  val saveType: String,
  val sizeBytes: Long,
  val localPath: String,
  val isBuiltin: Boolean = false,
  val isFavorite: Boolean = false,
  val lastPlayedAt: Long = 0L,
  val playTimeSeconds: Long = 0L,
  val addedAt: Long = System.currentTimeMillis(),
)
