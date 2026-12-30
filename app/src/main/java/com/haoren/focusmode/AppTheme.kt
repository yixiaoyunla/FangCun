package com.haoren.focusmode

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.edit

enum class ThemePreset(
    val label: String,
    val lightAccent: Long,
    val darkAccent: Long,
    val lightCanvas: Long,
    val darkCanvas: Long,
    val lightWash: Long,
    val darkWash: Long,
    val lightTertiary: Long,
    val darkTertiary: Long,
) {
    PAPER(
        label = "经典",
        lightAccent = 0xFF0066D6,
        darkAccent = 0xFF409CFF,
        lightCanvas = 0xFFF2F2F7,
        darkCanvas = 0xFF000000,
        lightWash = 0xFFE5F0FF,
        darkWash = 0xFF112B48,
        lightTertiary = 0xFF5856D6,
        darkTertiary = 0xFFA5A4FF,
    ),
    MIST(
        label = "雾蓝",
        lightAccent = 0xFF41697B,
        darkAccent = 0xFFAED1DF,
        lightCanvas = 0xFFEEF4F5,
        darkCanvas = 0xFF11181A,
        lightWash = 0xFFD6E6EB,
        darkWash = 0xFF263B43,
        lightTertiary = 0xFF9A634F,
        darkTertiary = 0xFFE5AE98,
    ),
    SAGE(
        label = "苔绿",
        lightAccent = 0xFF506D55,
        darkAccent = 0xFFB5D1B8,
        lightCanvas = 0xFFF1F5EE,
        darkCanvas = 0xFF121812,
        lightWash = 0xFFDCE8DA,
        darkWash = 0xFF2B3D2E,
        lightTertiary = 0xFF92613F,
        darkTertiary = 0xFFE3B18B,
    ),
    CLAY(
        label = "陶土",
        lightAccent = 0xFF8A5745,
        darkAccent = 0xFFE4B3A0,
        lightCanvas = 0xFFF7F0EB,
        darkCanvas = 0xFF191412,
        lightWash = 0xFFECD8CE,
        darkWash = 0xFF442E27,
        lightTertiary = 0xFF536D78,
        darkTertiary = 0xFFB1D0DD,
    ),
    AMBER(
        label = "琥珀",
        lightAccent = 0xFF765B28,
        darkAccent = 0xFFE3C88D,
        lightCanvas = 0xFFF8F4E9,
        darkCanvas = 0xFF191712,
        lightWash = 0xFFEEDFBE,
        darkWash = 0xFF44391F,
        lightTertiary = 0xFF596B55,
        darkTertiary = 0xFFB8CCB3,
    ),
    ;

    val previewColors: List<Color>
        get() = listOf(Color(lightCanvas), Color(lightAccent), Color(darkCanvas))
}

fun loadThemePreset(context: Context): ThemePreset {
    val stored = context.getSharedPreferences(UI_PREFERENCES, Context.MODE_PRIVATE)
        .getString(THEME_KEY, null)
    return ThemePreset.entries.firstOrNull { it.name == stored } ?: ThemePreset.PAPER
}

fun saveThemePreset(context: Context, preset: ThemePreset) {
    context.getSharedPreferences(UI_PREFERENCES, Context.MODE_PRIVATE).edit {
        putString(THEME_KEY, preset.name)
    }
}

@Composable
fun FocusModeTheme(
    preset: ThemePreset,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = themeColorScheme(preset, isSystemInDarkTheme()),
        typography = AppTypography,
        content = content,
    )
}

private fun themeColorScheme(preset: ThemePreset, dark: Boolean): ColorScheme {
    val canvas = Color(if (dark) preset.darkCanvas else preset.lightCanvas)
    val accent = Color(if (dark) preset.darkAccent else preset.lightAccent)
    val wash = Color(if (dark) preset.darkWash else preset.lightWash)
    val tertiary = Color(if (dark) preset.darkTertiary else preset.lightTertiary)
    val ink = if (dark) Color(0xFFF0EDE7) else Color(0xFF242321)
    val muted = if (dark) Color(0xFFB2AEA6) else Color(0xFF716E67)
    val surface = if (preset == ThemePreset.PAPER) {
        if (dark) Color(0xFF1C1C1E) else Color.White
    } else if (dark) {
        lerp(canvas, Color.White, 0.06f)
    } else {
        lerp(canvas, Color.White, 0.72f)
    }
    val surfaceVariant = if (dark) {
        lerp(canvas, accent, 0.12f)
    } else {
        lerp(canvas, accent, 0.10f)
    }
    val outline = lerp(canvas, muted, if (dark) 0.42f else 0.32f)
    val onAccent = if (dark) canvas else Color.White
    val onPrimaryContainer = if (dark) Color(0xFFF7F3EB) else lerp(accent, Color(0xFF171614), 0.62f)
    val onTertiary = if (dark) canvas else Color.White
    val secondary = lerp(accent, muted, 0.32f)
    val error = if (dark) Color(0xFFFFB4AB) else Color(0xFF9F2F2D)
    val errorContainer = if (dark) Color(0xFF5E2927) else Color(0xFFFDEBEC)
    val onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF6F1F1D)

    return if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = wash,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = canvas,
            secondaryContainer = wash,
            onSecondaryContainer = onPrimaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = lerp(wash, tertiary, 0.16f),
            onTertiaryContainer = Color(0xFFF7F3EB),
            background = canvas,
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = muted,
            surfaceDim = canvas,
            surfaceBright = lerp(surface, Color.White, 0.04f),
            surfaceContainerLowest = surface,
            surfaceContainerLow = lerp(canvas, surface, 0.55f),
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = lerp(surfaceVariant, accent, 0.08f),
            outline = outline,
            outlineVariant = lerp(canvas, outline, 0.55f),
            error = error,
            onError = Color(0xFF690005),
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            inverseSurface = ink,
            inverseOnSurface = canvas,
            inversePrimary = Color(preset.lightAccent),
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = wash,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = wash,
            onSecondaryContainer = onPrimaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = lerp(wash, tertiary, 0.14f),
            onTertiaryContainer = lerp(tertiary, Color(0xFF171614), 0.72f),
            background = canvas,
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = muted,
            surfaceDim = lerp(canvas, muted, 0.08f),
            surfaceBright = surface,
            surfaceContainerLowest = surface,
            surfaceContainerLow = lerp(canvas, surface, 0.45f),
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = lerp(surfaceVariant, accent, 0.08f),
            outline = outline,
            outlineVariant = lerp(canvas, outline, 0.55f),
            error = error,
            onError = Color.White,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            inverseSurface = ink,
            inverseOnSurface = canvas,
            inversePrimary = Color(preset.darkAccent),
            scrim = Color.Black,
        )
    }
}

private val baseTypography = Typography()

private fun TextStyle.editorial(fontFamily: FontFamily = FontFamily.SansSerif) =
    copy(fontFamily = fontFamily, letterSpacing = 0.sp)

private val AppTypography = baseTypography.copy(
    displayLarge = baseTypography.displayLarge.editorial(),
    displayMedium = baseTypography.displayMedium.editorial(),
    displaySmall = baseTypography.displaySmall.editorial(),
    headlineLarge = baseTypography.headlineLarge.editorial(),
    headlineMedium = baseTypography.headlineMedium.editorial(),
    headlineSmall = baseTypography.headlineSmall.editorial(),
    titleLarge = baseTypography.titleLarge.editorial(),
    titleMedium = baseTypography.titleMedium.editorial(),
    titleSmall = baseTypography.titleSmall.editorial(),
    bodyLarge = baseTypography.bodyLarge.editorial(),
    bodyMedium = baseTypography.bodyMedium.editorial(),
    bodySmall = baseTypography.bodySmall.editorial(),
    labelLarge = baseTypography.labelLarge.editorial().copy(fontWeight = FontWeight.SemiBold),
    labelMedium = baseTypography.labelMedium.editorial(),
    labelSmall = baseTypography.labelSmall.editorial(),
)

private const val UI_PREFERENCES = "ui_preferences"
private const val THEME_KEY = "theme_preset"
