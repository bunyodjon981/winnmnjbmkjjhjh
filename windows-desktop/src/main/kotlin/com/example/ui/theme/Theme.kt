package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val BilliardColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = VoidBlack,
    primaryContainer = EmeraldDark,
    onPrimaryContainer = IvoryText,
    secondary = GoldAccent,
    onSecondary = VoidBlack,
    secondaryContainer = MahoganyWarm,
    onSecondaryContainer = GoldBright,
    tertiary = CyanAccent,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = IvoryText,
    surface = DeepLounge,
    onSurface = IvoryText,
    surfaceVariant = CardSurface,
    onSurfaceVariant = MutedSage,
    outline = BorderSubtle,
    error = CrimsonError,
    onError = IvoryText
)

@Composable
fun BilliardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BilliardColorScheme,
        typography = BilliardTypography,
        content = content
    )
}
