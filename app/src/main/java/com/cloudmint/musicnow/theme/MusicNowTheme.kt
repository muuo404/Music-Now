package com.cloudmint.musicnow.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.cloudmint.musicnow.R
import com.cloudmint.musicnow.data.AppPreferences

fun fontFamilyFor(choice: AppFontFamily): FontFamily = when (choice) {
    AppFontFamily.INTER -> FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_extrabold, FontWeight.Bold),
        Font(R.font.inter_extrabold, FontWeight.ExtraBold)
    )
    AppFontFamily.GOOGLE_SANS -> FontFamily(
        Font(R.font.googlesans_regular, FontWeight.Normal),
        Font(R.font.googlesans_medium, FontWeight.Medium),
        Font(R.font.googlesans_semibold, FontWeight.SemiBold),
        Font(R.font.googlesans_bold, FontWeight.Bold)
    )
    AppFontFamily.DM_SANS -> FontFamily(
        Font(R.font.dmsans_regular, FontWeight.Normal),
        Font(R.font.dmsans_medium, FontWeight.Medium),
        Font(R.font.dmsans_semibold, FontWeight.SemiBold),
        Font(R.font.dmsans_bold, FontWeight.Bold)
    )
    AppFontFamily.SYSTEM -> FontFamily.SansSerif
}

private object NoRippleIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun hashCode(): Int = -1
    override fun equals(other: Any?): Boolean = other === this
}

private fun buildTypography(ff: FontFamily) = Typography(
    displaySmall = TextStyle(fontFamily = ff, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = ff, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = ff, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = ff, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = ff, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = ff, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = ff, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = ff, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = ff, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = ff, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = ff, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = ff, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp)
)

@Composable
fun MusicNowTheme(
    prefs: AppPreferences,
    coverAccent: Color,
    nowPlayingOpen: Boolean,
    content: @Composable () -> Unit
) {
    val preset = ThemePresets.byId(prefs.themeId)
    val systemDark = isSystemInDarkTheme()
    val isLight = when (prefs.themeMode) {
        ThemeMode.LIGHT -> true
        ThemeMode.DARK -> false
        ThemeMode.SYSTEM -> !systemDark
    }

    val rawTheme = resolveYtmTheme(
        preset = preset,
        isLight = isLight,
        accentMode = prefs.accentMode,
        coverAccent = coverAccent,
        customAccent = Color(prefs.customAccentArgb.toInt())
    )

    val animSpec = tween<Color>(durationMillis = 650)
    val animAccent by animateColorAsState(rawTheme.accent, animSpec, label = "accent")
    val animBg by animateColorAsState(rawTheme.bg, animSpec, label = "bg")
    val animSurface by animateColorAsState(rawTheme.surface, animSpec, label = "surface")

    val resolved = rawTheme.copy(
        accent = animAccent,
        bg = animBg,
        surface = animSurface
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            // Now Playing always draws dark over the album art!
            val lightBars = isLight && !nowPlayingOpen
            controller.isAppearanceLightStatusBars = lightBars
            controller.isAppearanceLightNavigationBars = lightBars
        }
    }

    val materialColors = if (isLight) {
        lightColorScheme(
            primary = resolved.accent,
            onPrimary = resolved.onAccent,
            background = resolved.bg,
            onBackground = resolved.text,
            surface = resolved.surface,
            onSurface = resolved.text,
            surfaceVariant = resolved.menuFill,
            onSurfaceVariant = resolved.textDim
        )
    } else {
        darkColorScheme(
            primary = resolved.accent,
            onPrimary = resolved.onAccent,
            background = resolved.bg,
            onBackground = resolved.text,
            surface = resolved.surface,
            onSurface = resolved.text,
            surfaceVariant = resolved.menuFill,
            onSurfaceVariant = resolved.textDim
        )
    }

    CompositionLocalProvider(LocalYtmTheme provides resolved) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = buildTypography(fontFamilyFor(prefs.fontFamily))
        ) {
            CompositionLocalProvider(LocalIndication provides NoRippleIndication) {
                content()
            }
        }
    }
}
