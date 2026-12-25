package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import com.example.R
import com.example.data.EmulatorSettings
import com.example.data.SaveSlotInfo
import com.example.gba.GbaButton
import com.example.ui.EmulationUiState
import com.example.ui.components.LandscapeGamepadOverlay
import com.example.ui.components.LandscapeLeftWing
import com.example.ui.components.LandscapeRightWing
import com.example.ui.components.PortraitGamepadDeck
import com.example.ui.theme.AmberLed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmulatorScreen(
  emuState: EmulationUiState,
  settings: EmulatorSettings,
  screenImageFlow: StateFlow<ImageBitmap>,
  frameTickFlow: StateFlow<Long>,
  snackbarHostState: SnackbarHostState,
  onButtonChanged: (GbaButton, Boolean) -> Unit,
  onTogglePause: () -> Unit,
  onToggleFastForward: () -> Unit,
  onToggleMute: () -> Unit,
  onResetConsole: () -> Unit,
  onSaveSlot: (Int) -> Unit,
  onLoadSlot: (Int) -> Unit,
  onDeleteSlot: (Int) -> Unit,
  onOpenSettings: () -> Unit,
  onExitToLibrary: () -> Unit,
) {
  var showMenuSheet by remember { mutableStateOf(false) }
  val colors = MaterialTheme.colorScheme

  BackHandler {
    if (showMenuSheet) {
      showMenuSheet = false
    } else {
      if (!emuState.isPaused) onTogglePause()
      showMenuSheet = true
    }
  }

  Scaffold(
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      val isLandscape = maxWidth > maxHeight

      if (isLandscape && maxWidth >= 560.dp) {
        // Handheld Landscape Mode: Side control wings + unobstructed centered 3:2 GBA LCD
        val wingWidth = (maxWidth * 0.20f).coerceIn(144.dp, 184.dp)
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          LandscapeLeftWing(
            onButtonChanged = onButtonChanged,
            hapticEnabled = settings.hapticFeedback,
            controlsScale = settings.controlsScale,
            controlsOpacity = settings.controlsOpacity,
            headerContent = {
              LandscapeUtilityBar(modifier = Modifier.fillMaxWidth()) {
                QuickIconButton(
                  icon = if (emuState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                  contentDescription = if (emuState.isPaused) {
                    stringResource(R.string.action_resume)
                  } else {
                    stringResource(R.string.action_pause)
                  },
                  tint = if (emuState.isPaused) colors.secondary else colors.onSurface,
                  onClick = onTogglePause,
                  tag = "emu_pause_land",
                  modifier = Modifier.weight(1f),
                )
                QuickIconButton(
                  icon = if (settings.audioEnabled) {
                    Icons.AutoMirrored.Filled.VolumeUp
                  } else {
                    Icons.AutoMirrored.Filled.VolumeOff
                  },
                  contentDescription = stringResource(R.string.cd_toggle_audio),
                  tint = if (settings.audioEnabled) colors.onSurface else colors.onSurfaceVariant,
                  onClick = onToggleMute,
                  tag = "emu_mute_land",
                  modifier = Modifier.weight(1f),
                )
                QuickIconButton(
                  icon = Icons.Filled.FastForward,
                  contentDescription = stringResource(R.string.cd_fast_forward),
                  tint = if (emuState.isFastForward) AmberLed else colors.onSurfaceVariant,
                  onClick = onToggleFastForward,
                  tag = "emu_ff_land",
                  modifier = Modifier.weight(1f),
                )
              }
            },
            shoulderAccessory = {
              if (settings.showFpsCounter) {
                LandscapeStatusChip(
                  text = if (emuState.isPaused) {
                    stringResource(R.string.status_paused)
                  } else {
                    stringResource(R.string.status_fps, emuState.fps)
                  },
                  isWarning = emuState.isPaused,
                )
              }
            },
            modifier = Modifier.width(wingWidth),
          )

          BoxWithConstraints(
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight()
              .padding(vertical = 2.dp),
            contentAlignment = Alignment.Center,
          ) {
            val bezelPadding = 6.dp
            val innerMaxW = (maxWidth - bezelPadding * 2).coerceAtLeast(120.dp)
            val innerMaxH = (maxHeight - bezelPadding * 2).coerceAtLeast(80.dp)
            val lcdWidth = minOf(innerMaxW, innerMaxH * 1.5f)
            val lcdHeight = lcdWidth / 1.5f

            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.5.dp, colors.outline, RoundedCornerShape(16.dp))
                .padding(bezelPadding),
              contentAlignment = Alignment.Center,
            ) {
              GbaLcdViewport(
                imageFlow = screenImageFlow,
                frameTickFlow = frameTickFlow,
                lcdFilterEnabled = settings.lcdFilterEnabled,
                isPaused = emuState.isPaused,
                modifier = Modifier
                  .size(width = lcdWidth, height = lcdHeight)
                  .clip(RoundedCornerShape(10.dp)),
              )
            }
          }

          LandscapeRightWing(
            onButtonChanged = onButtonChanged,
            hapticEnabled = settings.hapticFeedback,
            controlsScale = settings.controlsScale,
            controlsOpacity = settings.controlsOpacity,
            headerContent = {
              LandscapeUtilityBar(modifier = Modifier.fillMaxWidth()) {
                QuickIconButton(
                  icon = Icons.Filled.Save,
                  contentDescription = stringResource(R.string.action_quick_save),
                  tint = colors.onSurface,
                  onClick = { onSaveSlot(1) },
                  tag = "emu_qsave_land",
                  modifier = Modifier.weight(1f),
                )
                QuickIconButton(
                  icon = Icons.Filled.Restore,
                  contentDescription = stringResource(R.string.action_quick_load),
                  tint = colors.onSurface,
                  onClick = { onLoadSlot(1) },
                  tag = "emu_qload_land",
                  modifier = Modifier.weight(1f),
                )
                QuickIconButton(
                  icon = Icons.Filled.Menu,
                  contentDescription = stringResource(R.string.cd_open_menu),
                  tint = colors.primary,
                  onClick = {
                    if (!emuState.isPaused) onTogglePause()
                    showMenuSheet = true
                  },
                  tag = "emu_menu_land",
                  modifier = Modifier.weight(1f),
                )
              }
            },
            shoulderAccessory = {
              if (emuState.isFastForward) {
                LandscapeStatusChip(
                  text = "${settings.fastForwardSpeed}x",
                  isWarning = true,
                )
              }
            },
            modifier = Modifier.width(wingWidth),
          )
        }
      } else if (isLandscape) {
        // Narrow Multi-Window Landscape Fallback
        Box(modifier = Modifier.fillMaxSize()) {
          GbaLcdViewport(
            imageFlow = screenImageFlow,
            frameTickFlow = frameTickFlow,
            lcdFilterEnabled = settings.lcdFilterEnabled,
            isPaused = emuState.isPaused,
            modifier = Modifier
              .align(Alignment.Center)
              .fillMaxHeight()
              .aspectRatio(3f / 2f)
              .padding(vertical = 8.dp),
          )

          Row(
            modifier = Modifier
              .align(Alignment.TopCenter)
              .padding(top = 6.dp)
              .clip(RoundedCornerShape(50))
              .background(colors.surface.copy(alpha = 0.88f))
              .border(1.dp, colors.outline, RoundedCornerShape(50))
              .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (settings.showFpsCounter) {
              Text(
                text = stringResource(R.string.status_fps, emuState.fps),
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
              )
            }
            QuickIconButton(
              icon = Icons.Filled.FastForward,
              contentDescription = stringResource(R.string.cd_fast_forward),
              tint = if (emuState.isFastForward) AmberLed else colors.onSurfaceVariant,
              onClick = onToggleFastForward,
              tag = "emu_ff_land",
            )
            QuickIconButton(
              icon = Icons.Filled.Save,
              contentDescription = stringResource(R.string.action_quick_save),
              tint = colors.onSurface,
              onClick = { onSaveSlot(1) },
              tag = "emu_qsave_land",
            )
            QuickIconButton(
              icon = Icons.Filled.Restore,
              contentDescription = stringResource(R.string.action_quick_load),
              tint = colors.onSurface,
              onClick = { onLoadSlot(1) },
              tag = "emu_qload_land",
            )
            QuickIconButton(
              icon = Icons.Filled.Menu,
              contentDescription = stringResource(R.string.cd_open_menu),
              tint = colors.primary,
              onClick = {
                if (!emuState.isPaused) onTogglePause()
                showMenuSheet = true
              },
              tag = "emu_menu_land",
            )
          }

          LandscapeGamepadOverlay(
            onButtonChanged = onButtonChanged,
            hapticEnabled = settings.hapticFeedback,
            controlsScale = settings.controlsScale,
            controlsOpacity = settings.controlsOpacity * 0.82f,
          )
        }
      } else {
        // Portrait Handheld Mode: Top Console Bezel + Quick Bar + Bottom Gamepad Deck
        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          // Top Console Bezel
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp)
              .clip(RoundedCornerShape(20.dp))
              .background(colors.surface)
              .border(1.5.dp, colors.outline, RoundedCornerShape(20.dp))
              .padding(10.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Box(
                  modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (emuState.isPaused) AmberLed else colors.secondary),
                )
                Text(
                  text = emuState.activeRom?.title ?: stringResource(R.string.app_name),
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              if (settings.showFpsCounter) {
                Text(
                  text = if (emuState.isPaused) {
                    stringResource(R.string.status_paused)
                  } else {
                    stringResource(R.string.status_fps, emuState.fps)
                  },
                  style = MaterialTheme.typography.labelSmall,
                  color = if (emuState.isPaused) AmberLed else colors.secondary,
                )
              }
            }

            Spacer(modifier = Modifier.height(8.dp))

            GbaLcdViewport(
              imageFlow = screenImageFlow,
              frameTickFlow = frameTickFlow,
              lcdFilterEnabled = settings.lcdFilterEnabled,
              isPaused = emuState.isPaused,
              modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 2f)
                .clip(RoundedCornerShape(10.dp)),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Quick Control Strip
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              QuickIconButton(
                icon = if (emuState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = if (emuState.isPaused) stringResource(R.string.action_resume) else stringResource(R.string.action_pause),
                tint = if (emuState.isPaused) colors.secondary else colors.onSurface,
                onClick = onTogglePause,
                tag = "emu_pause_btn",
              )
              QuickIconButton(
                icon = Icons.Filled.FastForward,
                contentDescription = stringResource(R.string.cd_fast_forward),
                tint = if (emuState.isFastForward) AmberLed else colors.onSurfaceVariant,
                onClick = onToggleFastForward,
                tag = "emu_ff_btn",
              )
              QuickIconButton(
                icon = Icons.Filled.Save,
                contentDescription = stringResource(R.string.action_quick_save),
                tint = colors.onSurface,
                onClick = { onSaveSlot(1) },
                tag = "emu_qsave_btn",
              )
              QuickIconButton(
                icon = Icons.Filled.Restore,
                contentDescription = stringResource(R.string.action_quick_load),
                tint = colors.onSurface,
                onClick = { onLoadSlot(1) },
                tag = "emu_qload_btn",
              )
              QuickIconButton(
                icon = if (settings.audioEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = stringResource(R.string.cd_toggle_audio),
                tint = if (settings.audioEnabled) colors.onSurface else colors.onSurfaceVariant,
                onClick = onToggleMute,
                tag = "emu_mute_btn",
              )
              QuickIconButton(
                icon = Icons.Filled.Menu,
                contentDescription = stringResource(R.string.cd_open_menu),
                tint = colors.primary,
                onClick = {
                  if (!emuState.isPaused) onTogglePause()
                  showMenuSheet = true
                },
                tag = "emu_menu_btn",
              )
            }
          }

          // Bottom Tactile Gamepad Deck
          PortraitGamepadDeck(
            onButtonChanged = onButtonChanged,
            hapticEnabled = settings.hapticFeedback,
            controlsScale = settings.controlsScale,
            controlsOpacity = settings.controlsOpacity,
            modifier = Modifier
              .weight(1f)
              .windowInsetsPadding(WindowInsets.safeDrawing),
          )
        }
      }
    }
  }

  if (showMenuSheet) {
    ModalBottomSheet(
      onDismissRequest = {
        showMenuSheet = false
        if (emuState.isPaused) onTogglePause()
      },
      containerColor = colors.surface,
      contentColor = colors.onSurface,
    ) {
      PauseAndSaveSheetContent(
        romTitle = emuState.activeRom?.title ?: stringResource(R.string.app_name),
        slots = emuState.saveSlots,
        onResume = {
          showMenuSheet = false
          if (emuState.isPaused) onTogglePause()
        },
        onReset = {
          showMenuSheet = false
          onResetConsole()
        },
        onOpenSettings = {
          showMenuSheet = false
          onOpenSettings()
        },
        onExitToLibrary = {
          showMenuSheet = false
          onExitToLibrary()
        },
        onSaveSlot = onSaveSlot,
        onLoadSlot = { slot ->
          showMenuSheet = false
          onLoadSlot(slot)
        },
        onDeleteSlot = onDeleteSlot,
      )
    }
  }
}

@Composable
private fun GbaLcdViewport(
  imageFlow: StateFlow<ImageBitmap>,
  frameTickFlow: StateFlow<Long>,
  lcdFilterEnabled: Boolean,
  isPaused: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val imageState = imageFlow.collectAsStateWithLifecycle()
  val frameTickState = frameTickFlow.collectAsStateWithLifecycle()
  val scanlineOverlay = remember {
    val bmp = Bitmap.createBitmap(1, 320, Bitmap.Config.ARGB_8888)
    for (row in 0 until 320) {
      bmp.setPixel(0, row, if ((row and 1) == 0) 0x24000000 else 0x00000000)
    }
    bmp.asImageBitmap()
  }

  Box(
    modifier = modifier
      .background(Color.Black)
      .border(1.dp, colors.outline.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      @Suppress("UNUSED_VARIABLE")
      val tick = frameTickState.value
      val image = imageState.value
      val dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
      drawImage(
        image = image,
        dstOffset = IntOffset.Zero,
        dstSize = dstSize,
        filterQuality = FilterQuality.None,
      )

      if (lcdFilterEnabled) {
        drawImage(
          image = scanlineOverlay,
          dstOffset = IntOffset.Zero,
          dstSize = dstSize,
          filterQuality = FilterQuality.None,
        )
      }
    }

    if (isPaused) {
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(10.dp))
          .background(Color.Black.copy(alpha = 0.78f))
          .padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        Text(
          text = stringResource(R.string.status_paused),
          style = MaterialTheme.typography.labelLarge,
          color = AmberLed,
        )
      }
    }
  }
}

@Composable
private fun LandscapeUtilityBar(
  modifier: Modifier = Modifier,
  content: @Composable RowScope.() -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = modifier
      .height(48.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(colors.surface)
      .border(1.dp, colors.outline, RoundedCornerShape(14.dp)),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceEvenly,
    content = content,
  )
}

@Composable
private fun LandscapeStatusChip(
  text: String,
  isWarning: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  val tint = if (isWarning) AmberLed else colors.secondary
  Row(
    modifier = Modifier
      .clip(RoundedCornerShape(50))
      .background(colors.surface)
      .border(1.dp, colors.outline.copy(alpha = 0.8f), RoundedCornerShape(50))
      .padding(horizontal = 7.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(tint),
    )
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = tint,
      maxLines = 1,
    )
  }
}

@Composable
private fun QuickIconButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  contentDescription: String,
  tint: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  IconButton(
    onClick = onClick,
    modifier = modifier
      .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
      .testTag(tag),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = tint,
      modifier = Modifier.size(22.dp),
    )
  }
}

@Composable
private fun PauseAndSaveSheetContent(
  romTitle: String,
  slots: List<SaveSlotInfo>,
  onResume: () -> Unit,
  onReset: () -> Unit,
  onOpenSettings: () -> Unit,
  onExitToLibrary: () -> Unit,
  onSaveSlot: (Int) -> Unit,
  onLoadSlot: (Int) -> Unit,
  onDeleteSlot: (Int) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val fmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 18.dp)
      .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = romTitle,
      style = MaterialTheme.typography.headlineSmall,
      color = colors.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Button(
        onClick = onResume,
        colors = ButtonDefaults.buttonColors(
          containerColor = colors.primary,
          contentColor = colors.onPrimary,
        ),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("sheet_resume_btn"),
      ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.action_resume),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      OutlinedButton(
        onClick = onReset,
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("sheet_reset_btn"),
      ) {
        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.action_reset),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedButton(
        onClick = onOpenSettings,
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("sheet_settings_btn"),
      ) {
        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.action_settings),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      OutlinedButton(
        onClick = onExitToLibrary,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("sheet_exit_btn"),
      ) {
        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.action_exit_library),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Text(
      text = stringResource(R.string.save_states_title),
      style = MaterialTheme.typography.titleMedium,
      color = colors.onSurface,
    )

    LazyColumn(
      modifier = Modifier.height(250.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(slots, key = { it.slot }) { slotInfo ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outline, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Filled.Bookmark,
            contentDescription = null,
            tint = if (slotInfo.exists) colors.secondary else colors.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.slot_label, slotInfo.slot),
              style = MaterialTheme.typography.titleMedium,
              color = colors.onSurface,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (slotInfo.exists) {
                fmt.format(Date(slotInfo.timestampMillis))
              } else {
                stringResource(R.string.slot_empty)
              },
              style = MaterialTheme.typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }

          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(10.dp))
              .background(colors.primary)
              .clickable { onSaveSlot(slotInfo.slot) }
              .padding(horizontal = 12.dp, vertical = 8.dp),
          ) {
            Text(
              text = stringResource(R.string.slot_save),
              style = MaterialTheme.typography.labelLarge,
              color = colors.onPrimary,
            )
          }

          if (slotInfo.exists) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceContainerHigh)
                .border(1.dp, colors.secondary, RoundedCornerShape(10.dp))
                .clickable { onLoadSlot(slotInfo.slot) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
              Text(
                text = stringResource(R.string.slot_load),
                style = MaterialTheme.typography.labelLarge,
                color = colors.secondary,
              )
            }

            IconButton(
              onClick = { onDeleteSlot(slotInfo.slot) },
              modifier = Modifier.size(40.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = stringResource(R.string.slot_delete_cd, slotInfo.slot),
                tint = colors.error,
              )
            }
          }
        }
      }
    }
  }
}
