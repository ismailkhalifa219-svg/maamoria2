package com.ismail.maamoria2.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AppOuterBg = Color(0xFF0A1115)
val AppBg = Color(0xFF0D171C)
val AppSurface = Color(0xFF19202E)
val AppSurface2 = Color(0xFF222938)
val AppSurfaceDark = Color(0xFF111B21)
val AppText = Color(0xFFD5DCE8)
val AppSubtle = Color(0xFF8C97AB)
val AppBorder = Color(0xFF2B3447)

val TabColorDaily = Color(0xFF3D8B74)
val TabColorShifts = Color(0xFF72639C)
val TabColorDocs = Color(0xFF4B739C)
val TabColorPenalties = Color(0xFF9C5664)
val TabColorSettings = Color(0xFF7D8A99)

val WarnColor = Color(0xFF9A7B47)
val BtnPdfColor = Color(0xFFA86472)
val BtnWaColor = Color(0xFF43947C)
val BtnShiftColor = Color(0xFF6281A8)
val BtnExcelColor = Color(0xFF9194C4)

fun getTabAccentColor(tab: String): Color = when (tab) {
    "daily" -> TabColorDaily
    "shifts" -> TabColorShifts
    "docs" -> TabColorDocs
    "penalties" -> TabColorPenalties
    "settings" -> TabColorSettings
    else -> TabColorDaily
}

@Composable
fun MaamoriaTheme(activeTab: String = "daily", content: @Composable () -> Unit) {
    val accent = getTabAccentColor(activeTab)
    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = AppOuterBg,
        background = AppBg,
        surface = AppSurface,
        onBackground = AppText,
        onSurface = AppText,
        outline = AppBorder
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
