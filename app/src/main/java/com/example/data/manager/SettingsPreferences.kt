package com.example.data.manager

import android.content.Context
import com.example.data.model.ArtCategory
import com.example.data.model.DeckSettings
import com.example.data.model.DefaultLocations
import com.example.data.model.LandscapeCollection
import com.example.data.model.LayoutMode
import com.example.data.model.LocationPreset
import com.example.data.model.ScreensaverStyle

/**
 * Lightweight SharedPreferences persistence layer for user deck settings
 * so Smart TV / Kiosk preferences survive app restarts and reboots.
 */
class SettingsPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("ambient_deck_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_LAYOUT_MODE = "layout_mode"
        private const val KEY_CITY_ID = "city_id"
        private const val KEY_CITY_NAME = "city_name"
        private const val KEY_CITY_COUNTRY = "city_country"
        private const val KEY_CITY_LAT = "city_lat"
        private const val KEY_CITY_LON = "city_lon"
        private const val KEY_IS_CELSIUS = "is_celsius"
        private const val KEY_IS_MPH = "is_mph"
        private const val KEY_IS_ALT_FEET = "is_altitude_feet"
        private const val KEY_SHOW_WEATHER = "show_weather"
        private const val KEY_SHOW_CRYPTO = "show_crypto"
        private const val KEY_SHOW_RADAR = "show_radar"
        private const val KEY_SHOW_HISTORY = "show_history"
        private const val KEY_SHOW_CLOCK = "show_clock"
        private const val KEY_ART_CATEGORY = "art_category"
        private const val KEY_LANDSCAPE_COLLECTION = "landscape_collection"
        private const val KEY_WALLPAPER_INTERVAL = "wallpaper_interval_sec"
        private const val KEY_BURN_IN_SHIFT = "burn_in_shift_enabled"
        private const val KEY_SCREENSAVER_TIMEOUT = "screensaver_timeout_sec"
        private const val KEY_SCREENSAVER_STYLE = "screensaver_style"
    }

    fun load(): DeckSettings {
        val defaults = DeckSettings()
        if (!prefs.contains(KEY_LAYOUT_MODE)) return defaults

        val layoutMode = prefs.getString(KEY_LAYOUT_MODE, defaults.layoutMode.name)
            ?.let { runCatching { LayoutMode.valueOf(it) }.getOrNull() }
            ?: defaults.layoutMode

        val cityId = prefs.getString(KEY_CITY_ID, defaults.selectedCity.id) ?: defaults.selectedCity.id
        val presetMatch = DefaultLocations.ALL.firstOrNull { it.id == cityId }
        val selectedCity = if (presetMatch != null) {
            presetMatch
        } else {
            val name = prefs.getString(KEY_CITY_NAME, defaults.selectedCity.name) ?: defaults.selectedCity.name
            val country = prefs.getString(KEY_CITY_COUNTRY, defaults.selectedCity.country) ?: defaults.selectedCity.country
            val lat = java.lang.Double.longBitsToDouble(
                prefs.getLong(KEY_CITY_LAT, java.lang.Double.doubleToRawLongBits(defaults.selectedCity.latitude))
            )
            val lon = java.lang.Double.longBitsToDouble(
                prefs.getLong(KEY_CITY_LON, java.lang.Double.doubleToRawLongBits(defaults.selectedCity.longitude))
            )
            LocationPreset(cityId, name, country, lat, lon)
        }

        val artCategory = prefs.getString(KEY_ART_CATEGORY, defaults.artCategory.name)
            ?.let { runCatching { ArtCategory.valueOf(it) }.getOrNull() }
            ?: defaults.artCategory

        val landscapeCollection = prefs.getString(KEY_LANDSCAPE_COLLECTION, defaults.landscapeCollection.name)
            ?.let { runCatching { LandscapeCollection.valueOf(it) }.getOrNull() }
            ?: defaults.landscapeCollection

        val screensaverStyle = prefs.getString(KEY_SCREENSAVER_STYLE, defaults.screensaverStyle.name)
            ?.let { runCatching { ScreensaverStyle.valueOf(it) }.getOrNull() }
            ?: defaults.screensaverStyle

        return DeckSettings(
            layoutMode = layoutMode,
            selectedCity = selectedCity,
            isCelsius = prefs.getBoolean(KEY_IS_CELSIUS, defaults.isCelsius),
            isMph = prefs.getBoolean(KEY_IS_MPH, defaults.isMph),
            isAltitudeFeet = prefs.getBoolean(KEY_IS_ALT_FEET, defaults.isAltitudeFeet),
            showWeather = prefs.getBoolean(KEY_SHOW_WEATHER, defaults.showWeather),
            showCrypto = prefs.getBoolean(KEY_SHOW_CRYPTO, defaults.showCrypto),
            showRadar = prefs.getBoolean(KEY_SHOW_RADAR, defaults.showRadar),
            showHistory = prefs.getBoolean(KEY_SHOW_HISTORY, defaults.showHistory),
            showClock = prefs.getBoolean(KEY_SHOW_CLOCK, defaults.showClock),
            artCategory = artCategory,
            landscapeCollection = landscapeCollection,
            wallpaperIntervalSec = prefs.getInt(KEY_WALLPAPER_INTERVAL, defaults.wallpaperIntervalSec),
            burnInShiftEnabled = prefs.getBoolean(KEY_BURN_IN_SHIFT, defaults.burnInShiftEnabled),
            screensaverTimeoutSec = prefs.getInt(KEY_SCREENSAVER_TIMEOUT, defaults.screensaverTimeoutSec),
            screensaverStyle = screensaverStyle
        )
    }

    fun save(settings: DeckSettings) {
        prefs.edit()
            .putString(KEY_LAYOUT_MODE, settings.layoutMode.name)
            .putString(KEY_CITY_ID, settings.selectedCity.id)
            .putString(KEY_CITY_NAME, settings.selectedCity.name)
            .putString(KEY_CITY_COUNTRY, settings.selectedCity.country)
            .putLong(KEY_CITY_LAT, java.lang.Double.doubleToRawLongBits(settings.selectedCity.latitude))
            .putLong(KEY_CITY_LON, java.lang.Double.doubleToRawLongBits(settings.selectedCity.longitude))
            .putBoolean(KEY_IS_CELSIUS, settings.isCelsius)
            .putBoolean(KEY_IS_MPH, settings.isMph)
            .putBoolean(KEY_IS_ALT_FEET, settings.isAltitudeFeet)
            .putBoolean(KEY_SHOW_WEATHER, settings.showWeather)
            .putBoolean(KEY_SHOW_CRYPTO, settings.showCrypto)
            .putBoolean(KEY_SHOW_RADAR, settings.showRadar)
            .putBoolean(KEY_SHOW_HISTORY, settings.showHistory)
            .putBoolean(KEY_SHOW_CLOCK, settings.showClock)
            .putString(KEY_ART_CATEGORY, settings.artCategory.name)
            .putString(KEY_LANDSCAPE_COLLECTION, settings.landscapeCollection.name)
            .putInt(KEY_WALLPAPER_INTERVAL, settings.wallpaperIntervalSec)
            .putBoolean(KEY_BURN_IN_SHIFT, settings.burnInShiftEnabled)
            .putInt(KEY_SCREENSAVER_TIMEOUT, settings.screensaverTimeoutSec)
            .putString(KEY_SCREENSAVER_STYLE, settings.screensaverStyle.name)
            .apply()
    }
}
