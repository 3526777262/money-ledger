package com.yangtang.moneyledger.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Porcelain = Color(0xFFF5F7F6)
val Graphite = Color(0xFF23282D)
val Lcd = Color(0xFF0E9E96)
val LcdBright = Color(0xFF17C3B9)
val Muted = Color(0xFF6B7480)
val CardWhite = Color(0xFFFFFFFF)
val Danger = Color(0xFFC0504D)

private val scheme = lightColorScheme(
    primary = Lcd,
    onPrimary = Color.White,
    secondary = Graphite,
    onSecondary = Color.White,
    background = Porcelain,
    onBackground = Graphite,
    surface = CardWhite,
    onSurface = Graphite,
    surfaceVariant = Color(0xFFE8EDEB),
    onSurfaceVariant = Muted,
    outline = Color(0xFFC6CECB),
    error = Danger
)

@Composable
fun MoneyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}