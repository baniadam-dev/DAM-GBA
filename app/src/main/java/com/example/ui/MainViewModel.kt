package com.example.ui

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppDatabase
import com.example.data.EmulatorPreferences
import com.example.data.EmulatorSettings
import com.example.data.RomEntity
import com.example.data.RomRepository
import com.example.data.SaveSlotInfo
import com.example.gba.GbaButton
import com.example.gba.GbaPpu
import com.example.gba.GbaSystem
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

sealed interface AppScreen {
  data object Library : AppScreen
  data object Emulator : AppScreen
  data object Settings : AppScreen
  data object About : AppScreen
}

data class EmulationUiState(
  val activeRom: RomEntity? = null,
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val isFastForward: Boolean = false,
  val fps: Int = 0,
  val saveSlots: List<SaveSlotInfo> = emptyList(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val db = AppDatabase.getInstance(application)
  private val repository = RomRepository(application, db.romDao())
  private val preferences = EmulatorPreferences(application)

  private val gba = GbaSystem()
  private val emuExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "DamGbaEmuThread").apply { priority = Thread.MAX_PRIORITY }
  }
  private val emuDispatcher = emuExecutor.asCoroutineDispatcher()

  private val rawBitmaps = Array(2) {
    Bitmap.createBitmap(GbaPpu.SCREEN_WIDTH, GbaPpu.SCREEN_HEIGHT, Bitmap.Config.ARGB_8888)
  }
  private val imageBitmaps = Array(2) { rawBitmaps[it].asImageBitmap() }
  private var writeBufferIdx = 0

  private val _currentScreen = MutableStateFlow<AppScreen>(AppScreen.Library)
  val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _favoritesOnly = MutableStateFlow(false)
  val favoritesOnly: StateFlow<Boolean> = _favoritesOnly.asStateFlow()

  val roms: StateFlow<List<RomEntity>> = combine(
    repository.allRoms,
    _searchQuery,
    _favoritesOnly,
  ) { list, query, favOnly ->
    val q = query.trim().lowercase()
    list.filter { rom ->
      (!favOnly || rom.isFavorite) &&
        (q.isEmpty() || rom.title.lowercase().contains(q) ||
          rom.fileName.lowercase().contains(q) ||
          rom.gameCode.lowercase().contains(q))
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val settings: StateFlow<EmulatorSettings> = preferences.settings

  private val _emuState = MutableStateFlow(EmulationUiState())
  val emuState: StateFlow<EmulationUiState> = _emuState.asStateFlow()

  private val _frameTick = MutableStateFlow(0L)
  val frameTick: StateFlow<Long> = _frameTick.asStateFlow()

  private val _activeImage = MutableStateFlow(imageBitmaps[0])
  val activeImage: StateFlow<ImageBitmap> = _activeImage.asStateFlow()

  private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val toastEvents = _toastEvents.asSharedFlow()

  @Volatile
  private var emuLoopActive = false
  private var emuLoopJob: Job? = null
  private var sessionStartMillis = 0L

  init {
    viewModelScope.launch {
      repository.ensureBuiltinDemoSeeded()
    }
    viewModelScope.launch {
      settings.collect { s ->
        gba.apu.muted = !s.audioEnabled
        if (s.audioEnabled && _emuState.value.isRunning && !_emuState.value.isPaused) {
          gba.apu.start()
        }
      }
    }
  }

  fun setSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun toggleFavoritesFilter() {
    _favoritesOnly.value = !_favoritesOnly.value
  }

  private var previousScreenForAbout: AppScreen = AppScreen.Library

  fun openSettings() {
    if (_currentScreen.value == AppScreen.Emulator) {
      pauseEmulation()
    }
    _currentScreen.value = AppScreen.Settings
  }

  fun closeSettings() {
    _currentScreen.value = if (_emuState.value.activeRom != null) {
      AppScreen.Emulator
    } else {
      AppScreen.Library
    }
  }

  fun openAbout() {
    val cur = _currentScreen.value
    if (cur == AppScreen.Emulator) {
      pauseEmulation()
    }
    if (cur != AppScreen.About) {
      previousScreenForAbout = cur
    }
    _currentScreen.value = AppScreen.About
  }

  fun closeAbout() {
    _currentScreen.value = when (previousScreenForAbout) {
      AppScreen.Settings -> AppScreen.Settings
      AppScreen.Emulator -> if (_emuState.value.activeRom != null) AppScreen.Emulator else AppScreen.Library
      else -> AppScreen.Library
    }
  }

  private fun localizedString(@StringRes resId: Int, vararg args: Any): String {
    val app = getApplication<Application>()
    val cfg = Configuration(app.resources.configuration).apply {
      setLocale(Locale.forLanguageTag(settings.value.language.tag))
    }
    val ctx = app.createConfigurationContext(cfg)
    return if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
  }

  fun importRomDocument(uri: Uri) {
    viewModelScope.launch {
      repository.importFromDocumentUri(uri)
        .onSuccess { imported ->
          val msg = if (imported.size == 1) {
            localizedString(R.string.msg_imported_one, imported.first().title)
          } else {
            localizedString(R.string.msg_imported_many, imported.size)
          }
          _toastEvents.tryEmit(msg)
        }
        .onFailure { err ->
          _toastEvents.tryEmit(err.message ?: localizedString(R.string.msg_import_failed))
        }
    }
  }

  fun importRomFolder(treeUri: Uri) {
    viewModelScope.launch {
      repository.importFromFolderTreeUri(treeUri)
        .onSuccess { count ->
          val msg = if (count > 0) {
            localizedString(R.string.msg_folder_imported, count)
          } else {
            localizedString(R.string.msg_folder_empty)
          }
          _toastEvents.tryEmit(msg)
        }
        .onFailure { err ->
          _toastEvents.tryEmit(err.message ?: localizedString(R.string.msg_folder_failed))
        }
    }
  }

  fun toggleFavorite(rom: RomEntity) {
    viewModelScope.launch {
      repository.toggleFavorite(rom)
    }
  }

  fun deleteRom(rom: RomEntity) {
    viewModelScope.launch {
      if (_emuState.value.activeRom?.id == rom.id) {
        stopAndExitToLibrary()
      }
      repository.deleteRom(rom)
      _toastEvents.tryEmit(localizedString(R.string.msg_removed_rom, rom.title))
    }
  }

  fun launchRom(rom: RomEntity) {
    viewModelScope.launch {
      stopEmulationLoopSuspend()
      val romBytes = repository.loadRomBytes(rom)
      if (romBytes.isEmpty()) {
        _toastEvents.tryEmit(localizedString(R.string.msg_rom_read_error))
        return@launch
      }
      val sramBytes = repository.loadSram(rom.id)
      val slots = repository.getSaveSlots(rom.id)

      withContext(emuDispatcher) {
        gba.loadRom(romBytes, rom.fileName, sramBytes)
        gba.apu.muted = !settings.value.audioEnabled
        if (settings.value.audioEnabled) gba.apu.start()
        gba.runFrame(renderVideo = true)
        publishFrame()
      }

      sessionStartMillis = System.currentTimeMillis()
      _emuState.value = EmulationUiState(
        activeRom = rom,
        isRunning = true,
        isPaused = false,
        isFastForward = false,
        fps = 60,
        saveSlots = slots,
      )
      _currentScreen.value = AppScreen.Emulator
      startEmulationLoop()
    }
  }

  fun setButton(button: GbaButton, pressed: Boolean) {
    gba.setButton(button, pressed)
  }

  fun togglePause() {
    if (_emuState.value.isPaused) resumeEmulation() else pauseEmulation()
  }

  fun pauseEmulation() {
    if (!_emuState.value.isRunning || _emuState.value.isPaused) return
    _emuState.value = _emuState.value.copy(isPaused = true)
    emuLoopActive = false
    gba.apu.stop()
    flushSramAsync()
  }

  fun resumeEmulation() {
    if (_emuState.value.activeRom == null) return
    if (_emuState.value.isRunning && !_emuState.value.isPaused) return
    _emuState.value = _emuState.value.copy(isRunning = true, isPaused = false)
    if (settings.value.audioEnabled) gba.apu.start()
    sessionStartMillis = System.currentTimeMillis()
    if (emuLoopJob?.isActive != true) {
      startEmulationLoop()
    }
  }

  fun toggleFastForward() {
    _emuState.value = _emuState.value.copy(isFastForward = !_emuState.value.isFastForward)
  }

  fun resetConsole() {
    val active = _emuState.value.activeRom ?: return
    viewModelScope.launch {
      val wasPaused = _emuState.value.isPaused
      stopEmulationLoopSuspend()
      withContext(emuDispatcher) {
        gba.reset()
        gba.runFrame(renderVideo = true)
        publishFrame()
      }
      _toastEvents.tryEmit(localizedString(R.string.msg_console_reset, active.title))
      if (!wasPaused) {
        _emuState.value = _emuState.value.copy(isPaused = false)
        startEmulationLoop()
      }
    }
  }

  fun saveState(slot: Int) {
    val active = _emuState.value.activeRom ?: return
    viewModelScope.launch {
      val wasRunning = !_emuState.value.isPaused
      if (wasRunning) stopEmulationLoopSuspend()
      val stateBytes = withContext(emuDispatcher) {
        gba.captureSaveState()
      }
      repository.writeSaveSlot(active.id, slot, stateBytes)
      val slots = repository.getSaveSlots(active.id)
      _emuState.value = _emuState.value.copy(saveSlots = slots)
      _toastEvents.tryEmit(localizedString(R.string.msg_state_saved, slot))
      if (wasRunning) startEmulationLoop()
    }
  }

  fun loadState(slot: Int) {
    val active = _emuState.value.activeRom ?: return
    viewModelScope.launch {
      val bytes = repository.readSaveSlot(active.id, slot)
      if (bytes == null) {
        _toastEvents.tryEmit(localizedString(R.string.msg_state_empty, slot))
        return@launch
      }
      val wasRunning = !_emuState.value.isPaused
      if (wasRunning) stopEmulationLoopSuspend()
      runCatching {
        withContext(emuDispatcher) {
          gba.restoreSaveState(bytes)
          gba.runFrame(renderVideo = true)
          publishFrame()
        }
        _toastEvents.tryEmit(localizedString(R.string.msg_state_loaded, slot))
      }.onFailure {
        _toastEvents.tryEmit(localizedString(R.string.msg_state_load_failed, slot))
      }
      if (wasRunning) startEmulationLoop()
    }
  }

  fun deleteSaveSlot(slot: Int) {
    val active = _emuState.value.activeRom ?: return
    viewModelScope.launch {
      repository.deleteSaveSlot(active.id, slot)
      val slots = repository.getSaveSlots(active.id)
      _emuState.value = _emuState.value.copy(saveSlots = slots)
      _toastEvents.tryEmit(localizedString(R.string.msg_state_cleared, slot))
    }
  }

  fun stopAndExitToLibrary() {
    val active = _emuState.value.activeRom
    stopEmulationLoop()
    gba.apu.stop()
    if (active != null) {
      val elapsedSec = ((System.currentTimeMillis() - sessionStartMillis) / 1000L).coerceAtLeast(0L)
      viewModelScope.launch {
        if (gba.memory.sramDirty) {
          repository.saveSram(active.id, gba.memory.exportSaveBytes())
          gba.memory.sramDirty = false
        }
        repository.recordPlaySession(active.id, elapsedSec)
      }
    }
    _emuState.value = EmulationUiState()
    _currentScreen.value = AppScreen.Library
  }

  fun updateSettings(transform: (EmulatorSettings) -> EmulatorSettings) {
    preferences.update(transform)
  }

  fun onAppPaused() {
    if (_currentScreen.value == AppScreen.Emulator && _emuState.value.isRunning) {
      pauseEmulation()
    }
  }

  private fun flushSramAsync() {
    val active = _emuState.value.activeRom ?: return
    if (!gba.memory.sramDirty) return
    val data = gba.memory.exportSaveBytes()
    gba.memory.sramDirty = false
    viewModelScope.launch {
      repository.saveSram(active.id, data)
    }
  }

  private fun startEmulationLoop() {
    emuLoopActive = true
    emuLoopJob = viewModelScope.launch(emuDispatcher) {
      val targetFrameNs = 16_666_667L
      var nextDeadlineNs = System.nanoTime()
      var framesThisSecond = 0
      var fpsTimerStart = System.nanoTime()
      var sramTickCounter = 0
      var consecutiveSkips = 0
      val maxAutoSkip = 3

      while (emuLoopActive && gba.romLoaded) {
        val fastForward = _emuState.value.isFastForward
        if (fastForward) {
          val steps = settings.value.fastForwardSpeed
          for (i in 0 until steps) {
            gba.runFrame(renderVideo = (i == steps - 1))
          }
          publishFrame()
          framesThisSecond += steps
          nextDeadlineNs = System.nanoTime() + targetFrameNs
          consecutiveSkips = 0
        } else {
          val nowNs = System.nanoTime()
          val behind = nowNs > nextDeadlineNs + (targetFrameNs ushr 2)
          val shouldRender = !behind || consecutiveSkips >= maxAutoSkip

          gba.runFrame(renderVideo = shouldRender)
          if (shouldRender) {
            publishFrame()
            consecutiveSkips = 0
          } else {
            consecutiveSkips++
          }

          framesThisSecond++
          nextDeadlineNs += targetFrameNs
          val afterNs = System.nanoTime()
          if (afterNs - nextDeadlineNs > targetFrameNs * 4L) {
            nextDeadlineNs = afterNs
          } else if (afterNs < nextDeadlineNs) {
            val sleepMs = (nextDeadlineNs - afterNs) / 1_000_000L
            if (sleepMs > 0L) {
              delay(sleepMs)
            }
          }
        }

        sramTickCounter++
        if (sramTickCounter >= 300) { // Auto-save SRAM every ~5 seconds if dirty
          sramTickCounter = 0
          flushSramAsync()
        }

        val fpsNowNs = System.nanoTime()
        val fpsElapsedNs = fpsNowNs - fpsTimerStart
        if (fpsElapsedNs >= 1_000_000_000L) {
          val measuredFps = ((framesThisSecond * 1_000_000_000L + (fpsElapsedNs ushr 1)) / fpsElapsedNs).toInt()
          framesThisSecond = 0
          fpsTimerStart = fpsNowNs
          _emuState.value = _emuState.value.copy(fps = measuredFps)
        }

        kotlinx.coroutines.currentCoroutineContext().let { ctx ->
          if (!ctx[kotlinx.coroutines.Job]!!.isActive) break
        }
      }
    }
  }

  private fun stopEmulationLoop() {
    emuLoopActive = false
    emuLoopJob?.cancel()
    emuLoopJob = null
  }

  private suspend fun stopEmulationLoopSuspend() {
    emuLoopActive = false
    emuLoopJob?.cancelAndJoin()
    emuLoopJob = null
  }

  private fun publishFrame() {
    val idx = writeBufferIdx
    rawBitmaps[idx].setPixels(
      gba.ppu.framebuffer,
      0,
      GbaPpu.SCREEN_WIDTH,
      0,
      0,
      GbaPpu.SCREEN_WIDTH,
      GbaPpu.SCREEN_HEIGHT,
    )
    _activeImage.value = imageBitmaps[idx]
    _frameTick.value = _frameTick.value + 1L
    writeBufferIdx = 1 - idx
  }

  override fun onCleared() {
    stopEmulationLoop()
    gba.apu.stop()
    emuExecutor.shutdownNow()
    super.onCleared()
  }
}
