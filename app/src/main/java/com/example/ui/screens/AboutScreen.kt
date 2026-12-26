package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
  onBack: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
  BackHandler(onBack = onBack)

  Scaffold(
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.about_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.onBackground,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier
              .size(48.dp)
              .testTag("about_back_button"),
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
        // Console Identity Hero Card
        AboutHeroCard(versionName = BuildConfig.VERSION_NAME)

        // Co-Creators Spotlight Card
        AboutSectionCard(title = stringResource(R.string.about_section_creators)) {
          Text(
            text = stringResource(R.string.about_creators_note),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
          )

          CreatorSpotlightRow(
            icon = Icons.Filled.Person,
            name = stringResource(R.string.about_creator_owner_name),
            role = stringResource(R.string.about_creator_owner_role),
            accentColor = colors.primary,
            containerColor = colors.primaryContainer,
            testTag = "about_creator_owner",
          )

          HorizontalDivider(color = colors.outline.copy(alpha = 0.45f))

          CreatorSpotlightRow(
            icon = Icons.Filled.AutoAwesome,
            name = stringResource(R.string.about_creator_ai_name),
            role = stringResource(R.string.about_creator_ai_role),
            accentColor = colors.secondary,
            containerColor = colors.secondaryContainer,
            testTag = "about_creator_ai",
          )
        }

        // Core Capabilities Card
        AboutSectionCard(title = stringResource(R.string.about_section_highlights)) {
          FeatureHighlightRow(
            icon = Icons.Filled.Memory,
            title = stringResource(R.string.about_feature_cpu_title),
            subtitle = stringResource(R.string.about_feature_cpu_desc),
          )
          FeatureHighlightRow(
            icon = Icons.Filled.Tv,
            title = stringResource(R.string.about_feature_ppu_title),
            subtitle = stringResource(R.string.about_feature_ppu_desc),
          )
          FeatureHighlightRow(
            icon = Icons.Filled.GraphicEq,
            title = stringResource(R.string.about_feature_audio_title),
            subtitle = stringResource(R.string.about_feature_audio_desc),
          )
          FeatureHighlightRow(
            icon = Icons.Filled.Save,
            title = stringResource(R.string.about_feature_storage_title),
            subtitle = stringResource(R.string.about_feature_storage_desc),
          )
          FeatureHighlightRow(
            icon = Icons.Filled.Gamepad,
            title = stringResource(R.string.about_feature_controls_title),
            subtitle = stringResource(R.string.about_feature_controls_desc),
          )
        }

        // Notice / Disclaimer Card
        AboutSectionCard(title = stringResource(R.string.about_section_notice)) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
            )
            Text(
              text = stringResource(R.string.about_disclaimer),
              style = MaterialTheme.typography.bodyMedium,
              color = colors.onSurfaceVariant,
            )
          }
        }

        // Dynamic Copyright Footer
        CopyrightFooterCard(year = currentYear)

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun AboutHeroCard(versionName: String) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surface),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.outline, RoundedCornerShape(22.dp)),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .background(
          Brush.linearGradient(
            colors = listOf(
              colors.primaryContainer.copy(alpha = 0.55f),
              colors.surface,
              colors.secondaryContainer.copy(alpha = 0.35f),
            ),
          ),
        )
        .padding(horizontal = 20.dp, vertical = 22.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier = Modifier
            .size(84.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainerHigh)
            .border(1.5.dp, colors.primary.copy(alpha = 0.6f), RoundedCornerShape(22.dp)),
          contentAlignment = Alignment.Center,
        ) {
          Image(
            painter = painterResource(id = R.drawable.ic_dam_gba_fg_1797172336436),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }

        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.displaySmall,
          color = colors.onSurface,
        )

        Text(
          text = stringResource(R.string.tagline_console),
          style = MaterialTheme.typography.labelMedium,
          color = colors.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )

        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(colors.primaryContainer)
            .border(1.dp, colors.primary.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
          Text(
            text = stringResource(R.string.about_version_badge, versionName),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onPrimaryContainer,
          )
        }
      }
    }
  }
}

@Composable
private fun AboutSectionCard(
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
private fun CreatorSpotlightRow(
  icon: ImageVector,
  name: String,
  role: String,
  accentColor: Color,
  containerColor: Color,
  testTag: String,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Box(
      modifier = Modifier
        .size(48.dp)
        .clip(CircleShape)
        .background(containerColor)
        .border(1.5.dp, accentColor.copy(alpha = 0.55f), CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = accentColor,
        modifier = Modifier.size(24.dp),
      )
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
      )
      Text(
        text = role,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun FeatureHighlightRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      modifier = Modifier
        .size(38.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(colors.surfaceContainer)
        .border(1.dp, colors.outline.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = colors.secondary,
        modifier = Modifier.size(20.dp),
      )
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = colors.onSurface,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun CopyrightFooterCard(year: Int) {
  val colors = MaterialTheme.colorScheme
  val uriHandler = LocalUriHandler.current
  val githubUrl = stringResource(R.string.about_github_url)
  val githubLabel = stringResource(R.string.about_github_label)
  val githubCd = stringResource(R.string.about_github_cd)

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.outline.copy(alpha = 0.8f), RoundedCornerShape(18.dp))
      .testTag("about_copyright_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 18.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.Copyright,
          contentDescription = null,
          tint = colors.primary,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = stringResource(R.string.about_copyright, year),
          style = MaterialTheme.typography.labelLarge,
          color = colors.onSurface,
          textAlign = TextAlign.Center,
        )
      }

      Text(
        text = stringResource(R.string.about_copyright_owners),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurface,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
      )

      Text(
        text = stringResource(R.string.about_all_rights),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(6.dp))
      HorizontalDivider(color = colors.outline.copy(alpha = 0.45f))
      Spacer(modifier = Modifier.height(6.dp))

      Surface(
        onClick = { runCatching { uriHandler.openUri(githubUrl) } },
        shape = RoundedCornerShape(50),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .semantics { contentDescription = githubCd }
          .testTag("about_github_link"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            painter = painterResource(id = R.drawable.ic_github),
            contentDescription = null,
            tint = colors.onSurface,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = githubLabel,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
          )
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}
