package com.myshare.premium.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgColor = Color(0xFF090D18)
val CardColor = Color(0xFF141C2D)
val CyanColor = Color(0xFF36D6F5)
val VioletColor = Color(0xFF8B72FF)
val MutedColor = Color(0xFF9AA8C0)

private val DarkColors = darkColorScheme(
    primary = CyanColor,
    onPrimary = BgColor,
    secondary = VioletColor,
    onSecondary = Color.White,
    background = BgColor,
    onBackground = Color.White,
    surface = CardColor,
    onSurface = Color.White
)

@Composable
fun MyShareTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
