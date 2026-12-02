package com.cloudmint.musicnow.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("Follow system")
}

enum class AccentMode(val label: String) {
    COVER("Album art"),
    THEME("Theme colour"),
    CUSTOM("Custom")
}

enum class AppFontFamily(val label: String) {
    INTER("Inter"),
    GOOGLE_SANS("Google Sans Flex"),
    DM_SANS("DM Sans"),
    SYSTEM("System default")
}

enum class BgStyle {
    KAWARP,
    COVER_STATIC,
    ACCENT_GRADIENT,
    SOLID
}

enum class CoverShape {
    ROUNDED,
    RECORD
}

@Immutable
data class YtmThemePreset(
    val id: String,
    val name: String,
    val creator: String,
    val blurb: String,
    val previewAccent: Color,
    val darkBg: Color,
    val darkSurface: Color,
    val darkMenu: Color,
    val darkText: Color,
    val darkTextDim: Color,
    val lightBg: Color = Color(0xFFF6F4F8),
    val lightSurface: Color = Color(0xFFFFFFFF),
    val lightText: Color = Color(0xFF16141A),
    val lightTextDim: Color = Color(0xFF56525E),
    val pageBgStyle: BgStyle = BgStyle.KAWARP,
    val npBgStyle: BgStyle = BgStyle.KAWARP,
    val bgSaturation: Float = 1.6f,
    val bgSpeed: Float = 1.0f,
    val npDim: Float = 0.72f,
    val pageDim: Float = 0.45f,
    val coverShape: CoverShape = CoverShape.ROUNDED,
    val coverRadiusDp: Int = 14,
    val cardRadiusDp: Int = 10,
    val thumbRadiusDp: Int = 6,
    val searchRadiusDp: Int = 24,
    val barRadiusDp: Int = 18,
    val barAlpha: Float = 0.72f,
    val navSelectedFill: Color? = null,
    val chipSelectedFill: Color? = null,
    val chipSelectedText: Color? = null,
    val wordBounce: Boolean = false,
    val defaultFont: AppFontFamily = AppFontFamily.INTER
)

object ThemePresets {
    val YTM_RS = YtmThemePreset(
        id = "ytm-rs",
        name = "ytm-rs",
        creator = "ytm-rs",
        blurb = "Animated album-art backdrop, frosted floating bar, and left-aligned karaoke lyrics.",
        previewAccent = Color(0xFFFF3048),
        darkBg = Color(0xFF0C0A0E),
        darkSurface = Color(0xFF1A1620),
        darkMenu = Color(0xFF26222C),
        darkText = Color(0xFFF2F0F5),
        darkTextDim = Color(0xFFB2ACBA),
        pageBgStyle = BgStyle.KAWARP,
        npBgStyle = BgStyle.KAWARP,
        bgSaturation = 1.6f,
        bgSpeed = 1.0f,
        npDim = 0.78f,
        pageDim = 0.48f,
        coverRadiusDp = 14,
        cardRadiusDp = 10,
        thumbRadiusDp = 6,
        searchRadiusDp = 24,
        barRadiusDp = 18,
        barAlpha = 0.74f
    )

    val APPLE_MUSIC = YtmThemePreset(
        id = "apple-music",
        name = "Apple Music",
        creator = "tposejank",
        blurb = "Pure black surfaces, crisp corners, coral accent, and a vivid warped backdrop in Now Playing.",
        previewAccent = Color(0xFFFA586A),
        darkBg = Color(0xFF000000),
        darkSurface = Color(0xFF121214),
        darkMenu = Color(0xFF1E1E22),
        darkText = Color(0xFFFFFFFF),
        darkTextDim = Color(0xFFA8A8B2),
        pageBgStyle = BgStyle.SOLID,
        npBgStyle = BgStyle.KAWARP,
        bgSaturation = 2.0f,
        bgSpeed = 1.1f,
        npDim = 0.72f,
        pageDim = 0.25f,
        coverRadiusDp = 14,
        cardRadiusDp = 8,
        thumbRadiusDp = 6,
        searchRadiusDp = 10,
        barRadiusDp = 14,
        barAlpha = 0.90f
    )

    val MATERIAL_3 = YtmThemePreset(
        id = "material3",
        name = "Material 3",
        creator = "adidotzip",
        blurb = "Warm espresso dark palette, Google Sans Flex typography, pill navigation, and soft 20dp cards.",
        previewAccent = Color(0xFFFFB4A9),
        darkBg = Color(0xFF1A1110),
        darkSurface = Color(0xFF271D1C),
        darkMenu = Color(0xFF322826),
        darkText = Color(0xFFF1DEDC),
        darkTextDim = Color(0xFFD8C2BF),
        pageBgStyle = BgStyle.ACCENT_GRADIENT,
        npBgStyle = BgStyle.KAWARP,
        bgSaturation = 1.4f,
        bgSpeed = 0.85f,
        npDim = 0.70f,
        pageDim = 0.40f,
        coverRadiusDp = 20,
        cardRadiusDp = 20,
        thumbRadiusDp = 12,
        searchRadiusDp = 28,
        barRadiusDp = 24,
        barAlpha = 0.88f,
        navSelectedFill = Color(0xFF5D3F3C),
        chipSelectedFill = Color(0xFF4B5429),
        chipSelectedText = Color(0xFFE1E4B9),
        defaultFont = AppFontFamily.GOOGLE_SANS
    )

    val SPICY = YtmThemePreset(
        id = "spicy-for-ytm",
        name = "Spicy",
        creator = "olafix52",
        blurb = "Vivid fast-moving cover warp behind every page with springy bouncing karaoke words.",
        previewAccent = Color(0xFFFFFFFF),
        darkBg = Color(0xFF09080B),
        darkSurface = Color(0xFF18161C),
        darkMenu = Color(0xFF232029),
        darkText = Color(0xFFFFFFFF),
        darkTextDim = Color(0xFFC2BCCB),
        pageBgStyle = BgStyle.KAWARP,
        npBgStyle = BgStyle.KAWARP,
        bgSaturation = 2.4f,
        bgSpeed = 2.1f,
        npDim = 0.76f,
        pageDim = 0.60f,
        coverRadiusDp = 12,
        cardRadiusDp = 12,
        thumbRadiusDp = 10,
        searchRadiusDp = 24,
        barRadiusDp = 20,
        barAlpha = 0.56f,
        wordBounce = true
    )

    val SPINNING_RECORD = YtmThemePreset(
        id = "spinning-record",
        name = "Spinning Record",
        creator = "Xtremerspro",
        blurb = "Album art turns into a rotating vinyl record disc in Now Playing over soft blurred colors.",
        previewAccent = Color(0xFFE0B4FF),
        darkBg = Color(0xFF0B090E),
        darkSurface = Color(0xFF191520),
        darkMenu = Color(0xFF25202E),
        darkText = Color(0xFFF4F1F8),
        darkTextDim = Color(0xFFB4ACBF),
        pageBgStyle = BgStyle.KAWARP,
        npBgStyle = BgStyle.KAWARP,
        bgSaturation = 1.5f,
        bgSpeed = 0.9f,
        npDim = 0.74f,
        pageDim = 0.44f,
        coverShape = CoverShape.RECORD,
        coverRadiusDp = 200,
        cardRadiusDp = 12,
        thumbRadiusDp = 8,
        searchRadiusDp = 22,
        barRadiusDp = 20,
        barAlpha = 0.75f
    )

    val CLASSIC = YtmThemePreset(
        id = "classic",
        name = "Classic",
        creator = "ytm-rs",
        blurb = "Clean dark surfaces with YouTube Music red accents and subtle radial colour glow.",
        previewAccent = Color(0xFFFF3048),
        darkBg = Color(0xFF0C0A0E),
        darkSurface = Color(0xFF1A1620),
        darkMenu = Color(0xFF26222C),
        darkText = Color(0xFFF2F0F5),
        darkTextDim = Color(0xFFB2ACBA),
        pageBgStyle = BgStyle.ACCENT_GRADIENT,
        npBgStyle = BgStyle.ACCENT_GRADIENT,
        bgSaturation = 1.2f,
        bgSpeed = 0.7f,
        npDim = 0.65f,
        pageDim = 0.35f,
        coverRadiusDp = 12,
        cardRadiusDp = 8,
        thumbRadiusDp = 5,
        searchRadiusDp = 21,
        barRadiusDp = 18,
        barAlpha = 0.85f
    )

    val ALL = listOf(YTM_RS, APPLE_MUSIC, MATERIAL_3, SPICY, SPINNING_RECORD, CLASSIC)

    fun byId(id: String): YtmThemePreset = ALL.firstOrNull { it.id == id } ?: YTM_RS
}

@Immutable
data class ResolvedYtmTheme(
    val preset: YtmThemePreset,
    val isLight: Boolean,
    val accent: Color,
    val onAccent: Color,
    val bg: Color,
    val surface: Color,
    val menuFill: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    val glassWeak: Color,
    val glassMedium: Color,
    val glassStrong: Color,
    val barFill: Color,
    val navSelectedFill: Color,
    val chipSelectedFill: Color,
    val chipSelectedText: Color
) {
    val glass: Color get() = glassWeak
}

fun resolveYtmTheme(
    preset: YtmThemePreset,
    isLight: Boolean,
    accentMode: AccentMode,
    coverAccent: Color,
    customAccent: Color
): ResolvedYtmTheme {
    val rawAccent = when (accentMode) {
        AccentMode.COVER -> coverAccent
        AccentMode.THEME -> preset.previewAccent
        AccentMode.CUSTOM -> customAccent
    }
    val accent = if (isLight && rawAccent.luminance() > 0.65f) {
        Color(
            red = rawAccent.red * 0.55f,
            green = rawAccent.green * 0.55f,
            blue = rawAccent.blue * 0.55f,
            alpha = 1f
        )
    } else rawAccent

    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF101012) else Color.White
    val bg = if (isLight) preset.lightBg else preset.darkBg
    val surface = if (isLight) preset.lightSurface else preset.darkSurface
    val menu = if (isLight) Color.White else preset.darkMenu
    val text = if (isLight) preset.lightText else preset.darkText
    val textDim = if (isLight) preset.lightTextDim else preset.darkTextDim
    val textFaint = textDim.copy(alpha = 0.65f)

    val glassBase = if (isLight) Color.Black else Color.White
    val barFill = surface.copy(alpha = if (isLight) 0.92f else preset.barAlpha)

    return ResolvedYtmTheme(
        preset = preset,
        isLight = isLight,
        accent = accent,
        onAccent = onAccent,
        bg = bg,
        surface = surface,
        menuFill = menu,
        text = text,
        textDim = textDim,
        textFaint = textFaint,
        glassWeak = glassBase.copy(alpha = if (isLight) 0.05f else 0.07f),
        glassMedium = glassBase.copy(alpha = if (isLight) 0.09f else 0.12f),
        glassStrong = glassBase.copy(alpha = if (isLight) 0.15f else 0.20f),
        barFill = barFill,
        navSelectedFill = if (!isLight && preset.navSelectedFill != null) preset.navSelectedFill else accent.copy(alpha = 0.18f),
        chipSelectedFill = if (!isLight && preset.chipSelectedFill != null) preset.chipSelectedFill else text,
        chipSelectedText = if (!isLight && preset.chipSelectedText != null) preset.chipSelectedText else if (isLight) Color.White else Color(0xFF111114)
    )
}

val LocalYtmTheme = staticCompositionLocalOf {
    resolveYtmTheme(
        preset = ThemePresets.YTM_RS,
        isLight = false,
        accentMode = AccentMode.COVER,
        coverAccent = Color(0xFFFF3048),
        customAccent = Color(0xFFFF3048)
    )
}

val ytmColors: ResolvedYtmTheme
    @Composable
    get() = LocalYtmTheme.current

