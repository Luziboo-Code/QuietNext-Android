package com.quietnext.android.core

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietnext.android.data.AppSettings

data class QuietColors(
    val primary: Color,
    val primarySoft: Color,
    val page: Color,
    val sidebarTop: Color,
    val sidebarBottom: Color,
    val card: Color,
    val hover: Color,
    val divider: Color,
    val text: Color,
    val secondaryText: Color,
    val tertiaryText: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val pinned: Color,
    val codeBg: Color,
    val codeBorder: Color,
    val quoteBar: Color,
    val tableHeader: Color,
    val mark: Color,
    val onMark: Color,
    val folderPalette: List<Color>,
    val textPalette: List<Color>,
    val highlightPalette: List<Color>,
)

private val LightColors = QuietColors(
    primary = Color(0xFF1456F0),
    primarySoft = Color(0xFFE3EDFD),
    page = Color(0xFFFFFFFF),
    sidebarTop = Color(0xFFE8F1FC),
    sidebarBottom = Color(0xFFEDF8E7),
    card = Color(0xFFFFFFFF),
    hover = Color(0x141F2329),
    divider = Color(0xFFEAEBEB),
    text = Color(0xFF1F2329),
    secondaryText = Color(0xFF646A73),
    tertiaryText = Color(0xFF8F959E),
    success = Color(0xFF34C724),
    warning = Color(0xFFFF811A),
    danger = Color(0xFFE22E28),
    pinned = Color(0xFF10A893),
    codeBg = Color(0xFFFBFBFB),
    codeBorder = Color(0xFFEAEBEB),
    quoteBar = Color(0xFFBBBBBF),
    tableHeader = Color(0xFFF2F3F5),
    mark = Color(0xFFFFF1B5),
    onMark = Color(0xFF1F2329),
    folderPalette = listOf(
        Color(0xFF336DF4), Color(0xFF2DBEAB), Color(0xFF35BD4B), Color(0xFFFFC60A),
        Color(0xFFFF811A), Color(0xFFD14345), Color(0xFF5B65F5), Color(0xFFE255A0),
    ),
    textPalette = listOf(
        Color(0xFF1F2329), Color(0xFF646A73), Color(0xFFD14345), Color(0xFFED6D0C),
        Color(0xFFC09A00), Color(0xFF2E9B47), Color(0xFF1456F0), Color(0xFF7B45D6),
    ),
    highlightPalette = listOf(
        Color(0xFFFFF1B5), Color(0xFFFDE2C8), Color(0xFFFBD5D3), Color(0xFFD7ECD6),
        Color(0xFFD5E7FD), Color(0xFFE4D9FA), Color(0xFFD8F2EE),
    ),
)

private val DarkColors = QuietColors(
    primary = Color(0xFF5083FB),
    primarySoft = Color(0xFF22355E),
    page = Color(0xFF1C1C1C),
    sidebarTop = Color(0xFF20252F),
    sidebarBottom = Color(0xFF222A25),
    card = Color(0xFF262628),
    hover = Color(0x1FFFFFFF),
    divider = Color(0xFF353538),
    text = Color(0xFFE8E8EA),
    secondaryText = Color(0xFFA5A7AC),
    tertiaryText = Color(0xFF80838A),
    success = Color(0xFF4CD964),
    warning = Color(0xFFFF9D4C),
    danger = Color(0xFFFF7570),
    pinned = Color(0xFF35C8B4),
    codeBg = Color(0xFF242426),
    codeBorder = Color(0xFF3A3A3D),
    quoteBar = Color(0xFF66686E),
    tableHeader = Color(0xFF2E2E31),
    mark = Color(0xFFFFE27A),
    onMark = Color(0xFF1F2329),
    folderPalette = listOf(
        Color(0xFF5083FB), Color(0xFF35C8B4), Color(0xFF4CD964), Color(0xFFFFD24D),
        Color(0xFFFF9D4C), Color(0xFFFF7570), Color(0xFF7A84FF), Color(0xFFF06CAE),
    ),
    textPalette = listOf(
        Color(0xFFE8E8EA), Color(0xFFA5A7AC), Color(0xFFFF7570), Color(0xFFFF9D4C),
        Color(0xFFE7C84D), Color(0xFF4CD964), Color(0xFF5083FB), Color(0xFFB58AF0),
    ),
    highlightPalette = listOf(
        Color(0xFFFFE27A), Color(0xFFFFC999), Color(0xFFFFB1AD), Color(0xFFA8DAAD),
        Color(0xFF9EC5FB), Color(0xFFC7B2F4), Color(0xFF9FE2D8),
    ),
)

val LocalQuietColors = staticCompositionLocalOf { LightColors }
val LocalLanguage = staticCompositionLocalOf { "zh-CN" }
val LocalDocumentFontSize = staticCompositionLocalOf { 16f }

@Composable
fun useQuietColors(): QuietColors = LocalQuietColors.current

@Composable
fun qt(zh: String, en: String): String = if (LocalLanguage.current.startsWith("en")) en else zh

fun pickLanguage(language: String): Boolean = language.startsWith("en")

private fun parseSettingColor(value: String): Color? {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return null
    return runCatching { Color(AndroidColor.parseColor(trimmed)) }.getOrNull()
}

@Composable
fun QuietNextTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val baseQuiet = if (dark) DarkColors else LightColors
    var quiet = baseQuiet
    if (!settings.iconColored) {
        quiet = quiet.copy(
            folderPalette = List(quiet.folderPalette.size) { quiet.secondaryText },
        )
    }
    val customSidebar = parseSettingColor(settings.sidebarColor)
    if (customSidebar != null) {
        val surface = if (dark) lerp(quiet.page, customSidebar, 0.22f) else customSidebar
        quiet = quiet.copy(sidebarTop = surface, sidebarBottom = surface)
    }
    quiet = when (settings.documentTheme) {
        "craft" -> if (dark) quiet else quiet.copy(
            page = Color(0xFFFCFCFA),
            tableHeader = Color(0xFFF4F4F0),
        )
        "notion" -> if (dark) quiet else quiet.copy(
            page = Color(0xFFFFFFFF),
            tableHeader = Color(0xFFF7F7F5),
            quoteBar = Color(0xFF37352F),
        )
        "obsidian" -> quiet.copy(
            page = if (dark) Color(0xFF1E1E1E) else Color(0xFFFAF9F4),
            tableHeader = if (dark) Color(0xFF2A2A2A) else Color(0xFFF0EEE7),
            text = if (dark) Color(0xFFDADADA) else Color(0xFF2E2E2E),
        )
        else -> quiet
    }
    val material = if (dark) {
        darkColorScheme(
            primary = quiet.primary,
            onPrimary = Color.White,
            primaryContainer = quiet.primarySoft,
            onPrimaryContainer = quiet.text,
            secondary = Color(0xFF2DBEAB),
            onSecondary = Color.White,
            tertiary = Color(0xFF5B65F5),
            background = quiet.page,
            onBackground = quiet.text,
            surface = quiet.page,
            onSurface = quiet.text,
            surfaceVariant = quiet.codeBg,
            onSurfaceVariant = quiet.secondaryText,
            outline = quiet.divider,
            outlineVariant = quiet.divider,
            error = quiet.danger,
            onError = Color.White,
            surfaceContainer = quiet.card,
            surfaceContainerLow = quiet.page,
            surfaceContainerHigh = quiet.tableHeader,
            surfaceContainerHighest = quiet.tableHeader,
        )
    } else {
        lightColorScheme(
            primary = quiet.primary,
            onPrimary = Color.White,
            primaryContainer = quiet.primarySoft,
            onPrimaryContainer = quiet.text,
            secondary = Color(0xFF2DBEAB),
            onSecondary = Color.White,
            tertiary = Color(0xFF5B65F5),
            background = quiet.page,
            onBackground = quiet.text,
            surface = quiet.page,
            onSurface = quiet.text,
            surfaceVariant = quiet.codeBg,
            onSurfaceVariant = quiet.secondaryText,
            outline = quiet.divider,
            outlineVariant = quiet.divider,
            error = quiet.danger,
            onError = Color.White,
            surfaceContainer = quiet.card,
            surfaceContainerLow = quiet.page,
            surfaceContainerHigh = quiet.tableHeader,
            surfaceContainerHighest = quiet.tableHeader,
        )
    }
    val scale = settings.documentFontSize.coerceIn(14, 24)
    val typography = Typography(
        displaySmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            fontSize = (scale * 2.1f).sp,
            lineHeight = (scale * 2.5f).sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            fontSize = (scale * 1.65f).sp,
            lineHeight = (scale * 2.1f).sp,
        ),
        headlineSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            fontSize = (scale * 1.4f).sp,
            lineHeight = (scale * 1.8f).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = (scale * 1.22f).sp,
            lineHeight = (scale * 1.6f).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = (scale * 1.02f).sp,
            lineHeight = (scale * 1.4f).sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = scale.sp,
            lineHeight = (scale * 1.62f).sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (scale * 0.93f).sp,
            lineHeight = (scale * 1.5f).sp,
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (scale * 0.82f).sp,
            lineHeight = (scale * 1.35f).sp,
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        ),
    )
    CompositionLocalProvider(
        LocalQuietColors provides quiet,
        LocalLanguage provides settings.language,
        LocalDocumentFontSize provides scale.toFloat(),
    ) {
        MaterialTheme(
            colorScheme = material,
            typography = typography,
            content = content,
        )
    }
}
