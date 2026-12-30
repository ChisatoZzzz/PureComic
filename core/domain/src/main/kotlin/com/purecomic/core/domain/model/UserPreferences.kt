package com.purecomic.core.domain.model

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ReaderBackground {
    WHITE,
    SEPIA,
    DARK,
    AMOLED,
}

enum class DiscoverPaginationMode {
    INFINITE_SCROLL,
    PAGED,
}

enum class ReaderOrientation {
    SYSTEM,
    PORTRAIT,
    LANDSCAPE,
}

enum class TapZoneAction {
    PREV_PAGE,
    NEXT_PAGE,
    TOGGLE_MENU,
    PREV_CHAPTER,
    NEXT_CHAPTER,
    TOGGLE_AUTO_READ,
    TOGGLE_DIRECTION,
    NONE,
}

enum class TapZonePreset {
    LEFT_CENTER_RIGHT,
    TOP_CENTER_BOTTOM,
    MANGA_RTL,
}

fun defaultTapZoneSingleActions(preset: TapZonePreset): List<TapZoneAction> = when (preset) {
    TapZonePreset.LEFT_CENTER_RIGHT -> listOf(
        TapZoneAction.PREV_PAGE, TapZoneAction.PREV_PAGE, TapZoneAction.NEXT_PAGE,
        TapZoneAction.PREV_PAGE, TapZoneAction.TOGGLE_MENU, TapZoneAction.NEXT_PAGE,
        TapZoneAction.PREV_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE,
    )
    TapZonePreset.TOP_CENTER_BOTTOM -> listOf(
        TapZoneAction.PREV_PAGE, TapZoneAction.PREV_PAGE, TapZoneAction.PREV_PAGE,
        TapZoneAction.PREV_PAGE, TapZoneAction.TOGGLE_MENU, TapZoneAction.NEXT_PAGE,
        TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE,
    )
    TapZonePreset.MANGA_RTL -> listOf(
        TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.PREV_PAGE,
        TapZoneAction.NEXT_PAGE, TapZoneAction.TOGGLE_MENU, TapZoneAction.PREV_PAGE,
        TapZoneAction.NEXT_PAGE, TapZoneAction.PREV_PAGE, TapZoneAction.PREV_PAGE,
    )
}

fun defaultTapZoneLongActions(): List<TapZoneAction> = listOf(
    TapZoneAction.PREV_CHAPTER, TapZoneAction.TOGGLE_AUTO_READ, TapZoneAction.NEXT_CHAPTER,
    TapZoneAction.PREV_CHAPTER, TapZoneAction.TOGGLE_DIRECTION, TapZoneAction.NEXT_CHAPTER,
    TapZoneAction.NONE, TapZoneAction.TOGGLE_MENU, TapZoneAction.NONE,
)

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val defaultReaderMode: ReaderMode = ReaderMode.WEBTOON,
    val readerBackground: ReaderBackground = ReaderBackground.WHITE,
    val discoverPaginationMode: DiscoverPaginationMode = DiscoverPaginationMode.INFINITE_SCROLL,
    val lastDiscoverSourceId: String? = null,
    val gridColumnsPortrait: Int = 0,
    val gridColumnsLandscape: Int = 0,
    val webtoonLandscapeWidthPercent: Int = 0,
    val webtoonPortraitWidthPercent: Int = 100,
    val warmEyeCareEnabled: Boolean = false,
    val warmEyeCareStrength: Float = 0.25f,
    val readerBrightness: Float = -1f,
    val keepScreenOn: Boolean = true,
    val readerOrientation: ReaderOrientation = ReaderOrientation.SYSTEM,
    val volumeKeyPagingEnabled: Boolean = false,
    val showStatusCapsule: Boolean = true,
    val autoReadSpeed: Int = 5,
    val autoReadContinueChapter: Boolean = true,
    val tapZonePreset: TapZonePreset = TapZonePreset.LEFT_CENTER_RIGHT,
    val tapZoneSingleActions: List<TapZoneAction> = defaultTapZoneSingleActions(TapZonePreset.LEFT_CENTER_RIGHT),
    val tapZoneLongActions: List<TapZoneAction> = defaultTapZoneLongActions(),
    val incognitoMode: Boolean = false,
    val wifiOnlyDownload: Boolean = true,
    val downloadConcurrency: Int = 2,
    val privacyScreenEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val searchConcurrency: Int = 4,
    val cfAccelGlobalEnabled: Boolean = true,
    val dohFallbackEnabled: Boolean = true,
    val searchHistory: List<String> = emptyList(),
    val reversedChapterWorkIds: Set<String> = emptySet(),
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
)
