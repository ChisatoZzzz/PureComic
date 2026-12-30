package com.purecomic.core.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.purecomic.core.domain.model.AppThemeMode
import com.purecomic.core.domain.model.DiscoverPaginationMode
import com.purecomic.core.domain.model.ReaderBackground
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReaderOrientation
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.TapZonePreset
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.model.defaultTapZoneLongActions
import com.purecomic.core.domain.model.defaultTapZoneSingleActions
import com.purecomic.core.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.pureComicPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "purecomic_preferences",
)

class UserPreferencesDataStore(
    context: Context,
) : PreferencesRepository {
    private val dataStore = context.applicationContext.pureComicPreferencesDataStore

    override val preferences: Flow<UserPreferences> = dataStore.data.map(::readPreferences)

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        dataStore.edit { mutablePrefs ->
            val current = readPreferences(mutablePrefs)
            val updated = transform(current)
            mutablePrefs[Keys.THEME_MODE] = updated.themeMode.name
            mutablePrefs[Keys.DEFAULT_READER_MODE] = updated.defaultReaderMode.name
            mutablePrefs[Keys.READER_BACKGROUND] = updated.readerBackground.name
            mutablePrefs[Keys.DISCOVER_PAGINATION_MODE] = updated.discoverPaginationMode.name
            val lastDiscoverId = updated.lastDiscoverSourceId
            if (lastDiscoverId.isNullOrBlank()) {
                mutablePrefs.remove(Keys.LAST_DISCOVER_SOURCE_ID)
            } else {
                mutablePrefs[Keys.LAST_DISCOVER_SOURCE_ID] = lastDiscoverId
            }
            mutablePrefs[Keys.GRID_COLUMNS_PORTRAIT] = sanitizeGridColumns(updated.gridColumnsPortrait)
            mutablePrefs[Keys.GRID_COLUMNS_LANDSCAPE] = sanitizeGridColumns(updated.gridColumnsLandscape)
            mutablePrefs[Keys.WEBTOON_LANDSCAPE_WIDTH_PERCENT] = sanitizeWebtoonLandscapePercent(updated.webtoonLandscapeWidthPercent)
            mutablePrefs[Keys.WEBTOON_PORTRAIT_WIDTH_PERCENT] = sanitizeWebtoonPortraitPercent(updated.webtoonPortraitWidthPercent)
            mutablePrefs[Keys.WARM_EYE_CARE] = updated.warmEyeCareEnabled
            mutablePrefs[Keys.WARM_EYE_CARE_STRENGTH] = updated.warmEyeCareStrength.coerceIn(0f, 1f)
            mutablePrefs[Keys.READER_BRIGHTNESS] = if (updated.readerBrightness < 0f) -1f else updated.readerBrightness.coerceIn(0.02f, 1f)
            mutablePrefs[Keys.KEEP_SCREEN_ON] = updated.keepScreenOn
            mutablePrefs[Keys.READER_ORIENTATION] = updated.readerOrientation.name
            mutablePrefs[Keys.VOLUME_KEY_PAGING] = updated.volumeKeyPagingEnabled
            mutablePrefs[Keys.SHOW_STATUS_CAPSULE] = updated.showStatusCapsule
            mutablePrefs[Keys.AUTO_READ_SPEED] = updated.autoReadSpeed.coerceIn(1, 10)
            mutablePrefs[Keys.AUTO_READ_CONTINUE] = updated.autoReadContinueChapter
            mutablePrefs[Keys.TAP_ZONE_PRESET] = updated.tapZonePreset.name
            mutablePrefs[Keys.TAP_ZONE_SINGLE] = encodeActions(updated.tapZoneSingleActions, defaultTapZoneSingleActions(updated.tapZonePreset))
            mutablePrefs[Keys.TAP_ZONE_LONG] = encodeActions(updated.tapZoneLongActions, defaultTapZoneLongActions())
            mutablePrefs[Keys.INCOGNITO_MODE] = updated.incognitoMode
            mutablePrefs[Keys.WIFI_ONLY_DOWNLOAD] = updated.wifiOnlyDownload
            mutablePrefs[Keys.DOWNLOAD_CONCURRENCY] = updated.downloadConcurrency.coerceIn(1, 4)
            mutablePrefs[Keys.PRIVACY_SCREEN] = updated.privacyScreenEnabled
            mutablePrefs[Keys.APP_LOCK] = updated.appLockEnabled
            mutablePrefs[Keys.SEARCH_CONCURRENCY] = updated.searchConcurrency.coerceIn(1, 8)
            mutablePrefs[Keys.CF_ACCEL_GLOBAL] = updated.cfAccelGlobalEnabled
            mutablePrefs[Keys.DOH_FALLBACK] = updated.dohFallbackEnabled
            mutablePrefs[Keys.SEARCH_HISTORY] = json.encodeToString(updated.searchHistory.take(MAX_SEARCH_HISTORY))
            mutablePrefs[Keys.REVERSED_CHAPTER_WORK_IDS] = updated.reversedChapterWorkIds
            mutablePrefs[Keys.WEBDAV_URL] = updated.webDavUrl
            mutablePrefs[Keys.WEBDAV_USERNAME] = updated.webDavUsername
            mutablePrefs[Keys.WEBDAV_PASSWORD] = updated.webDavPassword
        }
    }

    private fun readPreferences(prefs: Preferences): UserPreferences {
        val preset = prefs[Keys.TAP_ZONE_PRESET].toEnumOrDefault(TapZonePreset.LEFT_CENTER_RIGHT)
        return UserPreferences(
            themeMode = prefs[Keys.THEME_MODE].toEnumOrDefault(AppThemeMode.SYSTEM),
            defaultReaderMode = prefs[Keys.DEFAULT_READER_MODE].toEnumOrDefault(ReaderMode.WEBTOON),
            readerBackground = prefs[Keys.READER_BACKGROUND].toEnumOrDefault(ReaderBackground.WHITE),
            discoverPaginationMode = prefs[Keys.DISCOVER_PAGINATION_MODE].toEnumOrDefault(DiscoverPaginationMode.INFINITE_SCROLL),
            lastDiscoverSourceId = prefs[Keys.LAST_DISCOVER_SOURCE_ID]?.takeIf { it.isNotBlank() },
            gridColumnsPortrait = sanitizeGridColumns(prefs[Keys.GRID_COLUMNS_PORTRAIT] ?: 0),
            gridColumnsLandscape = sanitizeGridColumns(prefs[Keys.GRID_COLUMNS_LANDSCAPE] ?: 0),
            webtoonLandscapeWidthPercent = sanitizeWebtoonLandscapePercent(prefs[Keys.WEBTOON_LANDSCAPE_WIDTH_PERCENT] ?: 0),
            webtoonPortraitWidthPercent = sanitizeWebtoonPortraitPercent(prefs[Keys.WEBTOON_PORTRAIT_WIDTH_PERCENT] ?: 100),
            warmEyeCareEnabled = prefs[Keys.WARM_EYE_CARE] ?: false,
            warmEyeCareStrength = (prefs[Keys.WARM_EYE_CARE_STRENGTH] ?: 0.25f).coerceIn(0f, 1f),
            readerBrightness = prefs[Keys.READER_BRIGHTNESS] ?: -1f,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            readerOrientation = prefs[Keys.READER_ORIENTATION].toEnumOrDefault(ReaderOrientation.SYSTEM),
            volumeKeyPagingEnabled = prefs[Keys.VOLUME_KEY_PAGING] ?: false,
            showStatusCapsule = prefs[Keys.SHOW_STATUS_CAPSULE] ?: true,
            autoReadSpeed = (prefs[Keys.AUTO_READ_SPEED] ?: 5).coerceIn(1, 10),
            autoReadContinueChapter = prefs[Keys.AUTO_READ_CONTINUE] ?: true,
            tapZonePreset = preset,
            tapZoneSingleActions = decodeActions(prefs[Keys.TAP_ZONE_SINGLE], defaultTapZoneSingleActions(preset)),
            tapZoneLongActions = decodeActions(prefs[Keys.TAP_ZONE_LONG], defaultTapZoneLongActions()),
            incognitoMode = prefs[Keys.INCOGNITO_MODE] ?: false,
            wifiOnlyDownload = prefs[Keys.WIFI_ONLY_DOWNLOAD] ?: true,
            downloadConcurrency = (prefs[Keys.DOWNLOAD_CONCURRENCY] ?: 2).coerceIn(1, 4),
            privacyScreenEnabled = prefs[Keys.PRIVACY_SCREEN] ?: false,
            appLockEnabled = prefs[Keys.APP_LOCK] ?: false,
            searchConcurrency = (prefs[Keys.SEARCH_CONCURRENCY] ?: 4).coerceIn(1, 8),
            cfAccelGlobalEnabled = prefs[Keys.CF_ACCEL_GLOBAL] ?: true,
            dohFallbackEnabled = prefs[Keys.DOH_FALLBACK] ?: true,
            searchHistory = prefs[Keys.SEARCH_HISTORY]
                ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
                .orEmpty(),
            reversedChapterWorkIds = prefs[Keys.REVERSED_CHAPTER_WORK_IDS].orEmpty(),
            webDavUrl = prefs[Keys.WEBDAV_URL].orEmpty(),
            webDavUsername = prefs[Keys.WEBDAV_USERNAME].orEmpty(),
            webDavPassword = prefs[Keys.WEBDAV_PASSWORD].orEmpty(),
        )
    }

    private fun encodeActions(actions: List<TapZoneAction>, fallback: List<TapZoneAction>): String =
        (if (actions.size == TAP_ZONE_CELL_COUNT) actions else fallback).joinToString(",") { it.name }

    private fun decodeActions(raw: String?, fallback: List<TapZoneAction>): List<TapZoneAction> {
        if (raw.isNullOrBlank()) return fallback
        val parsed = raw.split(',').map { token ->
            TapZoneAction.entries.firstOrNull { it.name == token.trim() }
        }
        return if (parsed.size == TAP_ZONE_CELL_COUNT && parsed.all { it != null }) {
            parsed.filterNotNull()
        } else {
            fallback
        }
    }

    private fun sanitizeGridColumns(value: Int): Int = if (value <= 0) 0 else value.coerceIn(2, 8)

    private fun sanitizeWebtoonLandscapePercent(value: Int): Int = if (value <= 0) 0 else value.coerceIn(40, 100)

    private fun sanitizeWebtoonPortraitPercent(value: Int): Int = value.coerceIn(50, 100)

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T =
        this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_READER_MODE = stringPreferencesKey("default_reader_mode")
        val READER_BACKGROUND = stringPreferencesKey("reader_background")
        val DISCOVER_PAGINATION_MODE = stringPreferencesKey("discover_pagination_mode")
        val LAST_DISCOVER_SOURCE_ID = stringPreferencesKey("last_discover_source_id")
        val GRID_COLUMNS_PORTRAIT = intPreferencesKey("grid_columns_portrait")
        val GRID_COLUMNS_LANDSCAPE = intPreferencesKey("grid_columns_landscape")
        val WEBTOON_LANDSCAPE_WIDTH_PERCENT = intPreferencesKey("webtoon_landscape_width_percent")
        val WEBTOON_PORTRAIT_WIDTH_PERCENT = intPreferencesKey("webtoon_portrait_width_percent")
        val WARM_EYE_CARE = booleanPreferencesKey("warm_eye_care_enabled")
        val WARM_EYE_CARE_STRENGTH = floatPreferencesKey("warm_eye_care_strength")
        val READER_BRIGHTNESS = floatPreferencesKey("reader_brightness")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val READER_ORIENTATION = stringPreferencesKey("reader_orientation")
        val VOLUME_KEY_PAGING = booleanPreferencesKey("volume_key_paging_enabled")
        val SHOW_STATUS_CAPSULE = booleanPreferencesKey("show_status_capsule")
        val AUTO_READ_SPEED = intPreferencesKey("auto_read_speed")
        val AUTO_READ_CONTINUE = booleanPreferencesKey("auto_read_continue_chapter")
        val TAP_ZONE_PRESET = stringPreferencesKey("tap_zone_preset")
        val TAP_ZONE_SINGLE = stringPreferencesKey("tap_zone_single_actions")
        val TAP_ZONE_LONG = stringPreferencesKey("tap_zone_long_actions")
        val INCOGNITO_MODE = booleanPreferencesKey("incognito_mode")
        val WIFI_ONLY_DOWNLOAD = booleanPreferencesKey("wifi_only_download")
        val DOWNLOAD_CONCURRENCY = intPreferencesKey("download_concurrency")
        val PRIVACY_SCREEN = booleanPreferencesKey("privacy_screen_enabled")
        val APP_LOCK = booleanPreferencesKey("app_lock_enabled")
        val SEARCH_CONCURRENCY = intPreferencesKey("search_concurrency")
        val CF_ACCEL_GLOBAL = booleanPreferencesKey("cf_accel_global_enabled")
        val DOH_FALLBACK = booleanPreferencesKey("doh_fallback_enabled")
        val SEARCH_HISTORY = stringPreferencesKey("search_history_json")
        val REVERSED_CHAPTER_WORK_IDS = stringSetPreferencesKey("reversed_chapter_work_ids")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USERNAME = stringPreferencesKey("webdav_username")
        val WEBDAV_PASSWORD = stringPreferencesKey("webdav_password")
    }

    private companion object {
        const val TAP_ZONE_CELL_COUNT = 9
        const val MAX_SEARCH_HISTORY = 20
        val json = Json { ignoreUnknownKeys = true }
    }
}
