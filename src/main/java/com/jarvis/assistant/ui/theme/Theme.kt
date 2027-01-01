package com.jarvis.assistant.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.HudColorTheme
import com.jarvis.assistant.data.model.HudRingStyle

@Immutable
data class JarvisHudStyle(
    val theme: HudColorTheme = HudColorTheme.CYAN_BLUE,
    val ringStyle: HudRingStyle = HudRingStyle.CLASSIC_ARC,
    val animatedEffects: Boolean = true,
    val lowPowerMode: Boolean = false,
    val primary: Color = JarvisCyan,
    val secondary: Color = JarvisElectricBlue,
    val glow: Color = JarvisCyanSoft,
    val border: Color = JarvisSurfaceBorder,
    val deepBackground: Color = JarvisDeepNavy,
    val glassSurface: Color = JarvisSurface,
    val glassElevated: Color = JarvisSurfaceElevated,
    val goldAccent: Color = JarvisAmber
)

val LocalJarvisHudStyle = staticCompositionLocalOf { JarvisHudStyle() }

private fun buildColorScheme(hudTheme: HudColorTheme, oledBlack: Boolean): ColorScheme {
    val primary = Color(hudTheme.primaryHex)
    val secondary = Color(hudTheme.secondaryHex)
    val glow = Color(hudTheme.accentGlowHex)
    val bg = if (oledBlack) JarvisPureBlack else Color(hudTheme.deepBgHex)
    val surface = if (oledBlack) Color(0xFF070B12) else Color(hudTheme.surfaceHex)
    val surfaceElevated = Color(hudTheme.surfaceElevatedHex)
    val border = Color(hudTheme.borderHex)
    val onPrimary = Color(0xFF030914)

    return darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primary.copy(alpha = 0.22f),
        onPrimaryContainer = JarvisTextPrimary,
        secondary = secondary,
        onSecondary = onPrimary,
        secondaryContainer = surfaceElevated,
        onSecondaryContainer = glow,
        tertiary = JarvisEmerald,
        onTertiary = onPrimary,
        background = bg,
        onBackground = JarvisTextPrimary,
        surface = surface,
        onSurface = JarvisTextPrimary,
        surfaceVariant = surfaceElevated,
        onSurfaceVariant = JarvisTextSecondary,
        outline = border,
        error = JarvisRose,
        onError = onPrimary
    )
}

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun JarvisTheme(
    oledBlack: Boolean = false,
    hudTheme: HudColorTheme = HudColorTheme.CYAN_BLUE,
    ringStyle: HudRingStyle = HudRingStyle.CLASSIC_ARC,
    animatedEffects: Boolean = true,
    lowPowerMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val primary = Color(hudTheme.primaryHex)
    val secondary = Color(hudTheme.secondaryHex)
    val glow = Color(hudTheme.accentGlowHex)
    val bg = if (oledBlack) JarvisPureBlack else Color(hudTheme.deepBgHex)
    val surface = if (oledBlack) Color(0xFF070B12) else Color(hudTheme.surfaceHex)
    val surfaceElevated = Color(hudTheme.surfaceElevatedHex)
    val border = Color(hudTheme.borderHex)

    val hudStyle = JarvisHudStyle(
        theme = hudTheme,
        ringStyle = ringStyle,
        animatedEffects = animatedEffects && !lowPowerMode,
        lowPowerMode = lowPowerMode,
        primary = primary,
        secondary = secondary,
        glow = glow,
        border = border,
        deepBackground = bg,
        glassSurface = surface,
        glassElevated = surfaceElevated,
        goldAccent = JarvisAmber
    )

    CompositionLocalProvider(LocalJarvisHudStyle provides hudStyle) {
        MaterialTheme(
            colorScheme = buildColorScheme(hudTheme, oledBlack),
            typography = JarvisTypography,
            shapes = JarvisShapes,
            content = content
        )
    }
}
