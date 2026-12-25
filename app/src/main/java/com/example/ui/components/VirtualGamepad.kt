package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gba.GbaButton
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.ConsoleSurfaceHigh
import com.example.ui.theme.ConsoleSurfaceHighest
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.GlacierSurface
import com.example.ui.theme.GlacierSurfaceHigh
import com.example.ui.theme.GlacierSurfaceHighest
import com.example.ui.theme.LightOutline
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

data class GamepadPalette(
  val shellBg: Color,
  val recessedWell: Color,
  val buttonTop: Color,
  val buttonBottom: Color,
  val centerWell: Color,
  val border: Color,
  val labelPrimary: Color,
  val labelSecondary: Color,
  val accentPrimary: Color,
  val onAccentPrimary: Color,
  val accentSecondary: Color,
  val onAccentSecondary: Color,
)

/**
 * Inverted contrast gamepad palette:
 * - Dark app mode -> Light gamepad controls
 * - Light app mode -> Dark gamepad controls
 */
fun resolveGamepadPalette(isAppDark: Boolean, scheme: ColorScheme): GamepadPalette {
  return if (isAppDark) {
    GamepadPalette(
      shellBg = GlacierSurfaceHigh.copy(alpha = 0.92f),
      recessedWell = Color(0xFFC4CCE0),
      buttonTop = GlacierSurface,
      buttonBottom = GlacierSurfaceHigh,
      centerWell = GlacierSurfaceHighest,
      border = LightOutline,
      labelPrimary = LightTextPrimary,
      labelSecondary = LightTextSecondary,
      accentPrimary = scheme.primary,
      onAccentPrimary = scheme.onPrimary,
      accentSecondary = scheme.secondary,
      onAccentSecondary = scheme.onSecondary,
    )
  } else {
    GamepadPalette(
      shellBg = ConsoleSurface.copy(alpha = 0.92f),
      recessedWell = Color(0xFF0A0C14),
      buttonTop = ConsoleSurfaceHighest,
      buttonBottom = ConsoleSurfaceHigh,
      centerWell = ConsoleSurface,
      border = DarkOutline,
      labelPrimary = DarkTextPrimary,
      labelSecondary = DarkTextSecondary,
      accentPrimary = scheme.primary,
      onAccentPrimary = scheme.onPrimary,
      accentSecondary = scheme.secondary,
      onAccentSecondary = scheme.onSecondary,
    )
  }
}

@Composable
private fun rememberGamepadPalette(): GamepadPalette {
  val scheme = MaterialTheme.colorScheme
  val isAppDark = scheme.background.luminance() < 0.5f
  return remember(isAppDark, scheme) {
    resolveGamepadPalette(isAppDark = isAppDark, scheme = scheme)
  }
}

/**
 * Multi-touch GBA Virtual Controller supporting simultaneous D-Pad (8-way),
 * A/B action buttons, L/R shoulder triggers, and Start/Select pills.
 */
@Composable
fun PortraitGamepadDeck(
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  controlsScale: Float,
  controlsOpacity: Float,
  modifier: Modifier = Modifier,
) {
  val palette = rememberGamepadPalette()
  Column(
    modifier = modifier
      .fillMaxWidth()
      .alpha(controlsOpacity)
      .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ShoulderButton(
        label = "L",
        button = GbaButton.L,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier
          .width((96 * controlsScale).dp)
          .height(48.dp)
          .testTag("btn_l"),
      )

      Text(
        text = "DAM GBA",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
      )

      ShoulderButton(
        label = "R",
        button = GbaButton.R,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier
          .width((96 * controlsScale).dp)
          .height(48.dp)
          .testTag("btn_r"),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      EightWayDPad(
        size = (144 * controlsScale).dp,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier.testTag("dpad_pad"),
      )

      ActionClusterAB(
        buttonSize = (62 * controlsScale).dp,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
      )
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      SystemPillButton(
        label = "SELECT",
        button = GbaButton.SELECT,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier.testTag("btn_select"),
      )
      SystemPillButton(
        label = "START",
        button = GbaButton.START,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier.testTag("btn_start"),
      )
    }
  }
}

@Composable
fun LandscapeLeftWing(
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  controlsScale: Float,
  controlsOpacity: Float,
  headerContent: @Composable () -> Unit = {},
  shoulderAccessory: @Composable () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = rememberGamepadPalette()
  Column(
    modifier = modifier
      .fillMaxHeight()
      .padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    headerContent()

    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .alpha(controlsOpacity),
    ) {
      val shoulderMax = (maxWidth - 58.dp).coerceAtLeast(56.dp)
      val shoulderWidth = (82f * controlsScale).dp.coerceIn(56.dp.coerceAtMost(shoulderMax), shoulderMax)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ShoulderButton(
          label = "L",
          button = GbaButton.L,
          palette = palette,
          onButtonChanged = onButtonChanged,
          hapticEnabled = hapticEnabled,
          modifier = Modifier
            .width(shoulderWidth)
            .height(48.dp)
            .testTag("btn_l_land"),
        )
        shoulderAccessory()
      }
    }

    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .alpha(controlsOpacity),
      contentAlignment = Alignment.Center,
    ) {
      val maxFit = minOf(maxWidth - 2.dp, maxHeight - 2.dp).coerceAtLeast(88.dp)
      val dpadSize = (132f * controlsScale).dp.coerceIn(88.dp.coerceAtMost(maxFit), maxFit)
      EightWayDPad(
        size = dpadSize,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier.testTag("dpad_pad_land"),
      )
    }

    SystemPillButton(
      label = "SELECT",
      button = GbaButton.SELECT,
      palette = palette,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .alpha(controlsOpacity)
        .testTag("btn_select_land"),
    )
  }
}

@Composable
fun LandscapeRightWing(
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  controlsScale: Float,
  controlsOpacity: Float,
  headerContent: @Composable () -> Unit = {},
  shoulderAccessory: @Composable () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = rememberGamepadPalette()
  Column(
    modifier = modifier
      .fillMaxHeight()
      .padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    headerContent()

    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .alpha(controlsOpacity),
    ) {
      val shoulderMax = (maxWidth - 48.dp).coerceAtLeast(56.dp)
      val shoulderWidth = (82f * controlsScale).dp.coerceIn(56.dp.coerceAtMost(shoulderMax), shoulderMax)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        shoulderAccessory()
        ShoulderButton(
          label = "R",
          button = GbaButton.R,
          palette = palette,
          onButtonChanged = onButtonChanged,
          hapticEnabled = hapticEnabled,
          modifier = Modifier
            .width(shoulderWidth)
            .height(48.dp)
            .testTag("btn_r_land"),
        )
      }
    }

    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .alpha(controlsOpacity),
      contentAlignment = Alignment.Center,
    ) {
      val spacing = 10.dp
      val stagger = 10.dp
      val maxByWidth = ((maxWidth - spacing - 4.dp) / 2f).coerceAtLeast(48.dp)
      val maxByHeight = (maxHeight - stagger * 2 - 4.dp).coerceAtLeast(48.dp)
      val maxBtn = minOf(maxByWidth, maxByHeight)
      val buttonSize = (58f * controlsScale).dp.coerceIn(48.dp.coerceAtMost(maxBtn), maxBtn)
      ActionClusterAB(
        buttonSize = buttonSize,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        spacing = spacing,
        verticalStagger = stagger,
      )
    }

    SystemPillButton(
      label = "START",
      button = GbaButton.START,
      palette = palette,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .alpha(controlsOpacity)
        .testTag("btn_start_land"),
    )
  }
}

@Composable
fun LandscapeGamepadOverlay(
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  controlsScale: Float,
  controlsOpacity: Float,
  modifier: Modifier = Modifier,
) {
  val palette = rememberGamepadPalette()
  Box(
    modifier = modifier
      .fillMaxSize()
      .alpha(controlsOpacity)
      .padding(horizontal = 16.dp, vertical = 14.dp),
  ) {
    ShoulderButton(
      label = "L",
      button = GbaButton.L,
      palette = palette,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .align(Alignment.TopStart)
        .width((88 * controlsScale).dp)
        .height(48.dp)
        .testTag("btn_l_land"),
    )

    ShoulderButton(
      label = "R",
      button = GbaButton.R,
      palette = palette,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .width((88 * controlsScale).dp)
        .height(48.dp)
        .testTag("btn_r_land"),
    )

    EightWayDPad(
      size = (138 * controlsScale).dp,
      palette = palette,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(bottom = 18.dp)
        .testTag("dpad_pad_land"),
    )

    ActionClusterAB(
      buttonSize = (60 * controlsScale).dp,
      palette = palette,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(bottom = 26.dp),
    )

    Row(
      modifier = Modifier.align(Alignment.BottomCenter),
      horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      SystemPillButton(
        label = "SELECT",
        button = GbaButton.SELECT,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier.testTag("btn_select_land"),
      )
      SystemPillButton(
        label = "START",
        button = GbaButton.START,
        palette = palette,
        onButtonChanged = onButtonChanged,
        hapticEnabled = hapticEnabled,
        modifier = Modifier.testTag("btn_start_land"),
      )
    }
  }
}

@Composable
fun EightWayDPad(
  size: Dp,
  palette: GamepadPalette,
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var activeDirs by remember { mutableStateOf(emptySet<GbaButton>()) }

  fun updateDirs(next: Set<GbaButton>) {
    if (next == activeDirs) return
    val all = listOf(GbaButton.UP, GbaButton.DOWN, GbaButton.LEFT, GbaButton.RIGHT)
    var newlyPressed = false
    for (dir in all) {
      val was = dir in activeDirs
      val now = dir in next
      if (was != now) {
        onButtonChanged(dir, now)
        if (now) newlyPressed = true
      }
    }
    if (newlyPressed && hapticEnabled) {
      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    activeDirs = next
  }

  Box(
    modifier = modifier
      .size(size)
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            val pressedPositions = event.changes.filter { it.pressed }.map { it.position }
            if (pressedPositions.isEmpty() || (event.type == PointerEventType.Release && pressedPositions.isEmpty())) {
              updateDirs(emptySet())
              event.changes.forEach { it.consume() }
              continue
            }

            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val deadzone = this.size.width * 0.12f
            val pos = pressedPositions.first()
            val dx = pos.x - cx
            val dy = pos.y - cy
            val dist = hypot(dx, dy)

            val next = if (dist < deadzone) {
              emptySet()
            } else {
              val angle = atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI
              buildSet {
                if (angle > -67.5 && angle < 67.5) add(GbaButton.RIGHT)
                if (angle > 112.5 || angle < -112.5) add(GbaButton.LEFT)
                if (angle > 22.5 && angle < 157.5) add(GbaButton.DOWN)
                if (angle < -22.5 && angle > -157.5) add(GbaButton.UP)
              }
            }
            updateDirs(next)
            event.changes.forEach { it.consume() }
          }
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = this.size.width
      val h = this.size.height
      val cx = w / 2f
      val cy = h / 2f

      // 1. Recessed cross-shaped bezel housing (matching Game Boy molded cutout)
      val wellHalfLen = w * 0.415f
      val wellHalfThick = w * 0.162f
      val wellPath = buildCrossPath(
        cx = cx,
        cy = cy,
        halfLen = wellHalfLen,
        halfThick = wellHalfThick,
        outerRadius = w * 0.042f,
        innerFillet = w * 0.018f,
      )
      drawPath(path = wellPath, color = palette.recessedWell)
      drawPath(
        path = wellPath,
        color = palette.border.copy(alpha = 0.75f),
        style = Stroke(width = 2.5f),
      )

      // 2. Raised cross D-Pad body
      val padHalfLen = w * 0.378f
      val padHalfThick = w * 0.136f
      val padPath = buildCrossPath(
        cx = cx,
        cy = cy,
        halfLen = padHalfLen,
        halfThick = padHalfThick,
        outerRadius = w * 0.032f,
        innerFillet = w * 0.015f,
      )
      drawPath(
        path = padPath,
        brush = Brush.verticalGradient(
          colors = listOf(palette.buttonTop, palette.buttonBottom),
          startY = cy - padHalfLen,
          endY = cy + padHalfLen,
        ),
      )
      drawPath(
        path = padPath,
        color = palette.border.copy(alpha = 0.9f),
        style = Stroke(width = 2f),
      )

      // 3. Highlight active pressed arms
      val armInset = w * 0.018f
      val armHighlightThick = (padHalfThick - armInset) * 2f
      val armHighlightLen = padHalfLen - padHalfThick - armInset
      if (GbaButton.UP in activeDirs) {
        drawRoundRect(
          color = palette.accentPrimary,
          topLeft = Offset(cx - padHalfThick + armInset, cy - padHalfLen + armInset),
          size = Size(armHighlightThick, armHighlightLen),
          cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
        )
      }
      if (GbaButton.DOWN in activeDirs) {
        drawRoundRect(
          color = palette.accentPrimary,
          topLeft = Offset(cx - padHalfThick + armInset, cy + padHalfThick),
          size = Size(armHighlightThick, armHighlightLen),
          cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
        )
      }
      if (GbaButton.LEFT in activeDirs) {
        drawRoundRect(
          color = palette.accentPrimary,
          topLeft = Offset(cx - padHalfLen + armInset, cy - padHalfThick + armInset),
          size = Size(armHighlightLen, armHighlightThick),
          cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
        )
      }
      if (GbaButton.RIGHT in activeDirs) {
        drawRoundRect(
          color = palette.accentPrimary,
          topLeft = Offset(cx + padHalfThick, cy - padHalfThick + armInset),
          size = Size(armHighlightLen, armHighlightThick),
          cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
        )
      }

      // 4. Three tactile grip ribs on each arm (characteristic Game Boy D-Pad ridges)
      val ribThickness = w * 0.018f
      val ribLength = padHalfThick * 1.15f
      val ribOffsets = listOf(0.54f, 0.70f, 0.86f)

      val upRibColor = if (GbaButton.UP in activeDirs) palette.onAccentPrimary.copy(alpha = 0.45f) else palette.border
      val downRibColor = if (GbaButton.DOWN in activeDirs) palette.onAccentPrimary.copy(alpha = 0.45f) else palette.border
      val leftRibColor = if (GbaButton.LEFT in activeDirs) palette.onAccentPrimary.copy(alpha = 0.45f) else palette.border
      val rightRibColor = if (GbaButton.RIGHT in activeDirs) palette.onAccentPrimary.copy(alpha = 0.45f) else palette.border

      for (frac in ribOffsets) {
        val dist = padHalfLen * frac
        // Up arm horizontal ribs
        drawRoundRect(
          color = upRibColor,
          topLeft = Offset(cx - ribLength / 2f, cy - dist - ribThickness / 2f),
          size = Size(ribLength, ribThickness),
          cornerRadius = CornerRadius(ribThickness / 2f, ribThickness / 2f),
        )
        // Down arm horizontal ribs
        drawRoundRect(
          color = downRibColor,
          topLeft = Offset(cx - ribLength / 2f, cy + dist - ribThickness / 2f),
          size = Size(ribLength, ribThickness),
          cornerRadius = CornerRadius(ribThickness / 2f, ribThickness / 2f),
        )
        // Left arm vertical ribs
        drawRoundRect(
          color = leftRibColor,
          topLeft = Offset(cx - dist - ribThickness / 2f, cy - ribLength / 2f),
          size = Size(ribThickness, ribLength),
          cornerRadius = CornerRadius(ribThickness / 2f, ribThickness / 2f),
        )
        // Right arm vertical ribs
        drawRoundRect(
          color = rightRibColor,
          topLeft = Offset(cx + dist - ribThickness / 2f, cy - ribLength / 2f),
          size = Size(ribThickness, ribLength),
          cornerRadius = CornerRadius(ribThickness / 2f, ribThickness / 2f),
        )
      }

      // 5. Concave circular thumbwell in the center
      val dimpleRadius = padHalfThick * 0.72f
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(palette.recessedWell, palette.centerWell, palette.buttonBottom),
          center = Offset(cx - dimpleRadius * 0.15f, cy - dimpleRadius * 0.15f),
          radius = dimpleRadius * 1.15f,
        ),
        radius = dimpleRadius,
        center = Offset(cx, cy),
      )
      drawCircle(
        color = palette.border.copy(alpha = 0.6f),
        radius = dimpleRadius,
        center = Offset(cx, cy),
        style = Stroke(width = 1.5f),
      )
      // Subtle specular highlight dot inside concave dimple
      drawCircle(
        color = palette.labelPrimary.copy(alpha = 0.18f),
        radius = dimpleRadius * 0.16f,
        center = Offset(cx + dimpleRadius * 0.25f, cy + dimpleRadius * 0.25f),
      )

      // 6. Four subtle outer directional triangles outside the cross arms
      val triTipDist = w * 0.485f
      val triBaseDist = w * 0.442f
      val triHalfWidth = w * 0.032f

      drawDirectionalTriangle(
        tip = Offset(cx, cy - triTipDist),
        baseA = Offset(cx - triHalfWidth, cy - triBaseDist),
        baseB = Offset(cx + triHalfWidth, cy - triBaseDist),
        color = if (GbaButton.UP in activeDirs) palette.accentPrimary else palette.labelSecondary.copy(alpha = 0.45f),
      )
      drawDirectionalTriangle(
        tip = Offset(cx, cy + triTipDist),
        baseA = Offset(cx - triHalfWidth, cy + triBaseDist),
        baseB = Offset(cx + triHalfWidth, cy + triBaseDist),
        color = if (GbaButton.DOWN in activeDirs) palette.accentPrimary else palette.labelSecondary.copy(alpha = 0.45f),
      )
      drawDirectionalTriangle(
        tip = Offset(cx - triTipDist, cy),
        baseA = Offset(cx - triBaseDist, cy - triHalfWidth),
        baseB = Offset(cx - triBaseDist, cy + triHalfWidth),
        color = if (GbaButton.LEFT in activeDirs) palette.accentPrimary else palette.labelSecondary.copy(alpha = 0.45f),
      )
      drawDirectionalTriangle(
        tip = Offset(cx + triTipDist, cy),
        baseA = Offset(cx + triBaseDist, cy - triHalfWidth),
        baseB = Offset(cx + triBaseDist, cy + triHalfWidth),
        color = if (GbaButton.RIGHT in activeDirs) palette.accentPrimary else palette.labelSecondary.copy(alpha = 0.45f),
      )
    }
  }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDirectionalTriangle(
  tip: Offset,
  baseA: Offset,
  baseB: Offset,
  color: Color,
) {
  val path = Path().apply {
    moveTo(tip.x, tip.y)
    lineTo(baseA.x, baseA.y)
    lineTo(baseB.x, baseB.y)
    close()
  }
  drawPath(path = path, color = color)
}

private fun buildCrossPath(
  cx: Float,
  cy: Float,
  halfLen: Float,
  halfThick: Float,
  outerRadius: Float,
  innerFillet: Float,
): Path {
  val l = halfLen
  val t = halfThick
  val r = outerRadius
  val ir = innerFillet
  return Path().apply {
    moveTo(cx - t + r, cy - l)
    lineTo(cx + t - r, cy - l)
    quadraticTo(cx + t, cy - l, cx + t, cy - l + r)
    lineTo(cx + t, cy - t - ir)
    quadraticTo(cx + t, cy - t, cx + t + ir, cy - t)
    lineTo(cx + l - r, cy - t)
    quadraticTo(cx + l, cy - t, cx + l, cy - t + r)
    lineTo(cx + l, cy + t - r)
    quadraticTo(cx + l, cy + t, cx + l - r, cy + t)
    lineTo(cx + t + ir, cy + t)
    quadraticTo(cx + t, cy + t, cx + t, cy + t + ir)
    lineTo(cx + t, cy + l - r)
    quadraticTo(cx + t, cy + l, cx + t - r, cy + l)
    lineTo(cx - t + r, cy + l)
    quadraticTo(cx - t, cy + l, cx - t, cy + l - r)
    lineTo(cx - t, cy + t + ir)
    quadraticTo(cx - t, cy + t, cx - t - ir, cy + t)
    lineTo(cx - l + r, cy + t)
    quadraticTo(cx - l, cy + t, cx - l, cy + t - r)
    lineTo(cx - l, cy - t + r)
    quadraticTo(cx - l, cy - t, cx - l + r, cy - t)
    lineTo(cx - t - ir, cy - t)
    quadraticTo(cx - t, cy - t, cx - t, cy - t - ir)
    lineTo(cx - t, cy - l + r)
    quadraticTo(cx - t, cy - l, cx - t + r, cy - l)
    close()
  }
}

@Composable
fun ActionClusterAB(
  buttonSize: Dp,
  palette: GamepadPalette,
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  modifier: Modifier = Modifier,
  spacing: Dp = 14.dp,
  verticalStagger: Dp = 13.dp,
) {
  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(spacing),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RoundActionButton(
      label = "B",
      accentColor = palette.accentPrimary,
      onAccentColor = palette.onAccentPrimary,
      palette = palette,
      button = GbaButton.B,
      size = buttonSize,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .offset(y = verticalStagger)
        .testTag("btn_b"),
    )
    RoundActionButton(
      label = "A",
      accentColor = palette.accentSecondary,
      onAccentColor = palette.onAccentSecondary,
      palette = palette,
      button = GbaButton.A,
      size = buttonSize,
      onButtonChanged = onButtonChanged,
      hapticEnabled = hapticEnabled,
      modifier = Modifier
        .offset(y = -verticalStagger)
        .testTag("btn_a"),
    )
  }
}

@Composable
fun RoundActionButton(
  label: String,
  accentColor: Color,
  onAccentColor: Color,
  palette: GamepadPalette,
  button: GbaButton,
  size: Dp,
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var isPressed by remember { mutableStateOf(false) }

  Box(
    modifier = modifier
      .size(size.coerceAtLeast(48.dp))
      .clip(CircleShape)
      .background(
        brush = Brush.verticalGradient(
          colors = if (isPressed) {
            listOf(accentColor, accentColor.copy(alpha = 0.78f))
          } else {
            listOf(palette.buttonTop, palette.buttonBottom)
          },
        ),
      )
      .border(
        width = 2.dp,
        color = if (isPressed) accentColor else accentColor.copy(alpha = 0.7f),
        shape = CircleShape,
      )
      .pointerInput(button) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            val down = event.changes.any { it.pressed }
            if (down != isPressed) {
              isPressed = down
              onButtonChanged(button, down)
              if (down && hapticEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              }
            }
            event.changes.forEach { it.consume() }
          }
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = if (isPressed) onAccentColor else palette.labelPrimary,
      fontSize = 20.sp,
      fontWeight = FontWeight.Bold,
      style = MaterialTheme.typography.titleLarge,
    )
  }
}

@Composable
fun ShoulderButton(
  label: String,
  button: GbaButton,
  palette: GamepadPalette,
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var isPressed by remember { mutableStateOf(false) }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .background(if (isPressed) palette.accentPrimary else palette.buttonTop)
      .border(
        width = 1.5.dp,
        color = if (isPressed) palette.accentSecondary else palette.border,
        shape = RoundedCornerShape(14.dp),
      )
      .pointerInput(button) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            val down = event.changes.any { it.pressed }
            if (down != isPressed) {
              isPressed = down
              onButtonChanged(button, down)
              if (down && hapticEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              }
            }
            event.changes.forEach { it.consume() }
          }
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = if (isPressed) palette.onAccentPrimary else palette.labelPrimary,
      style = MaterialTheme.typography.labelLarge,
    )
  }
}

@Composable
fun SystemPillButton(
  label: String,
  button: GbaButton,
  palette: GamepadPalette,
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  hapticEnabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var isPressed by remember { mutableStateOf(false) }

  Box(
    modifier = modifier
      .width(86.dp)
      .height(48.dp)
      .pointerInput(button) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            val down = event.changes.any { it.pressed }
            if (down != isPressed) {
              isPressed = down
              onButtonChanged(button, down)
              if (down && hapticEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              }
            }
            event.changes.forEach { it.consume() }
          }
        }
      }
      .padding(vertical = 8.dp)
      .clip(RoundedCornerShape(50))
      .background(if (isPressed) palette.accentPrimary else palette.buttonTop)
      .border(1.dp, if (isPressed) palette.accentSecondary else palette.border, RoundedCornerShape(50)),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = if (isPressed) palette.onAccentPrimary else palette.labelSecondary,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Bold,
    )
  }
}
