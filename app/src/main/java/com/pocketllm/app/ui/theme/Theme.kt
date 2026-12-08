package com.pocketllm.app.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val PocketDarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Ink950,
    primaryContainer = AccentMuted,
    onPrimaryContainer = Mist200,
    secondary = Mist400,
    onSecondary = Ink950,
    secondaryContainer = Ink800,
    onSecondaryContainer = Mist200,
    background = Ink950,
    onBackground = Mist200,
    surface = Ink900,
    onSurface = Mist200,
    surfaceVariant = Ink800,
    onSurfaceVariant = Mist400,
    surfaceContainer = Ink850,
    surfaceContainerHigh = Ink800,
    outline = Ink500,
    outlineVariant = Ink700,
    error = Danger,
    onError = Ink950
)

@Composable
fun PocketLLMTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = PocketDarkColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
            @Suppress("DEPRECATION")
            window.statusBarColor = colorScheme.background.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = colorScheme.background.toArgb()
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PocketTypography,
        shapes = PocketShapes,
        content = content
    )
}
