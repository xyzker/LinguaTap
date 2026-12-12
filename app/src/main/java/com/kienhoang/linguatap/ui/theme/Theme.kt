package com.kienhoang.linguatap.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF0F6D6A),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD5F1EC),
        onPrimaryContainer = Color(0xFF06302E),
        secondary = Color(0xFF9A5B12),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE1B8),
        onSecondaryContainer = Color(0xFF301A00),
        tertiary = Color(0xFF405F6B),
        onTertiary = Color.White,
        background = Color(0xFFFFFBF5),
        onBackground = Color(0xFF162B2C),
        surface = Color(0xFFFFFBF5),
        onSurface = Color(0xFF162B2C),
        surfaceVariant = Color(0xFFE7EFEC),
        onSurfaceVariant = Color(0xFF4A5C59),
        outline = Color(0xFF7A8A87),
        outlineVariant = Color(0xFFCBD8D4),
        error = Color(0xFFB3261E),
        onError = Color.White,
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
        surfaceTint = Color(0xFF0F6D6A),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF6FD8CC),
        onPrimary = Color(0xFF003734),
        primaryContainer = Color(0xFF13504D),
        onPrimaryContainer = Color(0xFFA7F2E8),
        secondary = Color(0xFFF2B45C),
        onSecondary = Color(0xFF3A2200),
        secondaryContainer = Color(0xFF5A3B0D),
        onSecondaryContainer = Color(0xFFFFDDB3),
        tertiary = Color(0xFF9FC8D4),
        onTertiary = Color(0xFF0A2F38),
        background = Color(0xFF0A1416),
        onBackground = Color(0xFFE6EFEC),
        surface = Color(0xFF0A1416),
        onSurface = Color(0xFFE6EFEC),
        surfaceVariant = Color(0xFF1C2B2D),
        onSurfaceVariant = Color(0xFFB7C7C3),
        outline = Color(0xFF83938F),
        outlineVariant = Color(0xFF2C3D3F),
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF601410),
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        surfaceTint = Color(0xFF6FD8CC),
    )

private val BaseTypography = Typography()

private val LinguaTapTypography =
    BaseTypography.copy(
        headlineMedium =
            BaseTypography.headlineMedium.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
            ),
        headlineSmall =
            BaseTypography.headlineSmall.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
            ),
        titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )

@Composable
internal fun LinguaTapTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = LinguaTapTypography,
        content = content,
    )
}
