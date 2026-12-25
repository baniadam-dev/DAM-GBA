package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RomEntity
import com.example.ui.theme.AmberLed
import kotlin.math.abs

@Composable
fun LibraryScreen(
  roms: List<RomEntity>,
  searchQuery: String,
  favoritesOnly: Boolean,
  snackbarHostState: SnackbarHostState,
  onSearchQueryChange: (String) -> Unit,
  onToggleFavoritesFilter: () -> Unit,
  onImportRomClick: () -> Unit,
  onScanFolderClick: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenAbout: () -> Unit,
  onLaunchRom: (RomEntity) -> Unit,
  onToggleFavorite: (RomEntity) -> Unit,
  onDeleteRom: (RomEntity) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Scaffold(
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          LibraryTopHeader(
            romCount = roms.size,
            onOpenSettings = onOpenSettings,
            onOpenAbout = onOpenAbout,
          )
        }

        item {
          ConsoleHeroCard(
            onImportRomClick = onImportRomClick,
            onScanFolderClick = onScanFolderClick,
          )
        }

        item {
          SearchAndFilterRow(
            searchQuery = searchQuery,
            favoritesOnly = favoritesOnly,
            onSearchQueryChange = onSearchQueryChange,
            onToggleFavoritesFilter = onToggleFavoritesFilter,
          )
        }

        if (roms.isEmpty()) {
          item {
            EmptyLibraryCard(onImportRomClick = onImportRomClick)
          }
        } else {
          items(roms, key = { it.id }) { rom ->
            RomCartridgeCard(
              rom = rom,
              onLaunch = { onLaunchRom(rom) },
              onToggleFavorite = { onToggleFavorite(rom) },
              onDelete = { onDeleteRom(rom) },
            )
          }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
      }
    }
  }
}

@Composable
private fun LibraryTopHeader(
  romCount: Int,
  onOpenSettings: () -> Unit,
  onOpenAbout: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val romCountLabel = if (romCount == 1) {
    stringResource(R.string.rom_count_singular, romCount)
  } else {
    stringResource(R.string.rom_count_plural, romCount)
  }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(colors.secondary),
        )
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.displaySmall,
          color = colors.onBackground,
        )
      }
      Text(
        text = "${stringResource(R.string.tagline_console)} • $romCountLabel",
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant,
      )
    }

    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onOpenAbout,
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(colors.surfaceContainer)
          .border(1.dp, colors.outline, RoundedCornerShape(14.dp))
          .testTag("about_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Info,
          contentDescription = stringResource(R.string.about_cd_open),
          tint = colors.onSurface,
        )
      }

      IconButton(
        onClick = onOpenSettings,
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(colors.surfaceContainer)
          .border(1.dp, colors.outline, RoundedCornerShape(14.dp))
          .testTag("settings_button"),
      ) {
        Icon(
          imageVector = Icons.Filled.Settings,
          contentDescription = stringResource(R.string.action_settings),
          tint = colors.onSurface,
        )
      }
    }
  }
}

@Composable
private fun ConsoleHeroCard(
  onImportRomClick: () -> Unit,
  onScanFolderClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surface),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.outline, RoundedCornerShape(22.dp)),
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(168.dp),
      ) {
        val bannerRes = R.drawable.img_gba_hero_banner_1798211576535
        val previewPainter = if (LocalInspectionMode.current) {
          painterResource(id = bannerRes)
        } else {
          null
        }
        AsyncImage(
          model = bannerRes,
          contentDescription = stringResource(R.string.app_name),
          placeholder = previewPainter,
          error = previewPainter,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.horizontalGradient(
                0.0f to Color.Black.copy(alpha = 0.72f),
                0.48f to Color.Black.copy(alpha = 0.35f),
                0.72f to Color.Transparent,
              ),
            ),
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.55f to Color.Black.copy(alpha = 0.14f),
                1.0f to Color.Black.copy(alpha = 0.68f),
              ),
            ),
        )
        Column(
          modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth(0.58f)
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = stringResource(R.string.hero_title),
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = stringResource(R.string.hero_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.86f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onImportRomClick,
          colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
          ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("import_rom_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.action_import_rom),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = onScanFolderClick,
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondary),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("scan_folder_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.action_scan_folder),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun SearchAndFilterRow(
  searchQuery: String,
  favoritesOnly: Boolean,
  onSearchQueryChange: (String) -> Unit,
  onToggleFavoritesFilter: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = {
        Text(
          text = stringResource(R.string.search_roms_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      leadingIcon = {
        Icon(
          imageVector = Icons.Filled.Search,
          contentDescription = null,
          tint = colors.onSurfaceVariant,
        )
      },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = stringResource(R.string.action_clear_search),
              tint = colors.onSurfaceVariant,
            )
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(14.dp),
      colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outline,
        focusedTextColor = colors.onSurface,
        unfocusedTextColor = colors.onSurface,
      ),
      modifier = Modifier
        .weight(1f)
        .testTag("rom_search_input"),
    )

    FilterChip(
      selected = favoritesOnly,
      onClick = onToggleFavoritesFilter,
      label = {
        Text(
          text = stringResource(R.string.filter_favorites),
          style = MaterialTheme.typography.labelLarge,
        )
      },
      leadingIcon = {
        Icon(
          imageVector = if (favoritesOnly) Icons.Filled.Star else Icons.Outlined.StarBorder,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
      },
      colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = colors.primaryContainer,
        selectedLabelColor = colors.onPrimaryContainer,
        selectedLeadingIconColor = AmberLed,
        containerColor = colors.surface,
        labelColor = colors.onSurfaceVariant,
      ),
      modifier = Modifier
        .height(48.dp)
        .testTag("favorites_filter_chip"),
    )
  }
}

@Composable
private fun RomCartridgeCard(
  rom: RomEntity,
  onLaunch: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val accent = cartridgeColorForCode(rom.gameCode)
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.outline.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onLaunch)
      .testTag("rom_card_${rom.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Cartridge Artwork Thumbnail
      Box(
        modifier = Modifier
          .size(width = 56.dp, height = 60.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(
            Brush.verticalGradient(
              colors = listOf(accent.copy(alpha = 0.92f), accent.copy(alpha = 0.58f)),
            ),
          )
          .border(1.5.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(
            imageVector = Icons.Filled.SportsEsports,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = rom.gameCode.take(4),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = rom.title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (rom.isBuiltin) {
            Text(
              text = stringResource(R.string.builtin_demo_badge),
              style = MaterialTheme.typography.labelSmall,
              color = colors.onSecondaryContainer,
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(colors.secondaryContainer)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "${formatSize(rom.sizeBytes)} • ${rom.saveType}",
          style = MaterialTheme.typography.labelMedium,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (rom.playTimeSeconds > 0) {
          Text(
            text = stringResource(R.string.played_duration, formatDuration(rom.playTimeSeconds)),
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
          )
        }
      }

      IconButton(
        onClick = onToggleFavorite,
        modifier = Modifier.size(48.dp),
      ) {
        Icon(
          imageVector = if (rom.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
          contentDescription = stringResource(R.string.action_favorite_rom, rom.title),
          tint = if (rom.isFavorite) AmberLed else colors.onSurfaceVariant,
        )
      }

      if (!rom.isBuiltin) {
        IconButton(
          onClick = onDelete,
          modifier = Modifier.size(48.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.DeleteOutline,
            contentDescription = stringResource(R.string.action_delete_rom, rom.title),
            tint = colors.error.copy(alpha = 0.9f),
          )
        }
      } else {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.primary),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = stringResource(R.string.action_play),
            tint = colors.onPrimary,
          )
        }
      }
    }
  }
}

@Composable
private fun EmptyLibraryCard(onImportRomClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surface),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.outline, RoundedCornerShape(18.dp)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        imageVector = Icons.Filled.SportsEsports,
        contentDescription = null,
        tint = colors.primary,
        modifier = Modifier.size(42.dp),
      )
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = stringResource(R.string.empty_library_title),
        style = MaterialTheme.typography.titleLarge,
        color = colors.onSurface,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.empty_library_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(14.dp))
      Button(
        onClick = onImportRomClick,
        colors = ButtonDefaults.buttonColors(
          containerColor = colors.primary,
          contentColor = colors.onPrimary,
        ),
      ) {
        Text(text = stringResource(R.string.action_import_rom))
      }
    }
  }
}

private fun cartridgeColorForCode(code: String): Color {
  val palette = listOf(
    Color(0xFF6B5CE7),
    Color(0xFF17A56B),
    Color(0xFFE0643C),
    Color(0xFF288FD9),
    Color(0xFFAF48D1),
    Color(0xFFD18E22),
  )
  return palette[abs(code.hashCode()) % palette.size]
}

private fun formatSize(bytes: Long): String {
  return when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
  }
}

private fun formatDuration(totalSeconds: Long): String {
  val mins = totalSeconds / 60
  val hrs = mins / 60
  return when {
    hrs > 0 -> "${hrs}h ${mins % 60}m"
    mins > 0 -> "${mins}m"
    else -> "${totalSeconds}s"
  }
}
