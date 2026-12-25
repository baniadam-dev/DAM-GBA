package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AppThemeMode(val key: String) {
  SYSTEM("system"),
  DARK("dark"),
  LIGHT("light");

  companion object {
    fun fromKey(key: String?): AppThemeMode =
      entries.firstOrNull { it.key == key } ?: DARK
  }
}

enum class AppColorTheme(val key: String) {
  INDIGO("indigo"),
  SPICE("spice"),
  EMERALD("emerald"),
  CRIMSON("crimson");

  companion object {
    fun fromKey(key: String?): AppColorTheme =
      entries.firstOrNull { it.key == key } ?: INDIGO
  }
}

enum class AppLanguage(val tag: String, val androidLocaleCode: String, val nativeLabel: String) {
  ENGLISH("en", "en", "English"),
  INDONESIAN("id", "in", "Bahasa Indonesia");

  companion object {
    fun fromTag(tag: String?): AppLanguage = when (tag) {
      "id", "in" -> INDONESIAN
      "en" -> ENGLISH
      else -> if (Locale.getDefault().language in listOf("id", "in")) INDONESIAN else ENGLISH
    }
  }
}

data class EmulatorSettings(
  val hapticFeedback: Boolean = true,
  val audioEnabled: Boolean = true,
  val lcdFilterEnabled: Boolean = true,
  val showFpsCounter: Boolean = true,
  val controlsOpacity: Float = 0.90f,
  val controlsScale: Float = 1.0f,
  val fastForwardSpeed: Int = 2,
  val themeMode: AppThemeMode = AppThemeMode.DARK,
  val colorTheme: AppColorTheme = AppColorTheme.INDIGO,
  val language: AppLanguage = AppLanguage.fromTag(null),
)

class EmulatorPreferences(context: Context) {
  private val prefs = context.getSharedPreferences("dam_gba_settings", Context.MODE_PRIVATE)

  private val _settings = MutableStateFlow(readFromPrefs())
  val settings: StateFlow<EmulatorSettings> = _settings.asStateFlow()

  private fun readFromPrefs(): EmulatorSettings = EmulatorSettings(
    hapticFeedback = prefs.getBoolean("haptic_feedback", true),
    audioEnabled = prefs.getBoolean("audio_enabled", true),
    lcdFilterEnabled = prefs.getBoolean("lcd_filter", true),
    showFpsCounter = prefs.getBoolean("show_fps", true),
    controlsOpacity = prefs.getFloat("controls_opacity", 0.90f).coerceIn(0.35f, 1.0f),
    controlsScale = prefs.getFloat("controls_scale", 1.0f).coerceIn(0.75f, 1.25f),
    fastForwardSpeed = prefs.getInt("ff_speed", 2).coerceIn(2, 4),
    themeMode = AppThemeMode.fromKey(prefs.getString("theme_mode", AppThemeMode.DARK.key)),
    colorTheme = AppColorTheme.fromKey(prefs.getString("color_theme", AppColorTheme.INDIGO.key)),
    language = AppLanguage.fromTag(prefs.getString("app_language", null)),
  )

  fun update(transform: (EmulatorSettings) -> EmulatorSettings) {
    val updated = transform(_settings.value)
    _settings.value = updated
    prefs.edit()
      .putBoolean("haptic_feedback", updated.hapticFeedback)
      .putBoolean("audio_enabled", updated.audioEnabled)
      .putBoolean("lcd_filter", updated.lcdFilterEnabled)
      .putBoolean("show_fps", updated.showFpsCounter)
      .putFloat("controls_opacity", updated.controlsOpacity)
      .putFloat("controls_scale", updated.controlsScale)
      .putInt("ff_speed", updated.fastForwardSpeed)
      .putString("theme_mode", updated.themeMode.key)
      .putString("color_theme", updated.colorTheme.key)
      .putString("app_language", updated.language.tag)
      .apply()
  }
}
