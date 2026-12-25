package com.example

import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppThemeMode
import com.example.gba.GbaButton
import com.example.ui.AppScreen
import com.example.ui.MainViewModel
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.EmulatorScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.DamGbaTheme
import java.util.Locale

class MainActivity : ComponentActivity() {

  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    if (savedInstanceState == null && intent?.action == Intent.ACTION_VIEW) {
      intent.data?.let { uri ->
        viewModel.importRomDocument(uri)
      }
    }

    setContent {
      val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
      val roms by viewModel.roms.collectAsStateWithLifecycle()
      val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
      val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
      val settings by viewModel.settings.collectAsStateWithLifecycle()
      val emuState by viewModel.emuState.collectAsStateWithLifecycle()

      val isDarkTheme = when (settings.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
      }

      LaunchedEffect(isDarkTheme) {
        val barStyle = if (isDarkTheme) {
          SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
          SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
      }

      val snackbarHostState = remember { SnackbarHostState() }
      val lifecycleOwner = LocalLifecycleOwner.current

      DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
          if (event == Lifecycle.Event.ON_PAUSE) {
            viewModel.onAppPaused()
          }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
          lifecycleOwner.lifecycle.removeObserver(observer)
        }
      }

      LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
          snackbarHostState.showSnackbar(msg)
        }
      }

      val romPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
      ) { uri ->
        if (uri != null) {
          viewModel.importRomDocument(uri)
        }
      }

      val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
      ) { treeUri ->
        if (treeUri != null) {
          viewModel.importRomFolder(treeUri)
        }
      }

      val baseContext = LocalContext.current
      val baseConfig = LocalConfiguration.current
      val localizedState = remember(settings.language, baseConfig, baseContext) {
        val locale = Locale.forLanguageTag(settings.language.tag)
        val config = Configuration(baseConfig).apply {
          setLocale(locale)
        }
        val configContext = baseContext.createConfigurationContext(config)
        val wrappedContext = object : ContextWrapper(baseContext) {
          override fun getResources(): Resources = configContext.resources
        }
        config to wrappedContext
      }

      CompositionLocalProvider(
        LocalConfiguration provides localizedState.first,
        LocalContext provides localizedState.second,
      ) {
        DamGbaTheme(
          themeMode = settings.themeMode,
          colorTheme = settings.colorTheme,
        ) {
          when (currentScreen) {
            AppScreen.Library -> {
              LibraryScreen(
                roms = roms,
                searchQuery = searchQuery,
                favoritesOnly = favoritesOnly,
                snackbarHostState = snackbarHostState,
                onSearchQueryChange = viewModel::setSearchQuery,
                onToggleFavoritesFilter = viewModel::toggleFavoritesFilter,
                onImportRomClick = {
                  romPickerLauncher.launch(arrayOf("*/*"))
                },
                onScanFolderClick = {
                  folderPickerLauncher.launch(null)
                },
                onOpenSettings = viewModel::openSettings,
                onOpenAbout = viewModel::openAbout,
                onLaunchRom = viewModel::launchRom,
                onToggleFavorite = viewModel::toggleFavorite,
                onDeleteRom = viewModel::deleteRom,
              )
            }

            AppScreen.Emulator -> {
              EmulatorScreen(
                emuState = emuState,
                settings = settings,
                screenImageFlow = viewModel.activeImage,
                frameTickFlow = viewModel.frameTick,
                snackbarHostState = snackbarHostState,
                onButtonChanged = { btn: GbaButton, pressed: Boolean ->
                  viewModel.setButton(btn, pressed)
                },
                onTogglePause = viewModel::togglePause,
                onToggleFastForward = viewModel::toggleFastForward,
                onToggleMute = {
                  viewModel.updateSettings { it.copy(audioEnabled = !it.audioEnabled) }
                },
                onResetConsole = viewModel::resetConsole,
                onSaveSlot = viewModel::saveState,
                onLoadSlot = viewModel::loadState,
                onDeleteSlot = viewModel::deleteSaveSlot,
                onOpenSettings = viewModel::openSettings,
                onExitToLibrary = viewModel::stopAndExitToLibrary,
              )
            }

            AppScreen.Settings -> {
              SettingsScreen(
                settings = settings,
                onUpdateSettings = viewModel::updateSettings,
                onOpenAbout = viewModel::openAbout,
                onBack = viewModel::closeSettings,
              )
            }

            AppScreen.About -> {
              AboutScreen(
                onBack = viewModel::closeAbout,
              )
            }
          }
        }
      }
    }
  }
}
