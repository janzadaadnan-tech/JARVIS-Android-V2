package com.jarvis.assistant.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NavyColorScheme = darkColorScheme(
    primary = JarvisCyan,
    onPrimary = JarvisDeepNavy,
    primaryContainer = JarvisCyanDark,
    onPrimaryContainer = JarvisTextPrimary,
    secondary = JarvisElectricBlue,
    onSecondary = JarvisDeepNavy,
    secondaryContainer = JarvisSurfaceElevated,
    onSecondaryContainer = JarvisCyanSoft,
    tertiary = JarvisEmerald,
    onTertiary = JarvisDeepNavy,
    background = JarvisDeepNavy,
    onBackground = JarvisTextPrimary,
    surface = JarvisSurface,
    onSurface = JarvisTextPrimary,
    surfaceVariant = JarvisSurfaceElevated,
    onSurfaceVariant = JarvisTextSecondary,
    outline = JarvisSurfaceBorder,
    error = JarvisRose,
    onError = JarvisDeepNavy
)

private val OledColorScheme = NavyColorScheme.copy(
    background = JarvisPureBlack,
    surface = JarvisSurfaceOled
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun JarvisTheme(
    oledBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (oledBlack) OledColorScheme else NavyColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
