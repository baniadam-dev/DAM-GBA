package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppColorTheme
import com.example.data.AppLanguage
import com.example.data.AppThemeMode
import com.example.data.EmulatorSettings
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.IndigoPrimary
import com.example.ui.theme.SpicePrimary

import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  settings: EmulatorSettings,
  onUpdateSettings: ((EmulatorSettings) -> EmulatorSettings) -> Unit,
  onOpenAbout: () -> Unit,
  onBack: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val currentYear = Calendar.getInstance().get(Calendar.YEAR)
  BackHandler(onBack = onBack)

  Scaffold(
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.onBackground,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier
              .size(48.dp)
              .testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
              tint = colors.onBackground,
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Appearance & Theme Card
        SettingsCard(title = stringResource(R.string.settings_section_appearance)) {
          Text(
            text = stringResource(R.string.settings_theme_mode),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AppThemeMode.entries.forEach { mode ->
              val selected = settings.themeMode == mode
              val labelRes = when (mode) {
                AppThemeMode.SYSTEM -> R.string.theme_mode_system
                AppThemeMode.DARK -> R.string.theme_mode_dark
                AppThemeMode.LIGHT -> R.string.theme_mode_light
              }
              val icon = when (mode) {
                AppThemeMode.SYSTEM -> Icons.Filled.SettingsBrightness
                AppThemeMode.DARK -> Icons.Filled.DarkMode
                AppThemeMode.LIGHT -> Icons.Filled.LightMode
              }
              FilterChip(
                selected = selected,
                onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                leadingIcon = {
                  Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                label = {
                  Text(
                    text = stringResource(labelRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primaryContainer,
                  selectedLabelColor = colors.onPrimaryContainer,
                  selectedLeadingIconColor = colors.primary,
                  containerColor = colors.surfaceContainer,
                  labelColor = colors.onSurfaceVariant,
                  iconColor = colors.onSurfaceVariant,
                ),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("theme_mode_${mode.key}"),
              )
            }
          }

          Text(
            text = stringResource(R.string.settings_console_palette),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
          )
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AppColorTheme.entries.forEach { palette ->
              val selected = settings.colorTheme == palette
              val labelRes = when (palette) {
                AppColorTheme.INDIGO -> R.string.palette_indigo
                AppColorTheme.SPICE -> R.string.palette_spice
                AppColorTheme.EMERALD -> R.string.palette_emerald
                AppColorTheme.CRIMSON -> R.string.palette_crimson
              }
              val swatch = paletteSwatchColor(palette)
              FilterChip(
                selected = selected,
                onClick = { onUpdateSettings { it.copy(colorTheme = palette) } },
                leadingIcon = {
                  Box(
                    modifier = Modifier
                      .size(14.dp)
                      .clip(CircleShape)
                      .background(swatch)
                      .border(1.dp, colors.onSurface.copy(alpha = 0.25f), CircleShape),
                  )
                },
                label = {
                  Text(
                    text = stringResource(labelRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primaryContainer,
                  selectedLabelColor = colors.onPrimaryContainer,
                  containerColor = colors.surfaceContainer,
                  labelColor = colors.onSurfaceVariant,
                ),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("palette_${palette.key}"),
              )
            }
          }
        }

        // Language Card (English & Bahasa Indonesia only)
        SettingsCard(title = stringResource(R.string.settings_section_language)) {
          Text(
            text = stringResource(R.string.settings_language_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            AppLanguage.entries.forEach { lang ->
              val selected = settings.language == lang
              val labelRes = when (lang) {
                AppLanguage.ENGLISH -> R.string.lang_english
                AppLanguage.INDONESIAN -> R.string.lang_indonesian
              }
              FilterChip(
                selected = selected,
                onClick = { onUpdateSettings { it.copy(language = lang) } },
                leadingIcon = {
                  Icon(
                    imageVector = if (selected) Icons.Filled.Check else Icons.Filled.Language,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                label = {
                  Text(
                    text = stringResource(labelRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primaryContainer,
                  selectedLabelColor = colors.onPrimaryContainer,
                  selectedLeadingIconColor = colors.primary,
                  containerColor = colors.surfaceContainer,
                  labelColor = colors.onSurfaceVariant,
                  iconColor = colors.onSurfaceVariant,
                ),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("lang_${lang.tag}"),
              )
            }
          }
        }

        SettingsCard(title = stringResource(R.string.settings_section_video_audio)) {
          SettingSwitchRow(
            title = stringResource(R.string.setting_audio_title),
            subtitle = stringResource(R.string.setting_audio_desc),
            checked = settings.audioEnabled,
            onCheckedChange = { enabled -> onUpdateSettings { it.copy(audioEnabled = enabled) } },
            tag = "switch_audio",
          )
          SettingSwitchRow(
            title = stringResource(R.string.setting_lcd_title),
            subtitle = stringResource(R.string.setting_lcd_desc),
            checked = settings.lcdFilterEnabled,
            onCheckedChange = { enabled -> onUpdateSettings { it.copy(lcdFilterEnabled = enabled) } },
            tag = "switch_lcd",
          )
          SettingSwitchRow(
            title = stringResource(R.string.setting_fps_title),
            subtitle = stringResource(R.string.setting_fps_desc),
            checked = settings.showFpsCounter,
            onCheckedChange = { enabled -> onUpdateSettings { it.copy(showFpsCounter = enabled) } },
            tag = "switch_fps",
          )
        }

        SettingsCard(title = stringResource(R.string.settings_section_touch)) {
          SettingSwitchRow(
            title = stringResource(R.string.setting_haptics_title),
            subtitle = stringResource(R.string.setting_haptics_desc),
            checked = settings.hapticFeedback,
            onCheckedChange = { enabled -> onUpdateSettings { it.copy(hapticFeedback = enabled) } },
            tag = "switch_haptics",
          )

          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.setting_opacity_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
              )
              Text(
                text = "${(settings.controlsOpacity * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondary,
              )
            }
            Slider(
              value = settings.controlsOpacity,
              onValueChange = { v -> onUpdateSettings { it.copy(controlsOpacity = v) } },
              valueRange = 0.40f..1.0f,
              colors = SliderDefaults.colors(
                thumbColor = colors.secondary,
                activeTrackColor = colors.primary,
              ),
            )
          }

          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.setting_scale_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
              )
              Text(
                text = "%.2fx".format(settings.controlsScale),
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondary,
              )
            }
            Slider(
              value = settings.controlsScale,
              onValueChange = { v -> onUpdateSettings { it.copy(controlsScale = v) } },
              valueRange = 0.80f..1.20f,
              colors = SliderDefaults.colors(
                thumbColor = colors.secondary,
                activeTrackColor = colors.primary,
              ),
            )
          }
        }

        SettingsCard(title = stringResource(R.string.settings_section_speed)) {
          Text(
            text = stringResource(R.string.setting_ff_title),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(2, 3, 4).forEach { mult ->
              FilterChip(
                selected = settings.fastForwardSpeed == mult,
                onClick = { onUpdateSettings { it.copy(fastForwardSpeed = mult) } },
                label = { Text("${mult}x") },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primaryContainer,
                  selectedLabelColor = colors.onPrimaryContainer,
                  containerColor = colors.surfaceContainer,
                  labelColor = colors.onSurfaceVariant,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
              )
            }
          }
        }

        SettingsCard(title = stringResource(R.string.settings_section_about)) {
          Text(
            text = stringResource(R.string.about_dam_gba_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
          )
          Text(
            text = "${stringResource(R.string.about_copyright, currentYear)} • ${stringResource(R.string.about_copyright_owners)}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(colors.surfaceContainer)
              .border(1.dp, colors.outline.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
              .clickable(onClick = onOpenAbout)
              .padding(horizontal = 14.dp, vertical = 10.dp)
              .testTag("open_about_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = colors.primary,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = stringResource(R.string.about_open_page),
              style = MaterialTheme.typography.titleMedium,
              color = colors.onSurface,
              modifier = Modifier.weight(1f),
            )
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
              contentDescription = stringResource(R.string.about_cd_open),
              tint = colors.onSurfaceVariant,
            )
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

private fun paletteSwatchColor(palette: AppColorTheme): Color = when (palette) {
  AppColorTheme.INDIGO -> IndigoPrimary
  AppColorTheme.SPICE -> SpicePrimary
  AppColorTheme.EMERALD -> EmeraldPrimary
  AppColorTheme.CRIMSON -> CrimsonPrimary
}

@Composable
private fun SettingsCard(
  title: String,
  content: @Composable () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surface),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.outline, RoundedCornerShape(18.dp)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = colors.primary,
      )
      content()
    }
  }
}

@Composable
private fun SettingSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
      Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = colors.onSecondary,
        checkedTrackColor = colors.secondary,
        uncheckedTrackColor = colors.surfaceContainer,
      ),
      modifier = Modifier.testTag(tag),
    )
  }
}
