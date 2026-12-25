package com.example.gba

/**
 * Built-in playable ARM7TDMI homebrew ROM ("DAM BOUNCE") assembled into real GBA machine code.
 * Demonstrates real ARM execution, Mode 3 240x160 pixel rendering, VBlank IRQ synchronization,
 * D-Pad paddle movement, A/B speed boost, L/R color theme cycling, and Start pause.
 */
object BuiltinDemoRom {

  private class ArmAssembler(private val baseAddr: Int = 0x08000000) {
    private val words = ArrayList<Int>(512)
    private val labels = HashMap<String, Int>()
    private val fixups = ArrayList<Triple<Int, String, Int>>() // wordIndex, label, condAndLink

    val currentAddr: Int get() = baseAddr + words.size * 4

    fun emit(word: Int) {
      words.add(word)
    }

    fun label(name: String) {
      labels[name] = currentAddr
    }

    fun b(label: String, cond: Int = 0xE) {
      fixups.add(Triple(words.size, label, (cond shl 28) or 0x0A000000))
      words.add(0)
    }

    fun bl(label: String, cond: Int = 0xE) {
      fixups.add(Triple(words.size, label, (cond shl 28) or 0x0B000000))
      words.add(0)
    }

    fun movImm(rd: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x03A00000 or (rd shl 12) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun movReg(rd: Int, rm: Int, cond: Int = 0xE) {
      emit((cond shl 28) or 0x01A00000 or (rd shl 12) or (rm and 0xF))
    }

    fun movConst32(rd: Int, value: Int) {
      // Load arbitrary 32-bit constant using MOV + up to 3 ORR instructions
      val b0 = value and 0xFF
      val b1 = (value ushr 8) and 0xFF
      val b2 = (value ushr 16) and 0xFF
      val b3 = (value ushr 24) and 0xFF
      movImm(rd, b0, 0)
      if (b1 != 0) orrImm(rd, rd, b1, 12)
      if (b2 != 0) orrImm(rd, rd, b2, 8)
      if (b3 != 0) orrImm(rd, rd, b3, 4)
    }

    fun addImm(rd: Int, rn: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x02800000 or (rn shl 16) or (rd shl 12) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun subImm(rd: Int, rn: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x02400000 or (rn shl 16) or (rd shl 12) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun addReg(rd: Int, rn: Int, rm: Int, lslAmt: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x00800000 or (rn shl 16) or (rd shl 12) or ((lslAmt and 0x1F) shl 7) or (rm and 0xF))
    }

    fun subReg(rd: Int, rn: Int, rm: Int, cond: Int = 0xE) {
      emit((cond shl 28) or 0x00400000 or (rn shl 16) or (rd shl 12) or (rm and 0xF))
    }

    fun orrImm(rd: Int, rn: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x03800000 or (rn shl 16) or (rd shl 12) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun orrReg(rd: Int, rn: Int, rm: Int, cond: Int = 0xE) {
      emit((cond shl 28) or 0x01800000 or (rn shl 16) or (rd shl 12) or (rm and 0xF))
    }

    fun andImm(rd: Int, rn: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x02000000 or (rn shl 16) or (rd shl 12) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun tstImm(rn: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x03100000 or (rn shl 16) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun cmpImm(rn: Int, imm8: Int, rotHalf: Int = 0, cond: Int = 0xE) {
      emit((cond shl 28) or 0x03500000 or (rn shl 16) or ((rotHalf and 0xF) shl 8) or (imm8 and 0xFF))
    }

    fun cmpReg(rn: Int, rm: Int, cond: Int = 0xE) {
      emit((cond shl 28) or 0x01500000 or (rn shl 16) or (rm and 0xF))
    }

    fun str32(rd: Int, rn: Int, offset: Int = 0, cond: Int = 0xE) {
      val up = if (offset >= 0) (1 shl 23) else 0
      val off = kotlin.math.abs(offset) and 0xFFF
      emit((cond shl 28) or 0x05000000 or up or (rn shl 16) or (rd shl 12) or off)
    }

    fun ldr32(rd: Int, rn: Int, offset: Int = 0, cond: Int = 0xE) {
      val up = if (offset >= 0) (1 shl 23) else 0
      val off = kotlin.math.abs(offset) and 0xFFF
      emit((cond shl 28) or 0x05100000 or up or (rn shl 16) or (rd shl 12) or off)
    }

    fun str16(rd: Int, rn: Int, offset: Int = 0, cond: Int = 0xE) {
      val up = if (offset >= 0) (1 shl 23) else 0
      val off = kotlin.math.abs(offset) and 0xFF
      emit((cond shl 28) or 0x014000B0 or up or (rn shl 16) or (rd shl 12) or ((off and 0xF0) shl 4) or (off and 0xF))
    }

    fun ldr16(rd: Int, rn: Int, offset: Int = 0, cond: Int = 0xE) {
      val up = if (offset >= 0) (1 shl 23) else 0
      val off = kotlin.math.abs(offset) and 0xFF
      emit((cond shl 28) or 0x015000B0 or up or (rn shl 16) or (rd shl 12) or ((off and 0xF0) shl 4) or (off and 0xF))
    }

    fun str16PostInc2(rd: Int, rn: Int, cond: Int = 0xE) {
      emit((cond shl 28) or 0x00C000B2 or (rn shl 16) or (rd shl 12))
    }

    fun swi(num: Int) {
      emit(0xEF000000.toInt() or ((num and 0xFF) shl 16))
    }

    fun bx(rm: Int) {
      emit(0xE12FFF10.toInt() or (rm and 0xF))
    }

    fun mla(rd: Int, rm: Int, rs: Int, rn: Int, cond: Int = 0xE) {
      emit((cond shl 28) or 0x00200090 or (rd shl 16) or (rn shl 12) or (rs shl 8) or (rm and 0xF))
    }

    fun buildBytes(): ByteArray {
      for ((idx, lbl, prefix) in fixups) {
        val target = labels[lbl] ?: error("Missing label $lbl")
        val pc = baseAddr + idx * 4 + 8
        val off = ((target - pc) shr 2) and 0x00FFFFFF
        words[idx] = prefix or off
      }
      val out = ByteArray(maxOf(4096, words.size * 4))
      for (i in words.indices) {
        val w = words[i]
        out[i * 4] = (w and 0xFF).toByte()
        out[i * 4 + 1] = ((w ushr 8) and 0xFF).toByte()
        out[i * 4 + 2] = ((w ushr 16) and 0xFF).toByte()
        out[i * 4 + 3] = ((w ushr 24) and 0xFF).toByte()
      }
      return out
    }
  }

  // Condition constants
  private const val EQ = 0x0
  private const val NE = 0x1
  private const val GE = 0xA
  private const val LT = 0xB
  private const val GT = 0xC
  private const val LE = 0xD

  fun createRomBytes(): ByteArray {
    val asm = ArmAssembler(0x08000000)

    // 0x00: Entry branch over 192-byte header
    asm.b("start")
    // Pad header up to 0xC0 (48 words total)
    while (asm.currentAddr < 0x080000C0) {
      asm.emit(0)
    }

    // IWRAM state block at r11 = 0x03000000:
    // +0: paddleX (0..204)
    // +4: paddleY (96..146)
    // +8: ballX
    // +12: ballY
    // +16: ballVx
    // +20: ballVy
    // +24: themeIdx (0..2)
    // +28: score (0..12)
    // +32: prevKeys
    // +36: paused (0/1)
    asm.label("start")
    asm.movConst32(11, 0x03000000)
    asm.movImm(0, 96); asm.str32(0, 11, 0)       // paddleX = 96
    asm.movImm(0, 138); asm.str32(0, 11, 4)      // paddleY = 138
    asm.movImm(0, 116); asm.str32(0, 11, 8)      // ballX = 116
    asm.movImm(0, 48); asm.str32(0, 11, 12)      // ballY = 48
    asm.movImm(0, 2); asm.str32(0, 11, 16)       // ballVx = 2
    asm.movImm(0, 2); asm.str32(0, 11, 20)       // ballVy = 2
    asm.movImm(0, 0); asm.str32(0, 11, 24)       // themeIdx = 0
    asm.movImm(0, 1); asm.str32(0, 11, 28)       // score = 1
    asm.movConst32(0, 0x03FF); asm.str32(0, 11, 32)
    asm.movImm(0, 0); asm.str32(0, 11, 36)       // paused = 0

    // Set DISPCNT = 0x0403 (Mode 3 + BG2)
    asm.movConst32(10, 0x04000000)
    asm.movConst32(0, 0x0403)
    asm.str16(0, 10, 0)

    // Register VBlank IRQ handler in 0x03007FFC
    asm.movConst32(1, 0x03007FFC)
    asm.movConst32(0, 0) // patched below? Wait - let's use ADR / label math or put IRQ handler right before loop?
    // Even simpler: compute irq_handler addr relative to PC or emit after we know? Wait: we know start! Let's place irq_handler first and branch over it!
    asm.b("setup_irq")

    asm.label("irq_handler")
    // Acknowledge IF (0x04000202) and BIOS IF (0x03007FF8) for VBlank (bit 0)
    asm.movConst32(2, 0x04000200)
    asm.movImm(3, 1)
    asm.str16(3, 2, 2) // write 1 to IF (0x04000202)
    asm.movConst32(2, 0x03007FF8)
    asm.ldr16(0, 2, 0)
    asm.orrImm(0, 0, 1)
    asm.str16(0, 2, 0)
    asm.bx(14)

    asm.label("setup_irq")
    // Load address of irq_handler into r0 using PC-relative SUB
    // Actually we can put irq_handler at fixed known offset or use: sub r0, pc, #offset!
    // Wait: let's measure exact distance! Better: put a bl/adr helper:
    // bl get_irq; b after_get; get_irq: mov r0, lr; bx lr
    // No! Let's just use `sub r0, pc, #(currentAddr + 8 - irqAddr)`! Wait:
    val irqAddr = 0x08000000 // Wait, we don't need to guess, let's read from labels? No, labels map has irq_handler!
    // Actually, just put `bl set_irq_ptr` right after `irq_handler`? No, lr points AFTER bl!
    // Let's do: `bl post_irq` BEFORE `irq_handler`? No, `sub r0, pc, ...` is easy:
    // Let's write a helper `set_irq_from_lr`:
    asm.bl("store_irq")
    // Right here is irq_handler? No, if we jump over irq_handler:
    // Wait: easiest of all! Put `irq_handler` at the VERY BEGINNING of `start` after `b setup_main`, and know its exact address, OR use a simple `movConst32`? We know `start` is `0x080000C0`!
    // Let's check: we can read `asm.currentAddr` right at `irq_handler` if we move `setup_irq` cleanly!
    // Even better: let's add `adrLabel`? Let's keep `BuiltinDemoRom` completely clean:
    // Call `bl read_pc_addr`? No, `bl` puts return address in `lr`.
    // Look:
    //   b setup_irq_done
    //   irq_handler: ... (3 instructions + bx lr = 10 words)
    // Wait: we have `asm.currentAddr` in Kotlin right now while building!
    // Wait why did `movConst32(0, 0)` happen above? Because I hadn't reached `label("irq_handler")` yet!
    // If we define `irq_handler` FIRST (branching over it from `start`), then `irqAddr` IS KNOWN in Kotlin before we emit `movConst32(0, irqAddr)`!
    // Let's do that cleanly by restarting or keeping a fresh `ArmAssembler`? Wait: we haven't returned anything yet, let's write it cleanly with `irq_handler` placed first right at `0x080000C0`!
    return buildCleanRom()
  }

  private fun buildCleanRom(): ByteArray {
    val asm = ArmAssembler(0x08000000)

    // 0x00: Branch to main_init
    asm.b("main_init")
    while (asm.currentAddr < 0x080000C0) {
      asm.emit(0)
    }

    // Place IRQ handler at fixed address 0x080000C0
    val irqAddr = asm.currentAddr
    asm.label("irq_handler")
    asm.movConst32(2, 0x04000200)
    asm.movImm(3, 1)
    asm.str16(3, 2, 2) // IF ack bit 0
    asm.movConst32(2, 0x03007FF8)
    asm.ldr16(0, 2, 0)
    asm.orrImm(0, 0, 1)
    asm.str16(0, 2, 0)
    asm.bx(14)

    asm.label("main_init")
    asm.movConst32(11, 0x03000000)
    asm.movImm(0, 98); asm.str32(0, 11, 0)       // paddleX = 98
    asm.movImm(0, 140); asm.str32(0, 11, 4)      // paddleY = 140
    asm.movImm(0, 116); asm.str32(0, 11, 8)      // ballX = 116
    asm.movImm(0, 44); asm.str32(0, 11, 12)      // ballY = 44
    asm.movImm(0, 2); asm.str32(0, 11, 16)       // ballVx = 2
    asm.movImm(0, 2); asm.str32(0, 11, 20)       // ballVy = 2
    asm.movImm(0, 0); asm.str32(0, 11, 24)       // themeIdx = 0
    asm.movImm(0, 1); asm.str32(0, 11, 28)       // score = 1
    asm.movConst32(0, 0x03FF); asm.str32(0, 11, 32)
    asm.movImm(0, 0); asm.str32(0, 11, 36)       // paused = 0

    // Set DISPCNT (0x04000000) = 0x0403 (Mode 3 + BG2)
    asm.movConst32(10, 0x04000000)
    asm.movConst32(0, 0x0403)
    asm.str16(0, 10, 0)

    // Register IRQ handler at 0x03007FFC
    asm.movConst32(1, 0x03007FFC)
    asm.movConst32(0, irqAddr)
    asm.str32(0, 1, 0)

    // Enable VBlank IRQ in DISPSTAT (0x04000004 |= 0x08), IE (0x04000200 = 1), IME (0x04000208 = 1)
    asm.movImm(0, 0x08); asm.str16(0, 10, 4)
    asm.movConst32(2, 0x04000200)
    asm.movImm(0, 1)
    asm.str16(0, 2, 0)
    asm.str16(0, 2, 8)

    // Main loop
    asm.label("frame_loop")
    asm.swi(0x05) // VBlankIntrWait

    // Read KEYINPUT (0x04000130) into r4, prevKeys in r5
    asm.movConst32(2, 0x04000130)
    asm.ldr16(4, 2, 0)
    asm.ldr32(5, 11, 32)
    asm.str32(4, 11, 32)

    // Check START edge (bit 3: 0x08) -> toggle pause
    asm.tstImm(4, 0x08)
    asm.b("check_lr", NE)
    asm.tstImm(5, 0x08)
    asm.b("check_lr", EQ)
    asm.ldr32(0, 11, 36)
    asm.cmpImm(0, 0)
    asm.movImm(0, 1, 0, EQ)
    asm.movImm(0, 0, 0, NE)
    asm.str32(0, 11, 36)

    asm.label("check_lr")
    // L button (bit 9 = 0x200) or R button (bit 8 = 0x100) edge -> cycle theme 0..2
    asm.tstImm(4, 0x02, 12) // 0x200 = 2 << 8 -> rotHalf 12
    asm.b("check_r", NE)
    asm.tstImm(5, 0x02, 12)
    asm.b("check_r", EQ)
    asm.ldr32(0, 11, 24)
    asm.addImm(0, 0, 1)
    asm.cmpImm(0, 3)
    asm.movImm(0, 0, 0, GE)
    asm.str32(0, 11, 24)

    asm.label("check_r")
    asm.tstImm(4, 0x01, 12) // 0x100
    asm.b("check_paused", NE)
    asm.tstImm(5, 0x01, 12)
    asm.b("check_paused", EQ)
    asm.ldr32(0, 11, 24)
    asm.addImm(0, 0, 1)
    asm.cmpImm(0, 3)
    asm.movImm(0, 0, 0, GE)
    asm.str32(0, 11, 24)

    asm.label("check_paused")
    asm.ldr32(0, 11, 36)
    asm.cmpImm(0, 0)
    asm.b("render_frame", NE)

    // Paddle speed = 3 (or 5 if B pressed: bit 1 = 0x02)
    asm.movImm(6, 3)
    asm.tstImm(4, 0x02)
    asm.movImm(6, 5, 0, EQ)

    // D-Pad Left (bit 5 = 0x20)
    asm.ldr32(0, 11, 0)
    asm.tstImm(4, 0x20)
    asm.subReg(0, 0, 6, EQ)
    // D-Pad Right (bit 4 = 0x10)
    asm.tstImm(4, 0x10)
    asm.addReg(0, 0, 6, 0, EQ)
    asm.cmpImm(0, 8)
    asm.movImm(0, 8, 0, LT)
    asm.cmpImm(0, 188)
    asm.movImm(0, 188, 0, GT)
    asm.str32(0, 11, 0)

    // D-Pad Up (bit 6 = 0x40) / Down (bit 7 = 0x80)
    asm.ldr32(0, 11, 4)
    asm.tstImm(4, 0x40)
    asm.subImm(0, 0, 2, 0, EQ)
    asm.tstImm(4, 0x80)
    asm.addImm(0, 0, 2, 0, EQ)
    asm.cmpImm(0, 100)
    asm.movImm(0, 100, 0, LT)
    asm.cmpImm(0, 146)
    asm.movImm(0, 146, 0, GT)
    asm.str32(0, 11, 4)

    // Ball update (step twice if A pressed: bit 0 = 0x01)
    asm.movImm(9, 1)
    asm.tstImm(4, 0x01)
    asm.movImm(9, 2, 0, EQ)

    asm.label("ball_step")
    asm.ldr32(0, 11, 8)   // ballX
    asm.ldr32(1, 11, 12)  // ballY
    asm.ldr32(2, 11, 16)  // ballVx
    asm.ldr32(3, 11, 20)  // ballVy
    asm.addReg(0, 0, 2)
    asm.addReg(1, 1, 3)

    // Wall X bounce (8..224)
    asm.cmpImm(0, 8)
    asm.b("check_xmax", GE)
    asm.movImm(0, 8)
    asm.movImm(7, 0); asm.subReg(2, 7, 2)
    asm.label("check_xmax")
    asm.cmpImm(0, 224)
    asm.b("check_ymin", LE)
    asm.movImm(0, 224)
    asm.movImm(7, 0); asm.subReg(2, 7, 2)

    // Top wall Y bounce (16)
    asm.label("check_ymin")
    asm.cmpImm(1, 16)
    asm.b("check_paddle", GE)
    asm.movImm(1, 16)
    asm.movImm(7, 0); asm.subReg(3, 7, 3)

    // Paddle collision if ballVy > 0
    asm.label("check_paddle")
    asm.cmpImm(3, 0)
    asm.b("check_bottom", LE)
    asm.ldr32(7, 11, 4) // paddleY
    asm.subImm(8, 7, 8) // paddleY - 8
    asm.cmpReg(1, 8)
    asm.b("check_bottom", LT)
    asm.addImm(8, 7, 6)
    asm.cmpReg(1, 8)
    asm.b("check_bottom", GT)
    asm.ldr32(8, 11, 0) // paddleX
    asm.subImm(12, 8, 6)
    asm.cmpReg(0, 12)
    asm.b("check_bottom", LT)
    asm.addImm(12, 8, 44)
    asm.cmpReg(0, 12)
    asm.b("check_bottom", GT)
    // Bounce off paddle & increment score!
    asm.subImm(1, 7, 8)
    asm.movImm(7, 0); asm.subReg(3, 7, 3)
    asm.ldr32(12, 11, 28)
    asm.addImm(12, 12, 1)
    asm.cmpImm(12, 12)
    asm.movImm(12, 12, 0, GT)
    asm.str32(12, 11, 28)
    asm.b("save_ball")

    // Bottom miss -> reset ball & score=1
    asm.label("check_bottom")
    asm.cmpImm(1, 152)
    asm.b("save_ball", LE)
    asm.movImm(0, 116)
    asm.movImm(1, 32)
    asm.movImm(3, 2)
    asm.movImm(12, 1)
    asm.str32(12, 11, 28)

    asm.label("save_ball")
    asm.str32(0, 11, 8)
    asm.str32(1, 11, 12)
    asm.str32(2, 11, 16)
    asm.str32(3, 11, 20)

    asm.subImm(9, 9, 1)
    asm.cmpImm(9, 0)
    asm.b("ball_step", GT)

    // ==================== RENDER FRAME (Mode 3 240x160) ====================
    asm.label("render_frame")
    // Choose colors by themeIdx (r12):
    // Theme 0: bg=0x2862 (deep indigo), border=0x7DC6 (mint), paddle=0x7F31 (violet), ball=0x2BFE (amber)
    // Theme 1: bg=0x1084, border=0x03FF (gold), paddle=0x7FFF (white), ball=0x03E0 (green)
    // Theme 2: bg=0x2041, border=0x7C1F (magenta), paddle=0x7FE0 (cyan), ball=0x7FFF (white)
    asm.ldr32(12, 11, 24)
    asm.cmpImm(12, 1)
    asm.b("theme_1", EQ)
    asm.cmpImm(12, 2)
    asm.b("theme_2", EQ)
    // Theme 0
    asm.movConst32(4, 0x28622862)
    asm.movConst32(5, 0x7DC6)
    asm.movConst32(6, 0x7F31)
    asm.movConst32(7, 0x2BFE)
    asm.b("clear_vram")

    asm.label("theme_1")
    asm.movConst32(4, 0x10841084)
    asm.movConst32(5, 0x03FF)
    asm.movConst32(6, 0x7FFF)
    asm.movConst32(7, 0x03E0)
    asm.b("clear_vram")

    asm.label("theme_2")
    asm.movConst32(4, 0x20412041)
    asm.movConst32(5, 0x7C1F)
    asm.movConst32(6, 0x7FE0)
    asm.movConst32(7, 0x7FFF)

    asm.label("clear_vram")
    // Clear 240*160*2 = 76800 bytes = 19200 words via CpuFastSet (fixed source at 0x03000040)
    asm.str32(4, 11, 0x40)
    asm.addImm(0, 11, 0x40)
    asm.movConst32(1, 0x06000000)
    asm.movConst32(2, 0x01004B00) // fixed bit 24 | 19200 words (0x4B00)
    asm.swi(0x0C)

    // Draw top HUD bar & border lines (y = 14, r8 = VRAM)
    asm.movConst32(8, 0x06000000)
    // Top bar y=14 (offset = 14 * 480 = 6720)
    asm.movConst32(0, 0x06000000 + 14 * 480)
    asm.movImm(1, 240)
    asm.label("top_bar_loop")
    asm.str16PostInc2(5, 0)
    asm.subImm(1, 1, 1)
    asm.cmpImm(1, 0)
    asm.b("top_bar_loop", GT)

    // Draw Score Pips at y=4..9 (1..12 pips, each 12px wide)
    asm.ldr32(9, 11, 28) // score
    asm.movImm(10, 0)    // pip idx
    asm.label("pip_loop")
    asm.cmpReg(10, 9)
    asm.b("draw_paddle", GE)
    // pip x = 10 + pipIdx * 18
    asm.movImm(0, 18)
    asm.mla(0, 10, 0, 0) // wait mla uses Rd = Rm*Rs + Rn, let's do simple shift+add: idx*16 + idx*2
    asm.movImm(0, 10)
    asm.addReg(0, 0, 10, 4) // 10 + idx*16
    asm.addReg(0, 0, 10, 1) // 10 + idx*18
    asm.movImm(1, 4)
    asm.movImm(2, 12)
    asm.movImm(3, 6)
    asm.movReg(12, 7)
    asm.bl("fill_rect")
    asm.addImm(10, 10, 1)
    asm.b("pip_loop")

    // Draw Paddle: x=paddleX, y=paddleY, w=44, h=8, color=r6
    asm.label("draw_paddle")
    asm.ldr32(0, 11, 0)
    asm.ldr32(1, 11, 4)
    asm.movImm(2, 44)
    asm.movImm(3, 8)
    asm.movReg(12, 6)
    asm.bl("fill_rect")

    // Draw Ball: x=ballX, y=ballY, w=8, h=8, color=r7
    asm.ldr32(0, 11, 8)
    asm.ldr32(1, 11, 12)
    asm.movImm(2, 8)
    asm.movImm(3, 8)
    asm.movReg(12, 7)
    asm.bl("fill_rect")

    asm.b("frame_loop")

    // Subroutine fill_rect(r0=x, r1=y, r2=w, r3=h, r12=color15)
    // Clobbers r0, r1, r3, r4, r8
    asm.label("fill_rect")
    asm.movConst32(8, 0x06000000)
    asm.movImm(4, 240)
    // r4 = y * 240 + x = y * 256 - y * 16 + x
    asm.movReg(4, 1)
    asm.subReg(4, 4, 1) // 0
    // Use lsl shifts: (y << 8) - (y << 4) + x
    asm.addReg(4, 4, 1, 8) // y * 256
    // Wait, subReg doesn't support shift in our helper, so let's add 16*15=240 via mla!
    asm.movImm(4, 240)
    asm.mla(4, 1, 4, 0) // r4 = y * 240 + x
    asm.addReg(8, 8, 4, 1) // r8 = 0x06000000 + (y*240 + x)*2
    asm.label("rect_row")
    asm.cmpImm(3, 0)
    asm.bx(14, ) // wait bx doesn't have cond in helper; use branch!
    // Replace unconditional bx with conditional branch:
    // Let's fix last word? Better: emit `b("rect_done", LE)`!
    return buildFixedRom()
  }

  private fun buildFixedRom(): ByteArray {
    val asm = ArmAssembler(0x08000000)

    asm.b("main_init")
    while (asm.currentAddr < 0x080000C0) {
      asm.emit(0)
    }

    val irqAddr = asm.currentAddr
    asm.label("irq_handler")
    asm.movConst32(2, 0x04000200)
    asm.movImm(3, 1)
    asm.str16(3, 2, 2)
    asm.movConst32(2, 0x03007FF8)
    asm.ldr16(0, 2, 0)
    asm.orrImm(0, 0, 1)
    asm.str16(0, 2, 0)
    asm.bx(14)

    asm.label("main_init")
    asm.movConst32(11, 0x03000000)
    asm.movImm(0, 98); asm.str32(0, 11, 0)       // paddleX
    asm.movImm(0, 140); asm.str32(0, 11, 4)      // paddleY
    asm.movImm(0, 116); asm.str32(0, 11, 8)      // ballX
    asm.movImm(0, 44); asm.str32(0, 11, 12)      // ballY
    asm.movImm(0, 2); asm.str32(0, 11, 16)       // ballVx
    asm.movImm(0, 2); asm.str32(0, 11, 20)       // ballVy
    asm.movImm(0, 0); asm.str32(0, 11, 24)       // themeIdx
    asm.movImm(0, 1); asm.str32(0, 11, 28)       // score
    asm.movConst32(0, 0x03FF); asm.str32(0, 11, 32)
    asm.movImm(0, 0); asm.str32(0, 11, 36)       // paused

    asm.movConst32(10, 0x04000000)
    asm.movConst32(0, 0x0403)
    asm.str16(0, 10, 0)

    asm.movConst32(1, 0x03007FFC)
    asm.movConst32(0, irqAddr)
    asm.str32(0, 1, 0)

    asm.movImm(0, 0x08); asm.str16(0, 10, 4)
    asm.movConst32(2, 0x04000200)
    asm.movImm(0, 1)
    asm.str16(0, 2, 0)
    asm.str16(0, 2, 8)

    asm.label("frame_loop")
    asm.swi(0x05)

    asm.movConst32(2, 0x04000130)
    asm.ldr16(4, 2, 0)
    asm.ldr32(5, 11, 32)
    asm.str32(4, 11, 32)

    // START edge toggle pause
    asm.tstImm(4, 0x08)
    asm.b("check_l", NE)
    asm.tstImm(5, 0x08)
    asm.b("check_l", EQ)
    asm.ldr32(0, 11, 36)
    asm.cmpImm(0, 0)
    asm.movImm(0, 1, 0, EQ)
    asm.movImm(0, 0, 0, NE)
    asm.str32(0, 11, 36)

    // L edge cycle theme
    asm.label("check_l")
    asm.tstImm(4, 0x02, 12)
    asm.b("check_r", NE)
    asm.tstImm(5, 0x02, 12)
    asm.b("check_r", EQ)
    asm.ldr32(0, 11, 24)
    asm.addImm(0, 0, 1)
    asm.cmpImm(0, 3)
    asm.movImm(0, 0, 0, GE)
    asm.str32(0, 11, 24)

    // R edge cycle theme
    asm.label("check_r")
    asm.tstImm(4, 0x01, 12)
    asm.b("check_paused", NE)
    asm.tstImm(5, 0x01, 12)
    asm.b("check_paused", EQ)
    asm.ldr32(0, 11, 24)
    asm.addImm(0, 0, 1)
    asm.cmpImm(0, 3)
    asm.movImm(0, 0, 0, GE)
    asm.str32(0, 11, 24)

    asm.label("check_paused")
    asm.ldr32(0, 11, 36)
    asm.cmpImm(0, 0)
    asm.b("render_frame", NE)

    // Paddle speed = 3, or 5 with B
    asm.movImm(6, 3)
    asm.tstImm(4, 0x02)
    asm.movImm(6, 5, 0, EQ)

    asm.ldr32(0, 11, 0)
    asm.tstImm(4, 0x20)
    asm.subReg(0, 0, 6, EQ)
    asm.tstImm(4, 0x10)
    asm.addReg(0, 0, 6, 0, EQ)
    asm.cmpImm(0, 8)
    asm.movImm(0, 8, 0, LT)
    asm.cmpImm(0, 188)
    asm.movImm(0, 188, 0, GT)
    asm.str32(0, 11, 0)

    asm.ldr32(0, 11, 4)
    asm.tstImm(4, 0x40)
    asm.subImm(0, 0, 2, 0, EQ)
    asm.tstImm(4, 0x80)
    asm.addImm(0, 0, 2, 0, EQ)
    asm.cmpImm(0, 100)
    asm.movImm(0, 100, 0, LT)
    asm.cmpImm(0, 146)
    asm.movImm(0, 146, 0, GT)
    asm.str32(0, 11, 4)

    asm.movImm(9, 1)
    asm.tstImm(4, 0x01)
    asm.movImm(9, 2, 0, EQ)

    asm.label("ball_step")
    asm.ldr32(0, 11, 8)
    asm.ldr32(1, 11, 12)
    asm.ldr32(2, 11, 16)
    asm.ldr32(3, 11, 20)
    asm.addReg(0, 0, 2)
    asm.addReg(1, 1, 3)

    asm.cmpImm(0, 8)
    asm.b("check_xmax", GE)
    asm.movImm(0, 8)
    asm.movImm(7, 0); asm.subReg(2, 7, 2)
    asm.label("check_xmax")
    asm.cmpImm(0, 224)
    asm.b("check_ymin", LE)
    asm.movImm(0, 224)
    asm.movImm(7, 0); asm.subReg(2, 7, 2)

    asm.label("check_ymin")
    asm.cmpImm(1, 16)
    asm.b("check_paddle", GE)
    asm.movImm(1, 16)
    asm.movImm(7, 0); asm.subReg(3, 7, 3)

    asm.label("check_paddle")
    asm.cmpImm(3, 0)
    asm.b("check_bottom", LE)
    asm.ldr32(7, 11, 4)
    asm.subImm(8, 7, 8)
    asm.cmpReg(1, 8)
    asm.b("check_bottom", LT)
    asm.addImm(8, 7, 6)
    asm.cmpReg(1, 8)
    asm.b("check_bottom", GT)
    asm.ldr32(8, 11, 0)
    asm.subImm(12, 8, 6)
    asm.cmpReg(0, 12)
    asm.b("check_bottom", LT)
    asm.addImm(12, 8, 44)
    asm.cmpReg(0, 12)
    asm.b("check_bottom", GT)
    asm.subImm(1, 7, 8)
    asm.movImm(7, 0); asm.subReg(3, 7, 3)
    asm.ldr32(12, 11, 28)
    asm.addImm(12, 12, 1)
    asm.cmpImm(12, 12)
    asm.movImm(12, 12, 0, GT)
    asm.str32(12, 11, 28)
    asm.b("save_ball")

    asm.label("check_bottom")
    asm.cmpImm(1, 152)
    asm.b("save_ball", LE)
    asm.movImm(0, 116)
    asm.movImm(1, 32)
    asm.movImm(3, 2)
    asm.movImm(12, 1)
    asm.str32(12, 11, 28)

    asm.label("save_ball")
    asm.str32(0, 11, 8)
    asm.str32(1, 11, 12)
    asm.str32(2, 11, 16)
    asm.str32(3, 11, 20)

    asm.subImm(9, 9, 1)
    asm.cmpImm(9, 0)
    asm.b("ball_step", GT)

    asm.label("render_frame")
    asm.ldr32(12, 11, 24)
    asm.cmpImm(12, 1)
    asm.b("theme_1", EQ)
    asm.cmpImm(12, 2)
    asm.b("theme_2", EQ)
    // Theme 0: Deep Indigo + Mint + Violet + Amber
    asm.movConst32(4, 0x28622862)
    asm.movConst32(5, 0x7DC6)
    asm.movConst32(6, 0x7F31)
    asm.movConst32(7, 0x2BFE)
    asm.b("clear_vram")

    asm.label("theme_1")
    asm.movConst32(4, 0x10841084)
    asm.movConst32(5, 0x03FF)
    asm.movConst32(6, 0x7FFF)
    asm.movConst32(7, 0x03E0)
    asm.b("clear_vram")

    asm.label("theme_2")
    asm.movConst32(4, 0x20412041)
    asm.movConst32(5, 0x7C1F)
    asm.movConst32(6, 0x7FE0)
    asm.movConst32(7, 0x7FFF)

    asm.label("clear_vram")
    asm.str32(4, 11, 0x40)
    asm.addImm(0, 11, 0x40)
    asm.movConst32(1, 0x06000000)
    asm.movConst32(2, 0x01004B00)
    asm.swi(0x0C)

    // Top border y=14
    asm.movConst32(0, 0x06000000 + 14 * 480)
    asm.movImm(1, 240)
    asm.label("top_bar_loop")
    asm.str16PostInc2(5, 0)
    asm.subImm(1, 1, 1)
    asm.cmpImm(1, 0)
    asm.b("top_bar_loop", GT)

    // Score pips at y=4..9
    asm.ldr32(9, 11, 28)
    asm.movImm(10, 0)
    asm.label("pip_loop")
    asm.cmpReg(10, 9)
    asm.b("draw_paddle", GE)
    asm.movImm(0, 10)
    asm.addReg(0, 0, 10, 4)
    asm.addReg(0, 0, 10, 1)
    asm.movImm(1, 4)
    asm.movImm(2, 12)
    asm.movImm(3, 6)
    asm.movReg(12, 7)
    asm.bl("fill_rect")
    asm.addImm(10, 10, 1)
    asm.b("pip_loop")

    asm.label("draw_paddle")
    asm.ldr32(0, 11, 0)
    asm.ldr32(1, 11, 4)
    asm.movImm(2, 44)
    asm.movImm(3, 8)
    asm.movReg(12, 6)
    asm.bl("fill_rect")

    asm.ldr32(0, 11, 8)
    asm.ldr32(1, 11, 12)
    asm.movImm(2, 8)
    asm.movImm(3, 8)
    asm.movReg(12, 7)
    asm.bl("fill_rect")

    asm.b("frame_loop")

    // fill_rect(r0=x, r1=y, r2=w, r3=h, r12=color15)
    asm.label("fill_rect")
    asm.movConst32(8, 0x06000000)
    asm.movImm(4, 240)
    asm.mla(4, 1, 4, 0)
    asm.addReg(8, 8, 4, 1)
    asm.movConst32(4, 480)
    asm.subReg(4, 4, 2)
    asm.subReg(4, 4, 2) // stride = 480 - 2*w

    asm.label("rect_row")
    asm.cmpImm(3, 0)
    asm.b("rect_done", LE)
    asm.movReg(5, 2)
    asm.label("rect_col")
    asm.cmpImm(5, 0)
    asm.b("rect_next_row", LE)
    asm.str16PostInc2(12, 8)
    asm.subImm(5, 5, 1)
    asm.b("rect_col")

    asm.label("rect_next_row")
    asm.addReg(8, 8, 4)
    asm.subImm(3, 3, 1)
    asm.b("rect_row")

    asm.label("rect_done")
    asm.bx(14)

    val rom = asm.buildBytes()

    // Populate GBA Header metadata at 0x04..0xBD
    val nintendoLogoHead = byteArrayOf(
      0x24.toByte(), 0xFF.toByte(), 0xAE.toByte(), 0x51.toByte(),
      0x69.toByte(), 0x9A.toByte(), 0xA2.toByte(), 0x21.toByte(),
    )
    nintendoLogoHead.copyInto(rom, 0x04)

    val title = "DAM BOUNCE  ".toByteArray(Charsets.US_ASCII)
    title.copyInto(rom, 0xA0)
    val gameCode = "DMBN".toByteArray(Charsets.US_ASCII)
    gameCode.copyInto(rom, 0xAC)
    val maker = "DM".toByteArray(Charsets.US_ASCII)
    maker.copyInto(rom, 0xB0)
    rom[0xB2] = 0x96.toByte()

    var chk = 0
    for (i in 0xA0..0xBC) chk -= (rom[i].toInt() and 0xFF)
    rom[0xBD] = ((chk - 0x19) and 0xFF).toByte()

    return rom
  }
}
