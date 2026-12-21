package fr.bifurk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/** Rayons de la charte : sm 6, md 12, lg 20 (pilule : CircleShape). */
val BifurkShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** Rôles Material 3 dérivés des jetons (correspondance décrite dans docs/design/README.md). */
fun BifurkColors.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = sapin, onPrimary = onSapin,
        primaryContainer = sapinSoft, onPrimaryContainer = ink,
        inversePrimary = sapin,
        secondary = riviere, onSecondary = onRiviere,
        secondaryContainer = surfaceSunken, onSecondaryContainer = ink,
        tertiary = ocre, onTertiary = onOcre,
        tertiaryContainer = surfaceSunken, onTertiaryContainer = ink,
        error = brique, onError = onBrique,
        errorContainer = surfaceSunken, onErrorContainer = ink,
        background = surface, onBackground = ink,
        surface = surface, onSurface = ink,
        surfaceVariant = surfaceSunken, onSurfaceVariant = inkMuted,
        // Plat : pas de teinte d'élévation.
        surfaceTint = surface,
        surfaceBright = surfaceRaised, surfaceDim = surfaceSunken,
        surfaceContainerLowest = surfaceRaised, surfaceContainerLow = surfaceRaised,
        surfaceContainer = surfaceRaised, surfaceContainerHigh = surfaceRaised,
        surfaceContainerHighest = surfaceSunken,
        outline = lineStrong, outlineVariant = line,
    )
}

private val LocalBifurkColors = staticCompositionLocalOf { LightBifurkColors }

/**
 * Thème Bifurk : palette fixe (pas de couleurs dynamiques Material You), aplats sans ombre.
 * Les jetons hors Material 3 (carte, tracés, ocre…) passent par [BifurkTheme.colors].
 */
@Composable
fun BifurkTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkBifurkColors else LightBifurkColors
    CompositionLocalProvider(LocalBifurkColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(darkTheme),
            typography = BifurkTypography,
            shapes = BifurkShapes,
            content = content,
        )
    }
}

object BifurkTheme {
    val colors: BifurkColors
        @Composable @ReadOnlyComposable get() = LocalBifurkColors.current
}
