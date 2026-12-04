package com.aura.phone.core.designsystem.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalReducedMotion = staticCompositionLocalOf { false }

private fun paletteToColorScheme(palette: AuraPalette) = darkColorScheme(
    primary = palette.primaryText,
    onPrimary = palette.background,
    primaryContainer = palette.secondarySurface,
    onPrimaryContainer = palette.primaryText,
    secondary = palette.accentOrchid,
    onSecondary = palette.background,
    secondaryContainer = palette.elevatedSurface,
    onSecondaryContainer = palette.primaryText,
    tertiary = palette.accentPeach,
    onTertiary = palette.background,
    background = palette.background,
    onBackground = palette.primaryText,
    surface = palette.primarySurface,
    onSurface = palette.primaryText,
    surfaceVariant = palette.secondarySurface,
    onSurfaceVariant = palette.secondaryText,
    outline = palette.subtleOutline,
    error = palette.endCallRed,
    onError = palette.primaryText
)

@Composable
fun AuraTheme(
    @Suppress("UNUSED_PARAMETER") themeMode: ThemeMode = ThemeMode.VICE_CITY,
    reducedMotion: Boolean = false,
    @Suppress("UNUSED_PARAMETER") forceDark: Boolean = true,
    content: @Composable () -> Unit
) {
    // Always enforce the single unified Vice City Signature palette across the application.
    val palette = ViceCitySignaturePalette

    val context = LocalContext.current
    val systemReducedMotion = try {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
        false
    }
    val effectiveReducedMotion = reducedMotion || systemReducedMotion

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    val colorScheme = paletteToColorScheme(palette)

    CompositionLocalProvider(
        LocalAuraPalette provides palette,
        LocalReducedMotion provides effectiveReducedMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AuraTypography.copy(
                displayLarge = AuraTypography.displayLarge.copy(color = palette.primaryText),
                displayMedium = AuraTypography.displayMedium.copy(color = palette.primaryText),
                headlineLarge = AuraTypography.headlineLarge.copy(color = palette.primaryText),
                headlineMedium = AuraTypography.headlineMedium.copy(color = palette.primaryText),
                headlineSmall = AuraTypography.headlineSmall.copy(color = palette.primaryText),
                titleLarge = AuraTypography.titleLarge.copy(color = palette.primaryText),
                titleMedium = AuraTypography.titleMedium.copy(color = palette.primaryText),
                bodyLarge = AuraTypography.bodyLarge.copy(color = palette.primaryText),
                bodyMedium = AuraTypography.bodyMedium.copy(color = palette.secondaryText),
                bodySmall = AuraTypography.bodySmall.copy(color = palette.secondaryText),
                labelLarge = AuraTypography.labelLarge.copy(color = palette.primaryText),
                labelMedium = AuraTypography.labelMedium.copy(color = palette.secondaryText),
                labelSmall = AuraTypography.labelSmall.copy(color = palette.tertiaryText)
            ),
            shapes = AuraShapes,
            content = content
        )
    }
}
