package com.example.knockknock.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = Gold,
    onPrimary = AlmostBlack,
    secondary = MediumPurple,
    onSecondary = OffWhite,
    tertiary = LightPurple,
    background = AlmostBlack,
    onBackground = OffWhite,
    surface = DarkSurface,
    onSurface = OffWhite,
    error = ErrorRed,
    surfaceVariant = DarkPurple,
    onSurfaceVariant = LightPurple,
)

@Composable
fun KnockKnockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
