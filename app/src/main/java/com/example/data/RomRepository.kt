package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.gba.BuiltinDemoRom
import com.example.gba.GbaHeaderParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

data class SaveSlotInfo(
  val slot: Int,
  val exists: Boolean,
  val timestampMillis: Long,
  val sizeBytes: Long,
)

class RomRepository(
  private val context: Context,
  private val romDao: RomDao,
) {
  private val romsDir: File by lazy { File(context.filesDir, "roms").apply { mkdirs() } }
  private val savesDir: File by lazy { File(context.filesDir, "saves").apply { mkdirs() } }
  private val statesDir: File by lazy { File(context.filesDir, "states").apply { mkdirs() } }

  val allRoms: Flow<List<RomEntity>> = romDao.observeAllRoms()

  suspend fun ensureBuiltinDemoSeeded() = withContext(Dispatchers.IO) {
    val demoId = "BUILTIN_DAM_BOUNCE"
    val existing = romDao.getById(demoId)
    val demoFile = File(romsDir, "dam_bounce_demo.gba")
    if (existing != null && demoFile.exists()) return@withContext

    val bytes = BuiltinDemoRom.createRomBytes()
    demoFile.writeBytes(bytes)
    val header = GbaHeaderParser.parse(bytes, "DAM BOUNCE.gba")
    romDao.upsert(
      RomEntity(
        id = demoId,
        title = header.title,
        fileName = "DAM BOUNCE.gba",
        gameCode = header.gameCode,
        makerCode = header.makerCode,
        saveType = header.saveType.displayName,
        sizeBytes = bytes.size.toLong(),
        localPath = demoFile.absolutePath,
        isBuiltin = true,
        isFavorite = false,
        lastPlayedAt = 0L,
      ),
    )
  }

  suspend fun importFromDocumentUri(uri: Uri): Result<List<RomEntity>> = withContext(Dispatchers.IO) {
    runCatching {
      val displayName = queryDisplayName(uri) ?: "imported_rom.gba"
      val lower = displayName.lowercase()
      val imported = mutableListOf<RomEntity>()

      context.contentResolver.openInputStream(uri)?.use { stream ->
        if (lower.endsWith(".zip")) {
          ZipInputStream(stream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
              if (!entry.isDirectory && entry.name.lowercase().endsWith(".gba")) {
                val romBytes = zis.readBytes()
                saveImportedRom(romBytes, entry.name.substringAfterLast('/'))?.let { imported.add(it) }
              }
              zis.closeEntry()
              entry = zis.nextEntry
            }
          }
        } else {
          val bytes = stream.readBytes()
          if (lower.endsWith(".gba") || GbaHeaderParser.looksLikeGbaRom(bytes)) {
            saveImportedRom(bytes, displayName)?.let { imported.add(it) }
          } else {
            error("Selected file is not a valid .gba or .zip GBA ROM.")
          }
        }
      } ?: error("Unable to open selected file.")

      if (imported.isEmpty()) {
        error("No valid .gba ROM found in the selected file.")
      }
      imported
    }
  }

  suspend fun importFromFolderTreeUri(treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
      var count = 0
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
      val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      )
      context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
        while (cursor.moveToNext()) {
          val docId = cursor.getString(idCol)
          val name = cursor.getString(nameCol) ?: ""
          val mime = cursor.getString(mimeCol) ?: ""
          if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
          val lower = name.lowercase()
          if (!lower.endsWith(".gba") && !lower.endsWith(".zip")) continue
          val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
          importFromDocumentUri(docUri).onSuccess { count += it.size }
        }
      }
      count
    }
  }

  private suspend fun saveImportedRom(bytes: ByteArray, rawName: String): RomEntity? {
    if (bytes.size < 192) return null
    val header = GbaHeaderParser.parse(bytes, rawName)
    val id = "${header.crc32Hex}_${bytes.size}"
    val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val targetFile = File(romsDir, "${id}_$safeName")
    targetFile.writeBytes(bytes)

    val existing = romDao.getById(id)
    val entity = RomEntity(
      id = id,
      title = header.title,
      fileName = rawName,
      gameCode = header.gameCode,
      makerCode = header.makerCode,
      saveType = header.saveType.displayName,
      sizeBytes = bytes.size.toLong(),
      localPath = targetFile.absolutePath,
      isBuiltin = false,
      isFavorite = existing?.isFavorite ?: false,
      lastPlayedAt = existing?.lastPlayedAt ?: 0L,
      playTimeSeconds = existing?.playTimeSeconds ?: 0L,
      addedAt = existing?.addedAt ?: System.currentTimeMillis(),
    )
    romDao.upsert(entity)
    return entity
  }

  suspend fun loadRomBytes(rom: RomEntity): ByteArray = withContext(Dispatchers.IO) {
    val f = File(rom.localPath)
    if (f.exists()) f.readBytes() else if (rom.isBuiltin) BuiltinDemoRom.createRomBytes() else ByteArray(0)
  }

  suspend fun loadSram(romId: String): ByteArray? = withContext(Dispatchers.IO) {
    val file = File(savesDir, "$romId.sav")
    if (file.exists()) file.readBytes() else null
  }

  suspend fun saveSram(romId: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
    if (bytes.isEmpty()) return@withContext
    File(savesDir, "$romId.sav").writeBytes(bytes)
  }

  suspend fun getSaveSlots(romId: String): List<SaveSlotInfo> = withContext(Dispatchers.IO) {
    (1..5).map { slot ->
      val f = File(statesDir, "${romId}_slot$slot.dss")
      SaveSlotInfo(
        slot = slot,
        exists = f.exists(),
        timestampMillis = if (f.exists()) f.lastModified() else 0L,
        sizeBytes = if (f.exists()) f.length() else 0L,
      )
    }
  }

  suspend fun writeSaveSlot(romId: String, slot: Int, data: ByteArray) = withContext(Dispatchers.IO) {
    File(statesDir, "${romId}_slot$slot.dss").writeBytes(data)
  }

  suspend fun readSaveSlot(romId: String, slot: Int): ByteArray? = withContext(Dispatchers.IO) {
    val f = File(statesDir, "${romId}_slot$slot.dss")
    if (f.exists()) f.readBytes() else null
  }

  suspend fun deleteSaveSlot(romId: String, slot: Int) = withContext(Dispatchers.IO) {
    File(statesDir, "${romId}_slot$slot.dss").delete()
  }

  suspend fun toggleFavorite(rom: RomEntity) {
    romDao.setFavorite(rom.id, !rom.isFavorite)
  }

  suspend fun recordPlaySession(romId: String, deltaSeconds: Long) {
    romDao.updatePlayStats(romId, System.currentTimeMillis(), deltaSeconds)
  }

  suspend fun deleteRom(rom: RomEntity) = withContext(Dispatchers.IO) {
    if (rom.isBuiltin) return@withContext
    File(rom.localPath).delete()
    File(savesDir, "${rom.id}.sav").delete()
    (1..5).forEach { File(statesDir, "${rom.id}_slot$it.dss").delete() }
    romDao.deleteById(rom.id)
  }

  private fun queryDisplayName(uri: Uri): String? {
    return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: uri.lastPathSegment?.substringAfterLast('/')
  }
}
