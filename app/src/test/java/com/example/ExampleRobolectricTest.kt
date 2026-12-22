package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.manager.EngagementManager
import com.example.data.model.DefaultLocations
import com.example.data.repository.AmbientDeckRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AmbientDeck", appName)

        val cryptoTitle = context.getString(R.string.crypto_title)
        assertTrue(cryptoTitle.contains("CoinGecko"))

        val forecastTitle = context.getString(R.string.five_day_forecast)
        assertEquals("5-Day Forecast", forecastTitle)
    }

    @Test
    fun `verify default locations presets`() {
        assertTrue(DefaultLocations.ALL.isNotEmpty())
        val nyc = DefaultLocations.NEW_YORK
        assertEquals("New York", nyc.name)
        assertTrue(nyc.latitude > 40.0)
    }

    @Test
    fun `verify wallpaper curation catalogs`() {
        val repo = AmbientDeckRepository()
        val scenic = repo.getWallpapersForCategory(com.example.data.model.ArtCategory.SCENIC)
        assertTrue(scenic.isNotEmpty())
        assertNotNull(scenic.first().imageUrl)
    }

    @Test
    fun `verify engagement manager suppresses prompts on launch and early session`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = EngagementManager(context)
        manager.recordAppLaunch()

        // Right after launch, checkPendingPrompt must ALWAYS return null
        val promptOnStart = manager.checkPendingPrompt(currentVersionCode = 1, isUserBusy = false)
        assertNull("Prompts must never show on app start or early session", promptOnStart)
    }

    @Test
    fun `verify all landscape collections have high resolution unsplash curation`() {
        val repo = AmbientDeckRepository()
        com.example.data.model.LandscapeCollection.values().forEach { col ->
            val wallpapers = repo.getCuratedCollection(col)
            assertTrue("Collection $col must have curated wallpapers", wallpapers.isNotEmpty())
            wallpapers.forEach { wp ->
                assertTrue(wp.imageUrl.startsWith("https://images.unsplash.com"))
                assertTrue(wp.title.isNotBlank())
                assertTrue(wp.author.isNotBlank())
            }
        }
    }

    @Test
    fun `verify fetchLandscapeCollection falls back gracefully without unsplash key`() = kotlinx.coroutines.runBlocking {
        val repo = AmbientDeckRepository()
        val photos = repo.fetchLandscapeCollection(com.example.data.model.LandscapeCollection.NORDIC_AURORA)
        assertTrue(photos.isNotEmpty())
        assertEquals(com.example.data.model.LandscapeCollection.NORDIC_AURORA, photos.first().collection)
    }

    @Test
    fun `verify screensaver configuration defaults and string resources`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val title = context.getString(R.string.sec_screensaver_title)
        assertTrue(title.contains("Screensaver") || title.contains("شاشة") || title.contains("屏保") || title.contains("Wygaszacz"))

        val defaultSettings = com.example.data.model.DeckSettings()
        assertEquals(120, defaultSettings.screensaverTimeoutSec)
        assertEquals(com.example.data.model.ScreensaverStyle.SLIDESHOW, defaultSettings.screensaverStyle)
    }

    @Test
    fun `verify voice command parser parses actions accurately`() {
        val weatherToggle = com.example.data.voice.VoiceCommandParser.parse("Please toggle weather widget")
        assertEquals(com.example.data.voice.VoiceAction.TOGGLE_WEATHER, weatherToggle.action)

        val cryptoHide = com.example.data.voice.VoiceCommandParser.parse("hide crypto ticker")
        assertEquals(com.example.data.voice.VoiceAction.HIDE_CRYPTO, cryptoHide.action)

        val cryptoToggle = com.example.data.voice.VoiceCommandParser.parse("toggle crypto")
        assertEquals(com.example.data.voice.VoiceAction.TOGGLE_CRYPTO, cryptoToggle.action)

        val radarShow = com.example.data.voice.VoiceCommandParser.parse("show flight radar")
        assertEquals(com.example.data.voice.VoiceAction.SHOW_RADAR, radarShow.action)

        val radarToggle = com.example.data.voice.VoiceCommandParser.parse("toggle flight radar")
        assertEquals(com.example.data.voice.VoiceAction.TOGGLE_RADAR, radarToggle.action)

        val auroraCollection = com.example.data.voice.VoiceCommandParser.parse("switch to nordic aurora gallery")
        assertEquals(com.example.data.voice.VoiceAction.SET_COLLECTION_AURORA, auroraCollection.action)
        assertEquals(com.example.data.model.LandscapeCollection.NORDIC_AURORA, auroraCollection.targetCollection)

        val nextPhoto = com.example.data.voice.VoiceCommandParser.parse("next wallpaper please")
        assertEquals(com.example.data.voice.VoiceAction.NEXT_WALLPAPER, nextPhoto.action)

        val screensaver = com.example.data.voice.VoiceCommandParser.parse("start screensaver now")
        assertEquals(com.example.data.voice.VoiceAction.START_SCREENSAVER, screensaver.action)

        val cycleLayout = com.example.data.voice.VoiceCommandParser.parse("switch layout mode")
        assertEquals(com.example.data.voice.VoiceAction.CYCLE_LAYOUT, cycleLayout.action)
    }

    @Test
    fun `verify voice command localized strings load correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val voiceTitle = context.getString(R.string.voice_command_title)
        assertNotNull(voiceTitle)
        assertTrue(voiceTitle.isNotBlank())

        val listening = context.getString(R.string.voice_status_listening)
        assertNotNull(listening)
        assertTrue(listening.isNotBlank())

        val feedbackWeather = context.getString(R.string.voice_feedback_weather)
        assertNotNull(feedbackWeather)
        assertTrue(feedbackWeather.isNotBlank())
    }

    @Test
    fun `verify dismissPrompt cleanly resets active prompt`() {
        val vm = com.example.ui.AmbientDeckViewModel()
        vm.onOpenPrompt(com.example.data.manager.PromptType.RATE)
        assertEquals(com.example.data.manager.PromptType.RATE, vm.uiState.value.pendingPrompt)

        vm.dismissPrompt()
        assertNull(vm.uiState.value.pendingPrompt)
    }

    @Test
    fun `verify settings preferences persist and restore user configuration`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = com.example.data.manager.SettingsPreferences(context)
        val customSettings = com.example.data.model.DeckSettings(
            layoutMode = com.example.data.model.LayoutMode.GRID,
            selectedCity = DefaultLocations.TOKYO,
            isCelsius = false,
            isMph = true,
            isAltitudeFeet = false,
            showWeather = true,
            showCrypto = false,
            showRadar = true,
            showHistory = false,
            showClock = true,
            landscapeCollection = com.example.data.model.LandscapeCollection.NORDIC_AURORA,
            wallpaperIntervalSec = 180,
            burnInShiftEnabled = false,
            screensaverTimeoutSec = 300,
            screensaverStyle = com.example.data.model.ScreensaverStyle.DIM_CLOCK
        )
        prefs.save(customSettings)

        val restored = prefs.load()
        assertEquals(customSettings, restored)
    }

    @Test
    fun `verify voice command parser avoids false substring matches`() {
        val seeWeather = com.example.data.voice.VoiceCommandParser.parse("I want to see the weather")
        assertEquals(com.example.data.voice.VoiceAction.TOGGLE_WEATHER, seeWeather.action)

        val tempUnit = com.example.data.voice.VoiceCommandParser.parse("change temperature unit")
        assertEquals(com.example.data.voice.VoiceAction.TOGGLE_TEMP_UNIT, tempUnit.action)

        val searchSettings = com.example.data.voice.VoiceCommandParser.parse("search settings")
        assertEquals(com.example.data.voice.VoiceAction.OPEN_SETTINGS, searchSettings.action)
    }
}
