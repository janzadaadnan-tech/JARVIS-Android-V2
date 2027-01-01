package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisSurface
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated

/** Translucent glass card with a lit edge. */
fun Modifier.holoPanel(): Modifier {
    val shape = RoundedCornerShape(20.dp)
    return this
        .background(Brush.linearGradient(listOf(JarvisSurfaceElevated.copy(alpha = 0.72f), JarvisSurface.copy(alpha = 0.55f))), shape)
        .border(1.dp, Brush.linearGradient(listOf(JarvisCyan.copy(alpha = 0.55f), JarvisElectricBlue.copy(alpha = 0.10f), JarvisCyan.copy(alpha = 0.35f))), shape)
}
