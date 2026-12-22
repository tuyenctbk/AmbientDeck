package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.manager.EngagementManager
import com.example.data.manager.PromptType
import com.example.data.manager.SettingsPreferences
import com.example.data.manager.UsageStats
import com.example.data.model.ArtCategory
import com.example.data.model.CryptoTicker
import com.example.data.model.DeckSettings
import com.example.data.model.FlightState
import com.example.data.model.HistoryItem
import com.example.data.model.LandscapeCollection
import com.example.data.model.LayoutMode
import com.example.data.model.LocationPreset
import com.example.data.model.WallpaperItem
import com.example.data.model.WeatherData
import com.example.data.repository.AmbientDeckRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import com.example.data.model.ScreensaverStyle
import com.example.data.voice.VoiceAction
import com.example.data.voice.VoiceCommandManager
import com.example.data.voice.VoiceCommandResult
import com.example.data.voice.VoiceState

enum class InspectWidgetType {
    WEATHER,
    RADAR,
    CRYPTO,
    HISTORY
}

enum class WidgetToggleType {
    WEATHER,
    CRYPTO,
    RADAR,
    HISTORY,
    CLOCK
}

data class DeckUiState(
    val showSplash: Boolean = true,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isFetchingArt: Boolean = false,
    val isArtGalleryOpen: Boolean = false,
    val isScreensaverActive: Boolean = false,
    val isVoiceOverlayOpen: Boolean = false,
    val voiceState: VoiceState = VoiceState.Idle,
    val voiceRmsDb: Float = 0f,
    val lastVoiceResult: VoiceCommandResult? = null,
    val currentTime: String = "",
    val currentSeconds: String = "",
    val currentPeriod: String = "",
    val currentDate: String = "",
    val weather: WeatherData? = null,
    val cryptoTickers: List<CryptoTicker> = emptyList(),
    val flights: List<FlightState> = emptyList(),
    val historyItems: List<HistoryItem> = emptyList(),
    val activeHistoryIndex: Int = 0,
    val currentWallpaper: WallpaperItem? = null,
    val wallpapers: List<WallpaperItem> = emptyList(),
    val wallpaperIndex: Int = 0,
    val settings: DeckSettings = DeckSettings(),
    val pixelShiftX: Float = 0f,
    val pixelShiftY: Float = 0f,
    val inspectedWidget: InspectWidgetType? = null,
    val isSettingsOpen: Boolean = false,
    val lastUpdatedTime: String? = null,
    val pendingPrompt: PromptType? = null,
    val showPrivacyPolicy: Boolean = false,
    val usageStats: UsageStats = UsageStats(1, 0, 0)
)

class AmbientDeckViewModel(
    private val repository: AmbientDeckRepository = AmbientDeckRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeckUiState())
    val uiState: StateFlow<DeckUiState> = _uiState.asStateFlow()

    private var clockJob: Job? = null
    private var dataPollingJob: Job? = null
    private var wallpaperJob: Job? = null
    private var refreshJob: Job? = null
    private var voiceAutoDismissJob: Job? = null
    private var engagementManager: EngagementManager? = null
    private var settingsPrefs: SettingsPreferences? = null
    private var lastUserActivityMs: Long = System.currentTimeMillis()
    private var screensaverJob: Job? = null

    init {
        val now = Date()
        val timeFormat = SimpleDateFormat("hh:mm", Locale.getDefault())
        val secFormat = SimpleDateFormat(":ss", Locale.getDefault())
        val periodFormat = SimpleDateFormat("a", Locale.getDefault())
        val dateFormat = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
        _uiState.update { current ->
            current.copy(
                currentTime = timeFormat.format(now),
                currentSeconds = secFormat.format(now),
                currentPeriod = periodFormat.format(now),
                currentDate = dateFormat.format(now)
            )
        }
        loadLandscapeCollection(_uiState.value.settings.landscapeCollection)
        startClockLoop()
        refreshAllData()
        startDataPolling()
        startWallpaperRotation()
        startScreensaverInactivityLoop()
    }

    fun onUserActivity() {
        lastUserActivityMs = System.currentTimeMillis()
        if (_uiState.value.isScreensaverActive) {
            _uiState.update { it.copy(isScreensaverActive = false) }
        }
    }

    fun onToggleScreensaver(active: Boolean) {
        lastUserActivityMs = System.currentTimeMillis()
        _uiState.update { it.copy(isScreensaverActive = active) }
    }

    fun initSettings(context: Context) {
        if (settingsPrefs != null) return
        val prefs = SettingsPreferences(context)
        settingsPrefs = prefs
        val loaded = prefs.load()
        val previous = _uiState.value.settings
        _uiState.update { it.copy(settings = loaded) }
        if (loaded.landscapeCollection != previous.landscapeCollection) {
            loadLandscapeCollection(loaded.landscapeCollection)
        }
        if (loaded.selectedCity != previous.selectedCity) {
            refreshAllData(clearCityData = true)
        }
        if (loaded.wallpaperIntervalSec != previous.wallpaperIntervalSec) {
            startWallpaperRotation()
        }
        if (loaded.screensaverTimeoutSec != previous.screensaverTimeoutSec) {
            startScreensaverInactivityLoop()
        }
    }

    private fun updateSettings(transform: (DeckSettings) -> DeckSettings) {
        _uiState.update { current ->
            val updated = transform(current.settings)
            settingsPrefs?.save(updated)
            current.copy(settings = updated)
        }
    }

    fun onSelectScreensaverTimeout(seconds: Int) {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(screensaverTimeoutSec = seconds) }
        startScreensaverInactivityLoop()
    }

    fun onSelectScreensaverStyle(style: ScreensaverStyle) {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(screensaverStyle = style) }
    }

    private fun startScreensaverInactivityLoop() {
        screensaverJob?.cancel()
        screensaverJob = viewModelScope.launch {
            while (isActive) {
                delay(5000L)
                val state = _uiState.value
                val timeoutSec = state.settings.screensaverTimeoutSec
                val canActivate = timeoutSec > 0 &&
                    !state.isScreensaverActive &&
                    !state.showSplash &&
                    !state.isVoiceOverlayOpen &&
                    !state.isSettingsOpen &&
                    !state.isArtGalleryOpen
                if (canActivate) {
                    val inactiveDurationMs = System.currentTimeMillis() - lastUserActivityMs
                    if (inactiveDurationMs >= timeoutSec * 1000L) {
                        _uiState.update { it.copy(isScreensaverActive = true) }
                    }
                }
            }
        }
    }

    fun loadLandscapeCollection(collection: LandscapeCollection) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingArt = true) }
            val list = repository.fetchLandscapeCollection(collection)
            _uiState.update { current ->
                val updatedSettings = current.settings.copy(landscapeCollection = collection)
                settingsPrefs?.save(updatedSettings)
                current.copy(
                    isFetchingArt = false,
                    wallpapers = list,
                    wallpaperIndex = 0,
                    currentWallpaper = list.firstOrNull(),
                    settings = updatedSettings
                )
            }
        }
    }

    fun selectLandscapeCollection(collection: LandscapeCollection) {
        engagementManager?.recordInteraction()
        loadLandscapeCollection(collection)
        startWallpaperRotation()
    }

    fun cycleCollection() {
        engagementManager?.recordInteraction()
        val allCollections = LandscapeCollection.values()
        val currentIndex = allCollections.indexOf(_uiState.value.settings.landscapeCollection)
        val nextIndex = (currentIndex + 1) % allCollections.size
        selectLandscapeCollection(allCollections[nextIndex])
    }

    fun prevWallpaper() {
        engagementManager?.recordInteraction()
        _uiState.update { current ->
            if (current.wallpapers.isEmpty()) current
            else {
                val prevIndex = if (current.wallpaperIndex - 1 < 0) current.wallpapers.size - 1 else current.wallpaperIndex - 1
                current.copy(
                    wallpaperIndex = prevIndex,
                    currentWallpaper = current.wallpapers[prevIndex]
                )
            }
        }
    }

    fun fetchFreshUnsplashPhotos() {
        engagementManager?.recordInteraction()
        val collection = _uiState.value.settings.landscapeCollection
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingArt = true) }
            val list = repository.fetchLandscapeCollection(collection, forceRefresh = true)
            _uiState.update { current ->
                current.copy(
                    isFetchingArt = false,
                    wallpapers = list,
                    wallpaperIndex = 0,
                    currentWallpaper = list.firstOrNull()
                )
            }
        }
    }

    fun onSelectWallpaperInterval(seconds: Int) {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(wallpaperIntervalSec = seconds) }
        startWallpaperRotation()
    }

    fun onToggleArtGallery(open: Boolean) {
        if (open) engagementManager?.recordInteraction()
        _uiState.update { it.copy(isArtGalleryOpen = open) }
    }

    private fun loadWallpapers(category: ArtCategory) {
        val list = repository.getWallpapersForCategory(category)
        _uiState.update { current ->
            current.copy(
                wallpapers = list,
                wallpaperIndex = 0,
                currentWallpaper = list.firstOrNull()
            )
        }
    }

    private fun startClockLoop() {
        clockJob?.cancel()
        clockJob = viewModelScope.launch {
            val timeFormat = SimpleDateFormat("hh:mm", Locale.getDefault())
            val secFormat = SimpleDateFormat(":ss", Locale.getDefault())
            val periodFormat = SimpleDateFormat("a", Locale.getDefault())
            val dateFormat = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())

            var tickCounter = 0
            while (isActive) {
                val now = Date()
                tickCounter++

                // Record active usage time every 10 seconds
                if (tickCounter % 10 == 0) {
                    engagementManager?.recordActiveTime(10000L)
                    val stats = engagementManager?.getUsageStats()
                    if (stats != null) {
                        _uiState.update { it.copy(usageStats = stats) }
                    }
                }

                // Check pending engagement prompt every 5 minutes (ultra-low frequency)
                if (tickCounter % 300 == 0) {
                    checkAutoPrompt()
                }

                // Pixel shift every 120 seconds for OLED burn-in mitigation
                val shiftX = if (_uiState.value.settings.burnInShiftEnabled) {
                    ((tickCounter / 120) % 5 - 2).toFloat()
                } else 0f
                val shiftY = if (_uiState.value.settings.burnInShiftEnabled) {
                    (((tickCounter + 60) / 120) % 5 - 2).toFloat()
                } else 0f

                _uiState.update { current ->
                    current.copy(
                        currentTime = timeFormat.format(now),
                        currentSeconds = secFormat.format(now),
                        currentPeriod = periodFormat.format(now),
                        currentDate = dateFormat.format(now),
                        pixelShiftX = shiftX,
                        pixelShiftY = shiftY
                    )
                }
                delay(1000)
            }
        }
    }

    private fun startWallpaperRotation() {
        wallpaperJob?.cancel()
        wallpaperJob = viewModelScope.launch {
            while (isActive) {
                val intervalSec = _uiState.value.settings.wallpaperIntervalSec.coerceAtLeast(10)
                delay(intervalSec * 1000L)
                cycleWallpaper()
            }
        }
    }

    fun cycleWallpaper() {
        engagementManager?.recordInteraction()
        _uiState.update { current ->
            if (current.wallpapers.isEmpty()) current
            else {
                val nextIndex = (current.wallpaperIndex + 1) % current.wallpapers.size
                current.copy(
                    wallpaperIndex = nextIndex,
                    currentWallpaper = current.wallpapers[nextIndex]
                )
            }
        }
    }

    private fun startDataPolling() {
        dataPollingJob?.cancel()
        dataPollingJob = viewModelScope.launch {
            var counter = 0
            while (isActive) {
                delay(5000) // 5s tick
                counter += 5

                // Crypto every 25 seconds
                if (counter % 25 == 0 && _uiState.value.settings.showCrypto) {
                    pollCrypto()
                }

                // Flights every 20 seconds
                if (counter % 20 == 0 && _uiState.value.settings.showRadar) {
                    pollFlights()
                }

                // Weather every 10 minutes (600s)
                if (counter % 600 == 0 && _uiState.value.settings.showWeather) {
                    pollWeather()
                }

                // Auto cycle history facts every 30 seconds
                if (counter % 30 == 0 && _uiState.value.settings.showHistory) {
                    nextHistoryItem()
                }
            }
        }
    }

    fun refreshAllData(clearCityData: Boolean = false) {
        engagementManager?.recordInteraction()
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    isRefreshing = true,
                    weather = if (clearCityData) null else current.weather,
                    flights = if (clearCityData) emptyList() else current.flights
                )
            }
            val city = _uiState.value.settings.selectedCity

            coroutineScope {
                val weatherDef = async { repository.fetchWeather(city.latitude, city.longitude) }
                val cryptoDef = async { repository.fetchCryptoTickers() }
                val flightsDef = async { repository.fetchOverheadFlights(city.latitude, city.longitude) }
                val historyDef = async { repository.fetchTodayInHistory() }

                val weather = weatherDef.await()
                val crypto = cryptoDef.await()
                val flights = flightsDef.await()
                val history = historyDef.await()

                val timeStamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())

                _uiState.update { current ->
                    val mergedHistory = if (history.isNotEmpty()) history else current.historyItems
                    val safeHistoryIdx = if (mergedHistory.isEmpty()) 0 else current.activeHistoryIndex.coerceIn(0, mergedHistory.lastIndex)
                    current.copy(
                        isLoading = false,
                        isRefreshing = false,
                        weather = weather ?: current.weather,
                        cryptoTickers = if (crypto.isNotEmpty()) crypto else current.cryptoTickers,
                        flights = if (flights.isNotEmpty() || clearCityData) flights else current.flights,
                        historyItems = mergedHistory,
                        activeHistoryIndex = safeHistoryIdx,
                        lastUpdatedTime = timeStamp
                    )
                }
            }
        }
    }

    private suspend fun pollWeather() {
        val city = _uiState.value.settings.selectedCity
        val weather = repository.fetchWeather(city.latitude, city.longitude)
        if (weather != null) {
            _uiState.update { it.copy(weather = weather) }
        }
    }

    private suspend fun pollCrypto() {
        val crypto = repository.fetchCryptoTickers()
        if (crypto.isNotEmpty()) {
            _uiState.update { it.copy(cryptoTickers = crypto) }
        }
    }

    private suspend fun pollFlights() {
        val city = _uiState.value.settings.selectedCity
        val flights = repository.fetchOverheadFlights(city.latitude, city.longitude)
        if (flights.isNotEmpty()) {
            _uiState.update { it.copy(flights = flights) }
        }
    }

    fun onSelectLocation(preset: LocationPreset) {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(selectedCity = preset) }
        refreshAllData(clearCityData = true)
    }

    fun onSelectCustomLocation(name: String, lat: Double, lon: Double) {
        engagementManager?.recordInteraction()
        val customPreset = LocationPreset("custom", name, "Custom", lat, lon)
        updateSettings { it.copy(selectedCity = customPreset) }
        refreshAllData(clearCityData = true)
    }

    fun onSelectLayoutMode(mode: LayoutMode) {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(layoutMode = mode) }
    }

    fun onSelectArtCategory(category: ArtCategory) {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(artCategory = category) }
        loadWallpapers(category)
        startWallpaperRotation()
    }

    fun onToggleWidget(widgetType: WidgetToggleType) {
        engagementManager?.recordInteraction()
        updateSettings { settings ->
            when (widgetType) {
                WidgetToggleType.WEATHER -> settings.copy(showWeather = !settings.showWeather)
                WidgetToggleType.CRYPTO -> settings.copy(showCrypto = !settings.showCrypto)
                WidgetToggleType.RADAR -> settings.copy(showRadar = !settings.showRadar)
                WidgetToggleType.HISTORY -> settings.copy(showHistory = !settings.showHistory)
                WidgetToggleType.CLOCK -> settings.copy(showClock = !settings.showClock)
            }
        }
    }

    fun onToggleTempUnit() {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(isCelsius = !it.isCelsius) }
    }

    fun onToggleSpeedUnit() {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(isMph = !it.isMph) }
    }

    fun onToggleAltitudeUnit() {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(isAltitudeFeet = !it.isAltitudeFeet) }
    }

    fun onToggleBurnInProtection() {
        engagementManager?.recordInteraction()
        updateSettings { it.copy(burnInShiftEnabled = !it.burnInShiftEnabled) }
    }

    fun onInspectWidget(widget: InspectWidgetType?) {
        if (widget != null) engagementManager?.recordInteraction()
        _uiState.update { it.copy(inspectedWidget = widget) }
    }

    fun onToggleSettings(open: Boolean) {
        if (open) engagementManager?.recordInteraction()
        _uiState.update { it.copy(isSettingsOpen = open) }
    }

    fun nextHistoryItem() {
        _uiState.update { current ->
            if (current.historyItems.isEmpty()) current
            else {
                val next = (current.activeHistoryIndex + 1) % current.historyItems.size
                current.copy(activeHistoryIndex = next)
            }
        }
    }

    fun prevHistoryItem() {
        _uiState.update { current ->
            if (current.historyItems.isEmpty()) current
            else {
                val prev = if (current.activeHistoryIndex - 1 < 0) current.historyItems.size - 1 else current.activeHistoryIndex - 1
                current.copy(activeHistoryIndex = prev)
            }
        }
    }

    fun initEngagement(context: Context) {
        if (engagementManager == null) {
            val manager = EngagementManager(context)
            engagementManager = manager
            manager.recordAppLaunch()
            _uiState.update { it.copy(usageStats = manager.getUsageStats()) }
        }
    }

    fun onDismissSplash() {
        _uiState.update { it.copy(showSplash = false) }
    }

    private fun checkAutoPrompt() {
        val state = _uiState.value
        val isBusy = state.isSettingsOpen ||
            state.inspectedWidget != null ||
            state.showSplash ||
            state.showPrivacyPolicy ||
            state.pendingPrompt != null ||
            state.isArtGalleryOpen ||
            state.isVoiceOverlayOpen ||
            state.isScreensaverActive ||
            state.isRefreshing
        val prompt = engagementManager?.checkPendingPrompt(currentVersionCode = com.example.BuildConfig.VERSION_CODE, isUserBusy = isBusy)
        if (prompt != null) {
            _uiState.update { it.copy(pendingPrompt = prompt) }
        }
    }

    fun onOpenPrompt(promptType: PromptType) {
        engagementManager?.recordInteraction()
        _uiState.update { it.copy(pendingPrompt = promptType) }
    }

    fun onRateApp() {
        engagementManager?.onRateApp()
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun onRateLater() {
        engagementManager?.onRateLater()
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun onRateNever() {
        engagementManager?.onRateNever()
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun onShareApp() {
        engagementManager?.onShareApp()
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun onDismissShare() {
        engagementManager?.onDismissShare()
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun onUpdateApp() {
        engagementManager?.onUpdateApp(versionCode = com.example.BuildConfig.VERSION_CODE)
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun onDismissUpdate() {
        engagementManager?.onDismissUpdate(versionCode = com.example.BuildConfig.VERSION_CODE)
        _uiState.update { it.copy(pendingPrompt = null) }
    }

    fun dismissPrompt() {
        when (_uiState.value.pendingPrompt) {
            PromptType.RATE -> onRateLater()
            PromptType.SHARE -> onDismissShare()
            PromptType.UPDATE -> onDismissUpdate()
            null -> {}
        }
    }

    fun onTogglePrivacyPolicy(show: Boolean) {
        if (show) engagementManager?.recordInteraction()
        _uiState.update { it.copy(showPrivacyPolicy = show) }
    }

    private var voiceCommandManager: VoiceCommandManager? = null

    fun initVoice(context: Context) {
        if (voiceCommandManager == null) {
            voiceCommandManager = VoiceCommandManager(context)
        }
    }

    fun onToggleVoiceOverlay(open: Boolean) {
        onUserActivity()
        voiceAutoDismissJob?.cancel()
        if (open) engagementManager?.recordInteraction()
        _uiState.update { it.copy(isVoiceOverlayOpen = open, voiceState = VoiceState.Idle) }
        if (!open) {
            voiceCommandManager?.stopListening()
        }
    }

    fun startVoiceListening() {
        onUserActivity()
        voiceAutoDismissJob?.cancel()
        engagementManager?.recordInteraction()
        _uiState.update { it.copy(isVoiceOverlayOpen = true, voiceState = VoiceState.Listening, voiceRmsDb = 0f) }
        voiceCommandManager?.startListening(
            onStateChange = { state ->
                _uiState.update { it.copy(voiceState = state) }
            },
            onRmsChanged = { rms ->
                _uiState.update { it.copy(voiceRmsDb = rms) }
            },
            onResult = { result ->
                executeVoiceCommand(result)
            }
        )
    }

    fun stopVoiceListening() {
        voiceCommandManager?.stopListening()
        _uiState.update { it.copy(voiceState = VoiceState.Idle, voiceRmsDb = 0f) }
    }

    fun simulateVoiceCommand(text: String) {
        onUserActivity()
        engagementManager?.recordInteraction()
        _uiState.update { it.copy(isVoiceOverlayOpen = true) }
        voiceCommandManager?.simulateCommand(
            spokenText = text,
            onStateChange = { state ->
                _uiState.update { it.copy(voiceState = state) }
            },
            onResult = { result ->
                executeVoiceCommand(result)
            }
        )
    }

    fun executeVoiceCommand(result: VoiceCommandResult) {
        _uiState.update { it.copy(lastVoiceResult = result) }
        if (!result.isSuccess) return

        when (result.action) {
            VoiceAction.TOGGLE_WEATHER -> onToggleWidget(WidgetToggleType.WEATHER)
            VoiceAction.SHOW_WEATHER -> updateSettings { it.copy(showWeather = true) }
            VoiceAction.HIDE_WEATHER -> updateSettings { it.copy(showWeather = false) }

            VoiceAction.TOGGLE_CRYPTO -> onToggleWidget(WidgetToggleType.CRYPTO)
            VoiceAction.SHOW_CRYPTO -> updateSettings { it.copy(showCrypto = true) }
            VoiceAction.HIDE_CRYPTO -> updateSettings { it.copy(showCrypto = false) }

            VoiceAction.TOGGLE_RADAR -> onToggleWidget(WidgetToggleType.RADAR)
            VoiceAction.SHOW_RADAR -> updateSettings { it.copy(showRadar = true) }
            VoiceAction.HIDE_RADAR -> updateSettings { it.copy(showRadar = false) }

            VoiceAction.TOGGLE_HISTORY -> onToggleWidget(WidgetToggleType.HISTORY)
            VoiceAction.SHOW_HISTORY -> updateSettings { it.copy(showHistory = true) }
            VoiceAction.HIDE_HISTORY -> updateSettings { it.copy(showHistory = false) }

            VoiceAction.TOGGLE_CLOCK -> onToggleWidget(WidgetToggleType.CLOCK)
            VoiceAction.SHOW_CLOCK -> updateSettings { it.copy(showClock = true) }
            VoiceAction.HIDE_CLOCK -> updateSettings { it.copy(showClock = false) }

            VoiceAction.SET_COLLECTION_MOUNTAINS,
            VoiceAction.SET_COLLECTION_COASTAL,
            VoiceAction.SET_COLLECTION_FOREST,
            VoiceAction.SET_COLLECTION_AURORA,
            VoiceAction.SET_COLLECTION_DESERT,
            VoiceAction.SET_COLLECTION_LAKES,
            VoiceAction.SET_COLLECTION_GOLDEN_HOUR,
            VoiceAction.SET_COLLECTION_AERIAL -> {
                result.targetCollection?.let { col ->
                    selectLandscapeCollection(col)
                }
            }

            VoiceAction.NEXT_WALLPAPER -> cycleWallpaper()
            VoiceAction.PREV_WALLPAPER -> prevWallpaper()
            VoiceAction.CYCLE_COLLECTION -> cycleCollection()
            VoiceAction.REFRESH_ART -> fetchFreshUnsplashPhotos()

            VoiceAction.OPEN_ART_GALLERY -> onToggleArtGallery(true)
            VoiceAction.CLOSE_ART_GALLERY -> onToggleArtGallery(false)

            VoiceAction.OPEN_SETTINGS -> onToggleSettings(true)
            VoiceAction.CLOSE_SETTINGS -> onToggleSettings(false)

            VoiceAction.START_SCREENSAVER -> onToggleScreensaver(true)
            VoiceAction.CYCLE_LAYOUT -> {
                val nextMode = when (_uiState.value.settings.layoutMode) {
                    LayoutMode.CINEMATIC -> LayoutMode.GRID
                    LayoutMode.GRID -> LayoutMode.ZEN
                    LayoutMode.ZEN -> LayoutMode.CINEMATIC
                }
                onSelectLayoutMode(nextMode)
            }
            VoiceAction.TOGGLE_TEMP_UNIT -> onToggleTempUnit()
            VoiceAction.UNKNOWN -> {}
        }

        // Auto dismiss voice overlay after brief success confirmation
        voiceAutoDismissJob?.cancel()
        voiceAutoDismissJob = viewModelScope.launch {
            delay(2800L)
            if (_uiState.value.isVoiceOverlayOpen && _uiState.value.voiceState is VoiceState.Success) {
                _uiState.update { it.copy(isVoiceOverlayOpen = false, voiceState = VoiceState.Idle) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceCommandManager?.destroy()
    }
}
