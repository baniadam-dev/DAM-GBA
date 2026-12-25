package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.data.AppColorTheme
import com.example.data.AppThemeMode

private fun buildDarkScheme(colorTheme: AppColorTheme): ColorScheme {
  val (primary, primaryContainer, secondary, secondaryContainer) = when (colorTheme) {
    AppColorTheme.INDIGO -> listOf(IndigoPrimary, IndigoContainerDark, MintSecondary, MintContainerDark)
    AppColorTheme.SPICE -> listOf(SpicePrimary, SpiceContainerDark, SpiceSecondary, SpiceSecondaryContainerDark)
    AppColorTheme.EMERALD -> listOf(EmeraldPrimary, EmeraldContainerDark, EmeraldSecondary, EmeraldSecondaryContainerDark)
    AppColorTheme.CRIMSON -> listOf(CrimsonPrimary, CrimsonContainerDark, CrimsonSecondary, CrimsonSecondaryContainerDark)
  }

  return darkColorScheme(
    primary = primary,
    onPrimary = Color(0xFF0C0E17),
    primaryContainer = primaryContainer,
    onPrimaryContainer = DarkTextPrimary,
    secondary = secondary,
    onSecondary = Color(0xFF0C0E17),
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = secondary,
    tertiary = AmberLed,
    onTertiary = ObsidianBg,
    error = CrimsonReset,
    onError = DarkTextPrimary,
    background = ObsidianBg,
    onBackground = DarkTextPrimary,
    surface = ConsoleSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = ConsoleSurfaceHigh,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLow = ConsoleSurface,
    surfaceContainer = ConsoleSurfaceHigh,
    surfaceContainerHigh = ConsoleSurfaceHighest,
    outline = DarkOutline,
  )
}

private fun buildLightScheme(colorTheme: AppColorTheme): ColorScheme {
  val (primary, primaryContainer, secondary, secondaryContainer) = when (colorTheme) {
    AppColorTheme.INDIGO -> listOf(IndigoPrimaryLight, IndigoContainerLight, MintSecondaryLight, MintContainerLight)
    AppColorTheme.SPICE -> listOf(SpicePrimaryLight, SpiceContainerLight, SpiceSecondaryLight, SpiceSecondaryContainerLight)
    AppColorTheme.EMERALD -> listOf(EmeraldPrimaryLight, EmeraldContainerLight, EmeraldSecondaryLight, EmeraldSecondaryContainerLight)
    AppColorTheme.CRIMSON -> listOf(CrimsonPrimaryLight, CrimsonContainerLight, CrimsonSecondaryLight, CrimsonSecondaryContainerLight)
  }

  return lightColorScheme(
    primary = primary,
    onPrimary = Color.White,
    primaryContainer = primaryContainer,
    onPrimaryContainer = LightTextPrimary,
    secondary = secondary,
    onSecondary = Color.White,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = LightTextPrimary,
    tertiary = AmberLed,
    onTertiary = LightTextPrimary,
    error = CrimsonResetLight,
    onError = Color.White,
    background = GlacierBg,
    onBackground = LightTextPrimary,
    surface = GlacierSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = GlacierSurfaceHigh,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLow = GlacierSurface,
    surfaceContainer = GlacierSurfaceHigh,
    surfaceContainerHigh = GlacierSurfaceHighest,
    outline = LightOutline,
  )
}

@Composable
fun DamGbaTheme(
  themeMode: AppThemeMode = AppThemeMode.DARK,
  colorTheme: AppColorTheme = AppColorTheme.INDIGO,
  content: @Composable () -> Unit,
) {
  val isDark = when (themeMode) {
    AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    AppThemeMode.DARK -> true
    AppThemeMode.LIGHT -> false
  }
  val colorScheme = if (isDark) buildDarkScheme(colorTheme) else buildLightScheme(colorTheme)

  MaterialTheme(
    colorScheme = colorScheme,
    typography = DamGbaTypography,
    content = content,
  )
}
