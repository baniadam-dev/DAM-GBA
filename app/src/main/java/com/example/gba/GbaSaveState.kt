package com.example.gba

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Compressed binary Save State serializer/deserializer for DAM GBA (.dss).
 */
object GbaSaveState {
  private const val MAGIC = 0x44414D31 // "DAM1"

  fun capture(
    memory: GbaMemory,
    cpu: Arm7TdmiCpu,
    ppu: GbaPpu,
    biosHle: GbaBiosHle,
    scanline: Int,
  ): ByteArray {
    val rawOut = ByteArrayOutputStream(256 * 1024)
    GZIPOutputStream(rawOut).use { gz ->
      val out = DataOutputStream(gz)
      out.writeInt(MAGIC)
      out.writeInt(scanline)

      // CPU registers & CPSR
      for (reg in cpu.r) out.writeInt(reg)
      out.writeInt(cpu.cpsr)
      out.writeBoolean(cpu.halted)
      val banks = cpu.exportBankState()
      out.writeInt(banks.size)
      for (b in banks) out.writeInt(b)

      // BIOS HLE wait state
      out.writeBoolean(biosHle.isWaitingForIrq)
      out.writeInt(biosHle.waitCheckFlags)
      out.writeBoolean(biosHle.waitDiscardOld)

      // PPU affine state
      val ppuState = ppu.exportState()
      out.writeInt(ppuState.size)
      for (p in ppuState) out.writeInt(p)

      // Memory regions
      writeBytes(out, memory.ewram)
      writeBytes(out, memory.iwram)
      writeBytes(out, memory.io)
      writeBytes(out, memory.palette)
      writeBytes(out, memory.vram)
      writeBytes(out, memory.oam)
      writeBytes(out, memory.sram)

      // Timers & DMA latches
      for (i in 0..3) {
        out.writeInt(memory.dmaSrcLatch[i])
        out.writeInt(memory.dmaDstLatch[i])
        out.writeInt(memory.dmaCntLatch[i])
        out.writeInt(memory.timerReload[i])
        out.writeInt(memory.timerCounter[i])
        out.writeInt(memory.timerSubCycles[i])
        out.writeInt(memory.timerControl[i])
      }
      out.flush()
    }
    return rawOut.toByteArray()
  }

  fun restore(
    data: ByteArray,
    memory: GbaMemory,
    cpu: Arm7TdmiCpu,
    ppu: GbaPpu,
    biosHle: GbaBiosHle,
  ): Int {
    GZIPInputStream(ByteArrayInputStream(data)).use { gz ->
      val inp = DataInputStream(gz)
      val magic = inp.readInt()
      require(magic == MAGIC) { "Invalid DAM GBA save state format" }
      val scanline = inp.readInt()

      for (i in 0..15) cpu.r[i] = inp.readInt()
      cpu.cpsr = inp.readInt()
      cpu.halted = inp.readBoolean()
      val bankCount = inp.readInt()
      val banks = IntArray(bankCount) { inp.readInt() }
      cpu.importBankState(banks)

      biosHle.isWaitingForIrq = inp.readBoolean()
      biosHle.waitCheckFlags = inp.readInt()
      biosHle.waitDiscardOld = inp.readBoolean()

      val ppuCount = inp.readInt()
      val ppuState = IntArray(ppuCount) { inp.readInt() }
      ppu.importState(ppuState)

      readBytesInto(inp, memory.ewram)
      readBytesInto(inp, memory.iwram)
      readBytesInto(inp, memory.io)
      readBytesInto(inp, memory.palette)
      readBytesInto(inp, memory.vram)
      readBytesInto(inp, memory.oam)
      readBytesInto(inp, memory.sram)
      memory.sramDirty = true

      for (i in 0..3) {
        memory.dmaSrcLatch[i] = inp.readInt()
        memory.dmaDstLatch[i] = inp.readInt()
        memory.dmaCntLatch[i] = inp.readInt()
        memory.timerReload[i] = inp.readInt()
        memory.timerCounter[i] = inp.readInt()
        memory.timerSubCycles[i] = inp.readInt()
        memory.timerControl[i] = inp.readInt()
      }
      memory.syncCachedState()
      return scanline
    }
  }

  private fun writeBytes(out: DataOutputStream, bytes: ByteArray) {
    out.writeInt(bytes.size)
    out.write(bytes)
  }

  private fun readBytesInto(inp: DataInputStream, dst: ByteArray) {
    val len = inp.readInt()
    val tmp = ByteArray(len)
    inp.readFully(tmp)
    tmp.copyInto(dst, 0, 0, minOf(len, dst.size))
  }
}
