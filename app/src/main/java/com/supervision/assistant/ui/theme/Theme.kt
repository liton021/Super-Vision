package com.supervision.assistant.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = MonochromePrimary,
    onPrimary = MonochromeOnPrimary,
    primaryContainer = MonochromePrimaryContainer,
    onPrimaryContainer = MonochromeOnPrimaryContainer,
    secondary = MonochromeSecondary,
    onSecondary = MonochromeOnSecondary,
    secondaryContainer = MonochromeSecondaryContainer,
    onSecondaryContainer = MonochromeOnSecondaryContainer,
    tertiary = MonochromeTertiary,
    onTertiary = MonochromeOnTertiary,
    tertiaryContainer = MonochromeTertiaryContainer,
    onTertiaryContainer = MonochromeOnTertiaryContainer,
    background = MonochromeBackground,
    onBackground = MonochromeOnBackground,
    surface = MonochromeSurface,
    onSurface = MonochromeOnSurface,
    surfaceVariant = MonochromeSurfaceVariant,
    onSurfaceVariant = MonochromeOnSurfaceVariant,
    outline = MonochromeOutline,
    outlineVariant = MonochromeOutlineVariant,
    error = MonochromeError,
    onError = MonochromeOnError,
    errorContainer = MonochromeErrorContainer,
    onErrorContainer = MonochromeOnErrorContainer
)

private val DarkColors = darkColorScheme(
    primary = MonochromeDarkPrimary,
    onPrimary = MonochromeDarkOnPrimary,
    primaryContainer = MonochromeDarkPrimaryContainer,
    onPrimaryContainer = MonochromeDarkOnPrimaryContainer,
    secondary = MonochromeDarkSecondary,
    onSecondary = MonochromeDarkOnSecondary,
    secondaryContainer = MonochromeDarkSecondaryContainer,
    onSecondaryContainer = MonochromeDarkOnSecondaryContainer,
    tertiary = MonochromeDarkTertiary,
    onTertiary = MonochromeDarkOnTertiary,
    tertiaryContainer = MonochromeDarkTertiaryContainer,
    onTertiaryContainer = MonochromeDarkOnTertiaryContainer,
    background = MonochromeDarkBackground,
    onBackground = MonochromeDarkOnBackground,
    surface = MonochromeDarkSurface,
    onSurface = MonochromeDarkOnSurface,
    surfaceVariant = MonochromeDarkSurfaceVariant,
    onSurfaceVariant = MonochromeDarkOnSurfaceVariant,
    outline = MonochromeDarkOutline,
    outlineVariant = MonochromeDarkOutlineVariant,
    error = MonochromeDarkError,
    onError = MonochromeDarkOnError,
    errorContainer = MonochromeDarkErrorContainer,
    onErrorContainer = MonochromeDarkOnErrorContainer
)

@Composable
fun SuperVisionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}
