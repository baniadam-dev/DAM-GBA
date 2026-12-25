package com.example.gba

import java.util.zip.CRC32

enum class GbaSaveType(val sizeBytes: Int, val displayName: String) {
  NONE(0, "None"),
  SRAM(32 * 1024, "SRAM 32 KB"),
  EEPROM(8 * 1024, "EEPROM 8 KB"),
  FLASH_64K(64 * 1024, "Flash 64 KB"),
  FLASH_128K(128 * 1024, "Flash 128 KB"),
}

data class GbaRomHeader(
  val title: String,
  val gameCode: String,
  val makerCode: String,
  val version: Int,
  val headerChecksumValid: Boolean,
  val crc32Hex: String,
  val sizeBytes: Int,
  val saveType: GbaSaveType,
)

object GbaHeaderParser {

  /** Standard 156-byte GBA compressed Nintendo logo at 0x04..0x9F (first 8 bytes used for quick magic check). */
  private val NINTENDO_LOGO_HEAD = byteArrayOf(
    0x24.toByte(), 0xFF.toByte(), 0xAE.toByte(), 0x51.toByte(),
    0x69.toByte(), 0x9A.toByte(), 0xA2.toByte(), 0x21.toByte(),
  )

  fun looksLikeGbaRom(data: ByteArray): Boolean {
    if (data.size < 192) return false
    // Either standard branch instruction at 0x00 or Nintendo logo magic at 0x04
    val logoMatches = NINTENDO_LOGO_HEAD.indices.all { i -> data[4 + i] == NINTENDO_LOGO_HEAD[i] }
    if (logoMatches) return true
    // Fallback: check ARM unconditional branch opcode (0xEA...... at byte 3)
    return (data[3].toInt() and 0x0F) == 0x0A || (data[3].toInt() and 0xFF) == 0xEA
  }

  fun parse(rom: ByteArray, fallbackName: String): GbaRomHeader {
    val safeFallback = fallbackName.substringBeforeLast('.').take(24).ifBlank { "GBA ROM" }
    if (rom.size < 192) {
      return GbaRomHeader(
        title = safeFallback,
        gameCode = "NONE",
        makerCode = "00",
        version = 0,
        headerChecksumValid = false,
        crc32Hex = computeCrc32Hex(rom),
        sizeBytes = rom.size,
        saveType = GbaSaveType.SRAM,
      )
    }

    val rawTitle = String(rom, 0xA0, 12, Charsets.US_ASCII)
      .replace("\u0000", "")
      .trim()
      .filter { it.code in 32..126 }
    val title = rawTitle.ifBlank { safeFallback }

    val gameCode = String(rom, 0xAC, 4, Charsets.US_ASCII)
      .replace("\u0000", "?")
      .filter { it.code in 32..126 }
      .ifBlank { "GBA0" }

    val makerCode = String(rom, 0xB0, 2, Charsets.US_ASCII)
      .replace("\u0000", "0")
      .filter { it.code in 32..126 }
      .ifBlank { "00" }

    val version = rom[0xBC].toInt() and 0xFF

    var chk = 0
    for (i in 0xA0..0xBC) {
      chk -= (rom[i].toInt() and 0xFF)
    }
    chk = (chk - 0x19) and 0xFF
    val expectedChk = rom[0xBD].toInt() and 0xFF

    return GbaRomHeader(
      title = title,
      gameCode = gameCode,
      makerCode = makerCode,
      version = version,
      headerChecksumValid = (chk == expectedChk),
      crc32Hex = computeCrc32Hex(rom),
      sizeBytes = rom.size,
      saveType = detectSaveType(rom),
    )
  }

  fun computeCrc32Hex(data: ByteArray): String {
    val crc = CRC32()
    crc.update(data)
    return "%08X".format(crc.value)
  }

  private fun detectSaveType(rom: ByteArray): GbaSaveType {
    // Scan ROM aligned 4-byte strings for official Nintendo SDK save IDs
    val markers = listOf(
      "FLASH1M_V" to GbaSaveType.FLASH_128K,
      "FLASH512_V" to GbaSaveType.FLASH_64K,
      "FLASH_V" to GbaSaveType.FLASH_64K,
      "EEPROM_V" to GbaSaveType.EEPROM,
      "SRAM_V" to GbaSaveType.SRAM,
      "SRAM_F_V" to GbaSaveType.SRAM,
    )
    for (i in 0 until (rom.size - 12) step 4) {
      val first = rom[i].toInt().toChar()
      if (first != 'F' && first != 'E' && first != 'S') continue
      for ((sig, type) in markers) {
        if (matchesAscii(rom, i, sig)) return type
      }
    }
    return GbaSaveType.SRAM
  }

  private fun matchesAscii(rom: ByteArray, offset: Int, sig: String): Boolean {
    if (offset + sig.length > rom.size) return false
    for (j in sig.indices) {
      if (rom[offset + j].toInt() != sig[j].code) return false
    }
    return true
  }
}
