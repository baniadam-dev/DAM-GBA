package com.example.gba

/**
 * Top-level GBA Console System coordinating CPU, MMU, PPU, APU, BIOS HLE,
 * scanline timing (228 lines x 1232 cycles), DMA, Timers, and Save States.
 */
class GbaSystem {

  companion object {
    const val CYCLES_PER_SCANLINE = 1232
    const val VISIBLE_CYCLES = 960
    const val TOTAL_SCANLINES = 228
    const val VBLANK_START_LINE = 160
  }

  val memory = GbaMemory()
  val cpu = Arm7TdmiCpu(memory)
  val biosHle = GbaBiosHle(memory, cpu)
  val ppu = GbaPpu(memory)
  val apu = GbaApu(memory)

  var currentScanline: Int = 0
    private set

  var romLoaded: Boolean = false
    private set

  var currentHeader: GbaRomHeader? = null
    private set

  init {
    cpu.biosHle = biosHle
    memory.onHaltRequested = { cpu.halted = true }
    memory.onIrqPending = {
      // Check if an IRQ wakes HALT / IntrWait immediately when IRQ handler finishes
      if (cpu.halted && !biosHle.isWaitingForIrq) {
        val ie = memory.readIo16Raw(0x200)
        val irqF = memory.readIo16Raw(0x202)
        if ((ie and irqF) != 0) cpu.halted = false
      }
    }
  }

  fun loadRom(romBytes: ByteArray, fileName: String, sramBytes: ByteArray? = null): GbaRomHeader {
    val header = GbaHeaderParser.parse(romBytes, fileName)
    memory.loadRom(romBytes, header.saveType)
    if (sramBytes != null && sramBytes.isNotEmpty()) {
      memory.loadSaveBytes(sramBytes)
    }
    reset()
    romLoaded = true
    currentHeader = header
    return header
  }

  fun reset() {
    memory.reset()
    biosHle.reset()
    ppu.reset()
    apu.reset()
    cpu.reset(0x08000000)
    currentScanline = 0
  }

  fun setButton(button: GbaButton, pressed: Boolean) {
    memory.setButtonState(button, pressed)
    if (pressed) {
      val keyCnt = memory.readIo16Raw(0x132)
      if ((keyCnt and 0x4000) != 0) {
        val pressedMask = memory.keyInput.inv() and 0x03FF
        val reqMask = keyCnt and 0x03FF
        val isAnd = (keyCnt and 0x8000) != 0
        val triggered = if (isAnd) (pressedMask and reqMask) == reqMask else (pressedMask and reqMask) != 0
        if (triggered) {
          memory.requestIrq(1 shl 12)
        }
      }
    }
  }

  /**
   * Executes exactly one full GBA video frame (228 scanlines = ~280,896 CPU cycles).
   * If renderVideo is false (e.g. during fast-forward skipped frames), skips pixel rendering.
   */
  fun runFrame(renderVideo: Boolean = true) {
    if (!romLoaded) return

    ppu.onFrameStart()

    for (line in 0 until TOTAL_SCANLINES) {
      currentScanline = line
      memory.writeIo16Raw(0x006, line)

      val isVBlank = line in VBLANK_START_LINE until (TOTAL_SCANLINES - 1)
      var dispstat = memory.readIo16Raw(0x004) and 0xFFF8
      if (isVBlank) dispstat = dispstat or 0x0001

      val vcountTarget = (dispstat ushr 8) and 0xFF
      if (line == vcountTarget) {
        dispstat = dispstat or 0x0004
        memory.writeIo16Raw(0x004, dispstat)
        if ((dispstat and 0x0020) != 0) {
          memory.requestIrq(1 shl 2) // VCount match IRQ
        }
      } else {
        memory.writeIo16Raw(0x004, dispstat)
      }

      if (line == VBLANK_START_LINE) {
        // Trigger VBlank IRQ & VBlank DMA
        if ((dispstat and 0x0008) != 0) {
          memory.requestIrq(1 shl 0)
        }
        memory.runDmaForTiming(1)
      }

      // Run HDraw (960 cycles)
      runCycles(VISIBLE_CYCLES)

      // Render visible scanline at start of HBlank
      if (renderVideo && line < VBLANK_START_LINE) {
        ppu.renderScanline(line)
      }

      // Enter HBlank
      dispstat = memory.readIo16Raw(0x004) or 0x0002
      memory.writeIo16Raw(0x004, dispstat)
      if (line < VBLANK_START_LINE) {
        if ((dispstat and 0x0010) != 0) {
          memory.requestIrq(1 shl 1)
        }
        memory.runDmaForTiming(2) // HBlank DMA
      }

      // Run HBlank (272 cycles)
      runCycles(CYCLES_PER_SCANLINE - VISIBLE_CYCLES)
    }

    apu.flushToTrack()
  }

  private fun runCycles(budget: Int) {
    var elapsed = 0
    val mem = memory
    val audio = apu
    val processor = cpu

    while (elapsed < budget) {
      if (processor.halted) {
        processor.checkAndHandleIrq()
        if (processor.halted) {
          val rem = budget - elapsed
          val timersActive = mem.activeTimersMask != 0
          val audioTimersActive = (mem.activeTimersMask and 0x03) != 0
          val jump = if (mem.timerIrqMask == 0 && !audioTimersActive) {
            rem
          } else {
            minOf(rem, 64)
          }
          elapsed += jump
          if (timersActive) {
            mem.tickTimers(jump)
          }
          audio.stepCycles(jump)
          continue
        }
      }

      val timersActive = mem.activeTimersMask != 0
      val sliceLimit = minOf(budget - elapsed, if (timersActive) 64 else 256)
      val ran = processor.runBatch(sliceLimit, timersActive)
      elapsed += ran
      if (timersActive) {
        mem.tickTimers(ran)
      }
      audio.stepCycles(ran)
    }
  }

  fun captureSaveState(): ByteArray =
    GbaSaveState.capture(memory, cpu, ppu, biosHle, currentScanline)

  fun restoreSaveState(bytes: ByteArray) {
    apu.reset()
    currentScanline = GbaSaveState.restore(bytes, memory, cpu, ppu, biosHle)
  }
}
