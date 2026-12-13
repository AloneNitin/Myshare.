package com.myshare.premium.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgColor = Color(0xFFF5F7FB)
val CardColor = Color(0xFFFFFFFF)
val CyanColor = Color(0xFF087F8C)
val VioletColor = Color(0xFF5B5BD6)
val MutedColor = Color(0xFF667085)

private val LightColors = lightColorScheme(
    primary = CyanColor,
    onPrimary = Color.White,
    secondary = VioletColor,
    onSecondary = Color.White,
    background = BgColor,
    onBackground = Color(0xFF172033),
    surface = CardColor,
    onSurface = Color(0xFF172033)
)

@Composable
fun MyShareTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, content = content)
}
