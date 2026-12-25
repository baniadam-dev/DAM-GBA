package com.example

import com.example.gba.Arm7TdmiCpu
import com.example.gba.BuiltinDemoRom
import com.example.gba.GbaButton
import com.example.gba.GbaHeaderParser
import com.example.gba.GbaSaveType
import com.example.gba.GbaSystem
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GbaEmulatorTest {

  @Test
  fun `builtin demo rom header parses with valid checksum`() {
    val rom = BuiltinDemoRom.createRomBytes()
    val header = GbaHeaderParser.parse(rom, "DAM BOUNCE.gba")
    assertEquals("DAM BOUNCE", header.title)
    assertEquals("DMBN", header.gameCode)
    assertTrue(header.headerChecksumValid)
    assertTrue(GbaHeaderParser.looksLikeGbaRom(rom))
  }

  @Test
  fun `save type detection recognizes flash sram and eeprom markers`() {
    fun romWithMarker(marker: String): ByteArray {
      val rom = ByteArray(1024)
      marker.toByteArray(Charsets.US_ASCII).copyInto(rom, 256)
      return rom
    }
    assertEquals(GbaSaveType.FLASH_128K, GbaHeaderParser.parse(romWithMarker("FLASH1M_V102"), "a.gba").saveType)
    assertEquals(GbaSaveType.FLASH_64K, GbaHeaderParser.parse(romWithMarker("FLASH512_V130"), "b.gba").saveType)
    assertEquals(GbaSaveType.EEPROM, GbaHeaderParser.parse(romWithMarker("EEPROM_V122"), "c.gba").saveType)
    assertEquals(GbaSaveType.SRAM, GbaHeaderParser.parse(romWithMarker("SRAM_V113"), "d.gba").saveType)
  }

  @Test
  fun `gba cpu ppu renders frames and responds to touch button input`() {
    val gba = GbaSystem()
    val rom = BuiltinDemoRom.createRomBytes()
    gba.loadRom(rom, "DAM BOUNCE.gba")

    repeat(5) { gba.runFrame(renderVideo = true) }

    val dispcnt = gba.memory.readIo16Raw(0x000)
    assertEquals(0x0403, dispcnt)

    val frameBefore = gba.ppu.framebuffer.copyOf()
    val distinctColors = frameBefore.toSet().size
    assertTrue("Expected Mode 3 demo to draw multiple colors, got $distinctColors", distinctColors >= 3)

    gba.setButton(GbaButton.RIGHT, true)
    repeat(8) { gba.runFrame(renderVideo = true) }
    gba.setButton(GbaButton.RIGHT, false)

    val frameAfterRight = gba.ppu.framebuffer.copyOf()
    assertFalse(
      "Framebuffer should change when RIGHT button moves paddle",
      frameBefore.contentEquals(frameAfterRight),
    )

    val state = gba.captureSaveState()
    gba.setButton(GbaButton.L, true)
    repeat(3) { gba.runFrame(renderVideo = true) }
    gba.setButton(GbaButton.L, false)

    gba.restoreSaveState(state)
    gba.runFrame(renderVideo = true)
    assertEquals(0x0403, gba.memory.readIo16Raw(0x000))
  }

  @Test
  fun `cpu executes thumb instructions via bx switch and hle div`() {
    val gba = GbaSystem()
    val rom = ByteArray(1024)
    gba.loadRom(rom, "thumb_test.gba")

    // Place Thumb code at 0x08000020:
    // MOV r0, #42       (0x202A)
    // MOV r1, #5        (0x2105)
    // SWI 0x06 (Div)    (0xDF06) -> r0 = 8, r1 = 2
    // B .               (0xE7FE)
    gba.cpu.cpsr = Arm7TdmiCpu.MODE_SYS or Arm7TdmiCpu.FLAG_T
    gba.cpu.flushPipeline(0x08000020)

    val thumbOps = intArrayOf(0x202A, 0x2105, 0xDF06, 0xE7FE)
    for (i in thumbOps.indices) {
      rom[0x20 + i * 2] = (thumbOps[i] and 0xFF).toByte()
      rom[0x20 + i * 2 + 1] = ((thumbOps[i] ushr 8) and 0xFF).toByte()
    }

    repeat(5) { gba.cpu.step() }
    assertEquals(8, gba.cpu.r[0])
    assertEquals(2, gba.cpu.r[1])
  }

  @Test
  fun `ppu mode 0 renders 4bpp tiled background and oam sprite`() {
    val gba = GbaSystem()
    gba.loadRom(ByteArray(1024), "tile_test.gba")

    // Backdrop = black (pal[0]=0), BG color 1 = bright red (0x001F), OBJ color 1 = bright green (0x03E0)
    gba.memory.write16(0x05000000, 0x0000)
    gba.memory.write16(0x05000002, 0x001F) // BG pal 0 index 1 = red
    gba.memory.write16(0x05000202, 0x03E0) // OBJ pal 0 index 1 = green

    // BG0 tile 1 at 0x06000020: fill first pixel (x=0,y=0) with color index 1
    gba.memory.write8(0x06000020, 0x01)
    // Map entry (0,0) at screenbase 16 (0x06008000) = tile 1
    gba.memory.write16(0x06008000, 1)
    // BG0CNT: screenbase=16 (16 << 8 = 0x1000), 4bpp
    gba.memory.write16(0x04000008, 0x1000)

    // OBJ tile 1 at 0x06010020: fill pixel (0,0) with color index 1
    gba.memory.write8(0x06010020, 0x01)
    // OAM entry 0 at (x=10, y=0), 8x8, tile 1
    gba.memory.write16(0x07000000, 0x0000) // Y=0
    gba.memory.write16(0x07000002, 0x000A) // X=10
    gba.memory.write16(0x07000004, 0x0001) // Tile 1

    // DISPCNT: Mode 0 + BG0 (0x0100) + OBJ (0x1000) + 1D OBJ (0x0040)
    gba.memory.write16(0x04000000, 0x1140)
    gba.ppu.renderScanline(0)

    // Pixel (0,0) should be red (0xFFFF0000) from BG0
    assertEquals(0xFFFF0000.toInt(), gba.ppu.framebuffer[0])
    // Pixel (10,0) should be green (0xFF00FF00) from OAM sprite
    assertEquals(0xFF00FF00.toInt(), gba.ppu.framebuffer[10])
  }

  @Test
  fun `theme modes color palettes and english indonesian languages map cleanly`() {
    assertEquals(com.example.data.AppThemeMode.SYSTEM, com.example.data.AppThemeMode.fromKey("system"))
    assertEquals(com.example.data.AppThemeMode.DARK, com.example.data.AppThemeMode.fromKey("dark"))
    assertEquals(com.example.data.AppThemeMode.LIGHT, com.example.data.AppThemeMode.fromKey("light"))
    assertEquals(com.example.data.AppThemeMode.DARK, com.example.data.AppThemeMode.fromKey("unknown"))

    assertEquals(com.example.data.AppColorTheme.INDIGO, com.example.data.AppColorTheme.fromKey("indigo"))
    assertEquals(com.example.data.AppColorTheme.SPICE, com.example.data.AppColorTheme.fromKey("spice"))
    assertEquals(com.example.data.AppColorTheme.EMERALD, com.example.data.AppColorTheme.fromKey("emerald"))
    assertEquals(com.example.data.AppColorTheme.CRIMSON, com.example.data.AppColorTheme.fromKey("crimson"))
    assertEquals(com.example.data.AppColorTheme.INDIGO, com.example.data.AppColorTheme.fromKey("other"))

    assertEquals(listOf(com.example.data.AppLanguage.ENGLISH, com.example.data.AppLanguage.INDONESIAN), com.example.data.AppLanguage.entries)
    assertEquals(com.example.data.AppLanguage.ENGLISH, com.example.data.AppLanguage.fromTag("en"))
    assertEquals(com.example.data.AppLanguage.INDONESIAN, com.example.data.AppLanguage.fromTag("id"))
    assertEquals(com.example.data.AppLanguage.INDONESIAN, com.example.data.AppLanguage.fromTag("in"))
  }

  @Test
  fun `gamepad palette inverts contrast for dark and light app modes`() {
    val darkScheme = androidx.compose.material3.darkColorScheme()
    val lightScheme = androidx.compose.material3.lightColorScheme()

    val gamepadInDarkMode = com.example.ui.components.resolveGamepadPalette(isAppDark = true, scheme = darkScheme)
    assertTrue(
      "Gamepad surface in dark mode should be light",
      gamepadInDarkMode.buttonTop.luminance() > 0.7f,
    )
    assertTrue(
      "Gamepad label in dark mode should be dark",
      gamepadInDarkMode.labelPrimary.luminance() < 0.2f,
    )

    val gamepadInLightMode = com.example.ui.components.resolveGamepadPalette(isAppDark = false, scheme = lightScheme)
    assertTrue(
      "Gamepad surface in light mode should be dark",
      gamepadInLightMode.buttonTop.luminance() < 0.2f,
    )
    assertTrue(
      "Gamepad label in light mode should be light",
      gamepadInLightMode.labelPrimary.luminance() > 0.7f,
    )
  }

  @Test
  fun `60 frames of gba cpu and ppu execute within real-time budget`() {
    val gba = GbaSystem()
    val rom = BuiltinDemoRom.createRomBytes()
    gba.loadRom(rom, "DAM BOUNCE.gba")

    // Warm up JIT / LUT
    repeat(10) { gba.runFrame(renderVideo = true) }

    val startNs = System.nanoTime()
    repeat(60) { gba.runFrame(renderVideo = true) }
    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

    println("60 GBA frames executed in ${elapsedMs}ms (${(60_000.0 / elapsedMs.coerceAtLeast(1)).toInt()} FPS)")
    assertTrue("Expected 60 frames under 1500ms on JVM, took ${elapsedMs}ms", elapsedMs < 1500L)
  }

  @Test
  fun `apu directsound dma fifo and timer overflow produce stereo pcm samples`() {
    val gba = GbaSystem()
    gba.loadRom(ByteArray(1024), "audio_dma_test.gba")

    // Place 64 signed PCM bytes (+64) in EWRAM at 0x02000000
    for (i in 0 until 64) {
      gba.memory.write8(0x02000000 + i, 64)
    }

    // Master sound enable (SOUNDCNT_X bit 7 = 0x0080)
    gba.memory.write16(0x04000084, 0x0080)
    // SOUNDCNT_H: FIFO A 100% vol (bit 2), Right+Left (bits 8..9), Timer 0 (bit 10=0)
    gba.memory.write16(0x04000082, 0x0304)

    // Configure DMA1: src=0x02000000, dst=0x040000A0 (FIFO_A), repeat + 32-bit + timing=3 (Sound FIFO) + enable
    gba.memory.write32(0x040000BC, 0x02000000)
    gba.memory.write32(0x040000C0, 0x040000A0)
    gba.memory.write16(0x040000C4, 0)
    gba.memory.write16(0x040000C6, 0xB600) // enable(15) | timing=3(13..12) | 32bit(10) | repeat(9)

    // Configure Timer 0 reload=0xFE00 (512 cycles = 32768 Hz) and enable (bit 7)
    gba.memory.write16(0x04000100, 0xFE00)
    gba.memory.write16(0x04000102, 0x0080)

    // Tick 2048 cycles (4 overflows -> triggers DMA1 Sound FIFO refill and pops samples)
    repeat(4) {
      gba.memory.tickTimers(512)
      gba.apu.stepCycles(512)
    }

    assertTrue("Expected DMA1 src to advance after Sound FIFO refill", gba.memory.dmaSrcLatch[1] > 0x02000000)
    assertTrue("Expected non-zero DirectSound left PCM sample", gba.apu.lastLeft > 0)
    assertTrue("Expected non-zero DirectSound right PCM sample", gba.apu.lastRight > 0)
  }

  @Test
  fun `apu psg channel 1 generates active square wave samples`() {
    val gba = GbaSystem()
    gba.loadRom(ByteArray(1024), "audio_psg_test.gba")

    gba.memory.write16(0x04000084, 0x0080) // SOUNDCNT_X master enable
    gba.memory.write16(0x04000080, 0xFF77) // SOUNDCNT_L max L/R + all PSG channels enabled
    gba.memory.write16(0x04000082, 0x0002) // SOUNDCNT_H PSG 100% ratio

    // Channel 1: 50% duty, init vol 15, freq=1750, trigger
    gba.memory.write16(0x04000060, 0x0000)
    gba.memory.write16(0x04000062, 0xF080)
    gba.memory.write16(0x04000064, 0x86D6)

    // SOUNDCNT_X bit 0 should report Ch1 active
    assertEquals(1, gba.memory.read16(0x04000084) and 0x0F)

    var sawPositive = false
    var sawNegative = false
    repeat(64) {
      gba.apu.stepCycles(512)
      if (gba.apu.lastLeft > 0) sawPositive = true
      if (gba.apu.lastLeft < 0) sawNegative = true
    }

    assertTrue("Expected PSG Ch1 positive wave phase", sawPositive)
    assertTrue("Expected PSG Ch1 negative wave phase", sawNegative)
  }

  @Test
  fun `heavy mode0 multi-bg and 40 sprites thumb loop meets 60fps real-time budget`() {
    val gba = GbaSystem()
    val rom = ByteArray(64 * 1024)
    // Build an active Thumb loop at 0x080000C0 that runs ALU + IWRAM stack + branch operations (no HALT)
    // 0x00: ADD r0, r0, #1    (0x3001)
    // 0x02: ADD r1, r1, #3    (0x3103)
    // 0x04: CMP r0, #100      (0x2864)
    // 0x06: BLT 0x00          (0xDBF9) -> actually B .-4 (off = -6 -> 0xDDFA)
    // 0x08: PUSH {r0-r3}      (0xB40F)
    // 0x0A: POP {r0-r3}       (0xBC0F)
    // 0x0C: B 0x00            (0xE7F8)
    val thumbLoop = intArrayOf(0x3001, 0x3103, 0x2864, 0xDDFA, 0xB40F, 0xBC0F, 0xE7F8)
    for (i in thumbLoop.indices) {
      rom[0xC0 + i * 2] = (thumbLoop[i] and 0xFF).toByte()
      rom[0xC0 + i * 2 + 1] = ((thumbLoop[i] ushr 8) and 0xFF).toByte()
    }
    // Entrypoint ARM branch to 0x080000B0 where we switch to Thumb
    // At 0x00: B 0xB0 (EA00002A)
    rom[0] = 0x2A; rom[1] = 0x00; rom[2] = 0x00; rom[3] = 0xEA.toByte()
    // At 0xB0: ADD r0, pc, #9 -> 0x080000C1 (E28F0009), BX r0 (E12FFF10)
    val bxStub = intArrayOf(0xE28F0009.toInt(), 0xE12FFF10.toInt())
    for (i in bxStub.indices) {
      rom[0xB0 + i * 4] = (bxStub[i] and 0xFF).toByte()
      rom[0xB0 + i * 4 + 1] = ((bxStub[i] ushr 8) and 0xFF).toByte()
      rom[0xB0 + i * 4 + 2] = ((bxStub[i] ushr 16) and 0xFF).toByte()
      rom[0xB0 + i * 4 + 3] = ((bxStub[i] ushr 24) and 0xFF).toByte()
    }

    gba.loadRom(rom, "heavy_mode0_bench.gba")

    // Populate Palette, 3 BGs (4bpp tiles), and 40 OAM 16x16 sprites
    for (i in 1 until 256) {
      gba.memory.write16(0x05000000 + i * 2, (i * 37) and 0x7FFF)
      gba.memory.write16(0x05000200 + i * 2, (i * 53) and 0x7FFF)
    }
    for (t in 1..16) {
      for (row in 0..7) {
        gba.memory.write32(0x06000000 + t * 32 + row * 4, 0x12345678)
        gba.memory.write32(0x06010000 + t * 32 + row * 4, 0x01234567)
      }
    }
    for (entry in 0 until 1024) {
      gba.memory.write16(0x06008000 + entry * 2, (entry % 15) + 1)
    }
    gba.memory.write16(0x04000008, 0x1000) // BG0
    gba.memory.write16(0x0400000A, 0x1001) // BG1
    gba.memory.write16(0x0400000C, 0x1002) // BG2

    for (s in 0 until 40) {
      val base = 0x07000000 + s * 8
      gba.memory.write16(base, ((s * 7) % 140) and 0xFF) // Y
      gba.memory.write16(base + 2, 0x4000 or (((s * 11) % 220) and 0x1FF)) // 16x16, X
      gba.memory.write16(base + 4, (s % 4) + 1) // tile
    }
    gba.memory.write16(0x04000000, 0x1740) // Mode 0 + BG0..BG2 + OBJ + 1D

    repeat(10) { gba.runFrame(renderVideo = true) }

    val startNs = System.nanoTime()
    repeat(60) { gba.runFrame(renderVideo = true) }
    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

    println("60 heavy Mode0+40OBJ+Thumb frames executed in ${elapsedMs}ms (${(60_000.0 / elapsedMs.coerceAtLeast(1)).toInt()} FPS)")
    assertTrue("Expected 60 heavy frames under 1000ms on JVM, took ${elapsedMs}ms", elapsedMs < 1000L)
  }
}
