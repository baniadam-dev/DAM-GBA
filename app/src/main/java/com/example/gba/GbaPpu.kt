package com.example.gba

/**
 * GBA Picture Processing Unit (PPU):
 * Scanline renderer supporting Modes 0..5, 4bpp/8bpp tiled BGs, affine BGs,
 * 128 OAM regular/affine sprites, priority sorting, and color blending/brightness.
 */
class GbaPpu(private val memory: GbaMemory) {

  companion object {
    const val SCREEN_WIDTH = 240
    const val SCREEN_HEIGHT = 160

    private val OBJ_SIZES = arrayOf(
      intArrayOf(8, 8, 16, 16, 32, 32, 64, 64),     // Shape 0: Square
      intArrayOf(16, 8, 32, 8, 32, 16, 64, 32),    // Shape 1: Horizontal
      intArrayOf(8, 16, 8, 32, 16, 32, 32, 64),    // Shape 2: Vertical
    )

    private val BGR555_LUT = IntArray(32768) { c ->
      val r5 = c and 0x1F
      val g5 = (c ushr 5) and 0x1F
      val b5 = (c ushr 10) and 0x1F
      val r = (r5 shl 3) or (r5 ushr 2)
      val g = (g5 shl 3) or (g5 ushr 2)
      val b = (b5 shl 3) or (b5 ushr 2)
      (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
  }

  val framebuffer = IntArray(SCREEN_WIDTH * SCREEN_HEIGHT)

  // Per-scanline layer buffers (15-bit BGR555 + flags)
  private val bgPixels = Array(4) { IntArray(SCREEN_WIDTH) }
  private val bgVisible = Array(4) { BooleanArray(SCREEN_WIDTH) }
  private val objColor = IntArray(SCREEN_WIDTH)
  private val objPrio = IntArray(SCREEN_WIDTH)
  private val objVisible = BooleanArray(SCREEN_WIDTH)
  private val objSemiTrans = BooleanArray(SCREEN_WIDTH)
  private val bgPrio = IntArray(4)
  private val sortedBgs = IntArray(4)
  private var hasSemiTransObj = false
  private var objLinePrioMask = 0

  // Internal affine reference points latched at VBlank / register write
  private var bg2RefX = 0
  private var bg2RefY = 0
  private var bg3RefX = 0
  private var bg3RefY = 0

  // Per-frame pre-scanned active OAM sprites (eliminates 128 * 160 repeated decodes)
  private var oamScannedForFrame = false
  private var activeObjCount = 0
  private val lineHasObj = BooleanArray(SCREEN_HEIGHT)
  private val sObjY = IntArray(128)
  private val sObjX = IntArray(128)
  private val sObjW = IntArray(128)
  private val sObjH = IntArray(128)
  private val sObjBoundW = IntArray(128)
  private val sObjBoundH = IntArray(128)
  private val sObjPrio = IntArray(128)
  private val sObjBaseTile = IntArray(128)
  private val sObjPalBank = IntArray(128)
  private val sObjTilesPerRow = IntArray(128)
  private val sObj8bpp = BooleanArray(128)
  private val sObjHFlip = BooleanArray(128)
  private val sObjVFlip = BooleanArray(128)
  private val sObjAffine = BooleanArray(128)
  private val sObjSemiTrans = BooleanArray(128)
  private val sObjPa = IntArray(128)
  private val sObjPb = IntArray(128)
  private val sObjPc = IntArray(128)
  private val sObjPd = IntArray(128)

  fun reset() {
    framebuffer.fill(0xFF000000.toInt())
    bg2RefX = 0
    bg2RefY = 0
    bg3RefX = 0
    bg3RefY = 0
    oamScannedForFrame = false
    activeObjCount = 0
    lineHasObj.fill(false)
  }

  fun onFrameStart() {
    bg2RefX = signExtend28(memory.readIo32Raw(0x028))
    bg2RefY = signExtend28(memory.readIo32Raw(0x02C))
    bg3RefX = signExtend28(memory.readIo32Raw(0x038))
    bg3RefY = signExtend28(memory.readIo32Raw(0x03C))
    oamScannedForFrame = false
  }

  fun renderScanline(y: Int) {
    if (y !in 0 until SCREEN_HEIGHT) return
    val rowOffset = y * SCREEN_WIDTH
    val dispcnt = memory.readIo16Raw(0x000)

    // Forced blank displays white screen on real GBA
    if ((dispcnt and 0x0080) != 0) {
      framebuffer.fill(0xFFFFFFFF.toInt(), rowOffset, rowOffset + SCREEN_WIDTH)
      return
    }

    val mode = dispcnt and 0x7
    val allowedBgMask = when (mode) {
      0 -> (dispcnt ushr 8) and 0x0F
      1 -> (dispcnt ushr 8) and 0x07
      2 -> (dispcnt ushr 8) and 0x0C
      3, 4, 5 -> (dispcnt ushr 8) and 0x04
      else -> 0
    }

    for (bg in 0..3) {
      if ((allowedBgMask and (1 shl bg)) != 0) {
        bgVisible[bg].fill(false)
      }
    }
    hasSemiTransObj = false
    objLinePrioMask = 0
    val objEnabled = (dispcnt and 0x1000) != 0
    var hasObjOnLine = false
    if (objEnabled) {
      if (!oamScannedForFrame) scanOam()
      hasObjOnLine = lineHasObj[y]
      if (hasObjOnLine) {
        objVisible.fill(false)
        objPrio.fill(4)
        objSemiTrans.fill(false)
      }
    }

    when (mode) {
      0 -> {
        for (bg in 0..3) {
          if ((allowedBgMask and (1 shl bg)) != 0) renderRegularBgLine(bg, y)
        }
      }
      1 -> {
        if ((allowedBgMask and 0x1) != 0) renderRegularBgLine(0, y)
        if ((allowedBgMask and 0x2) != 0) renderRegularBgLine(1, y)
        if ((allowedBgMask and 0x4) != 0) renderAffineBgLine(2, y)
      }
      2 -> {
        if ((allowedBgMask and 0x4) != 0) renderAffineBgLine(2, y)
        if ((allowedBgMask and 0x8) != 0) renderAffineBgLine(3, y)
      }
      3 -> if ((allowedBgMask and 0x4) != 0) renderMode3Line(y)
      4 -> if ((allowedBgMask and 0x4) != 0) renderMode4Line(y, (dispcnt and 0x10) != 0)
      5 -> if ((allowedBgMask and 0x4) != 0) renderMode5Line(y, (dispcnt and 0x10) != 0)
    }

    if (hasObjOnLine) {
      renderObjectsLine(y, (dispcnt and 0x0040) != 0)
    }

    // Update affine reference coordinates per scanline
    if (mode == 1 || mode == 2) {
      bg2RefX += memory.read16Signed(0x04000022)
      bg2RefY += memory.read16Signed(0x04000026)
      if (mode == 2) {
        bg3RefX += memory.read16Signed(0x04000032)
        bg3RefY += memory.read16Signed(0x04000036)
      }
    }

    compositeScanline(y, dispcnt, allowedBgMask, hasObjOnLine, rowOffset)
  }

  private fun renderRegularBgLine(bg: Int, y: Int) {
    val bgCnt = memory.readIo16Raw(0x008 + bg * 2)
    val charBase = ((bgCnt ushr 2) and 0x3) * 0x4000
    val is8bpp = (bgCnt and 0x0080) != 0
    val screenBase = ((bgCnt ushr 8) and 0x1F) * 0x800
    val sizeMode = (bgCnt ushr 14) and 0x3

    val widthMask = if ((sizeMode and 1) != 0) 511 else 255
    val heightMask = if ((sizeMode and 2) != 0) 511 else 255

    val hofs = memory.readIo16Raw(0x010 + bg * 4) and 0x1FF
    val vofs = memory.readIo16Raw(0x012 + bg * 4) and 0x1FF

    val py = (y + vofs) and heightMask
    val tileY = py ushr 3
    val inTileY = py and 7
    val yBlockAdd = if (tileY >= 32) (if (sizeMode == 3) 0x1000 else 0x800) else 0
    val tileYBase = (tileY and 31) * 32

    val pxBuf = bgPixels[bg]
    val visBuf = bgVisible[bg]
    val vram = memory.vram
    val pal15 = memory.palette15

    var px = hofs and widthMask
    var x = 0
    while (x < SCREEN_WIDTH) {
      val tileX = px ushr 3
      val inTileX = px and 7
      val count = minOf(8 - inTileX, SCREEN_WIDTH - x)

      var blockOffset = (tileYBase + (tileX and 31)) * 2 + yBlockAdd
      if (tileX >= 32) blockOffset += 0x800

      val mapAddr = (screenBase + blockOffset) and 0xFFFF
      val entry = (vram[mapAddr].toInt() and 0xFF) or ((vram[mapAddr + 1].toInt() and 0xFF) shl 8)
      val tileNum = entry and 0x3FF
      val hFlip = (entry and 0x0400) != 0
      val vFlip = (entry and 0x0800) != 0
      val palBank = (entry ushr 12) and 0xF
      val ty = if (vFlip) 7 - inTileY else inTileY

      if (is8bpp) {
        val rowAddr = charBase + tileNum * 64 + ty * 8
        if (rowAddr + 7 < 0x10000) {
          val w0 = vram[rowAddr].toInt() or vram[rowAddr + 1].toInt() or
            vram[rowAddr + 2].toInt() or vram[rowAddr + 3].toInt()
          val w1 = vram[rowAddr + 4].toInt() or vram[rowAddr + 5].toInt() or
            vram[rowAddr + 6].toInt() or vram[rowAddr + 7].toInt()
          if ((w0 or w1) != 0) {
            for (k in 0 until count) {
              val tx = if (hFlip) 7 - (inTileX + k) else (inTileX + k)
              val colorIdx = vram[rowAddr + tx].toInt() and 0xFF
              if (colorIdx != 0) {
                pxBuf[x + k] = pal15[colorIdx]
                visBuf[x + k] = true
              }
            }
          }
        }
      } else {
        val rowAddr = charBase + tileNum * 32 + ty * 4
        if (rowAddr + 3 < 0x10000) {
          val rowWord = (vram[rowAddr].toInt() and 0xFF) or
            ((vram[rowAddr + 1].toInt() and 0xFF) shl 8) or
            ((vram[rowAddr + 2].toInt() and 0xFF) shl 16) or
            ((vram[rowAddr + 3].toInt() and 0xFF) shl 24)
          if (rowWord != 0) {
            val bankOff = palBank shl 4
            if (count == 8) {
              if (!hFlip) {
                var c = rowWord and 0xF
                if (c != 0) { pxBuf[x] = pal15[bankOff + c]; visBuf[x] = true }
                c = (rowWord ushr 4) and 0xF
                if (c != 0) { pxBuf[x + 1] = pal15[bankOff + c]; visBuf[x + 1] = true }
                c = (rowWord ushr 8) and 0xF
                if (c != 0) { pxBuf[x + 2] = pal15[bankOff + c]; visBuf[x + 2] = true }
                c = (rowWord ushr 12) and 0xF
                if (c != 0) { pxBuf[x + 3] = pal15[bankOff + c]; visBuf[x + 3] = true }
                c = (rowWord ushr 16) and 0xF
                if (c != 0) { pxBuf[x + 4] = pal15[bankOff + c]; visBuf[x + 4] = true }
                c = (rowWord ushr 20) and 0xF
                if (c != 0) { pxBuf[x + 5] = pal15[bankOff + c]; visBuf[x + 5] = true }
                c = (rowWord ushr 24) and 0xF
                if (c != 0) { pxBuf[x + 6] = pal15[bankOff + c]; visBuf[x + 6] = true }
                c = (rowWord ushr 28) and 0xF
                if (c != 0) { pxBuf[x + 7] = pal15[bankOff + c]; visBuf[x + 7] = true }
              } else {
                var c = (rowWord ushr 28) and 0xF
                if (c != 0) { pxBuf[x] = pal15[bankOff + c]; visBuf[x] = true }
                c = (rowWord ushr 24) and 0xF
                if (c != 0) { pxBuf[x + 1] = pal15[bankOff + c]; visBuf[x + 1] = true }
                c = (rowWord ushr 20) and 0xF
                if (c != 0) { pxBuf[x + 2] = pal15[bankOff + c]; visBuf[x + 2] = true }
                c = (rowWord ushr 16) and 0xF
                if (c != 0) { pxBuf[x + 3] = pal15[bankOff + c]; visBuf[x + 3] = true }
                c = (rowWord ushr 12) and 0xF
                if (c != 0) { pxBuf[x + 4] = pal15[bankOff + c]; visBuf[x + 4] = true }
                c = (rowWord ushr 8) and 0xF
                if (c != 0) { pxBuf[x + 5] = pal15[bankOff + c]; visBuf[x + 5] = true }
                c = (rowWord ushr 4) and 0xF
                if (c != 0) { pxBuf[x + 6] = pal15[bankOff + c]; visBuf[x + 6] = true }
                c = rowWord and 0xF
                if (c != 0) { pxBuf[x + 7] = pal15[bankOff + c]; visBuf[x + 7] = true }
              }
            } else {
              for (k in 0 until count) {
                val tx = if (hFlip) 7 - (inTileX + k) else (inTileX + k)
                val colorIdx = (rowWord ushr (tx shl 2)) and 0xF
                if (colorIdx != 0) {
                  pxBuf[x + k] = pal15[bankOff + colorIdx]
                  visBuf[x + k] = true
                }
              }
            }
          }
        }
      }

      x += count
      px = (px + count) and widthMask
    }
  }

  private fun renderAffineBgLine(bg: Int, y: Int) {
    val bgCnt = memory.readIo16Raw(0x008 + bg * 2)
    val charBase = ((bgCnt ushr 2) and 0x3) * 0x4000
    val wrap = (bgCnt and 0x2000) != 0
    val screenBase = ((bgCnt ushr 8) and 0x1F) * 0x800
    val sizeMode = (bgCnt ushr 14) and 0x3
    val tilesPerSide = 16 shl sizeMode
    val sizePx = tilesPerSide * 8

    val pa = memory.read16Signed(0x04000020 + (bg - 2) * 0x10)
    val pc = memory.read16Signed(0x04000024 + (bg - 2) * 0x10)
    var curX = if (bg == 2) bg2RefX else bg3RefX
    var curY = if (bg == 2) bg2RefY else bg3RefY

    val pxBuf = bgPixels[bg]
    val visBuf = bgVisible[bg]
    val vram = memory.vram
    val pal15 = memory.palette15

    for (x in 0 until SCREEN_WIDTH) {
      var tx = curX shr 8
      var ty = curY shr 8
      curX += pa
      curY += pc

      if (wrap) {
        tx = tx and (sizePx - 1)
        ty = ty and (sizePx - 1)
      } else if (tx < 0 || ty < 0 || tx >= sizePx || ty >= sizePx) {
        continue
      }

      val mapAddr = screenBase + (ty ushr 3) * tilesPerSide + (tx ushr 3)
      if (mapAddr >= 0x10000) continue
      val tileNum = vram[mapAddr].toInt() and 0xFF
      val pixelAddr = charBase + tileNum * 64 + (ty and 7) * 8 + (tx and 7)
      if (pixelAddr >= 0x10000) continue
      val colorIdx = vram[pixelAddr].toInt() and 0xFF
      if (colorIdx != 0) {
        pxBuf[x] = pal15[colorIdx]
        visBuf[x] = true
      }
    }
  }

  private fun renderMode3Line(y: Int) {
    val pxBuf = bgPixels[2]
    val visBuf = bgVisible[2]
    val vram = memory.vram
    var addr = y * SCREEN_WIDTH * 2
    for (x in 0 until SCREEN_WIDTH) {
      pxBuf[x] = ((vram[addr].toInt() and 0xFF) or ((vram[addr + 1].toInt() and 0xFF) shl 8)) and 0x7FFF
      visBuf[x] = true
      addr += 2
    }
  }

  private fun renderMode4Line(y: Int, pageFlip: Boolean) {
    val pxBuf = bgPixels[2]
    val visBuf = bgVisible[2]
    val vram = memory.vram
    val pal15 = memory.palette15
    var addr = (if (pageFlip) 0xA000 else 0) + y * SCREEN_WIDTH
    for (x in 0 until SCREEN_WIDTH) {
      val idx = vram[addr++].toInt() and 0xFF
      if (idx != 0) {
        pxBuf[x] = pal15[idx]
        visBuf[x] = true
      }
    }
  }

  private fun renderMode5Line(y: Int, pageFlip: Boolean) {
    if (y >= 128) return
    val pxBuf = bgPixels[2]
    val visBuf = bgVisible[2]
    val vram = memory.vram
    var addr = (if (pageFlip) 0xA000 else 0) + y * 160 * 2
    for (x in 0 until 160) {
      pxBuf[x] = ((vram[addr].toInt() and 0xFF) or ((vram[addr + 1].toInt() and 0xFF) shl 8)) and 0x7FFF
      visBuf[x] = true
      addr += 2
    }
  }

  private fun scanOam() {
    val oam = memory.oam
    lineHasObj.fill(false)
    var count = 0
    for (i in 0 until 128) {
      val base = i * 8
      val attr0 = (oam[base].toInt() and 0xFF) or ((oam[base + 1].toInt() and 0xFF) shl 8)
      val modeBits = (attr0 ushr 8) and 0x3
      if (modeBits == 2) continue

      val gfxMode = (attr0 ushr 10) and 0x3
      if (gfxMode >= 2) continue // Prohibited or OBJ window mask

      val shape = (attr0 ushr 14) and 0x3
      if (shape == 3) continue

      val attr1 = (oam[base + 2].toInt() and 0xFF) or ((oam[base + 3].toInt() and 0xFF) shl 8)
      val attr2 = (oam[base + 4].toInt() and 0xFF) or ((oam[base + 5].toInt() and 0xFF) shl 8)

      val sizeIdx = (attr1 ushr 14) and 0x3
      val w = OBJ_SIZES[shape][sizeIdx * 2]
      val h = OBJ_SIZES[shape][sizeIdx * 2 + 1]
      val isAffine = (modeBits and 1) != 0
      val doubleSize = modeBits == 3
      val boundW = if (doubleSize) w * 2 else w
      val boundH = if (doubleSize) h * 2 else h

      var objY = attr0 and 0xFF
      if (objY >= 160) objY -= 256
      if (objY + boundH <= 0 || objY >= SCREEN_HEIGHT) continue

      var objX = attr1 and 0x1FF
      if (objX >= 240) objX -= 512
      if (objX + boundW <= 0 || objX >= SCREEN_WIDTH) continue

      val yStart = maxOf(0, objY)
      val yEnd = minOf(SCREEN_HEIGHT, objY + boundH)
      for (yy in yStart until yEnd) {
        lineHasObj[yy] = true
      }

      sObjY[count] = objY
      sObjX[count] = objX
      sObjW[count] = w
      sObjH[count] = h
      sObjBoundW[count] = boundW
      sObjBoundH[count] = boundH
      sObjPrio[count] = (attr2 ushr 10) and 0x3
      sObjBaseTile[count] = attr2 and 0x3FF
      sObj8bpp[count] = (attr0 and 0x2000) != 0
      sObjPalBank[count] = (attr2 ushr 12) and 0xF
      sObjTilesPerRow[count] = w ushr 3
      sObjHFlip[count] = !isAffine && ((attr1 and 0x1000) != 0)
      sObjVFlip[count] = !isAffine && ((attr1 and 0x2000) != 0)
      sObjAffine[count] = isAffine
      sObjSemiTrans[count] = gfxMode == 1
      if (isAffine) {
        val mBase = ((attr1 ushr 9) and 0x1F) * 32
        sObjPa[count] = readOamSigned16(oam, mBase + 6)
        sObjPb[count] = readOamSigned16(oam, mBase + 14)
        sObjPc[count] = readOamSigned16(oam, mBase + 22)
        sObjPd[count] = readOamSigned16(oam, mBase + 30)
      }
      count++
    }
    activeObjCount = count
    oamScannedForFrame = true
  }

  private fun renderObjectsLine(y: Int, mapping1D: Boolean) {
    if (!oamScannedForFrame) scanOam()
    val count = activeObjCount
    if (count == 0) return

    val vram = memory.vram
    val pal15 = memory.palette15
    val oVis = objVisible
    val oPrio = objPrio
    val oCol = objColor
    val oSemi = objSemiTrans

    for (idx in 0 until count) {
      val objY = sObjY[idx]
      val boundH = sObjBoundH[idx]
      if (y < objY || y >= objY + boundH) continue

      val objX = sObjX[idx]
      val w = sObjW[idx]
      val h = sObjH[idx]
      val boundW = sObjBoundW[idx]
      val prio = sObjPrio[idx]
      val baseTile = sObjBaseTile[idx]
      val is8bpp = sObj8bpp[idx]
      val tilesPerRow = sObjTilesPerRow[idx]
      val isAffine = sObjAffine[idx]
      val isSemi = sObjSemiTrans[idx]

      val localY = y - objY
      val palOffset = 256 + (if (is8bpp) 0 else sObjPalBank[idx] * 16)
      val startLx = if (objX < 0) -objX else 0
      val endLx = minOf(boundW, SCREEN_WIDTH - objX)

      if (isAffine) {
        val pa = sObjPa[idx]
        val pb = sObjPb[idx]
        val pc = sObjPc[idx]
        val pd = sObjPd[idx]
        val halfW = boundW / 2
        val halfH = boundH / 2
        val wHalf = w / 2
        val hHalf = h / 2
        val dy = localY - halfH

        for (lx in startLx until endLx) {
          val sx = objX + lx
          if (oVis[sx] && oPrio[sx] <= prio) continue
          val dx = lx - halfW
          val texX = ((pa * dx + pb * dy) shr 8) + wHalf
          val texY = ((pc * dx + pd * dy) shr 8) + hHalf
          if (texX < 0 || texX >= w || texY < 0 || texY >= h) continue

          val tileX = texX ushr 3
          val tileY = texY ushr 3
          val inX = texX and 7
          val inY = texY and 7
          val tileNum = if (mapping1D) {
            baseTile + (tileY * tilesPerRow + tileX) * (if (is8bpp) 2 else 1)
          } else {
            ((baseTile and 0x3E0) + tileY * 32 + ((baseTile and 0x1F) + tileX * (if (is8bpp) 2 else 1))) and 0x3FF
          }
          val colorIdx = if (is8bpp) {
            vram[0x10000 + ((tileNum * 32 + inY * 8 + inX) and 0x7FFF)].toInt() and 0xFF
          } else {
            val byteVal = vram[0x10000 + ((tileNum * 32 + inY * 4 + (inX ushr 1)) and 0x7FFF)].toInt() and 0xFF
            if ((inX and 1) == 0) (byteVal and 0xF) else (byteVal ushr 4)
          }
          if (colorIdx != 0) {
            oCol[sx] = pal15[palOffset + colorIdx]
            oPrio[sx] = prio
            oVis[sx] = true
            oSemi[sx] = isSemi
            objLinePrioMask = objLinePrioMask or (1 shl prio)
            if (isSemi) hasSemiTransObj = true
          }
        }
      } else {
        val hFlip = sObjHFlip[idx]
        val texY = if (sObjVFlip[idx]) (h - 1 - localY) else localY
        val tileY = texY ushr 3
        val inY = texY and 7
        val tileStep = if (is8bpp) 2 else 1
        val rowBaseTile = if (mapping1D) baseTile + tileY * tilesPerRow * tileStep else (baseTile and 0x3E0) + tileY * 32
        val baseXTile = baseTile and 0x1F

        for (lx in startLx until endLx) {
          val sx = objX + lx
          if (oVis[sx] && oPrio[sx] <= prio) continue

          val texX = if (hFlip) (w - 1 - lx) else lx
          val tileX = texX ushr 3
          val inX = texX and 7
          val tileNum = if (mapping1D) {
            rowBaseTile + tileX * tileStep
          } else {
            (rowBaseTile + (baseXTile + tileX * tileStep)) and 0x3FF
          }

          val colorIdx = if (is8bpp) {
            vram[0x10000 + ((tileNum * 32 + inY * 8 + inX) and 0x7FFF)].toInt() and 0xFF
          } else {
            val byteVal = vram[0x10000 + ((tileNum * 32 + inY * 4 + (inX ushr 1)) and 0x7FFF)].toInt() and 0xFF
            if ((inX and 1) == 0) (byteVal and 0xF) else (byteVal ushr 4)
          }
          if (colorIdx != 0) {
            oCol[sx] = pal15[palOffset + colorIdx]
            oPrio[sx] = prio
            oVis[sx] = true
            oSemi[sx] = isSemi
            objLinePrioMask = objLinePrioMask or (1 shl prio)
            if (isSemi) hasSemiTransObj = true
          }
        }
      }
    }
  }

  private fun compositeScanline(
    y: Int,
    dispcnt: Int,
    allowedBgMask: Int,
    objEnabled: Boolean,
    rowOffset: Int,
  ) {
    val backdrop = memory.palette15[0]
    for (bg in 0..3) {
      bgPrio[bg] = memory.readIo16Raw(0x008 + bg * 2) and 0x3
    }

    val bldcnt = memory.readIo16Raw(0x050)
    val bldMode = (bldcnt ushr 6) and 0x3
    val winEnabled = (dispcnt and 0xE000) != 0

    // Fast path when no windows, no blending, and no semi-transparent sprites are active:
    // Back-to-front painter's pass with hoisted 1D arrays eliminates all 2D indexing & inner loops.
    if (!winEnabled && bldMode == 0 && !hasSemiTransObj) {
      val lut = BGR555_LUT
      val fb = framebuffer
      val bdArgb = lut[backdrop]
      fb.fill(bdArgb, rowOffset, rowOffset + SCREEN_WIDTH)

      val oMask = objLinePrioMask
      val oVis = objVisible
      val oCol = objColor
      val oPri = objPrio

      for (p in 3 downTo 0) {
        for (bg in 3 downTo 0) {
          if ((allowedBgMask and (1 shl bg)) != 0 && bgPrio[bg] == p) {
            val vis = bgVisible[bg]
            val px = bgPixels[bg]
            for (x in 0 until SCREEN_WIDTH) {
              if (vis[x]) {
                fb[rowOffset + x] = lut[px[x]]
              }
            }
          }
        }
        if ((oMask and (1 shl p)) != 0) {
          for (x in 0 until SCREEN_WIDTH) {
            if (oVis[x] && oPri[x] == p) {
              fb[rowOffset + x] = lut[oCol[x]]
            }
          }
        }
      }
      return
    }

    // Build sorted list of enabled BGs by (priority, bgIndex) for full blend/window compositing
    var sortedCount = 0
    for (p in 0..3) {
      for (bg in 0..3) {
        if ((allowedBgMask and (1 shl bg)) != 0 && bgPrio[bg] == p) {
          sortedBgs[sortedCount++] = bg
        }
      }
    }

    val bldalpha = memory.readIo16Raw(0x052)
    val eva = minOf(16, bldalpha and 0x1F)
    val evb = minOf(16, (bldalpha ushr 8) and 0x1F)
    val evy = minOf(16, memory.readIo16Raw(0x054) and 0x1F)

    val win0On = (dispcnt and 0x2000) != 0
    val win1On = (dispcnt and 0x4000) != 0
    val win0H = memory.readIo16Raw(0x040)
    val win0V = memory.readIo16Raw(0x044)
    val win1H = memory.readIo16Raw(0x042)
    val win1V = memory.readIo16Raw(0x046)
    val winIn = memory.readIo16Raw(0x048)
    val winOut = memory.readIo16Raw(0x04A)

    val win0InY = win0On && inWinRange(y, (win0V ushr 8) and 0xFF, win0V and 0xFF)
    val win1InY = win1On && inWinRange(y, (win1V ushr 8) and 0xFF, win1V and 0xFF)

    for (x in 0 until SCREEN_WIDTH) {
      var mask = 0x3F
      if (winEnabled) {
        mask = when {
          win0InY && inWinRange(x, (win0H ushr 8) and 0xFF, win0H and 0xFF) -> winIn and 0x3F
          win1InY && inWinRange(x, (win1H ushr 8) and 0xFF, win1H and 0xFF) -> (winIn ushr 8) and 0x3F
          else -> winOut and 0x3F
        }
      }

      var topColor = backdrop
      var topLayer = 5 // 5 = BD
      var topPrio = 4
      var secColor = backdrop
      var secLayer = 5
      var secPrio = 4

      // Evaluate OBJ
      if (objEnabled && objVisible[x] && (mask and 0x10) != 0) {
        topColor = objColor[x]
        topLayer = 4
        topPrio = objPrio[x]
      }

      // Evaluate enabled BG0..BG3
      for (i in 0 until sortedCount) {
        val bg = sortedBgs[i]
        if ((mask and (1 shl bg)) == 0 || !bgVisible[bg][x]) continue
        val p = bgPrio[bg]
        val c = bgPixels[bg][x]
        if (p < topPrio || (p == topPrio && bg < topLayer)) {
          secColor = topColor; secLayer = topLayer; secPrio = topPrio
          topColor = c; topLayer = bg; topPrio = p
        } else if (p < secPrio || (p == secPrio && bg < secLayer)) {
          secColor = c; secLayer = bg; secPrio = p
        }
      }

      val allowEffects = (mask and 0x20) != 0
      var final15 = topColor
      if (topLayer == 4 && objSemiTrans[x] && (bldcnt and (1 shl (8 + secLayer))) != 0) {
        final15 = blendColors(topColor, secColor, eva, evb)
      } else if (allowEffects) {
        val isFirst = (bldcnt and (1 shl topLayer)) != 0
        when (bldMode) {
          1 -> if (isFirst && (bldcnt and (1 shl (8 + secLayer))) != 0) {
            final15 = blendColors(topColor, secColor, eva, evb)
          }
          2 -> if (isFirst) final15 = brightenColor(topColor, evy)
          3 -> if (isFirst) final15 = darkenColor(topColor, evy)
        }
      }

      framebuffer[rowOffset + x] = BGR555_LUT[final15]
    }
  }

  private fun inWinRange(v: Int, start: Int, end: Int): Boolean {
    return if (start <= end) v in start until end else (v >= start || v < end)
  }

  private fun blendColors(c1: Int, c2: Int, eva: Int, evb: Int): Int {
    val r1 = c1 and 0x1F; val g1 = (c1 ushr 5) and 0x1F; val b1 = (c1 ushr 10) and 0x1F
    val r2 = c2 and 0x1F; val g2 = (c2 ushr 5) and 0x1F; val b2 = (c2 ushr 10) and 0x1F
    val r = minOf(31, (r1 * eva + r2 * evb) ushr 4)
    val g = minOf(31, (g1 * eva + g2 * evb) ushr 4)
    val b = minOf(31, (b1 * eva + b2 * evb) ushr 4)
    return r or (g shl 5) or (b shl 10)
  }

  private fun brightenColor(c: Int, evy: Int): Int {
    val r = c and 0x1F; val g = (c ushr 5) and 0x1F; val b = (c ushr 10) and 0x1F
    val nr = r + (((31 - r) * evy) ushr 4)
    val ng = g + (((31 - g) * evy) ushr 4)
    val nb = b + (((31 - b) * evy) ushr 4)
    return nr or (ng shl 5) or (nb shl 10)
  }

  private fun darkenColor(c: Int, evy: Int): Int {
    val r = c and 0x1F; val g = (c ushr 5) and 0x1F; val b = (c ushr 10) and 0x1F
    val nr = r - ((r * evy) ushr 4)
    val ng = g - ((g * evy) ushr 4)
    val nb = b - ((b * evy) ushr 4)
    return nr or (ng shl 5) or (nb shl 10)
  }

  private fun bgr555ToArgb8888(c: Int): Int {
    val r5 = c and 0x1F
    val g5 = (c ushr 5) and 0x1F
    val b5 = (c ushr 10) and 0x1F
    val r = (r5 shl 3) or (r5 ushr 2)
    val g = (g5 shl 3) or (g5 ushr 2)
    val b = (b5 shl 3) or (b5 ushr 2)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
  }

  private fun readPal15(pal: ByteArray, index: Int): Int {
    val off = (index and 0x1FF) * 2
    return ((pal[off].toInt() and 0xFF) or ((pal[off + 1].toInt() and 0xFF) shl 8)) and 0x7FFF
  }

  private fun readOamSigned16(oam: ByteArray, off: Int): Int {
    val v = (oam[off].toInt() and 0xFF) or ((oam[off + 1].toInt() and 0xFF) shl 8)
    return if ((v and 0x8000) != 0) v or 0xFFFF0000.toInt() else v
  }

  private fun signExtend28(v: Int): Int {
    val masked = v and 0x0FFFFFFF
    return if ((masked and 0x08000000) != 0) masked or 0xF0000000.toInt() else masked
  }

  fun exportState(): IntArray = intArrayOf(bg2RefX, bg2RefY, bg3RefX, bg3RefY)

  fun importState(state: IntArray) {
    if (state.size < 4) return
    bg2RefX = state[0]; bg2RefY = state[1]
    bg3RefX = state[2]; bg3RefY = state[3]
  }
}
