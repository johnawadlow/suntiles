package com.wadlow.fidgetgames.ui

import androidx.compose.ui.graphics.Color

object FidgetPalette {
    val Canvas = Color(0xFF141821)
    val TopSpecular = Color.White.copy(alpha = 0.08f)
    val SelectionRing = Color.White.copy(alpha = 0.72f)

    val TileColors = listOf(
        Color(0xFFE6B85C), // Amber Dusk
        Color(0xFFC95B48), // Terracotta
        Color(0xFF76C2BC), // Seafoam Mist
        Color(0xFF4E74C4), // Twilight Cobalt
        Color(0xFFB97DB5), // Orchid Haze
    )

    fun colorFor(colorIndex: Int): Color =
        TileColors[colorIndex.mod(TileColors.size)]
}
