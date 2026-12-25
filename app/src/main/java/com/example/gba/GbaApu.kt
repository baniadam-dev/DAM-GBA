package com.example.gba

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/**
 * GBA Audio Processing Unit (APU):
 * - DirectSound FIFO A & B with Timer 0/1 overflow consumption and DMA1/2 Sound FIFO refill
 * - PSG Channels 1..4 (Square + Sweep, Square, Wave RAM, Noise LFSR) + 512 Hz Frame Sequencer
 * - Stereo 32,768 Hz PCM output via Android AudioTrack
 */
class GbaApu(private val memory: GbaMemory) {

  companion object {
    const val SAMPLE_RATE = 32768
    private const val FIFO_CAPACITY = 32
    private const val FIFO_MASK = FIFO_CAPACITY - 1
    private const val CYCLES_PER_SAMPLE = 512

    private val DUTY_TABLE = arrayOf(
      booleanArrayOf(false, false, false, false, false, false, false, true),  // 12.5%
      booleanArrayOf(true, false, false, false, false, false, false, true),   // 25%
      booleanArrayOf(true, false, false, false, false, true, true, true),     // 50%
      booleanArrayOf(false, true, true, true, true, true, true, false),       // 75%
    )
  }

  // DirectSound FIFOs
  private val fifoA = ByteArray(FIFO_CAPACITY)
  private var fifoARead = 0
  private var fifoAWrite = 0
  private var fifoACount = 0
  private var sampleA: Byte = 0

  private val fifoB = ByteArray(FIFO_CAPACITY)
  private var fifoBRead = 0
  private var fifoBWrite = 0
  private var fifoBCount = 0
  private var sampleB: Byte = 0

  // PSG Channel 1 (Square + Sweep)
  private var ch1Enabled = false
  private var ch1Freq = 0
  private var ch1Duty = 2
  private var ch1DutyStep = 0
  private var ch1CycleAccum = 0
  private var ch1Length = 0
  private var ch1LengthEnable = false
  private var ch1Vol = 0
  private var ch1EnvInitVol = 0
  private var ch1EnvUp = false
  private var ch1EnvPeriod = 0
  private var ch1EnvTimer = 0
  private var ch1SweepPeriod = 0
  private var ch1SweepNegate = false
  private var ch1SweepShift = 0
  private var ch1SweepTimer = 0
  private var ch1SweepShadow = 0
  private var ch1SweepEnabled = false

  // PSG Channel 2 (Square)
  private var ch2Enabled = false
  private var ch2Freq = 0
  private var ch2Duty = 2
  private var ch2DutyStep = 0
  private var ch2CycleAccum = 0
  private var ch2Length = 0
  private var ch2LengthEnable = false
  private var ch2Vol = 0
  private var ch2EnvInitVol = 0
  private var ch2EnvUp = false
  private var ch2EnvPeriod = 0
  private var ch2EnvTimer = 0

  // PSG Channel 3 (Wave)
  private var ch3Enabled = false
  private var ch3DacEnabled = false
  private var ch3Freq = 0
  private var ch3CycleAccum = 0
  private var ch3SampleIdx = 0
  private var ch3Length = 0
  private var ch3LengthEnable = false

  // PSG Channel 4 (Noise LFSR)
  private var ch4Enabled = false
  private var ch4CycleAccum = 0
  private var ch4Length = 0
  private var ch4LengthEnable = false
  private var ch4Vol = 0
  private var ch4EnvInitVol = 0
  private var ch4EnvUp = false
  private var ch4EnvPeriod = 0
  private var ch4EnvTimer = 0
  private var ch4Lfsr = 0x7FFF

  // 512 Hz Frame Sequencer (every 64 samples @ 32768 Hz)
  private var frameSeqSampleCounter = 0
  private var frameSeqStep = 0

  private val trackLock = Any()
  private var audioTrack: AudioTrack? = null
  private val frameSamples = ShortArray(4096)
  private var sampleWriteIdx = 0
  private var cycleAccum = 0

  @Volatile
  var muted: Boolean = false

  init {
    memory.onFifoWrite = { ch, value ->
      pushFifoWord(ch, value)
    }
    memory.onSoundRegWrite = { reg, value ->
      onSoundRegWrite(reg, value)
    }
    memory.onTimerOverflow = { timerIdx ->
      onTimerOverflow(timerIdx)
    }
  }

  fun start() {
    synchronized(trackLock) {
      if (audioTrack != null) return
      try {
        val minBuf = AudioTrack.getMinBufferSize(
          SAMPLE_RATE,
          AudioFormat.CHANNEL_OUT_STEREO,
          AudioFormat.ENCODING_PCM_16BIT,
        ).let { if (it <= 0) 4096 else it }

        val bufferBytes = maxOf(minBuf * 4, 24576)
        val track = AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_GAME)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build(),
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(SAMPLE_RATE)
              .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
              .build(),
          )
          .setBufferSizeInBytes(bufferBytes)
          .setTransferMode(AudioTrack.MODE_STREAM)
          .build()

        track.play()
        // Pre-prime ~47ms silent cushion so jitter does not immediately underrun AudioTrack
        val primeBuffer = ShortArray(3072)
        track.write(primeBuffer, 0, primeBuffer.size, AudioTrack.WRITE_NON_BLOCKING)
        audioTrack = track
      } catch (_: Throwable) {
        // Robolectric or audio-less environments may throw here; continue silently
        audioTrack = null
      }
    }
  }

  fun stop() {
    synchronized(trackLock) {
      try {
        audioTrack?.pause()
        audioTrack?.flush()
        audioTrack?.release()
      } catch (_: Throwable) {
      } finally {
        audioTrack = null
      }
    }
  }

  fun reset() {
    fifoARead = 0; fifoAWrite = 0; fifoACount = 0; sampleA = 0
    fifoBRead = 0; fifoBWrite = 0; fifoBCount = 0; sampleB = 0
    resetPsg()
    sampleWriteIdx = 0
    cycleAccum = 0
    frameSeqSampleCounter = 0
    frameSeqStep = 0
  }

  private fun resetPsg() {
    ch1Enabled = false; ch1Freq = 0; ch1Duty = 2; ch1DutyStep = 0; ch1CycleAccum = 0
    ch1Length = 0; ch1LengthEnable = false; ch1Vol = 0; ch1EnvInitVol = 0; ch1EnvUp = false
    ch1EnvPeriod = 0; ch1EnvTimer = 0; ch1SweepPeriod = 0; ch1SweepNegate = false
    ch1SweepShift = 0; ch1SweepTimer = 0; ch1SweepShadow = 0; ch1SweepEnabled = false

    ch2Enabled = false; ch2Freq = 0; ch2Duty = 2; ch2DutyStep = 0; ch2CycleAccum = 0
    ch2Length = 0; ch2LengthEnable = false; ch2Vol = 0; ch2EnvInitVol = 0; ch2EnvUp = false
    ch2EnvPeriod = 0; ch2EnvTimer = 0

    ch3Enabled = false; ch3DacEnabled = false; ch3Freq = 0; ch3CycleAccum = 0
    ch3SampleIdx = 0; ch3Length = 0; ch3LengthEnable = false

    ch4Enabled = false; ch4CycleAccum = 0; ch4Length = 0; ch4LengthEnable = false
    ch4Vol = 0; ch4EnvInitVol = 0; ch4EnvUp = false; ch4EnvPeriod = 0; ch4EnvTimer = 0
    ch4Lfsr = 0x7FFF

    memory.psgChannelMask = 0
  }

  private fun updateChannelMask() {
    var mask = 0
    if (ch1Enabled) mask = mask or 1
    if (ch2Enabled) mask = mask or 2
    if (ch3Enabled && ch3DacEnabled) mask = mask or 4
    if (ch4Enabled) mask = mask or 8
    memory.psgChannelMask = mask
  }

  private fun pushFifoWord(ch: Int, word: Int) {
    val buf = if (ch == 0) fifoA else fifoB
    for (i in 0..3) {
      val b = ((word ushr (i * 8)) and 0xFF).toByte()
      if (ch == 0) {
        if (fifoACount < FIFO_CAPACITY) {
          buf[fifoAWrite] = b
          fifoAWrite = (fifoAWrite + 1) and FIFO_MASK
          fifoACount++
        }
      } else {
        if (fifoBCount < FIFO_CAPACITY) {
          buf[fifoBWrite] = b
          fifoBWrite = (fifoBWrite + 1) and FIFO_MASK
          fifoBCount++
        }
      }
    }
  }

  private fun onTimerOverflow(timerIdx: Int) {
    val soundCntX = memory.readIo16Raw(0x084)
    if ((soundCntX and 0x0080) == 0) return

    val soundCntH = memory.readIo16Raw(0x082)
    val fifoATimer = (soundCntH ushr 10) and 1
    val fifoBTimer = (soundCntH ushr 14) and 1

    if (timerIdx == fifoATimer) {
      if (fifoACount > 0) {
        sampleA = fifoA[fifoARead]
        fifoARead = (fifoARead + 1) and FIFO_MASK
        fifoACount--
      }
      if (fifoACount <= 16) {
        memory.runSoundFifoDma(0)
      }
    }

    if (timerIdx == fifoBTimer) {
      if (fifoBCount > 0) {
        sampleB = fifoB[fifoBRead]
        fifoBRead = (fifoBRead + 1) and FIFO_MASK
        fifoBCount--
      }
      if (fifoBCount <= 16) {
        memory.runSoundFifoDma(1)
      }
    }
  }

  private fun onSoundRegWrite(reg: Int, value: Int) {
    when (reg) {
      0x060 -> {
        ch1SweepPeriod = (value ushr 4) and 7
        ch1SweepNegate = (value and 0x0008) != 0
        ch1SweepShift = value and 7
      }
      0x062 -> {
        ch1Duty = (value ushr 6) and 3
        ch1Length = 64 - (value and 0x3F)
        ch1EnvInitVol = (value ushr 12) and 0xF
        ch1EnvUp = (value and 0x0800) != 0
        ch1EnvPeriod = (value ushr 8) and 7
        if (ch1EnvInitVol == 0 && !ch1EnvUp) {
          ch1Enabled = false
          updateChannelMask()
        }
      }
      0x064 -> {
        ch1Freq = value and 0x07FF
        ch1LengthEnable = (value and 0x4000) != 0
        if ((value and 0x8000) != 0) {
          triggerCh1()
        }
      }
      0x068 -> {
        ch2Duty = (value ushr 6) and 3
        ch2Length = 64 - (value and 0x3F)
        ch2EnvInitVol = (value ushr 12) and 0xF
        ch2EnvUp = (value and 0x0800) != 0
        ch2EnvPeriod = (value ushr 8) and 7
        if (ch2EnvInitVol == 0 && !ch2EnvUp) {
          ch2Enabled = false
          updateChannelMask()
        }
      }
      0x06C -> {
        ch2Freq = value and 0x07FF
        ch2LengthEnable = (value and 0x4000) != 0
        if ((value and 0x8000) != 0) {
          triggerCh2()
        }
      }
      0x070 -> {
        ch3DacEnabled = (value and 0x0080) != 0
        if (!ch3DacEnabled) {
          ch3Enabled = false
          updateChannelMask()
        }
      }
      0x072 -> {
        ch3Length = 256 - (value and 0xFF)
      }
      0x074 -> {
        ch3Freq = value and 0x07FF
        ch3LengthEnable = (value and 0x4000) != 0
        if ((value and 0x8000) != 0) {
          triggerCh3()
        }
      }
      0x078 -> {
        ch4Length = 64 - (value and 0x3F)
        ch4EnvInitVol = (value ushr 12) and 0xF
        ch4EnvUp = (value and 0x0800) != 0
        ch4EnvPeriod = (value ushr 8) and 7
        if (ch4EnvInitVol == 0 && !ch4EnvUp) {
          ch4Enabled = false
          updateChannelMask()
        }
      }
      0x07C -> {
        ch4LengthEnable = (value and 0x4000) != 0
        if ((value and 0x8000) != 0) {
          triggerCh4()
        }
      }
      0x082 -> {
        if ((value and 0x0800) != 0) {
          fifoARead = 0
          fifoAWrite = 0
          fifoACount = 0
          sampleA = 0
        }
        if ((value and 0x8000) != 0) {
          fifoBRead = 0
          fifoBWrite = 0
          fifoBCount = 0
          sampleB = 0
        }
      }
      0x084 -> {
        if ((value and 0x0080) == 0) {
          resetPsg()
        }
      }
    }
  }

  private fun triggerCh1() {
    val cntH = memory.readIo16Raw(0x062)
    ch1EnvInitVol = (cntH ushr 12) and 0xF
    ch1EnvUp = (cntH and 0x0800) != 0
    ch1EnvPeriod = (cntH ushr 8) and 7
    ch1Enabled = ch1EnvInitVol > 0 || ch1EnvUp
    if (ch1Length == 0) ch1Length = 64
    ch1Vol = ch1EnvInitVol
    ch1EnvTimer = if (ch1EnvPeriod == 0) 8 else ch1EnvPeriod
    ch1CycleAccum = 0

    ch1SweepShadow = ch1Freq
    ch1SweepTimer = if (ch1SweepPeriod == 0) 8 else ch1SweepPeriod
    ch1SweepEnabled = ch1SweepPeriod > 0 || ch1SweepShift > 0
    if (ch1SweepShift > 0) {
      val next = calcSweepFreq()
      if (next > 2047) ch1Enabled = false
    }
    updateChannelMask()
  }

  private fun triggerCh2() {
    val cntL = memory.readIo16Raw(0x068)
    ch2EnvInitVol = (cntL ushr 12) and 0xF
    ch2EnvUp = (cntL and 0x0800) != 0
    ch2EnvPeriod = (cntL ushr 8) and 7
    ch2Enabled = ch2EnvInitVol > 0 || ch2EnvUp
    if (ch2Length == 0) ch2Length = 64
    ch2Vol = ch2EnvInitVol
    ch2EnvTimer = if (ch2EnvPeriod == 0) 8 else ch2EnvPeriod
    ch2CycleAccum = 0
    updateChannelMask()
  }

  private fun triggerCh3() {
    ch3Enabled = ch3DacEnabled
    if (ch3Length == 0) ch3Length = 256
    ch3SampleIdx = 0
    ch3CycleAccum = 0
    updateChannelMask()
  }

  private fun triggerCh4() {
    val cntL = memory.readIo16Raw(0x078)
    ch4EnvInitVol = (cntL ushr 12) and 0xF
    ch4EnvUp = (cntL and 0x0800) != 0
    ch4EnvPeriod = (cntL ushr 8) and 7
    ch4Enabled = ch4EnvInitVol > 0 || ch4EnvUp
    if (ch4Length == 0) ch4Length = 64
    ch4Vol = ch4EnvInitVol
    ch4EnvTimer = if (ch4EnvPeriod == 0) 8 else ch4EnvPeriod
    ch4Lfsr = 0x7FFF
    ch4CycleAccum = 0
    updateChannelMask()
  }

  private fun calcSweepFreq(): Int {
    val delta = ch1SweepShadow ushr ch1SweepShift
    return if (ch1SweepNegate) ch1SweepShadow - delta else ch1SweepShadow + delta
  }

  private fun clockFrameSequencer() {
    when (frameSeqStep) {
      0, 4 -> clockLengths()
      2, 6 -> {
        clockLengths()
        clockSweep()
      }
      7 -> clockEnvelopes()
    }
    frameSeqStep = (frameSeqStep + 1) and 7
  }

  private fun clockLengths() {
    var changed = false
    if (ch1Enabled && ch1LengthEnable && ch1Length > 0) {
      ch1Length--
      if (ch1Length == 0) {
        ch1Enabled = false
        changed = true
      }
    }
    if (ch2Enabled && ch2LengthEnable && ch2Length > 0) {
      ch2Length--
      if (ch2Length == 0) {
        ch2Enabled = false
        changed = true
      }
    }
    if (ch3Enabled && ch3LengthEnable && ch3Length > 0) {
      ch3Length--
      if (ch3Length == 0) {
        ch3Enabled = false
        changed = true
      }
    }
    if (ch4Enabled && ch4LengthEnable && ch4Length > 0) {
      ch4Length--
      if (ch4Length == 0) {
        ch4Enabled = false
        changed = true
      }
    }
    if (changed) updateChannelMask()
  }

  private fun clockSweep() {
    if (!ch1SweepEnabled || !ch1Enabled) return
    if (ch1SweepTimer > 0) ch1SweepTimer--
    if (ch1SweepTimer == 0) {
      ch1SweepTimer = if (ch1SweepPeriod == 0) 8 else ch1SweepPeriod
      if (ch1SweepPeriod > 0) {
        val next = calcSweepFreq()
        if (next > 2047) {
          ch1Enabled = false
          updateChannelMask()
        } else if (ch1SweepShift > 0 && next >= 0) {
          ch1SweepShadow = next
          ch1Freq = next
          if (calcSweepFreq() > 2047) {
            ch1Enabled = false
            updateChannelMask()
          }
        }
      }
    }
  }

  private fun clockEnvelopes() {
    if (ch1Enabled && ch1EnvPeriod > 0) {
      if (ch1EnvTimer > 0) ch1EnvTimer--
      if (ch1EnvTimer == 0) {
        ch1EnvTimer = ch1EnvPeriod
        if (ch1EnvUp && ch1Vol < 15) ch1Vol++
        else if (!ch1EnvUp && ch1Vol > 0) ch1Vol--
      }
    }
    if (ch2Enabled && ch2EnvPeriod > 0) {
      if (ch2EnvTimer > 0) ch2EnvTimer--
      if (ch2EnvTimer == 0) {
        ch2EnvTimer = ch2EnvPeriod
        if (ch2EnvUp && ch2Vol < 15) ch2Vol++
        else if (!ch2EnvUp && ch2Vol > 0) ch2Vol--
      }
    }
    if (ch4Enabled && ch4EnvPeriod > 0) {
      if (ch4EnvTimer > 0) ch4EnvTimer--
      if (ch4EnvTimer == 0) {
        ch4EnvTimer = ch4EnvPeriod
        if (ch4EnvUp && ch4Vol < 15) ch4Vol++
        else if (!ch4EnvUp && ch4Vol > 0) ch4Vol--
      }
    }
  }

  fun stepCycles(cycles: Int) {
    if (muted) {
      cycleAccum = 0
      sampleWriteIdx = 0
      return
    }
    cycleAccum += cycles
    while (cycleAccum >= CYCLES_PER_SAMPLE) {
      cycleAccum -= CYCLES_PER_SAMPLE
      generateSample()
    }
  }

  private fun stepPsgChannel1(): Int {
    if (!ch1Enabled || ch1Vol == 0) return 0
    val stepCycles = ((2048 - ch1Freq) shl 4).coerceAtLeast(16)
    ch1CycleAccum += CYCLES_PER_SAMPLE
    while (ch1CycleAccum >= stepCycles) {
      ch1CycleAccum -= stepCycles
      ch1DutyStep = (ch1DutyStep + 1) and 7
    }
    return if (DUTY_TABLE[ch1Duty][ch1DutyStep]) ch1Vol else -ch1Vol
  }

  private fun stepPsgChannel2(): Int {
    if (!ch2Enabled || ch2Vol == 0) return 0
    val stepCycles = ((2048 - ch2Freq) shl 4).coerceAtLeast(16)
    ch2CycleAccum += CYCLES_PER_SAMPLE
    while (ch2CycleAccum >= stepCycles) {
      ch2CycleAccum -= stepCycles
      ch2DutyStep = (ch2DutyStep + 1) and 7
    }
    return if (DUTY_TABLE[ch2Duty][ch2DutyStep]) ch2Vol else -ch2Vol
  }

  private fun stepPsgChannel3(): Int {
    if (!ch3Enabled || !ch3DacEnabled) return 0
    val cntL = memory.readIo16Raw(0x070)
    val cntH = memory.readIo16Raw(0x072)
    val twoBanks = (cntL and 0x0020) != 0
    val playBank = (cntL ushr 6) and 1
    val stepCycles = ((2048 - ch3Freq) shl 3).coerceAtLeast(8)

    ch3CycleAccum += CYCLES_PER_SAMPLE
    while (ch3CycleAccum >= stepCycles) {
      ch3CycleAccum -= stepCycles
      ch3SampleIdx = if (twoBanks) (ch3SampleIdx + 1) and 63 else (ch3SampleIdx + 1) and 31
    }

    val bank = if (twoBanks) (ch3SampleIdx ushr 5) and 1 else playBank
    val byteIdx = (ch3SampleIdx and 31) ushr 1
    val byteVal = memory.waveRam[bank][byteIdx].toInt() and 0xFF
    val nibble = if ((ch3SampleIdx and 1) == 0) (byteVal ushr 4) else (byteVal and 0xF)

    val volScaled = if ((cntH and 0x8000) != 0) {
      (nibble * 3) ushr 2
    } else {
      when ((cntH ushr 13) and 3) {
        1 -> nibble
        2 -> nibble ushr 1
        3 -> nibble ushr 2
        else -> 0
      }
    }
    return (volScaled - 7) * 2
  }

  private fun stepPsgChannel4(): Int {
    if (!ch4Enabled || ch4Vol == 0) return 0
    val cntH = memory.readIo16Raw(0x07C)
    val r = cntH and 7
    val s = (cntH ushr 4) and 0xF
    val base = if (r == 0) 32 else (r shl 6)
    val stepCycles = (base shl s.coerceAtMost(13)).coerceAtLeast(32)
    val shortWidth = (cntH and 0x0008) != 0

    ch4CycleAccum += CYCLES_PER_SAMPLE
    while (ch4CycleAccum >= stepCycles) {
      ch4CycleAccum -= stepCycles
      val xor = (ch4Lfsr and 1) xor ((ch4Lfsr ushr 1) and 1)
      ch4Lfsr = (ch4Lfsr ushr 1) or (xor shl 14)
      if (shortWidth) {
        ch4Lfsr = (ch4Lfsr and (1 shl 6).inv()) or (xor shl 6)
      }
    }
    return if ((ch4Lfsr and 1) == 0) ch4Vol else -ch4Vol
  }

  private fun generateSample() {
    val soundCntX = memory.readIo16Raw(0x084)
    if ((soundCntX and 0x0080) == 0 || muted) {
      writeStereo(0, 0)
      return
    }

    frameSeqSampleCounter++
    if (frameSeqSampleCounter >= 64) {
      frameSeqSampleCounter = 0
      clockFrameSequencer()
    }

    val soundCntL = memory.readIo16Raw(0x080)
    val soundCntH = memory.readIo16Raw(0x082)

    var left = 0
    var right = 0

    // PSG Channels 1..4 mix
    if (memory.psgChannelMask != 0) {
      val c1 = stepPsgChannel1()
      val c2 = stepPsgChannel2()
      val c3 = stepPsgChannel3()
      val c4 = stepPsgChannel4()

      var psgR = 0
      var psgL = 0
      if ((soundCntL and 0x0100) != 0) psgR += c1
      if ((soundCntL and 0x0200) != 0) psgR += c2
      if ((soundCntL and 0x0400) != 0) psgR += c3
      if ((soundCntL and 0x0800) != 0) psgR += c4

      if ((soundCntL and 0x1000) != 0) psgL += c1
      if ((soundCntL and 0x2000) != 0) psgL += c2
      if ((soundCntL and 0x4000) != 0) psgL += c3
      if ((soundCntL and 0x8000) != 0) psgL += c4

      val masterR = (soundCntL and 7) + 1
      val masterL = ((soundCntL ushr 4) and 7) + 1
      val psgScale = when (soundCntH and 3) {
        0 -> 1
        1 -> 2
        else -> 4
      }
      right += psgR * masterR * psgScale * 10
      left += psgL * masterL * psgScale * 10
    }

    // DirectSound FIFO A & B mix
    val volA = if ((soundCntH and 0x0004) != 0) 2 else 1
    val volB = if ((soundCntH and 0x0008) != 0) 2 else 1
    val aOut = sampleA.toInt() * volA * 48
    val bOut = sampleB.toInt() * volB * 48

    if ((soundCntH and 0x0100) != 0) right += aOut
    if ((soundCntH and 0x0200) != 0) left += aOut
    if ((soundCntH and 0x1000) != 0) right += bOut
    if ((soundCntH and 0x2000) != 0) left += bOut

    writeStereo(
      left.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort(),
      right.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort(),
    )
  }

  @JvmField internal var lastLeft: Short = 0
  @JvmField internal var lastRight: Short = 0

  private fun writeStereo(l: Short, r: Short) {
    lastLeft = l
    lastRight = r
    if (sampleWriteIdx + 1 < frameSamples.size) {
      frameSamples[sampleWriteIdx++] = l
      frameSamples[sampleWriteIdx++] = r
    }
    if (sampleWriteIdx >= 3072) {
      flushToTrack()
    }
  }

  fun flushToTrack() {
    if (sampleWriteIdx <= 0) return
    synchronized(trackLock) {
      val track = audioTrack
      if (track != null && !muted) {
        try {
          if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            track.play()
          }
          val written = track.write(frameSamples, 0, sampleWriteIdx, AudioTrack.WRITE_NON_BLOCKING)
          if (written > 0 && written < sampleWriteIdx) {
            val remaining = sampleWriteIdx - written
            if (remaining <= 512) {
              System.arraycopy(frameSamples, written, frameSamples, 0, remaining)
              sampleWriteIdx = remaining
              return
            }
          }
        } catch (_: Throwable) {
        }
      }
      sampleWriteIdx = 0
    }
  }
}
