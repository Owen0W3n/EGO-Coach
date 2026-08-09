package com.example.capstone_project.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val EgoCoachColorScheme = darkColorScheme(
    primary = NeonGreen500,
    onPrimary = Night900,
    primaryContainer = NeonGreen700,
    onPrimaryContainer = Mist50,
    secondary = NeonGreen300,
    onSecondary = Night900,
    secondaryContainer = Night700,
    onSecondaryContainer = Mist50,
    tertiary = NeonGreen100,
    onTertiary = Night900,
    tertiaryContainer = NeonGreen900,
    onTertiaryContainer = NeonGreen100,
    background = Night950,
    onBackground = Mist50,
    surface = Night900,
    onSurface = Mist50,
    surfaceVariant = Night800,
    onSurfaceVariant = Mist200,
    error = Rose100,
    onError = Rose900,
    errorContainer = Rose900,
    onErrorContainer = Rose100,
    outline = Mist400,
)

@Composable
fun Capstone_projectTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = EgoCoachColorScheme,
        typography = Typography,
        content = content,
    )
}
