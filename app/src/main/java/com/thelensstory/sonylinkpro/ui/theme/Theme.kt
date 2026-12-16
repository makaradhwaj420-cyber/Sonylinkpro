package com.thelensstory.sonylinkpro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SonyOrange = Color(0xFFFF6B00)
val BgDark = Color(0xFF0D0F14)
val CardDark = Color(0xFF171B24)
val RecRed = Color(0xFFFF2E4C)
val SuccessGreen = Color(0xFF22C55E)

private val DarkColors = darkColorScheme(
    primary = SonyOrange,
    onPrimary = Color.White,
    background = BgDark,
    surface = CardDark,
    onBackground = Color(0xFFF3F4F6),
    onSurface = Color(0xFFF3F4F6)
)

@Composable
fun SonyLinkProTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
