package com.pocketllm.app.ui.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.pocketllm.app.data.settings.ThemeMode

private val PocketDarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Ink950,
    primaryContainer = AccentMuted,
    onPrimaryContainer = Mist200,
    secondary = Mist400,
    onSecondary = Ink950,
    secondaryContainer = Ink800,
    onSecondaryContainer = Mist200,
    tertiary = Success,
    background = Ink950,
    onBackground = Mist200,
    surface = Ink900,
    onSurface = Mist200,
    surfaceVariant = Ink800,
    onSurfaceVariant = Mist400,
    surfaceContainerLowest = Ink950,
    surfaceContainerLow = Ink900,
    surfaceContainer = Ink850,
    surfaceContainerHigh = Ink800,
    surfaceContainerHighest = Ink700,
    outline = Ink500,
    outlineVariant = Ink700,
    error = Danger,
    onError = Ink950,
)

private val PocketBlackColors: ColorScheme = PocketDarkColors.copy(
    background = Ink1000,
    surface = Ink950,
    surfaceContainerLowest = Ink1000,
    surfaceContainerLow = Ink950,
    surfaceContainer = Ink900,
    surfaceContainerHigh = Ink850,
    surfaceContainerHighest = Ink800,
    surfaceVariant = Ink850,
)

@Composable
fun PocketLLMTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (themeMode == ThemeMode.BLACK) PocketBlackColors else PocketDarkColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PocketTypography,
        shapes = PocketShapes,
        content = content,
    )
}
