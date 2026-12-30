package com.purecomic.reader.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.purecomic.core.domain.model.AppThemeMode

@Immutable
data class PureComicExtendedColors(
    val cardBorder: Color,
    val brandText: Color,
    val brandSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val success: Color,
    val successSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val purple: Color,
    val purpleSoft: Color,
    val isDark: Boolean,
)

private val LightExtendedColors = PureComicExtendedColors(
    cardBorder = BorderLight,
    brandText = BrandTextLight,
    brandSoft = BrandSoftLight,
    textPrimary = TextPrimaryLight,
    textSecondary = TextSecondaryLight,
    textTertiary = TextTertiaryLight,
    success = SuccessLight,
    successSoft = SuccessSoftLight,
    info = InfoLight,
    infoSoft = InfoSoftLight,
    warning = WarningLight,
    warningSoft = WarningSoftLight,
    danger = DangerLight,
    dangerSoft = DangerSoftLight,
    purple = PurpleLight,
    purpleSoft = PurpleSoftLight,
    isDark = false,
)

private val DarkExtendedColors = PureComicExtendedColors(
    cardBorder = BorderDark,
    brandText = BrandTextDark,
    brandSoft = BrandSoftDark,
    textPrimary = TextPrimaryDark,
    textSecondary = TextSecondaryDark,
    textTertiary = TextTertiaryDark,
    success = SuccessDark,
    successSoft = SuccessSoftDark,
    info = InfoDark,
    infoSoft = InfoSoftDark,
    warning = WarningDark,
    warningSoft = WarningSoftDark,
    danger = DangerDark,
    dangerSoft = DangerSoftDark,
    purple = PurpleDark,
    purpleSoft = PurpleSoftDark,
    isDark = true,
)

private val LightColors = lightColorScheme(
    primary = BrandLight,
    onPrimary = OnBrandLight,
    primaryContainer = BrandContainerLight,
    onPrimaryContainer = OnBrandContainerLight,
    secondary = TextSecondaryLight,
    onSecondary = BgSurfaceLight,
    secondaryContainer = BgSurfaceVariantLight,
    onSecondaryContainer = TextPrimaryLight,
    background = BgPageLight,
    onBackground = TextPrimaryLight,
    surface = BgSurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = BgSurfaceVariantLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = BgSurfaceLight,
    surfaceContainerLow = BgSurfaceLowLight,
    surfaceContainer = BgSurfaceLight,
    surfaceContainerHigh = BgSurfaceVariantLight,
    surfaceContainerHighest = BgSurfaceHighLight,
    outline = TextTertiaryLight,
    outlineVariant = BorderLight,
    error = DangerLight,
    errorContainer = DangerSoftLight,
    onErrorContainer = DangerLight,
)

private val DarkColors = darkColorScheme(
    primary = BrandDark,
    onPrimary = OnBrandDark,
    primaryContainer = BrandContainerDark,
    onPrimaryContainer = OnBrandContainerDark,
    secondary = TextSecondaryDark,
    onSecondary = BgPageDark,
    secondaryContainer = BgSurfaceVariantDark,
    onSecondaryContainer = TextPrimaryDark,
    background = BgPageDark,
    onBackground = TextPrimaryDark,
    surface = BgSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = BgSurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = BgPageDark,
    surfaceContainerLow = BgSurfaceLowDark,
    surfaceContainer = BgSurfaceDark,
    surfaceContainerHigh = BgSurfaceVariantDark,
    surfaceContainerHighest = BgSurfaceHighDark,
    outline = TextTertiaryDark,
    outlineVariant = BorderDark,
    error = DangerDark,
    errorContainer = DangerSoftDark,
    onErrorContainer = DangerDark,
)

val LocalPureComicColors = staticCompositionLocalOf { LightExtendedColors }

val MaterialTheme.pureColors: PureComicExtendedColors
    @Composable get() = LocalPureComicColors.current

@Composable
fun PureComicTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalPureComicColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PureComicTypography,
            content = content,
        )
    }
}
