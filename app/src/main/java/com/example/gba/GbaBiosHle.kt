package com.example.gba

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-Level Emulation (HLE) of GBA BIOS SWI calls and IRQ dispatch.
 * Allows running commercial and homebrew GBA ROMs without an external gba_bios.bin.
 */
class GbaBiosHle(
  private val memory: GbaMemory,
  private val cpu: Arm7TdmiCpu,
) {
  // IntrWait / VBlankIntrWait state
  var isWaitingForIrq: Boolean = false
  var waitCheckFlags: Int = 0
  var waitDiscardOld: Boolean = false
  private val lzWindow = ByteArray(4096)

  fun reset() {
    isWaitingForIrq = false
    waitCheckFlags = 0
    waitDiscardOld = false
  }

  fun handleSwi(comment: Int) {
    when (comment and 0xFF) {
      0x00 -> softReset()
      0x01 -> registerRamReset(cpu.r[0])
      0x02 -> halt()
      0x03 -> stop()
      0x04 -> intrWait(cpu.r[0] != 0, cpu.r[1])
      0x05 -> intrWait(discardOld = true, flags = 0x0001) // VBlankIntrWait
      0x06 -> div(cpu.r[0], cpu.r[1])
      0x07 -> div(cpu.r[1], cpu.r[0]) // DivArm swaps numerator/denominator
      0x08 -> cpu.r[0] = sqrt((cpu.r[0].toLong() and 0xFFFFFFFFL).toDouble()).toInt()
      0x09 -> arcTan()
      0x0A -> arcTan2()
      0x0B -> cpuSet(cpu.r[0], cpu.r[1], cpu.r[2])
      0x0C -> cpuFastSet(cpu.r[0], cpu.r[1], cpu.r[2])
      0x0D -> cpu.r[0] = 0xBAAE187F.toInt() // GetBiosChecksum
      0x0E -> bgAffineSet()
      0x0F -> objAffineSet()
      0x10 -> bitUnPack()
      0x11 -> lz77UnComp(cpu.r[0], cpu.r[1], vram16Bit = false)
      0x12 -> lz77UnComp(cpu.r[0], cpu.r[1], vram16Bit = true)
      0x13 -> huffUnComp()
      0x14 -> rlUnComp(cpu.r[0], cpu.r[1], vram16Bit = false)
      0x15 -> rlUnComp(cpu.r[0], cpu.r[1], vram16Bit = true)
      0x16 -> diffUnFilter(cpu.r[0], cpu.r[1], size16 = false, vram16 = false)
      0x17 -> diffUnFilter(cpu.r[0], cpu.r[1], size16 = false, vram16 = true)
      0x18 -> diffUnFilter(cpu.r[0], cpu.r[1], size16 = true, vram16 = true)
      0x1F -> midiKey2Freq()
      0x2A -> soundBias()
      else -> {
        // Unimplemented minor BIOS call: ignore gracefully
      }
    }
  }

  private fun softReset() {
    cpu.r.fill(0)
    cpu.spSvc = 0x03007FE0
    cpu.spIrq = 0x03007FA0
    cpu.r[13] = 0x03007F00
    cpu.cpsr = Arm7TdmiCpu.MODE_SYS
    memory.write16(0x04000208, 0) // IME = 0
    val flag = memory.read8(0x03007FFA)
    cpu.r[15] = if (flag == 0) 0x08000000 else 0x02000000
  }

  private fun registerRamReset(flags: Int) {
    if ((flags and 0x01) != 0) memory.ewram.fill(0)
    if ((flags and 0x02) != 0) memory.iwram.fill(0, 0, memory.iwram.size - 0x200)
    if ((flags and 0x04) != 0) memory.palette.fill(0)
    if ((flags and 0x08) != 0) memory.vram.fill(0)
    if ((flags and 0x10) != 0) memory.oam.fill(0)
    if ((flags and 0x20) != 0) {
      for (addr in 0x04000120..0x0400015E step 2) memory.write16(addr, 0)
    }
    if ((flags and 0x40) != 0) {
      for (addr in 0x04000060..0x040000A8 step 2) memory.write16(addr, 0)
    }
    if ((flags and 0x80) != 0) {
      for (addr in 0x04000000..0x0400005E step 2) memory.write16(addr, 0)
    }
  }

  private fun halt() {
    cpu.halted = true
  }

  private fun stop() {
    cpu.halted = true
  }

  private fun intrWait(discardOld: Boolean, flags: Int) {
    val biosIfAddr = 0x03007FF8
    if (discardOld) {
      val current = memory.read16(biosIfAddr)
      memory.write16(biosIfAddr, current and flags.inv())
    } else {
      val current = memory.read16(biosIfAddr)
      if ((current and flags) != 0) {
        memory.write16(biosIfAddr, current and flags.inv())
        return
      }
    }
    // Ensure IME is enabled so interrupts can wake the CPU
    memory.write16(0x04000208, 1)
    isWaitingForIrq = true
    waitCheckFlags = flags
    waitDiscardOld = discardOld
    cpu.halted = true
  }

  /** Called when an interrupt occurs and returns to user IRQ handler or wakes IntrWait. */
  fun checkIntrWaitWake(): Boolean {
    if (!isWaitingForIrq) return false
    val biosIf = memory.read16(0x03007FF8)
    if ((biosIf and waitCheckFlags) != 0) {
      memory.write16(0x03007FF8, biosIf and waitCheckFlags.inv())
      isWaitingForIrq = false
      cpu.halted = false
      return true
    }
    return false
  }

  private fun div(num: Int, den: Int) {
    if (den == 0) {
      cpu.r[0] = if (num < 0) -1 else 1
      cpu.r[1] = num
      cpu.r[3] = 1
      return
    }
    val q = num / den
    val rem = num % den
    cpu.r[0] = q
    cpu.r[1] = rem
    cpu.r[3] = kotlin.math.abs(q)
  }

  private fun arcTan() {
    val a = (cpu.r[0].toShort().toInt()) / 16384.0
    val angle = kotlin.math.atan(a)
    cpu.r[0] = ((angle / (Math.PI / 2.0)) * 0x4000).toInt().toShort().toInt()
  }

  private fun arcTan2() {
    val x = cpu.r[0].toShort().toDouble()
    val y = cpu.r[1].toShort().toDouble()
    var res = atan2(y, x) / (2.0 * Math.PI)
    if (res < 0.0) res += 1.0
    cpu.r[0] = ((res * 65536.0).toInt() and 0xFFFF)
  }

  private fun cpuSet(srcInit: Int, dstInit: Int, cnt: Int) {
    val count = cnt and 0x1FFFFF
    val fixed = (cnt and (1 shl 24)) != 0
    val is32 = (cnt and (1 shl 26)) != 0
    var src = srcInit
    var dst = dstInit
    if (is32) {
      src = src and 3.inv()
      dst = dst and 3.inv()
      val fillVal = if (fixed) memory.read32(src) else 0
      for (i in 0 until count) {
        val v = if (fixed) fillVal else memory.read32(src)
        memory.write32(dst, v)
        if (!fixed) src += 4
        dst += 4
      }
    } else {
      src = src and 1.inv()
      dst = dst and 1.inv()
      val fillVal = if (fixed) memory.read16(src) else 0
      for (i in 0 until count) {
        val v = if (fixed) fillVal else memory.read16(src)
        memory.write16(dst, v)
        if (!fixed) src += 2
        dst += 2
      }
    }
  }

  private fun cpuFastSet(srcInit: Int, dstInit: Int, cnt: Int) {
    val rawCount = cnt and 0x1FFFFF
    val count = (rawCount + 7) and 7.inv()
    val fixed = (cnt and (1 shl 24)) != 0
    var src = srcInit and 3.inv()
    var dst = dstInit and 3.inv()
    val fillVal = if (fixed) memory.read32(src) else 0
    for (i in 0 until count) {
      val v = if (fixed) fillVal else memory.read32(src)
      memory.write32(dst, v)
      if (!fixed) src += 4
      dst += 4
    }
  }

  private fun bgAffineSet() {
    var src = cpu.r[0]
    var dst = cpu.r[1]
    val count = cpu.r[2]
    for (i in 0 until count) {
      val origX = memory.read32(src)
      val origY = memory.read32(src + 4)
      val dispX = memory.read16Signed(src + 8)
      val dispY = memory.read16Signed(src + 10)
      val sx = memory.read16Signed(src + 12) / 256.0
      val sy = memory.read16Signed(src + 14) / 256.0
      val angle = (memory.read16(src + 16) / 65536.0) * (2.0 * Math.PI)
      src += 20

      val c = cos(angle)
      val s = sin(angle)
      val pa = (c * sx * 256.0).toInt()
      val pb = (-s * sx * 256.0).toInt()
      val pc = (s * sy * 256.0).toInt()
      val pd = (c * sy * 256.0).toInt()

      val startX = origX - (pa * dispX + pb * dispY)
      val startY = origY - (pc * dispX + pd * dispY)

      memory.write16(dst, pa)
      memory.write16(dst + 2, pb)
      memory.write16(dst + 4, pc)
      memory.write16(dst + 6, pd)
      memory.write32(dst + 8, startX)
      memory.write32(dst + 12, startY)
      dst += 16
    }
  }

  private fun objAffineSet() {
    var src = cpu.r[0]
    var dst = cpu.r[1]
    val count = cpu.r[2]
    val offset = cpu.r[3]
    for (i in 0 until count) {
      val sx = memory.read16Signed(src) / 256.0
      val sy = memory.read16Signed(src + 2) / 256.0
      val angle = (memory.read16(src + 4) / 65536.0) * (2.0 * Math.PI)
      src += 8

      val c = cos(angle)
      val s = sin(angle)
      val pa = (c * sx * 256.0).toInt()
      val pb = (-s * sx * 256.0).toInt()
      val pc = (s * sy * 256.0).toInt()
      val pd = (c * sy * 256.0).toInt()

      memory.write16(dst, pa)
      dst += offset
      memory.write16(dst, pb)
      dst += offset
      memory.write16(dst, pc)
      dst += offset
      memory.write16(dst, pd)
      dst += offset
    }
  }

  private fun bitUnPack() {
    var src = cpu.r[0]
    var dst = cpu.r[1]
    val info = cpu.r[2]
    val srcLen = memory.read16(info)
    val srcBpp = memory.read8(info + 2)
    val dstBpp = memory.read8(info + 3)
    val dataOffsetAll = memory.read32(info + 4)
    val zeroFlag = (dataOffsetAll and Int.MIN_VALUE) != 0
    val dataOffset = dataOffsetAll and Int.MAX_VALUE
    if (srcBpp <= 0 || dstBpp <= 0) return

    val mask = (1 shl srcBpp) - 1
    var buffer = 0
    var bitPos = 0

    for (i in 0 until srcLen) {
      val b = memory.read8(src++)
      var sBit = 0
      while (sBit < 8) {
        var v = (b ushr sBit) and mask
        if (v != 0 || zeroFlag) v += dataOffset
        buffer = buffer or (v shl bitPos)
        bitPos += dstBpp
        if (bitPos >= 32) {
          memory.write32(dst, buffer)
          dst += 4
          buffer = 0
          bitPos = 0
        }
        sBit += srcBpp
      }
    }
  }

  private fun lz77UnComp(srcInit: Int, dstInit: Int, vram16Bit: Boolean) {
    var src = srcInit
    var dst = dstInit
    val header = memory.read32(src)
    src += 4
    var remaining = header ushr 8
    val window = lzWindow
    var winPos = 0
    var outHalf = 0
    var halfByte = false

    while (remaining > 0) {
      val flags = memory.read8(src++)
      var bit = 7
      while (bit >= 0 && remaining > 0) {
        if ((flags and (1 shl bit)) == 0) {
          val b = memory.read8(src++) and 0xFF
          window[winPos and 0xFFF] = b.toByte()
          winPos++
          if (vram16Bit) {
            if (!halfByte) {
              outHalf = b
              halfByte = true
            } else {
              memory.write16(dst, outHalf or (b shl 8))
              dst += 2
              halfByte = false
            }
          } else {
            memory.write8(dst++, b)
          }
          remaining--
        } else {
          val b1 = memory.read8(src++)
          val b2 = memory.read8(src++)
          val len = ((b1 ushr 4) and 0xF) + 3
          val disp = (((b1 and 0xF) shl 8) or b2) + 1
          var k = 0
          while (k < len && remaining > 0) {
            val b = window[(winPos - disp) and 0xFFF].toInt() and 0xFF
            window[winPos and 0xFFF] = b.toByte()
            winPos++
            if (vram16Bit) {
              if (!halfByte) {
                outHalf = b
                halfByte = true
              } else {
                memory.write16(dst, outHalf or (b shl 8))
                dst += 2
                halfByte = false
              }
            } else {
              memory.write8(dst++, b)
            }
            remaining--
            k++
          }
        }
        bit--
      }
    }
  }

  private fun huffUnComp() {
    var src = cpu.r[0]
    var dst = cpu.r[1]
    val header = memory.read32(src)
    src += 4
    val bitSize = header and 0xF
    if (bitSize != 4 && bitSize != 8) return
    val decompSize = header ushr 8
    val treeSize = (memory.read8(src) + 1) * 2
    val treeBase = src + 1
    src += treeSize

    var written = 0
    var nodeAddr = treeBase
    var outWord = 0
    var outBits = 0
    var curDataBits = 0

    while (written < decompSize) {
      val word = memory.read32(src)
      src += 4
      for (b in 31 downTo 0) {
        if (written >= decompSize) break
        val node = memory.read8(nodeAddr)
        val offset = ((node and 0x3F) + 1) * 2
        val childAddr = (nodeAddr and 1.inv()) + offset + ((word ushr b) and 1)
        val isLeaf = if (((word ushr b) and 1) == 0) (node and 0x80) != 0 else (node and 0x40) != 0
        if (isLeaf) {
          val valByte = memory.read8(childAddr)
          outWord = outWord or (valByte shl curDataBits)
          curDataBits += bitSize
          outBits += bitSize
          if (curDataBits >= 32) {
            memory.write32(dst, outWord)
            dst += 4
            outWord = 0
            curDataBits = 0
            written += 4
          }
          nodeAddr = treeBase
        } else {
          nodeAddr = childAddr
        }
      }
    }
  }

  private fun rlUnComp(srcInit: Int, dstInit: Int, vram16Bit: Boolean) {
    var src = srcInit
    var dst = dstInit
    val header = memory.read32(src)
    src += 4
    var remaining = header ushr 8
    var outHalf = 0
    var halfByte = false

    while (remaining > 0) {
      val flag = memory.read8(src++)
      if ((flag and 0x80) == 0) {
        val len = (flag and 0x7F) + 1
        var i = 0
        while (i < len && remaining > 0) {
          val b = memory.read8(src++) and 0xFF
          if (vram16Bit) {
            if (!halfByte) {
              outHalf = b
              halfByte = true
            } else {
              memory.write16(dst, outHalf or (b shl 8))
              dst += 2
              halfByte = false
            }
          } else {
            memory.write8(dst++, b)
          }
          remaining--
          i++
        }
      } else {
        val len = (flag and 0x7F) + 3
        val b = memory.read8(src++) and 0xFF
        var i = 0
        while (i < len && remaining > 0) {
          if (vram16Bit) {
            if (!halfByte) {
              outHalf = b
              halfByte = true
            } else {
              memory.write16(dst, outHalf or (b shl 8))
              dst += 2
              halfByte = false
            }
          } else {
            memory.write8(dst++, b)
          }
          remaining--
          i++
        }
      }
    }
  }

  private fun diffUnFilter(srcInit: Int, dstInit: Int, size16: Boolean, vram16: Boolean) {
    var src = srcInit
    var dst = dstInit
    val header = memory.read32(src)
    src += 4
    var remaining = header ushr 8
    if (!size16) {
      var prev = 0
      var half = 0
      var hasHalf = false
      while (remaining > 0) {
        prev = (prev + memory.read8(src++)) and 0xFF
        if (vram16) {
          if (!hasHalf) {
            half = prev
            hasHalf = true
          } else {
            memory.write16(dst, half or (prev shl 8))
            dst += 2
            hasHalf = false
          }
        } else {
          memory.write8(dst++, prev)
        }
        remaining--
      }
    } else {
      var prev = 0
      while (remaining > 1) {
        prev = (prev + memory.read16(src)) and 0xFFFF
        src += 2
        memory.write16(dst, prev)
        dst += 2
        remaining -= 2
      }
    }
  }

  private fun midiKey2Freq() {
    val waveData = cpu.r[0]
    val mk = cpu.r[1].toDouble()
    val fp = (cpu.r[2] and 0xFF) / 256.0
    val baseFreq = memory.read32(waveData + 4).toDouble() / 1024.0
    val freq = baseFreq * 2.0.pow((mk + fp - 60.0) / 12.0)
    cpu.r[0] = (freq * 1024.0).toInt()
  }

  private fun soundBias() {
    val level = if (cpu.r[0] == 0) 0x0000 else 0x0200
    memory.write16(0x04000088, level)
  }
}
