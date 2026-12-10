package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

val LocalIsWhiteHub = compositionLocalOf { false }

fun Color.forHubText(isWhiteHub: Boolean): Color {
    if (!isWhiteHub) return this
    val lum = luminance()
    if (lum <= 0.34f) return this
    val darkenFactor = (0.42f + (lum - 0.34f) * 0.48f).coerceIn(0.42f, 0.68f)
    return lerp(this, CyberWhiteTextPrimary, darkenFactor)
}

fun Color.forHubContentOnFill(): Color =
    if (luminance() > 0.42f) SpaceObsidian else Color.White

@Composable
fun NeonSnakeTheme(
    primaryAccent: Color = NeonCyan,
    isWhiteHub: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (isWhiteHub) {
        lightColorScheme(
            primary = primaryAccent,
            onPrimary = primaryAccent.forHubContentOnFill(),
            secondary = PlasmaMagenta,
            onSecondary = Color.White,
            tertiary = ToxicLime,
            onTertiary = SpaceObsidian,
            background = CyberWhiteBase,
            onBackground = CyberWhiteTextPrimary,
            surface = CyberWhiteCardSoft,
            onSurface = CyberWhiteTextPrimary,
            surfaceVariant = CyberWhiteGlass,
            onSurfaceVariant = CyberWhiteTextSecondary,
            error = DangerCrimson,
            onError = Color.White,
            outline = CyberWhiteBorder,
        )
    } else {
        darkColorScheme(
            primary = primaryAccent,
            onPrimary = SpaceObsidian,
            secondary = PlasmaMagenta,
            onSecondary = TextPrimary,
            tertiary = ToxicLime,
            onTertiary = SpaceObsidian,
            background = SpaceObsidian,
            onBackground = TextPrimary,
            surface = ArenaDeepNavy,
            onSurface = TextPrimary,
            surfaceVariant = HudGlassSurface,
            onSurfaceVariant = TextSecondary,
            error = DangerCrimson,
            onError = TextPrimary,
            outline = HudBorderStroke,
        )
    }

    CompositionLocalProvider(LocalIsWhiteHub provides isWhiteHub) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NeonTypography,
            content = content,
        )
    }
}
