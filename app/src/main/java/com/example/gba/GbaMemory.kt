package com.example.gba

/**
 * GBA 32-bit Memory Bus (MMU), I/O Registers, DMA 0..3, Timers 0..3, and Cartridge Backup (SRAM/Flash).
 */
class GbaMemory {
  companion object {
    private val PRESCALER_SHIFTS = intArrayOf(0, 6, 8, 10)
    private val PRESCALER_MASKS = intArrayOf(0, 63, 255, 1023)
  }

  val bios = ByteArray(16 * 1024)
  val ewram = ByteArray(256 * 1024)
  val iwram = ByteArray(32 * 1024)
  val io = ByteArray(0x400)
  val palette = ByteArray(1024)
  @JvmField val palette15 = IntArray(512)
  val vram = ByteArray(96 * 1024)
  val oam = ByteArray(1024)

  var rom: ByteArray = ByteArray(0)
    private set

  var saveType: GbaSaveType = GbaSaveType.SRAM
  val sram = ByteArray(128 * 1024) // Supports 32KB SRAM and up to 128KB Flash
  var sramDirty: Boolean = false

  // Flash state machine
  private var flashState = 0
  private var flashBank = 0
  private var flashIdMode = false

  // Active-low hardware KEYINPUT register (0x04000130): 0x03FF = all released
  var keyInput: Int = 0x03FF

  // DMA internal registers
  val dmaSrcLatch = IntArray(4)
  val dmaDstLatch = IntArray(4)
  val dmaCntLatch = IntArray(4)

  // Timer internal state
  val timerReload = IntArray(4)
  val timerCounter = IntArray(4)
  val timerSubCycles = IntArray(4)
  val timerControl = IntArray(4)

  // Cached IRQ, DMA & Timer hot-path flags
  @JvmField var activeTimersMask: Int = 0
  @JvmField var timerIrqMask: Int = 0
  @JvmField var activeDmaMask: Int = 0
  @JvmField var anyPendingIrq: Boolean = false
  @JvmField var imeEnabled: Boolean = false
  @JvmField var ieReg: Int = 0
  @JvmField var ifReg: Int = 0
  @JvmField var romSize: Int = 0

  // PSG Wave RAM (2 banks x 16 bytes)
  val waveRam = Array(2) { ByteArray(16) }
  @JvmField var psgChannelMask: Int = 0

  // Optional APU & system callbacks
  var onFifoWrite: ((fifoIndex: Int, value: Int) -> Unit)? = null
  var onSoundRegWrite: ((reg: Int, value: Int) -> Unit)? = null
  var onTimerOverflow: ((timerIndex: Int) -> Unit)? = null
  var onHaltRequested: (() -> Unit)? = null
  var onIrqPending: (() -> Unit)? = null

  // BIOS HLE IRQ Stub in BIOS vector space:
  // When an IRQ triggers, CPU jumps to 0x00000018. Our minimal BIOS stub saves r0-r3, r12, lr,
  // calls [0x03007FFC], then restores and returns via subs pc, lr, #4.
  init {
    installMinimalBiosStub()
    reset()
  }

  private fun installMinimalBiosStub() {
    bios.fill(0)
    // 0x00: B 0x000000E0 (reset stub if ever jumped to)
    // 0x18 (IRQ vector):
    val irqStub = intArrayOf(
      0xE92D500F.toInt(), // 0x18: STMFD sp!, {r0-r3, r12, lr}
      0xE3A00301.toInt(), // 0x1C: MOV r0, #0x04000000
      0xE28FE000.toInt(), // 0x20: ADD lr, pc, #0
      0xE510F004.toInt(), // 0x24: LDR pc, [r0, #-4]  (loads 0x03FFFFFC -> mirrored to 0x03007FFC!)
      0xE8BD500F.toInt(), // 0x28: LDMFD sp!, {r0-r3, r12, lr}
      0xE25EF004.toInt(), // 0x2C: SUBS pc, lr, #4
    )
    var addr = 0x18
    for (word in irqStub) {
      bios[addr] = (word and 0xFF).toByte()
      bios[addr + 1] = ((word ushr 8) and 0xFF).toByte()
      bios[addr + 2] = ((word ushr 16) and 0xFF).toByte()
      bios[addr + 3] = ((word ushr 24) and 0xFF).toByte()
      addr += 4
    }
  }

  fun loadRom(romBytes: ByteArray, detectedSaveType: GbaSaveType) {
    rom = romBytes
    romSize = romBytes.size
    saveType = detectedSaveType
    sram.fill(0xFF.toByte())
    sramDirty = false
    reset()
  }

  fun loadSaveBytes(bytes: ByteArray) {
    sram.fill(0xFF.toByte())
    val len = minOf(bytes.size, sram.size)
    bytes.copyInto(sram, 0, 0, len)
    sramDirty = false
  }

  fun exportSaveBytes(): ByteArray {
    val size = when (saveType) {
      GbaSaveType.NONE -> 0
      GbaSaveType.SRAM -> 32 * 1024
      GbaSaveType.EEPROM -> 8 * 1024
      GbaSaveType.FLASH_64K -> 64 * 1024
      GbaSaveType.FLASH_128K -> 128 * 1024
    }
    return if (size == 0) ByteArray(0) else sram.copyOf(size)
  }

  fun reset() {
    ewram.fill(0)
    iwram.fill(0)
    io.fill(0)
    palette.fill(0)
    palette15.fill(0)
    vram.fill(0)
    oam.fill(0)
    waveRam[0].fill(0)
    waveRam[1].fill(0)
    psgChannelMask = 0
    keyInput = 0x03FF
    flashState = 0
    flashBank = 0
    flashIdMode = false
    dmaSrcLatch.fill(0)
    dmaDstLatch.fill(0)
    dmaCntLatch.fill(0)
    timerReload.fill(0)
    timerCounter.fill(0)
    timerSubCycles.fill(0)
    timerControl.fill(0)
    activeTimersMask = 0
    timerIrqMask = 0
    activeDmaMask = 0
    imeEnabled = false
    ieReg = 0
    ifReg = 0
    anyPendingIrq = false

    // Default GBA post-BIOS I/O register values
    writeIo16Raw(0x000, 0x0080) // DISPCNT forced blank off / default
    writeIo16Raw(0x020, 0x0100) // BG2PA = 1.0
    writeIo16Raw(0x026, 0x0100) // BG2PD = 1.0
    writeIo16Raw(0x030, 0x0100) // BG3PA = 1.0
    writeIo16Raw(0x036, 0x0100) // BG3PD = 1.0
    writeIo16Raw(0x088, 0x0200) // SOUNDBIAS
    writeIo16Raw(0x130, 0x03FF) // KEYINPUT
  }

  fun syncCachedState() {
    ieReg = readIo16Raw(0x200)
    ifReg = readIo16Raw(0x202)
    imeEnabled = (readIo16Raw(0x208) and 1) != 0
    anyPendingIrq = (ieReg and ifReg) != 0
    var tMask = 0
    var tIrq = 0
    for (ch in 0..3) {
      val ctrl = timerControl[ch]
      if ((ctrl and 0x0080) != 0) {
        tMask = tMask or (1 shl ch)
        if ((ctrl and 0x0040) != 0) tIrq = tIrq or (1 shl ch)
      }
    }
    activeTimersMask = tMask
    timerIrqMask = tIrq
    var dMask = 0
    for (ch in 0..3) {
      if ((readIo16Raw(0x0BA + ch * 12) and 0x8000) != 0) {
        dMask = dMask or (1 shl ch)
      }
    }
    activeDmaMask = dMask
    for (i in 0 until 512) {
      val off = i * 2
      palette15[i] = ((palette[off].toInt() and 0xFF) or ((palette[off + 1].toInt() and 0xFF) shl 8)) and 0x7FFF
    }
  }

  private fun updateIrqFlags() {
    anyPendingIrq = (ieReg and ifReg) != 0
  }

  fun setButtonState(button: GbaButton, pressed: Boolean) {
    keyInput = if (pressed) {
      keyInput and button.mask.inv()
    } else {
      keyInput or button.mask
    }
  }

  fun requestIrq(flagMask: Int) {
    val curIf = ifReg or flagMask
    ifReg = curIf
    writeIo16Raw(0x202, curIf)
    updateIrqFlags()
    if (anyPendingIrq) {
      onIrqPending?.invoke()
    }
  }

  fun read8(address: Int): Int {
    val region = address ushr 24
    if (region == 0x03) return iwram[address and 0x7FFF].toInt() and 0xFF
    if (region == 0x02) return ewram[address and 0x3FFFF].toInt() and 0xFF
    if (region in 0x08..0x0D) {
      val off = address and 0x01FFFFFF
      return if (off < romSize) rom[off].toInt() and 0xFF else ((address ushr 1) and 0xFF)
    }
    return when (region) {
      0x00 -> if ((address and 0xFFFFFF) < bios.size) bios[address and 0x3FFF].toInt() and 0xFF else 0
      0x04 -> {
        val reg = address and 0x3FF
        when (reg) {
          in 0x090..0x09F -> waveRam[cpuWaveBank()][reg - 0x090].toInt() and 0xFF
          0x084 -> psgChannelMask and 0x0F or (io[0x084].toInt() and 0x80)
          0x130 -> keyInput and 0xFF
          0x131 -> (keyInput ushr 8) and 0x03
          else -> io[reg].toInt() and 0xFF
        }
      }
      0x05 -> palette[address and 0x3FF].toInt() and 0xFF
      0x06 -> {
        var off = address and 0x1FFFF
        if (off >= 0x18000) off -= 0x8000
        vram[off].toInt() and 0xFF
      }
      0x07 -> oam[address and 0x3FF].toInt() and 0xFF
      0x0E, 0x0F -> readSram8(address)
      else -> 0
    }
  }

  fun read16(address: Int): Int {
    val aligned = address and 1.inv()
    val region = aligned ushr 24
    if (region == 0x03) {
      val off = aligned and 0x7FFF
      return (iwram[off].toInt() and 0xFF) or ((iwram[off + 1].toInt() and 0xFF) shl 8)
    }
    if (region == 0x02) {
      val off = aligned and 0x3FFFF
      return (ewram[off].toInt() and 0xFF) or ((ewram[off + 1].toInt() and 0xFF) shl 8)
    }
    if (region in 0x08..0x0D) {
      val off = aligned and 0x01FFFFFF
      return if (off + 1 < romSize) {
        (rom[off].toInt() and 0xFF) or ((rom[off + 1].toInt() and 0xFF) shl 8)
      } else if (off < romSize) {
        rom[off].toInt() and 0xFF
      } else {
        (aligned ushr 1) and 0xFFFF
      }
    }
    return when (region) {
      0x00 -> read16From(bios, aligned and 0x3FFF)
      0x04 -> {
        val reg = aligned and 0x3FF
        when (reg) {
          in 0x090..0x09E -> read16From(waveRam[cpuWaveBank()], reg - 0x090)
          0x084 -> (readIo16Raw(0x084) and 0x0080) or (psgChannelMask and 0x0F)
          0x130 -> keyInput and 0x3FF
          0x100, 0x104, 0x108, 0x10C -> timerCounter[(reg - 0x100) ushr 2] and 0xFFFF
          else -> read16From(io, reg)
        }
      }
      0x05 -> read16From(palette, aligned and 0x3FF)
      0x06 -> {
        var off = aligned and 0x1FFFF
        if (off >= 0x18000) off -= 0x8000
        read16From(vram, off)
      }
      0x07 -> read16From(oam, aligned and 0x3FF)
      0x0E, 0x0F -> {
        val b = readSram8(aligned)
        b or (b shl 8)
      }
      else -> 0
    }
  }

  fun read16Signed(address: Int): Int {
    val v = read16(address)
    return if ((v and 0x8000) != 0) v or 0xFFFF0000.toInt() else v
  }

  fun read32(address: Int): Int {
    val aligned = address and 3.inv()
    val region = aligned ushr 24
    if (region == 0x03) {
      val off = aligned and 0x7FFF
      val buf = iwram
      return (buf[off].toInt() and 0xFF) or
        ((buf[off + 1].toInt() and 0xFF) shl 8) or
        ((buf[off + 2].toInt() and 0xFF) shl 16) or
        ((buf[off + 3].toInt() and 0xFF) shl 24)
    }
    if (region == 0x02) {
      val off = aligned and 0x3FFFF
      val buf = ewram
      return (buf[off].toInt() and 0xFF) or
        ((buf[off + 1].toInt() and 0xFF) shl 8) or
        ((buf[off + 2].toInt() and 0xFF) shl 16) or
        ((buf[off + 3].toInt() and 0xFF) shl 24)
    }
    if (region in 0x08..0x0D) {
      val off = aligned and 0x01FFFFFF
      if (off + 3 < romSize) {
        val buf = rom
        return (buf[off].toInt() and 0xFF) or
          ((buf[off + 1].toInt() and 0xFF) shl 8) or
          ((buf[off + 2].toInt() and 0xFF) shl 16) or
          ((buf[off + 3].toInt() and 0xFF) shl 24)
      }
      return read16(aligned) or (read16(aligned + 2) shl 16)
    }
    return when (region) {
      0x00 -> read32From(bios, aligned and 0x3FFF)
      0x04 -> {
        val reg = aligned and 0x3FF
        if (reg == 0x130) {
          (keyInput and 0x3FF) or (readIo16Raw(0x132) shl 16)
        } else {
          read16(aligned) or (read16(aligned + 2) shl 16)
        }
      }
      0x05 -> read32From(palette, aligned and 0x3FF)
      0x06 -> {
        var off = aligned and 0x1FFFF
        if (off >= 0x18000) off -= 0x8000
        read32From(vram, off)
      }
      0x07 -> read32From(oam, aligned and 0x3FF)
      0x0E, 0x0F -> {
        val b = readSram8(aligned)
        b or (b shl 8) or (b shl 16) or (b shl 24)
      }
      else -> 0
    }
  }

  /** Fast instruction fetch for Thumb opcodes in ROM / IWRAM / EWRAM. */
  fun fetch16(address: Int): Int {
    val region = address ushr 24
    if (region in 0x08..0x0D) {
      val off = address and 0x01FFFFFE
      if (off + 1 < romSize) {
        return (rom[off].toInt() and 0xFF) or ((rom[off + 1].toInt() and 0xFF) shl 8)
      }
    } else if (region == 0x03) {
      val off = address and 0x7FFE
      return (iwram[off].toInt() and 0xFF) or ((iwram[off + 1].toInt() and 0xFF) shl 8)
    } else if (region == 0x02) {
      val off = address and 0x3FFFE
      return (ewram[off].toInt() and 0xFF) or ((ewram[off + 1].toInt() and 0xFF) shl 8)
    }
    return read16(address)
  }

  /** Fast instruction fetch for ARM opcodes in ROM / IWRAM / EWRAM. */
  fun fetch32(address: Int): Int {
    val region = address ushr 24
    if (region in 0x08..0x0D) {
      val off = address and 0x01FFFFFC
      if (off + 3 < romSize) {
        return (rom[off].toInt() and 0xFF) or
          ((rom[off + 1].toInt() and 0xFF) shl 8) or
          ((rom[off + 2].toInt() and 0xFF) shl 16) or
          ((rom[off + 3].toInt() and 0xFF) shl 24)
      }
    } else if (region == 0x03) {
      val off = address and 0x7FFC
      return (iwram[off].toInt() and 0xFF) or
        ((iwram[off + 1].toInt() and 0xFF) shl 8) or
        ((iwram[off + 2].toInt() and 0xFF) shl 16) or
        ((iwram[off + 3].toInt() and 0xFF) shl 24)
    } else if (region == 0x02) {
      val off = address and 0x3FFFC
      return (ewram[off].toInt() and 0xFF) or
        ((ewram[off + 1].toInt() and 0xFF) shl 8) or
        ((ewram[off + 2].toInt() and 0xFF) shl 16) or
        ((ewram[off + 3].toInt() and 0xFF) shl 24)
    }
    return read32(address)
  }

  fun write8(address: Int, value: Int) {
    val v = value and 0xFF
    val region = address ushr 24
    if (region == 0x03) {
      iwram[address and 0x7FFF] = v.toByte()
      return
    }
    if (region == 0x02) {
      ewram[address and 0x3FFFF] = v.toByte()
      return
    }
    when (region) {
      0x04 -> writeIo8(address and 0x3FF, v)
      0x05 -> {
        // GBA 8-bit writes to Palette/VRAM write both bytes of the halfword
        val off = address and 0x3FE
        palette[off] = v.toByte()
        palette[off + 1] = v.toByte()
        palette15[off ushr 1] = (v or (v shl 8)) and 0x7FFF
      }
      0x06 -> {
        var off = address and 0x1FFFE
        if (off >= 0x18000) off -= 0x8000
        // Bitmap modes allow 8-bit VRAM writes below 0x14000, GBA hardware duplicates byte
        vram[off] = v.toByte()
        vram[off + 1] = v.toByte()
      }
      0x0E, 0x0F -> writeSram8(address, v)
    }
  }

  fun write16(address: Int, value: Int) {
    val aligned = address and 1.inv()
    val v = value and 0xFFFF
    val region = aligned ushr 24
    if (region == 0x03) {
      val off = aligned and 0x7FFF
      iwram[off] = v.toByte()
      iwram[off + 1] = (v ushr 8).toByte()
      return
    }
    if (region == 0x02) {
      val off = aligned and 0x3FFFF
      ewram[off] = v.toByte()
      ewram[off + 1] = (v ushr 8).toByte()
      return
    }
    when (region) {
      0x04 -> writeIo16(aligned and 0x3FF, v)
      0x05 -> {
        val off = aligned and 0x3FF
        write16To(palette, off, v)
        palette15[off ushr 1] = v and 0x7FFF
      }
      0x06 -> {
        var off = aligned and 0x1FFFF
        if (off >= 0x18000) off -= 0x8000
        write16To(vram, off, v)
      }
      0x07 -> write16To(oam, aligned and 0x3FF, v)
      0x0E, 0x0F -> writeSram8(aligned, v and 0xFF)
    }
  }

  fun write32(address: Int, value: Int) {
    val aligned = address and 3.inv()
    val region = aligned ushr 24
    if (region == 0x03) {
      val off = aligned and 0x7FFF
      val buf = iwram
      buf[off] = value.toByte()
      buf[off + 1] = (value ushr 8).toByte()
      buf[off + 2] = (value ushr 16).toByte()
      buf[off + 3] = (value ushr 24).toByte()
      return
    }
    if (region == 0x02) {
      val off = aligned and 0x3FFFF
      val buf = ewram
      buf[off] = value.toByte()
      buf[off + 1] = (value ushr 8).toByte()
      buf[off + 2] = (value ushr 16).toByte()
      buf[off + 3] = (value ushr 24).toByte()
      return
    }
    when (region) {
      0x04 -> {
        val reg = aligned and 0x3FF
        if (reg == 0x0A0) {
          onFifoWrite?.invoke(0, value)
        } else if (reg == 0x0A4) {
          onFifoWrite?.invoke(1, value)
        } else {
          writeIo16(reg, value and 0xFFFF)
          writeIo16((reg + 2) and 0x3FF, value ushr 16)
        }
      }
      0x05 -> {
        val off = aligned and 0x3FF
        write32To(palette, off, value)
        val idx = off ushr 1
        palette15[idx] = value and 0x7FFF
        palette15[idx + 1] = (value ushr 16) and 0x7FFF
      }
      0x06 -> {
        var off = aligned and 0x1FFFF
        if (off >= 0x18000) off -= 0x8000
        write32To(vram, off, value)
      }
      0x07 -> write32To(oam, aligned and 0x3FF, value)
      0x0E, 0x0F -> writeSram8(aligned, value and 0xFF)
    }
  }

  private fun writeIo8(reg: Int, value: Int) {
    when (reg) {
      0x202 -> {
        val cur = io[0x202].toInt() and 0xFF
        io[0x202] = (cur and value.inv()).toByte()
        ifReg = readIo16Raw(0x202)
        updateIrqFlags()
      }
      0x203 -> {
        val cur = io[0x203].toInt() and 0xFF
        io[0x203] = (cur and value.inv()).toByte()
        ifReg = readIo16Raw(0x202)
        updateIrqFlags()
      }
      0x301 -> {
        io[0x301] = value.toByte()
        onHaltRequested?.invoke()
      }
      in 0x090..0x09F -> {
        waveRam[cpuWaveBank()][reg - 0x090] = value.toByte()
      }
      else -> {
        val old16 = readIo16Raw(reg and 1.inv())
        val new16 = if ((reg and 1) == 0) {
          (old16 and 0xFF00) or (value and 0xFF)
        } else {
          (old16 and 0x00FF) or ((value and 0xFF) shl 8)
        }
        writeIo16(reg and 1.inv(), new16)
      }
    }
  }

  private fun writeIo16(reg: Int, value: Int) {
    when (reg) {
      // IE
      0x200 -> {
        ieReg = value and 0xFFFF
        writeIo16Raw(0x200, ieReg)
        updateIrqFlags()
      }
      // IF: Writing 1 bits acknowledges/clears interrupts
      0x202 -> {
        val cur = ifReg and value.inv()
        ifReg = cur
        writeIo16Raw(0x202, cur)
        updateIrqFlags()
      }
      // IME
      0x208 -> {
        imeEnabled = (value and 1) != 0
        writeIo16Raw(0x208, value)
      }
      // DISPSTAT: bits 0..2 are read-only
      0x004 -> {
        val ro = readIo16Raw(0x004) and 0x0007
        writeIo16Raw(0x004, (value and 0xFFF8) or ro)
      }
      // VCOUNT & KEYINPUT are read-only
      0x006, 0x130 -> {}
      // DMA0..3 Control
      0x0BA, 0x0C6, 0x0D2, 0x0DE -> {
        val ch = (reg - 0x0BA) / 12
        val prev = readIo16Raw(reg)
        writeIo16Raw(reg, value)
        val bit = 1 shl ch
        if ((value and 0x8000) != 0) {
          activeDmaMask = activeDmaMask or bit
        } else {
          activeDmaMask = activeDmaMask and bit.inv()
        }
        if ((prev and 0x8000) == 0 && (value and 0x8000) != 0) {
          dmaSrcLatch[ch] = readIo32Raw(0x0B0 + ch * 12)
          dmaDstLatch[ch] = readIo32Raw(0x0B4 + ch * 12)
          dmaCntLatch[ch] = readIo16Raw(0x0B8 + ch * 12)
          if (((value ushr 12) and 0x3) == 0) {
            runDmaChannel(ch)
          }
        }
      }
      // Timer reloads
      0x100, 0x104, 0x108, 0x10C -> {
        val ch = (reg - 0x100) ushr 2
        timerReload[ch] = value and 0xFFFF
      }
      // Timer control
      0x102, 0x106, 0x10A, 0x10E -> {
        val ch = (reg - 0x102) ushr 2
        val old = timerControl[ch]
        val v = value and 0xFFFF
        timerControl[ch] = v
        writeIo16Raw(reg, v)
        val bit = 1 shl ch
        if ((v and 0x0080) != 0) {
          activeTimersMask = activeTimersMask or bit
          if ((v and 0x0040) != 0) timerIrqMask = timerIrqMask or bit else timerIrqMask = timerIrqMask and bit.inv()
          if ((old and 0x0080) == 0) {
            timerCounter[ch] = timerReload[ch]
            timerSubCycles[ch] = 0
          }
        } else {
          activeTimersMask = activeTimersMask and bit.inv()
          timerIrqMask = timerIrqMask and bit.inv()
        }
      }
      // Wave RAM
      in 0x090..0x09E -> {
        write16To(waveRam[cpuWaveBank()], reg - 0x090, value)
      }
      // 16-bit FIFO fallback writes
      0x0A0 -> onFifoWrite?.invoke(0, (value and 0xFFFF) or ((value and 0xFFFF) shl 16))
      0x0A4 -> onFifoWrite?.invoke(1, (value and 0xFFFF) or ((value and 0xFFFF) shl 16))
      // SOUNDCNT_H: bits 11 & 15 are write-only FIFO reset bits
      0x082 -> {
        writeIo16Raw(0x082, value and 0x770F)
        onSoundRegWrite?.invoke(0x082, value)
      }
      // Sound channel registers
      in 0x060..0x084 -> {
        writeIo16Raw(reg, value)
        onSoundRegWrite?.invoke(reg, value)
      }
      // HALTCNT
      0x300 -> {
        writeIo16Raw(0x300, value)
        if ((value and 0xFF00) != 0) onHaltRequested?.invoke()
      }
      else -> writeIo16Raw(reg, value)
    }
  }

  private fun cpuWaveBank(): Int = ((readIo16Raw(0x070) ushr 6) and 1) xor 1

  fun runSoundFifoDma(fifoIndex: Int) {
    if ((activeDmaMask and 0x06) == 0) return
    val targetDst = if (fifoIndex == 0) 0x040000A0 else 0x040000A4
    for (ch in 1..2) {
      val ctrlReg = 0x0BA + ch * 12
      val ctrl = readIo16Raw(ctrlReg)
      if ((ctrl and 0x8000) != 0 && ((ctrl ushr 12) and 0x3) == 3) {
        if ((dmaDstLatch[ch] and 0x0FFFFFFC) == targetDst) {
          val srcMode = (ctrl ushr 7) and 0x3
          val srcDelta = when (srcMode) {
            0 -> 4
            1 -> -4
            else -> 0
          }
          var src = dmaSrcLatch[ch]
          val fifoWrite = onFifoWrite
          for (i in 0 until 4) {
            val word = read32(src)
            fifoWrite?.invoke(fifoIndex, word)
            src += srcDelta
          }
          dmaSrcLatch[ch] = src
          if ((ctrl and 0x0200) == 0) {
            writeIo16Raw(ctrlReg, ctrl and 0x7FFF)
            activeDmaMask = activeDmaMask and (1 shl ch).inv()
          }
          if ((ctrl and 0x4000) != 0) {
            requestIrq(1 shl (8 + ch))
          }
        }
      }
    }
  }

  fun runDmaForTiming(timingMode: Int) {
    val mask = activeDmaMask
    if (mask == 0) return
    for (ch in 0..3) {
      if ((mask and (1 shl ch)) == 0) continue
      val ctrl = readIo16Raw(0x0BA + ch * 12)
      if ((ctrl and 0x8000) != 0 && ((ctrl ushr 12) and 0x3) == timingMode) {
        runDmaChannel(ch)
      }
    }
  }

  private fun runDmaChannel(ch: Int) {
    val ctrlReg = 0x0BA + ch * 12
    val ctrl = readIo16Raw(ctrlReg)
    if ((ctrl and 0x8000) == 0) return

    val is32 = (ctrl and 0x0400) != 0
    val stepBytes = if (is32) 4 else 2
    val rawCount = dmaCntLatch[ch] and (if (ch == 3) 0xFFFF else 0x3FFF)
    val count = if (rawCount == 0) (if (ch == 3) 0x10000 else 0x4000) else rawCount

    val dstMode = (ctrl ushr 5) and 0x3
    val srcMode = (ctrl ushr 7) and 0x3
    val srcDelta = when (srcMode) {
      0 -> stepBytes
      1 -> -stepBytes
      else -> 0
    }
    val dstDelta = when (dstMode) {
      0, 3 -> stepBytes
      1 -> -stepBytes
      else -> 0
    }

    var src = dmaSrcLatch[ch]
    var dst = dmaDstLatch[ch]
    val totalBytes = count * stepBytes
    val fastCopied = (srcDelta == stepBytes && dstDelta == stepBytes) &&
      tryBulkDmaCopy(src, dst, totalBytes, is32)

    if (fastCopied) {
      src += totalBytes
      dst += totalBytes
    } else {
      for (i in 0 until count) {
        if (is32) {
          write32(dst, read32(src))
        } else {
          write16(dst, read16(src))
        }
        src += srcDelta
        dst += dstDelta
      }
    }

    dmaSrcLatch[ch] = src
    dmaDstLatch[ch] = if (dstMode == 3) readIo32Raw(0x0B4 + ch * 12) else dst

    val repeat = (ctrl and 0x0200) != 0
    val timing = (ctrl ushr 12) and 0x3
    if (!repeat || timing == 0) {
      writeIo16Raw(ctrlReg, ctrl and 0x7FFF)
      activeDmaMask = activeDmaMask and (1 shl ch).inv()
    } else {
      dmaCntLatch[ch] = readIo16Raw(0x0B8 + ch * 12)
    }

    if ((ctrl and 0x4000) != 0) {
      requestIrq(1 shl (8 + ch))
    }
  }

  private fun tryBulkDmaCopy(src: Int, dst: Int, totalBytes: Int, is32: Boolean): Boolean {
    if (totalBytes <= 0) return false
    val alignMask = if (is32) 3.inv() else 1.inv()
    val sAddr = src and alignMask
    val dAddr = dst and alignMask

    val srcRegion = sAddr ushr 24
    val srcArr: ByteArray
    val srcOff: Int
    when (srcRegion) {
      0x02 -> { srcArr = ewram; srcOff = sAddr and 0x3FFFF }
      0x03 -> { srcArr = iwram; srcOff = sAddr and 0x7FFF }
      0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D -> {
        srcArr = rom
        srcOff = sAddr and 0x01FFFFFF
        if (srcOff + totalBytes > romSize) return false
      }
      else -> return false
    }
    if (srcOff + totalBytes > srcArr.size) return false

    val dstRegion = dAddr ushr 24
    val dstArr: ByteArray
    val dstOff: Int
    when (dstRegion) {
      0x02 -> { dstArr = ewram; dstOff = dAddr and 0x3FFFF }
      0x03 -> { dstArr = iwram; dstOff = dAddr and 0x7FFF }
      0x06 -> {
        val raw = dAddr and 0x1FFFF
        if (raw >= 0x18000 || raw + totalBytes > 0x18000) return false
        dstArr = vram
        dstOff = raw
      }
      0x07 -> { dstArr = oam; dstOff = dAddr and 0x3FF }
      else -> return false
    }
    if (dstOff + totalBytes > dstArr.size) return false
    if (srcArr === dstArr) return false // Safe against overlapping self-copies

    System.arraycopy(srcArr, srcOff, dstArr, dstOff, totalBytes)
    return true
  }

  fun tickTimers(cycles: Int) {
    val mask = activeTimersMask
    if (mask == 0) return

    var prevOverflow = false
    for (ch in 0..3) {
      if ((mask and (1 shl ch)) == 0) {
        prevOverflow = false
        continue
      }
      val ctrl = timerControl[ch]
      val cascade = ch > 0 && (ctrl and 0x0004) != 0
      var inc = 0
      if (cascade) {
        if (prevOverflow) inc = 1
      } else {
        val prescalerIdx = ctrl and 0x03
        val shift = PRESCALER_SHIFTS[prescalerIdx]
        val total = timerSubCycles[ch] + cycles
        inc = total ushr shift
        timerSubCycles[ch] = total and PRESCALER_MASKS[prescalerIdx]
      }

      prevOverflow = false
      if (inc > 0) {
        var next = timerCounter[ch] + inc
        while (next >= 0x10000) {
          prevOverflow = true
          next = timerReload[ch] + (next - 0x10000)
          if ((ctrl and 0x0040) != 0) {
            requestIrq(1 shl (3 + ch))
          }
          if (ch <= 1) {
            onTimerOverflow?.invoke(ch)
          }
        }
        timerCounter[ch] = next
      }
    }
  }

  private fun readSram8(address: Int): Int {
    val off = address and 0xFFFF
    if (saveType == GbaSaveType.FLASH_64K || saveType == GbaSaveType.FLASH_128K) {
      if (flashIdMode) {
        return when (off) {
          0 -> if (saveType == GbaSaveType.FLASH_128K) 0x62 else 0xBF
          1 -> if (saveType == GbaSaveType.FLASH_128K) 0x13 else 0xD4
          else -> 0xFF
        }
      }
      return sram[(flashBank shl 16) or off].toInt() and 0xFF
    }
    return sram[off and 0x7FFF].toInt() and 0xFF
  }

  private fun writeSram8(address: Int, value: Int) {
    val off = address and 0xFFFF
    if (saveType == GbaSaveType.FLASH_64K || saveType == GbaSaveType.FLASH_128K) {
      when (flashState) {
        0 -> if (off == 0x5555 && value == 0xAA) flashState = 1
        1 -> if (off == 0x2AAA && value == 0x55) flashState = 2 else flashState = 0
        2 -> {
          if (off == 0x5555) {
            when (value) {
              0x90 -> { flashIdMode = true; flashState = 0 }
              0xF0 -> { flashIdMode = false; flashState = 0 }
              0x80 -> flashState = 3
              0xA0 -> flashState = 4
              0xB0 -> flashState = 5
              else -> flashState = 0
            }
          } else {
            flashState = 0
          }
        }
        3 -> { // Erase prefix
          if (off == 0x5555 && value == 0xAA) flashState = 6 else flashState = 0
        }
        6 -> {
          if (off == 0x2AAA && value == 0x55) flashState = 7 else flashState = 0
        }
        7 -> {
          if (off == 0x5555 && value == 0x10) {
            sram.fill(0xFF.toByte())
            sramDirty = true
          } else if (value == 0x30) {
            val sectorBase = ((flashBank shl 16) or (off and 0xF000))
            sram.fill(0xFF.toByte(), sectorBase, minOf(sectorBase + 4096, sram.size))
            sramDirty = true
          }
          flashState = 0
        }
        4 -> { // Single byte program
          sram[(flashBank shl 16) or off] = value.toByte()
          sramDirty = true
          flashState = 0
        }
        5 -> { // Bank switch (128KB Flash)
          if (off == 0x0000) flashBank = value and 1
          flashState = 0
        }
        else -> flashState = 0
      }
      return
    }
    sram[off and 0x7FFF] = value.toByte()
    sramDirty = true
  }

  fun readIo16Raw(reg: Int): Int {
    val r = reg and 0x3FE
    return (io[r].toInt() and 0xFF) or ((io[r + 1].toInt() and 0xFF) shl 8)
  }

  fun readIo32Raw(reg: Int): Int {
    val r = reg and 0x3FC
    return (io[r].toInt() and 0xFF) or
      ((io[r + 1].toInt() and 0xFF) shl 8) or
      ((io[r + 2].toInt() and 0xFF) shl 16) or
      ((io[r + 3].toInt() and 0xFF) shl 24)
  }

  fun writeIo16Raw(reg: Int, value: Int) {
    val r = reg and 0x3FE
    io[r] = (value and 0xFF).toByte()
    io[r + 1] = ((value ushr 8) and 0xFF).toByte()
  }

  private fun read16From(buf: ByteArray, off: Int): Int =
    (buf[off].toInt() and 0xFF) or ((buf[off + 1].toInt() and 0xFF) shl 8)

  private fun read32From(buf: ByteArray, off: Int): Int =
    (buf[off].toInt() and 0xFF) or
      ((buf[off + 1].toInt() and 0xFF) shl 8) or
      ((buf[off + 2].toInt() and 0xFF) shl 16) or
      ((buf[off + 3].toInt() and 0xFF) shl 24)

  private fun write16To(buf: ByteArray, off: Int, value: Int) {
    buf[off] = (value and 0xFF).toByte()
    buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
  }

  private fun write32To(buf: ByteArray, off: Int, value: Int) {
    buf[off] = (value and 0xFF).toByte()
    buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
    buf[off + 2] = ((value ushr 16) and 0xFF).toByte()
    buf[off + 3] = ((value ushr 24) and 0xFF).toByte()
  }
}
