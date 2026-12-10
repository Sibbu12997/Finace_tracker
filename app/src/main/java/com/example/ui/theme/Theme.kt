package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FinancialColors(
    val inflow: Color,
    val outflow: Color,
    val warning: Color,
    val transfer: Color,
    val border: Color,
    val subtleSurface: Color
)

val LocalFinancialColors = staticCompositionLocalOf {
    FinancialColors(
        inflow = FinancialInflowLight,
        outflow = FinancialOutflowLight,
        warning = FinancialWarningLight,
        transfer = FinancialTransferLight,
        border = SubtleOutline,
        subtleSurface = SoftSurfaceVariant
    )
}

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmeraldPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnEmeraldContainer,
    secondary = SlateSecondary,
    onSecondary = OnSlateSecondary,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = OnSlateContainer,
    tertiary = AmberTertiary,
    onTertiary = OnAmberTertiary,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    background = AlabasterBackground,
    onBackground = InkPrimary,
    surface = CrispSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = StrongOutline,
    outlineVariant = SubtleOutline,
    error = FinancialOutflowLight,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldDarkPrimary,
    onPrimary = OnEmeraldDarkPrimary,
    primaryContainer = EmeraldDarkContainer,
    onPrimaryContainer = OnEmeraldDarkContainer,
    secondary = SlateDarkSecondary,
    onSecondary = OnSlateDarkSecondary,
    secondaryContainer = SlateDarkContainer,
    onSecondaryContainer = OnSlateDarkContainer,
    tertiary = AmberDarkTertiary,
    onTertiary = OnAmberDarkTertiary,
    tertiaryContainer = AmberDarkContainer,
    onTertiaryContainer = OnAmberDarkContainer,
    background = ObsidianBackground,
    onBackground = InkDarkPrimary,
    surface = ObsidianSurface,
    onSurface = InkDarkPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = InkDarkSecondary,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutline,
    error = FinancialOutflowDark,
    onError = Color.Black
)

private val LedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun ShivamLedgerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val financialColors = if (darkTheme) {
        FinancialColors(
            inflow = FinancialInflowDark,
            outflow = FinancialOutflowDark,
            warning = FinancialWarningDark,
            transfer = FinancialTransferDark,
            border = ObsidianOutline,
            subtleSurface = ObsidianSurfaceVariant
        )
    } else {
        FinancialColors(
            inflow = FinancialInflowLight,
            outflow = FinancialOutflowLight,
            warning = FinancialWarningLight,
            transfer = FinancialTransferLight,
            border = SubtleOutline,
            subtleSurface = SoftSurfaceVariant
        )
    }

    CompositionLocalProvider(LocalFinancialColors provides financialColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = LedgerShapes,
            content = content
        )
    }
}
