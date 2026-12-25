package com.example.gba

/**
 * Full ARM7TDMI CPU Interpreter (32-bit ARM + 16-bit Thumb) for Game Boy Advance.
 */
class Arm7TdmiCpu(private val memory: GbaMemory) {

  companion object {
    const val FLAG_N = 1 shl 31
    const val FLAG_Z = 1 shl 30
    const val FLAG_C = 1 shl 29
    const val FLAG_V = 1 shl 28
    const val FLAG_I = 1 shl 7
    const val FLAG_F = 1 shl 6
    const val FLAG_T = 1 shl 5

    const val MODE_MASK = 0x1F
    const val MODE_USR = 0x10
    const val MODE_FIQ = 0x11
    const val MODE_IRQ = 0x12
    const val MODE_SVC = 0x13
    const val MODE_ABT = 0x17
    const val MODE_UND = 0x1B
    const val MODE_SYS = 0x1F
  }

  val r = IntArray(16)
  var cpsr: Int = MODE_SYS
  var halted: Boolean = false

  // Banked registers
  private val rUsr8to12 = IntArray(5)
  private val rFiq8to12 = IntArray(5)
  private var spUsr = 0x03007F00
  private var lrUsr = 0
  private var spFiq = 0
  private var lrFiq = 0
  var spIrq = 0x03007FA0
  private var lrIrq = 0
  var spSvc = 0x03007FE0
  private var lrSvc = 0
  private var spAbt = 0
  private var lrAbt = 0
  private var spUnd = 0
  private var lrUnd = 0

  private var spsrFiq = MODE_SYS
  private var spsrIrq = MODE_SYS
  private var spsrSvc = MODE_SYS
  private var spsrAbt = MODE_SYS
  private var spsrUnd = MODE_SYS

  var biosHle: GbaBiosHle? = null

  // Temporary carry output for barrel shifter
  private var shifterCarry = false

  val isThumb: Boolean get() = (cpsr and FLAG_T) != 0

  fun reset(entryPoint: Int = 0x08000000) {
    r.fill(0)
    rUsr8to12.fill(0)
    rFiq8to12.fill(0)
    spUsr = 0x03007F00
    lrUsr = 0
    spFiq = 0x03007F00
    lrFiq = 0
    spIrq = 0x03007FA0
    lrIrq = 0
    spSvc = 0x03007FE0
    lrSvc = 0
    spAbt = 0x03007F00
    lrAbt = 0
    spUnd = 0x03007F00
    lrUnd = 0
    spsrFiq = MODE_SYS
    spsrIrq = MODE_SYS
    spsrSvc = MODE_SYS
    spsrAbt = MODE_SYS
    spsrUnd = MODE_SYS

    cpsr = MODE_SYS
    r[13] = 0x03007F00
    halted = false
    flushPipeline(entryPoint)
  }

  fun flushPipeline(address: Int) {
    if (isThumb) {
      r[15] = (address and 1.inv()) + 4
    } else {
      r[15] = (address and 3.inv()) + 8
    }
  }

  fun currentPcAddress(): Int = if (isThumb) r[15] - 4 else r[15] - 8

  fun checkAndHandleIrq(): Boolean {
    if (!memory.anyPendingIrq) return false

    // Any enabled pending IRQ wakes HALT even if CPSR.I or IME is off
    if (halted && (biosHle?.isWaitingForIrq != true)) {
      halted = false
    }

    if (!memory.imeEnabled || (cpsr and FLAG_I) != 0) return false

    val oldCpsr = cpsr
    val returnLr = if (isThumb) r[15] else r[15] - 4
    switchMode(MODE_IRQ)
    spsrIrq = oldCpsr
    r[14] = returnLr
    cpsr = (cpsr and FLAG_T.inv()) or FLAG_I
    halted = false
    flushPipeline(0x00000018)
    return true
  }

  fun step(): Int {
    if (halted) {
      checkAndHandleIrq()
      return 4
    }

    if (memory.anyPendingIrq) {
      checkAndHandleIrq()
    }

    return if ((cpsr and FLAG_T) != 0) {
      stepThumb()
    } else {
      stepArm()
    }
  }

  /**
   * Executes a fast batch of CPU instructions up to [maxCycles], aborting early if CPU halts
   * or timer active state changes so timers/APU remain tightly synchronized.
   */
  fun runBatch(maxCycles: Int, initialTimersActive: Boolean): Int {
    var cycles = 0
    val mem = memory
    while (cycles < maxCycles && !halted) {
      if (mem.anyPendingIrq) {
        checkAndHandleIrq()
        if (halted) break
      }
      cycles += if ((cpsr and FLAG_T) != 0) stepThumb() else stepArm()
      if ((mem.activeTimersMask != 0) != initialTimersActive) break
    }
    return cycles
  }

  private fun stepArm(): Int {
    val pcAddr = r[15] - 8
    val instr = memory.fetch32(pcAddr)
    val baseCycles = if ((pcAddr ushr 24) == 0x03) 1 else 3
    val cond = instr ushr 28
    if (cond != 0xE && !checkCondition(cond)) {
      r[15] += 4
      return baseCycles
    }

    var branched = false
    var extraCycles = 0
    val bits27to25 = (instr ushr 25) and 0x7

    when (bits27to25) {
      0 -> {
        if ((instr and 0x0FFFFFF0) == 0x012FFF10) {
          // BX Rn
          val rn = instr and 0xF
          val target = if (rn == 15) r[15] else r[rn]
          if ((target and 1) != 0) {
            cpsr = cpsr or FLAG_T
          } else {
            cpsr = cpsr and FLAG_T.inv()
          }
          flushPipeline(target)
          branched = true
        } else if ((instr and 0x0FC000F0) == 0x00000090) {
          // MUL / MLA
          execArmMultiply(instr)
          extraCycles = 2
        } else if ((instr and 0x0F8000F0) == 0x00800090) {
          // UMULL / UMLAL / SMULL / SMLAL
          execArmMultiplyLong(instr)
          extraCycles = 3
        } else if ((instr and 0x0FB00FF0) == 0x01000090) {
          // SWP / SWPB
          execArmSwap(instr)
          extraCycles = 2
        } else if ((instr and 0x0E000090) == 0x00000090 && (instr and 0x60) != 0) {
          // Halfword / Signed Data Transfer
          branched = execArmHalfwordTransfer(instr)
          extraCycles = 1
        } else if ((instr and 0x0FBF0FFF) == 0x010F0000) {
          // MRS
          val rd = (instr ushr 12) and 0xF
          val useSpsr = (instr and (1 shl 22)) != 0
          r[rd] = if (useSpsr) getSpsr() else cpsr
        } else if ((instr and 0x0DB0F000) == 0x0120F000) {
          // MSR
          execArmMsr(instr)
        } else {
          // Data Processing (Register shift)
          branched = execArmDataProcessing(instr, immOperand = false)
        }
      }
      1 -> {
        if ((instr and 0x0FB0F000) == 0x0320F000) {
          execArmMsr(instr)
        } else {
          // Data Processing (Immediate operand)
          branched = execArmDataProcessing(instr, immOperand = true)
        }
      }
      2, 3 -> {
        // Single Data Transfer (LDR/STR/LDRB/STRB)
        branched = execArmSingleDataTransfer(instr, regOffset = (bits27to25 == 3))
        extraCycles = 1
      }
      4 -> {
        // Block Data Transfer (LDM/STM)
        val regCount = Integer.bitCount(instr and 0xFFFF)
        branched = execArmBlockDataTransfer(instr)
        val rnRegion = r[(instr ushr 16) and 0xF] ushr 24
        extraCycles = if (rnRegion == 0x02) regCount shl 1 else regCount
      }
      5 -> {
        // Branch / Branch with Link
        var offset = instr and 0x00FFFFFF
        if ((offset and 0x00800000) != 0) offset = offset or 0xFF000000.toInt()
        offset = offset shl 2
        if ((instr and (1 shl 24)) != 0) {
          r[14] = r[15] - 4
        }
        flushPipeline(r[15] + offset)
        branched = true
      }
      7 -> {
        if ((instr and (1 shl 24)) != 0) {
          // SWI
          val comment = (instr ushr 16) and 0xFF
          biosHle?.handleSwi(comment)
        }
      }
    }

    if (!branched) {
      r[15] += 4
      return baseCycles + extraCycles
    }
    return baseCycles + 2 + extraCycles
  }

  private fun execArmDataProcessing(instr: Int, immOperand: Boolean): Boolean {
    val opcode = (instr ushr 21) and 0xF
    val setFlags = (instr and (1 shl 20)) != 0
    val rn = (instr ushr 16) and 0xF
    val rd = (instr ushr 12) and 0xF

    shifterCarry = (cpsr and FLAG_C) != 0
    val op2: Int
    var rnVal = r[rn]

    if (immOperand) {
      val imm = instr and 0xFF
      val rot = ((instr ushr 8) and 0xF) * 2
      op2 = if (rot == 0) imm else Integer.rotateRight(imm, rot)
      if (rot != 0) shifterCarry = (op2 and Int.MIN_VALUE) != 0
    } else {
      val rm = instr and 0xF
      val shiftByReg = (instr and (1 shl 4)) != 0
      val shiftType = (instr ushr 5) and 0x3
      var rmVal = r[rm]
      val shiftAmt: Int
      if (shiftByReg) {
        if (rm == 15) rmVal += 4
        if (rn == 15) rnVal += 4
        shiftAmt = r[(instr ushr 8) and 0xF] and 0xFF
        op2 = barrelShiftReg(rmVal, shiftType, shiftAmt)
      } else {
        shiftAmt = (instr ushr 7) and 0x1F
        op2 = barrelShiftImm(rmVal, shiftType, shiftAmt)
      }
    }

    val cIn = if ((cpsr and FLAG_C) != 0) 1 else 0
    var result = 0
    var writeRd = true
    var hasArithFlags = false
    var arithCarry = false
    var arithOverflow = false

    when (opcode) {
      0x0 -> result = rnVal and op2 // AND
      0x1 -> result = rnVal xor op2 // EOR
      0x2 -> { // SUB
        result = rnVal - op2
        hasArithFlags = true
        arithCarry = (rnVal xor Int.MIN_VALUE) >= (op2 xor Int.MIN_VALUE)
        arithOverflow = ((rnVal xor op2) and (rnVal xor result)) < 0
      }
      0x3 -> { // RSB
        result = op2 - rnVal
        hasArithFlags = true
        arithCarry = (op2 xor Int.MIN_VALUE) >= (rnVal xor Int.MIN_VALUE)
        arithOverflow = ((op2 xor rnVal) and (op2 xor result)) < 0
      }
      0x4 -> { // ADD
        result = rnVal + op2
        hasArithFlags = true
        arithCarry = (result xor Int.MIN_VALUE) < (rnVal xor Int.MIN_VALUE)
        arithOverflow = ((rnVal xor op2).inv() and (rnVal xor result)) < 0
      }
      0x5 -> { // ADC
        val sum = (rnVal.toLong() and 0xFFFFFFFFL) + (op2.toLong() and 0xFFFFFFFFL) + cIn
        result = sum.toInt()
        hasArithFlags = true
        arithCarry = sum > 0xFFFFFFFFL
        arithOverflow = ((rnVal xor op2).inv() and (rnVal xor result)) < 0
      }
      0x6 -> { // SBC
        val op2c = (op2.toLong() and 0xFFFFFFFFL) + (1 - cIn)
        val rnL = rnVal.toLong() and 0xFFFFFFFFL
        result = (rnL - op2c).toInt()
        hasArithFlags = true
        arithCarry = rnL >= op2c
        arithOverflow = ((rnVal xor op2) and (rnVal xor result)) < 0
      }
      0x7 -> { // RSC
        val rnC = (rnVal.toLong() and 0xFFFFFFFFL) + (1 - cIn)
        val op2L = op2.toLong() and 0xFFFFFFFFL
        result = (op2L - rnC).toInt()
        hasArithFlags = true
        arithCarry = op2L >= rnC
        arithOverflow = ((op2 xor rnVal) and (op2 xor result)) < 0
      }
      0x8 -> { result = rnVal and op2; writeRd = false } // TST
      0x9 -> { result = rnVal xor op2; writeRd = false } // TEQ
      0xA -> { // CMP
        result = rnVal - op2
        hasArithFlags = true
        arithCarry = (rnVal xor Int.MIN_VALUE) >= (op2 xor Int.MIN_VALUE)
        arithOverflow = ((rnVal xor op2) and (rnVal xor result)) < 0
        writeRd = false
      }
      0xB -> { // CMN
        result = rnVal + op2
        hasArithFlags = true
        arithCarry = (result xor Int.MIN_VALUE) < (rnVal xor Int.MIN_VALUE)
        arithOverflow = ((rnVal xor op2).inv() and (rnVal xor result)) < 0
        writeRd = false
      }
      0xC -> result = rnVal or op2 // ORR
      0xD -> result = op2 // MOV
      0xE -> result = rnVal and op2.inv() // BIC
      0xF -> result = op2.inv() // MVN
    }

    if (setFlags) {
      if (rd == 15 && writeRd) {
        val restored = getSpsr()
        switchMode(restored and MODE_MASK)
        cpsr = restored
        r[15] = result
        flushPipeline(result)
        biosHle?.checkIntrWaitWake()
        return true
      } else {
        if (hasArithFlags) {
          setNzcvFlags(result, arithCarry, arithOverflow)
        } else {
          setNzcFlags(result, shifterCarry)
        }
      }
    }

    if (writeRd) {
      if (rd == 15) {
        flushPipeline(result)
        return true
      }
      r[rd] = result
    }
    return false
  }

  private fun execArmMultiply(instr: Int) {
    val accumulate = (instr and (1 shl 21)) != 0
    val setFlags = (instr and (1 shl 20)) != 0
    val rd = (instr ushr 16) and 0xF
    val rn = (instr ushr 12) and 0xF
    val rs = (instr ushr 8) and 0xF
    val rm = instr and 0xF
    var res = r[rm] * r[rs]
    if (accumulate) res += r[rn]
    r[rd] = res
    if (setFlags) setNzFlags(res)
  }

  private fun execArmMultiplyLong(instr: Int) {
    val signed = (instr and (1 shl 22)) != 0
    val accumulate = (instr and (1 shl 21)) != 0
    val setFlags = (instr and (1 shl 20)) != 0
    val rdHi = (instr ushr 16) and 0xF
    val rdLo = (instr ushr 12) and 0xF
    val rs = (instr ushr 8) and 0xF
    val rm = instr and 0xF

    var prod = if (signed) {
      r[rm].toLong() * r[rs].toLong()
    } else {
      (r[rm].toLong() and 0xFFFFFFFFL) * (r[rs].toLong() and 0xFFFFFFFFL)
    }
    if (accumulate) {
      val acc = ((r[rdHi].toLong() and 0xFFFFFFFFL) shl 32) or (r[rdLo].toLong() and 0xFFFFFFFFL)
      prod += acc
    }
    r[rdLo] = prod.toInt()
    r[rdHi] = (prod ushr 32).toInt()
    if (setFlags) {
      var flags = cpsr and (FLAG_N or FLAG_Z).inv()
      if ((r[rdHi] and Int.MIN_VALUE) != 0) flags = flags or FLAG_N
      if (prod == 0L) flags = flags or FLAG_Z
      cpsr = flags
    }
  }

  private fun execArmSwap(instr: Int) {
    val byteSwap = (instr and (1 shl 22)) != 0
    val rn = (instr ushr 16) and 0xF
    val rd = (instr ushr 12) and 0xF
    val rm = instr and 0xF
    val addr = r[rn]
    if (byteSwap) {
      val old = memory.read8(addr)
      memory.write8(addr, r[rm])
      r[rd] = old
    } else {
      val raw = memory.read32(addr)
      val rot = (addr and 3) * 8
      val old = if (rot == 0) raw else Integer.rotateRight(raw, rot)
      memory.write32(addr, r[rm])
      r[rd] = old
    }
  }

  private fun execArmSingleDataTransfer(instr: Int, regOffset: Boolean): Boolean {
    val pre = (instr and (1 shl 24)) != 0
    val up = (instr and (1 shl 23)) != 0
    val byte = (instr and (1 shl 22)) != 0
    val writeback = (instr and (1 shl 21)) != 0
    val load = (instr and (1 shl 20)) != 0
    val rn = (instr ushr 16) and 0xF
    val rd = (instr ushr 12) and 0xF

    val offset = if (!regOffset) {
      instr and 0xFFF
    } else {
      val rm = instr and 0xF
      val shiftType = (instr ushr 5) and 0x3
      val shiftAmt = (instr ushr 7) and 0x1F
      shifterCarry = (cpsr and FLAG_C) != 0
      barrelShiftImm(r[rm], shiftType, shiftAmt)
    }

    val base = r[rn]
    val indexed = if (up) base + offset else base - offset
    val addr = if (pre) indexed else base

    if (load) {
      val loaded = if (byte) {
        memory.read8(addr)
      } else {
        val raw = memory.read32(addr)
        val rot = (addr and 3) * 8
        if (rot == 0) raw else Integer.rotateRight(raw, rot)
      }
      if ((!pre || writeback) && rn != rd) {
        r[rn] = indexed
      }
      if (rd == 15) {
        flushPipeline(loaded)
        return true
      }
      r[rd] = loaded
    } else {
      val value = if (rd == 15) r[15] + 4 else r[rd]
      if (byte) memory.write8(addr, value) else memory.write32(addr, value)
      if (!pre || writeback) {
        r[rn] = indexed
      }
    }
    return false
  }

  private fun execArmHalfwordTransfer(instr: Int): Boolean {
    val pre = (instr and (1 shl 24)) != 0
    val up = (instr and (1 shl 23)) != 0
    val immFlag = (instr and (1 shl 22)) != 0
    val writeback = (instr and (1 shl 21)) != 0
    val load = (instr and (1 shl 20)) != 0
    val rn = (instr ushr 16) and 0xF
    val rd = (instr ushr 12) and 0xF
    val sh = (instr ushr 5) and 0x3

    val offset = if (immFlag) {
      ((instr ushr 4) and 0xF0) or (instr and 0xF)
    } else {
      r[instr and 0xF]
    }

    val base = r[rn]
    val indexed = if (up) base + offset else base - offset
    val addr = if (pre) indexed else base

    if (load) {
      val loaded = when (sh) {
        1 -> {
          val raw = memory.read16(addr)
          if ((addr and 1) != 0) Integer.rotateRight(raw, 8) else raw
        }
        2 -> {
          val b = memory.read8(addr)
          if ((b and 0x80) != 0) b or 0xFFFFFF00.toInt() else b
        }
        3 -> {
          if ((addr and 1) != 0) {
            val b = memory.read8(addr)
            if ((b and 0x80) != 0) b or 0xFFFFFF00.toInt() else b
          } else {
            memory.read16Signed(addr)
          }
        }
        else -> 0
      }
      if ((!pre || writeback) && rn != rd) r[rn] = indexed
      if (rd == 15) {
        flushPipeline(loaded)
        return true
      }
      r[rd] = loaded
    } else {
      val value = if (rd == 15) r[15] + 4 else r[rd]
      memory.write16(addr, value)
      if (!pre || writeback) r[rn] = indexed
    }
    return false
  }

  private fun execArmBlockDataTransfer(instr: Int): Boolean {
    val pre = (instr and (1 shl 24)) != 0
    val up = (instr and (1 shl 23)) != 0
    val psrUser = (instr and (1 shl 22)) != 0
    val writeback = (instr and (1 shl 21)) != 0
    val load = (instr and (1 shl 20)) != 0
    val rn = (instr ushr 16) and 0xF
    val regList = instr and 0xFFFF

    val count = Integer.bitCount(regList)
    val base = r[rn]
    var addr = if (up) {
      if (pre) base + 4 else base
    } else {
      if (pre) base - count * 4 else base - count * 4 + 4
    }
    val newBase = if (up) base + count * 4 else base - count * 4

    var branched = false
    if (load) {
      if (writeback && (regList and (1 shl rn)) == 0) {
        r[rn] = newBase
      }
      for (i in 0..15) {
        if ((regList and (1 shl i)) != 0) {
          val v = memory.read32(addr)
          addr += 4
          if (i == 15) {
            if (psrUser) {
              val restored = getSpsr()
              switchMode(restored and MODE_MASK)
              cpsr = restored
              biosHle?.checkIntrWaitWake()
            }
            flushPipeline(v)
            branched = true
          } else {
            r[i] = v
          }
        }
      }
    } else {
      var firstStored = true
      for (i in 0..15) {
        if ((regList and (1 shl i)) != 0) {
          val v = if (i == 15) r[15] + 4 else r[i]
          memory.write32(addr, v)
          addr += 4
          if (firstStored && writeback) {
            r[rn] = newBase
          }
          firstStored = false
        }
      }
    }
    return branched
  }

  private fun execArmMsr(instr: Int) {
    val imm = (instr and (1 shl 25)) != 0
    val useSpsr = (instr and (1 shl 22)) != 0
    val value = if (imm) {
      val imm8 = instr and 0xFF
      val rot = ((instr ushr 8) and 0xF) * 2
      if (rot == 0) imm8 else Integer.rotateRight(imm8, rot)
    } else {
      r[instr and 0xF]
    }

    var mask = 0
    if ((instr and (1 shl 19)) != 0) mask = mask or 0xFF000000.toInt()
    if ((instr and (1 shl 18)) != 0) mask = mask or 0x00FF0000
    if ((instr and (1 shl 17)) != 0) mask = mask or 0x0000FF00
    if ((instr and (1 shl 16)) != 0) mask = mask or 0x000000FF

    if ((cpsr and MODE_MASK) == MODE_USR) {
      mask = mask and 0xFF000000.toInt()
    }

    if (useSpsr) {
      setSpsr((getSpsr() and mask.inv()) or (value and mask))
    } else {
      val oldMode = cpsr and MODE_MASK
      val newCpsr = (cpsr and mask.inv()) or (value and mask)
      val newMode = newCpsr and MODE_MASK
      if (newMode != oldMode) {
        switchMode(newMode)
      }
      cpsr = newCpsr
    }
  }

  private fun stepThumb(): Int {
    val pcAddr = r[15] - 4
    val op = memory.fetch16(pcAddr)
    val baseCycles = if ((pcAddr ushr 24) == 0x03) 1 else 2
    var extraCycles = 0
    var branched = false
    val reg = r

    val top3 = (op ushr 13) and 0x7
    when (top3) {
      0 -> {
        val sub = (op ushr 11) and 0x3
        if (sub == 3) {
          // Format 2: Add/subtract
          val immFlag = (op and (1 shl 10)) != 0
          val isSub = (op and (1 shl 9)) != 0
          val rnOrImm = (op ushr 6) and 0x7
          val rs = (op ushr 3) and 0x7
          val rd = op and 0x7
          val v1 = reg[rs]
          val v2 = if (immFlag) rnOrImm else reg[rnOrImm]
          if (isSub) {
            val res = v1 - v2
            reg[rd] = res
            setNzcvFlags(
              res,
              (v1 xor Int.MIN_VALUE) >= (v2 xor Int.MIN_VALUE),
              ((v1 xor v2) and (v1 xor res)) < 0,
            )
          } else {
            val res = v1 + v2
            reg[rd] = res
            setNzcvFlags(
              res,
              (res xor Int.MIN_VALUE) < (v1 xor Int.MIN_VALUE),
              ((v1 xor v2).inv() and (v1 xor res)) < 0,
            )
          }
        } else {
          // Format 1: Move shifted register
          val offset5 = (op ushr 6) and 0x1F
          val rs = (op ushr 3) and 0x7
          val rd = op and 0x7
          shifterCarry = (cpsr and FLAG_C) != 0
          val res = barrelShiftImm(reg[rs], sub, offset5)
          reg[rd] = res
          setNzcFlags(res, shifterCarry)
        }
      }
      1 -> {
        // Format 3: Move/compare/add/subtract immediate
        val opcode = (op ushr 11) and 0x3
        val rd = (op ushr 8) and 0x7
        val imm = op and 0xFF
        val v1 = reg[rd]
        when (opcode) {
          0 -> { reg[rd] = imm; setNzFlags(imm) } // MOV
          1 -> { // CMP
            val res = v1 - imm
            setNzcvFlags(
              res,
              (v1 xor Int.MIN_VALUE) >= (imm xor Int.MIN_VALUE),
              ((v1 xor imm) and (v1 xor res)) < 0,
            )
          }
          2 -> { // ADD
            val res = v1 + imm
            reg[rd] = res
            setNzcvFlags(
              res,
              (res xor Int.MIN_VALUE) < (v1 xor Int.MIN_VALUE),
              ((v1 xor imm).inv() and (v1 xor res)) < 0,
            )
          }
          3 -> { // SUB
            val res = v1 - imm
            reg[rd] = res
            setNzcvFlags(
              res,
              (v1 xor Int.MIN_VALUE) >= (imm xor Int.MIN_VALUE),
              ((v1 xor imm) and (v1 xor res)) < 0,
            )
          }
        }
      }
      2 -> {
        val bits12to10 = (op ushr 10) and 0x7
        when (bits12to10) {
          0 -> extraCycles = execThumbAlu(op) // Format 4
          1 -> branched = execThumbHiRegBx(op) // Format 5
          2, 3 -> { // Format 6: PC-relative load
            val rd = (op ushr 8) and 0x7
            val imm = (op and 0xFF) shl 2
            val addr = (reg[15] and 3.inv()) + imm
            reg[rd] = memory.read32(addr)
            extraCycles = 1
          }
          else -> {
            // Format 7 & 8: Load/store with register offset
            val ro = (op ushr 6) and 0x7
            val rb = (op ushr 3) and 0x7
            val rd = op and 0x7
            val addr = reg[rb] + reg[ro]
            extraCycles = 1
            if ((op and (1 shl 9)) == 0) {
              // Format 7
              val isLoad = (op and (1 shl 11)) != 0
              val isByte = (op and (1 shl 10)) != 0
              if (isLoad) {
                reg[rd] = if (isByte) memory.read8(addr) else {
                  val raw = memory.read32(addr)
                  val rot = (addr and 3) * 8
                  if (rot == 0) raw else Integer.rotateRight(raw, rot)
                }
              } else {
                if (isByte) memory.write8(addr, reg[rd]) else memory.write32(addr, reg[rd])
              }
            } else {
              // Format 8: Sign-extended byte/halfword
              val h = (op and (1 shl 11)) != 0
              val s = (op and (1 shl 10)) != 0
              when {
                !s && !h -> memory.write16(addr, reg[rd]) // STRH
                !s && h -> { // LDRH
                  val raw = memory.read16(addr)
                  reg[rd] = if ((addr and 1) != 0) Integer.rotateRight(raw, 8) else raw
                }
                s && !h -> { // LDSB
                  val b = memory.read8(addr)
                  reg[rd] = if ((b and 0x80) != 0) b or 0xFFFFFF00.toInt() else b
                }
                else -> { // LDSH
                  if ((addr and 1) != 0) {
                    val b = memory.read8(addr)
                    reg[rd] = if ((b and 0x80) != 0) b or 0xFFFFFF00.toInt() else b
                  } else {
                    reg[rd] = memory.read16Signed(addr)
                  }
                }
              }
            }
          }
        }
      }
      3 -> {
        // Format 9: Load/store with immediate offset
        val isByte = (op and (1 shl 12)) != 0
        val isLoad = (op and (1 shl 11)) != 0
        val imm = (op ushr 6) and 0x1F
        val rb = (op ushr 3) and 0x7
        val rd = op and 0x7
        val addr = reg[rb] + (if (isByte) imm else imm shl 2)
        extraCycles = 1
        if (isLoad) {
          reg[rd] = if (isByte) memory.read8(addr) else {
            val raw = memory.read32(addr)
            val rot = (addr and 3) * 8
            if (rot == 0) raw else Integer.rotateRight(raw, rot)
          }
        } else {
          if (isByte) memory.write8(addr, reg[rd]) else memory.write32(addr, reg[rd])
        }
      }
      4 -> {
        if ((op and (1 shl 12)) == 0) {
          // Format 10: Load/store halfword
          val isLoad = (op and (1 shl 11)) != 0
          val imm = ((op ushr 6) and 0x1F) shl 1
          val rb = (op ushr 3) and 0x7
          val rd = op and 0x7
          val addr = reg[rb] + imm
          extraCycles = 1
          if (isLoad) {
            val raw = memory.read16(addr)
            reg[rd] = if ((addr and 1) != 0) Integer.rotateRight(raw, 8) else raw
          } else {
            memory.write16(addr, reg[rd])
          }
        } else {
          // Format 11: SP-relative load/store
          val isLoad = (op and (1 shl 11)) != 0
          val rd = (op ushr 8) and 0x7
          val imm = (op and 0xFF) shl 2
          val addr = reg[13] + imm
          extraCycles = 1
          if (isLoad) {
            val raw = memory.read32(addr)
            val rot = (addr and 3) * 8
            reg[rd] = if (rot == 0) raw else Integer.rotateRight(raw, rot)
          } else {
            memory.write32(addr, reg[rd])
          }
        }
      }
      5 -> {
        if ((op and (1 shl 12)) == 0) {
          // Format 12: Load address
          val useSp = (op and (1 shl 11)) != 0
          val rd = (op ushr 8) and 0x7
          val imm = (op and 0xFF) shl 2
          reg[rd] = (if (useSp) reg[13] else (reg[15] and 2.inv())) + imm
        } else {
          if (((op ushr 8) and 0xF) == 0) {
            // Format 13: Add offset to SP
            val imm = (op and 0x7F) shl 2
            reg[13] = if ((op and (1 shl 7)) != 0) reg[13] - imm else reg[13] + imm
          } else {
            // Format 14: Push/Pop registers
            val isPop = (op and (1 shl 11)) != 0
            val pclr = (op and (1 shl 8)) != 0
            val regList = op and 0xFF
            val count = Integer.bitCount(regList) + (if (pclr) 1 else 0)
            extraCycles = count
            if (isPop) {
              var sp = reg[13]
              for (i in 0..7) {
                if ((regList and (1 shl i)) != 0) {
                  reg[i] = memory.read32(sp)
                  sp += 4
                }
              }
              if (pclr) {
                val target = memory.read32(sp)
                sp += 4
                reg[13] = sp
                flushPipeline(target)
                branched = true
              } else {
                reg[13] = sp
              }
            } else {
              var sp = reg[13] - count * 4
              reg[13] = sp
              for (i in 0..7) {
                if ((regList and (1 shl i)) != 0) {
                  memory.write32(sp, reg[i])
                  sp += 4
                }
              }
              if (pclr) {
                memory.write32(sp, reg[14])
              }
            }
          }
        }
      }
      6 -> {
        if ((op and (1 shl 12)) == 0) {
          // Format 15: Multiple load/store
          val isLoad = (op and (1 shl 11)) != 0
          val rb = (op ushr 8) and 0x7
          val regList = op and 0xFF
          val count = Integer.bitCount(regList)
          extraCycles = count
          var addr = reg[rb]
          if (isLoad) {
            for (i in 0..7) {
              if ((regList and (1 shl i)) != 0) {
                reg[i] = memory.read32(addr)
                addr += 4
              }
            }
            if ((regList and (1 shl rb)) == 0) reg[rb] = addr
          } else {
            var first = true
            val endAddr = addr + count * 4
            for (i in 0..7) {
              if ((regList and (1 shl i)) != 0) {
                memory.write32(addr, reg[i])
                addr += 4
                if (first) {
                  reg[rb] = endAddr
                  first = false
                }
              }
            }
          }
        } else {
          val cond = (op ushr 8) and 0xF
          if (cond == 0xF) {
            // Format 17: SWI
            biosHle?.handleSwi(op and 0xFF)
          } else if (cond < 0xE && checkCondition(cond)) {
            // Format 16: Conditional branch
            var off = op and 0xFF
            if ((off and 0x80) != 0) off = off or 0xFFFFFF00.toInt()
            flushPipeline(reg[15] + (off shl 1))
            branched = true
          }
        }
      }
      7 -> {
        val sub = (op ushr 11) and 0x3
        when (sub) {
          0 -> {
            // Format 18: Unconditional branch
            var off = op and 0x7FF
            if ((off and 0x400) != 0) off = off or 0xFFFFF800.toInt()
            flushPipeline(reg[15] + (off shl 1))
            branched = true
          }
          2 -> {
            // Format 19 prefix: LR = PC + (offset << 12)
            var off = op and 0x7FF
            if ((off and 0x400) != 0) off = off or 0xFFFFF800.toInt()
            reg[14] = reg[15] + (off shl 12)
          }
          3 -> {
            // Format 19 suffix: nextAddr = LR + (offset << 1); LR = (PC - 2) | 1
            val off = (op and 0x7FF) shl 1
            val target = reg[14] + off
            reg[14] = (reg[15] - 2) or 1
            flushPipeline(target)
            branched = true
          }
        }
      }
    }

    if (!branched) {
      reg[15] += 2
      return baseCycles + extraCycles
    }
    return baseCycles + 2 + extraCycles
  }

  private fun execThumbAlu(op: Int): Int {
    val opcode = (op ushr 6) and 0xF
    val rs = (op ushr 3) and 0x7
    val rd = op and 0x7
    val a = r[rd]
    val b = r[rs]
    shifterCarry = (cpsr and FLAG_C) != 0
    var extra = 0

    when (opcode) {
      0x0 -> { val res = a and b; r[rd] = res; setNzFlags(res) } // AND
      0x1 -> { val res = a xor b; r[rd] = res; setNzFlags(res) } // EOR
      0x2 -> { // LSL
        val res = barrelShiftReg(a, 0, b and 0xFF)
        r[rd] = res; setNzcFlags(res, shifterCarry)
      }
      0x3 -> { // LSR
        val res = barrelShiftReg(a, 1, b and 0xFF)
        r[rd] = res; setNzcFlags(res, shifterCarry)
      }
      0x4 -> { // ASR
        val res = barrelShiftReg(a, 2, b and 0xFF)
        r[rd] = res; setNzcFlags(res, shifterCarry)
      }
      0x5 -> { // ADC
        val cIn = if ((cpsr and FLAG_C) != 0) 1 else 0
        val sum = (a.toLong() and 0xFFFFFFFFL) + (b.toLong() and 0xFFFFFFFFL) + cIn
        val res = sum.toInt()
        r[rd] = res
        setNzcvFlags(res, sum > 0xFFFFFFFFL, ((a xor b).inv() and (a xor res)) < 0)
      }
      0x6 -> { // SBC
        val cIn = if ((cpsr and FLAG_C) != 0) 1 else 0
        val bL = (b.toLong() and 0xFFFFFFFFL) + (1 - cIn)
        val aL = a.toLong() and 0xFFFFFFFFL
        val res = (aL - bL).toInt()
        r[rd] = res
        setNzcvFlags(res, aL >= bL, ((a xor b) and (a xor res)) < 0)
      }
      0x7 -> { // ROR
        val res = barrelShiftReg(a, 3, b and 0xFF)
        r[rd] = res; setNzcFlags(res, shifterCarry)
      }
      0x8 -> setNzFlags(a and b) // TST
      0x9 -> { // NEG
        val res = -b
        r[rd] = res
        setNzcvFlags(res, b == 0, b == Int.MIN_VALUE)
      }
      0xA -> { // CMP
        val res = a - b
        setNzcvFlags(
          res,
          (a xor Int.MIN_VALUE) >= (b xor Int.MIN_VALUE),
          ((a xor b) and (a xor res)) < 0,
        )
      }
      0xB -> { // CMN
        val res = a + b
        setNzcvFlags(
          res,
          (res xor Int.MIN_VALUE) < (a xor Int.MIN_VALUE),
          ((a xor b).inv() and (a xor res)) < 0,
        )
      }
      0xC -> { val res = a or b; r[rd] = res; setNzFlags(res) } // ORR
      0xD -> { val res = a * b; r[rd] = res; setNzFlags(res); extra = 2 } // MUL
      0xE -> { val res = a and b.inv(); r[rd] = res; setNzFlags(res) } // BIC
      0xF -> { val res = b.inv(); r[rd] = res; setNzFlags(res) } // MVN
    }
    return extra
  }

  private fun execThumbHiRegBx(op: Int): Boolean {
    val sub = (op ushr 8) and 0x3
    val h1 = (op ushr 7) and 1
    val h2 = (op ushr 6) and 1
    val rs = ((op ushr 3) and 0x7) or (h2 shl 3)
    val rd = (op and 0x7) or (h1 shl 3)
    val srcVal = r[rs]

    when (sub) {
      0 -> { // ADD
        val res = r[rd] + srcVal
        if (rd == 15) {
          flushPipeline(res)
          return true
        }
        r[rd] = res
      }
      1 -> { // CMP
        val a = r[rd]
        val res = a - srcVal
        setNzcvFlags(
          res,
          (a xor Int.MIN_VALUE) >= (srcVal xor Int.MIN_VALUE),
          ((a xor srcVal) and (a xor res)) < 0,
        )
      }
      2 -> { // MOV
        if (rd == 15) {
          flushPipeline(srcVal)
          return true
        }
        r[rd] = srcVal
      }
      3 -> { // BX
        if ((srcVal and 1) != 0) {
          cpsr = cpsr or FLAG_T
        } else {
          cpsr = cpsr and FLAG_T.inv()
        }
        flushPipeline(srcVal)
        return true
      }
    }
    return false
  }

  private fun barrelShiftImm(value: Int, type: Int, amt: Int): Int {
    return when (type) {
      0 -> { // LSL
        if (amt == 0) value else {
          shifterCarry = ((value ushr (32 - amt)) and 1) != 0
          value shl amt
        }
      }
      1 -> { // LSR
        if (amt == 0) {
          shifterCarry = (value and Int.MIN_VALUE) != 0
          0
        } else {
          shifterCarry = ((value ushr (amt - 1)) and 1) != 0
          value ushr amt
        }
      }
      2 -> { // ASR
        if (amt == 0) {
          shifterCarry = value < 0
          if (value < 0) -1 else 0
        } else {
          shifterCarry = ((value shr (amt - 1)) and 1) != 0
          value shr amt
        }
      }
      else -> { // ROR / RRX
        if (amt == 0) {
          val oldC = if ((cpsr and FLAG_C) != 0) Int.MIN_VALUE else 0
          shifterCarry = (value and 1) != 0
          (value ushr 1) or oldC
        } else {
          val res = Integer.rotateRight(value, amt)
          shifterCarry = (res and Int.MIN_VALUE) != 0
          res
        }
      }
    }
  }

  private fun barrelShiftReg(value: Int, type: Int, amt: Int): Int {
    if (amt == 0) return value
    return when (type) {
      0 -> when {
        amt < 32 -> { shifterCarry = ((value ushr (32 - amt)) and 1) != 0; value shl amt }
        amt == 32 -> { shifterCarry = (value and 1) != 0; 0 }
        else -> { shifterCarry = false; 0 }
      }
      1 -> when {
        amt < 32 -> { shifterCarry = ((value ushr (amt - 1)) and 1) != 0; value ushr amt }
        amt == 32 -> { shifterCarry = (value and Int.MIN_VALUE) != 0; 0 }
        else -> { shifterCarry = false; 0 }
      }
      2 -> when {
        amt < 32 -> { shifterCarry = ((value shr (amt - 1)) and 1) != 0; value shr amt }
        else -> { shifterCarry = value < 0; if (value < 0) -1 else 0 }
      }
      else -> {
        val rot = amt and 31
        val res = if (rot == 0) value else Integer.rotateRight(value, rot)
        shifterCarry = (res and Int.MIN_VALUE) != 0
        res
      }
    }
  }

  private fun checkCondition(cond: Int): Boolean {
    val flags = cpsr
    return when (cond) {
      0x0 -> (flags and FLAG_Z) != 0
      0x1 -> (flags and FLAG_Z) == 0
      0x2 -> (flags and FLAG_C) != 0
      0x3 -> (flags and FLAG_C) == 0
      0x4 -> (flags and FLAG_N) != 0
      0x5 -> (flags and FLAG_N) == 0
      0x6 -> (flags and FLAG_V) != 0
      0x7 -> (flags and FLAG_V) == 0
      0x8 -> (flags and (FLAG_C or FLAG_Z)) == FLAG_C
      0x9 -> (flags and FLAG_C) == 0 || (flags and FLAG_Z) != 0
      0xA -> ((flags and FLAG_N) != 0) == ((flags and FLAG_V) != 0)
      0xB -> ((flags and FLAG_N) != 0) != ((flags and FLAG_V) != 0)
      0xC -> (flags and FLAG_Z) == 0 && (((flags and FLAG_N) != 0) == ((flags and FLAG_V) != 0))
      0xD -> (flags and FLAG_Z) != 0 || (((flags and FLAG_N) != 0) != ((flags and FLAG_V) != 0))
      0xE -> true
      else -> false
    }
  }

  private fun setNzFlags(value: Int) {
    var f = cpsr and (FLAG_N or FLAG_Z).inv()
    if (value < 0) f = f or FLAG_N
    else if (value == 0) f = f or FLAG_Z
    cpsr = f
  }

  private fun setNzcFlags(value: Int, carry: Boolean) {
    var f = cpsr and (FLAG_N or FLAG_Z or FLAG_C).inv()
    if (value < 0) f = f or FLAG_N
    else if (value == 0) f = f or FLAG_Z
    if (carry) f = f or FLAG_C
    cpsr = f
  }

  private fun setNzcvFlags(value: Int, carry: Boolean, overflow: Boolean) {
    var f = cpsr and 0x0FFFFFFF
    if (value < 0) f = f or FLAG_N
    else if (value == 0) f = f or FLAG_Z
    if (carry) f = f or FLAG_C
    if (overflow) f = f or FLAG_V
    cpsr = f
  }

  fun switchMode(newMode: Int) {
    val oldMode = cpsr and MODE_MASK
    if (oldMode == newMode) return

    // Save current banked registers
    if (oldMode == MODE_FIQ) {
      for (i in 0..4) rFiq8to12[i] = r[8 + i]
      spFiq = r[13]; lrFiq = r[14]
    } else {
      for (i in 0..4) rUsr8to12[i] = r[8 + i]
      when (oldMode) {
        MODE_USR, MODE_SYS -> { spUsr = r[13]; lrUsr = r[14] }
        MODE_IRQ -> { spIrq = r[13]; lrIrq = r[14] }
        MODE_SVC -> { spSvc = r[13]; lrSvc = r[14] }
        MODE_ABT -> { spAbt = r[13]; lrAbt = r[14] }
        MODE_UND -> { spUnd = r[13]; lrUnd = r[14] }
      }
    }

    // Load new banked registers
    if (newMode == MODE_FIQ) {
      for (i in 0..4) r[8 + i] = rFiq8to12[i]
      r[13] = spFiq; r[14] = lrFiq
    } else {
      for (i in 0..4) r[8 + i] = rUsr8to12[i]
      when (newMode) {
        MODE_USR, MODE_SYS -> { r[13] = spUsr; r[14] = lrUsr }
        MODE_IRQ -> { r[13] = spIrq; r[14] = lrIrq }
        MODE_SVC -> { r[13] = spSvc; r[14] = lrSvc }
        MODE_ABT -> { r[13] = spAbt; r[14] = lrAbt }
        MODE_UND -> { r[13] = spUnd; r[14] = lrUnd }
        else -> { r[13] = spUsr; r[14] = lrUsr }
      }
    }
    cpsr = (cpsr and MODE_MASK.inv()) or newMode
  }

  private fun getSpsr(): Int = when (cpsr and MODE_MASK) {
    MODE_FIQ -> spsrFiq
    MODE_IRQ -> spsrIrq
    MODE_SVC -> spsrSvc
    MODE_ABT -> spsrAbt
    MODE_UND -> spsrUnd
    else -> cpsr
  }

  private fun setSpsr(value: Int) {
    when (cpsr and MODE_MASK) {
      MODE_FIQ -> spsrFiq = value
      MODE_IRQ -> spsrIrq = value
      MODE_SVC -> spsrSvc = value
      MODE_ABT -> spsrAbt = value
      MODE_UND -> spsrUnd = value
    }
  }

  fun exportBankState(): IntArray = intArrayOf(
    rUsr8to12[0], rUsr8to12[1], rUsr8to12[2], rUsr8to12[3], rUsr8to12[4],
    rFiq8to12[0], rFiq8to12[1], rFiq8to12[2], rFiq8to12[3], rFiq8to12[4],
    spUsr, lrUsr, spFiq, lrFiq, spIrq, lrIrq, spSvc, lrSvc, spAbt, lrAbt, spUnd, lrUnd,
    spsrFiq, spsrIrq, spsrSvc, spsrAbt, spsrUnd,
  )

  fun importBankState(state: IntArray) {
    if (state.size < 27) return
    for (i in 0..4) rUsr8to12[i] = state[i]
    for (i in 0..4) rFiq8to12[i] = state[5 + i]
    spUsr = state[10]; lrUsr = state[11]
    spFiq = state[12]; lrFiq = state[13]
    spIrq = state[14]; lrIrq = state[15]
    spSvc = state[16]; lrSvc = state[17]
    spAbt = state[18]; lrAbt = state[19]
    spUnd = state[20]; lrUnd = state[21]
    spsrFiq = state[22]; spsrIrq = state[23]; spsrSvc = state[24]
    spsrAbt = state[25]; spsrUnd = state[26]
  }
}
