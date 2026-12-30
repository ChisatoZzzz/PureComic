package com.purecomic.feature.reader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Self-contained Scheme A color tokens for `:feature:reader` (avoids reverse dependency on `:app`).
 */
object ReaderPalette {
    val BrandLight = Color(0xFFE59800)
    val BrandDark = Color(0xFFFFBE3D)
    val BrandTextLight = Color(0xFFB56D00)
    val BrandTextDark = Color(0xFFFFBE3D)
    val BrandSoftLight = Color(0x24FFB020)
    val BrandSoftDark = Color(0x30FFBE3D)

    val HudSurface = Color(0xE616161A)
    val HudBorder = Color(0xFF2C2C2E)
    val CapsuleBg = Color(0xCC16161A)
    val CapsuleBorder = Color(0x33FFFFFF)

    val HudTextPrimary = Color(0xFFF2F2F2)
    val HudTextSecondary = Color(0xFF9A9A9F)
    val HudTextTertiary = Color(0xFF636366)

    val Danger = Color(0xFFE5484D)
    val DangerSoft = Color(0x2EE5484D)
}

@Immutable
data class ReaderSheetTokens(
    val isDark: Boolean,
    val brand: Color,
    val onBrand: Color,
    val brandText: Color,
    val brandSoft: Color,
    val sheetBg: Color,
    val cardBg: Color,
    val cardDimBg: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
)

@Composable
fun rememberReaderSheetTokens(): ReaderSheetTokens {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) {
        ReaderSheetTokens(
            isDark = true,
            brand = ReaderPalette.BrandDark,
            onBrand = Color(0xFF1A1200),
            brandText = ReaderPalette.BrandTextDark,
            brandSoft = ReaderPalette.BrandSoftDark,
            sheetBg = Color(0xFF16161A),
            cardBg = Color(0xFF1C1C1E),
            cardDimBg = Color(0xFF131315),
            cardBorder = Color(0xFF2C2C2E),
            textPrimary = ReaderPalette.HudTextPrimary,
            textSecondary = ReaderPalette.HudTextSecondary,
            textTertiary = ReaderPalette.HudTextTertiary,
        )
    } else {
        ReaderSheetTokens(
            isDark = false,
            brand = ReaderPalette.BrandLight,
            onBrand = Color.White,
            brandText = ReaderPalette.BrandTextLight,
            brandSoft = ReaderPalette.BrandSoftLight,
            sheetBg = Color(0xFFF6F5F2),
            cardBg = Color.White,
            cardDimBg = Color(0xFFEFECE6),
            cardBorder = Color(0xFFECEAE5),
            textPrimary = Color(0xFF1A1A1A),
            textSecondary = Color(0xFF6E6A63),
            textTertiary = Color(0xFFA8A39A),
        )
    }
}
