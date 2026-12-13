package com.wadlow.fidgetgames.ui

import androidx.compose.ui.graphics.Color

object FidgetPalette {
    // Palm Springs Noon Sky Gradient: cool pool-sky top -> sunlit mist -> warm limestone bottom
    val SkyTop = Color(0xFF76B4D4)
    val SkyMid = Color(0xFFC9DCE0)
    val LimestoneBottom = Color(0xFFE4CEB1)

    val TopCatchlight = Color.White.copy(alpha = 0.22f)
    val BottomLip = Color(0xFF2A2118).copy(alpha = 0.10f)
    val SelectionRing = Color(0xFF2D2620)
    val MuteIcon = Color(0xFF1E2C36).copy(alpha = 0.45f)

    // Palm Springs Mid-Century Modern palette paired with 5 diatonic F Major jazz chords
    val TileColors = listOf(
        Color(0xFF395B99), // 0: Deep Pool Cobalt (Dm9)
        Color(0xFFC6513B), // 1: Desert Terracotta (Gm9)
        Color(0xFFA66A9E), // 2: Desert Orchid (Fmaj9)
        Color(0xFF3EA69E), // 3: Poolside Aqua (Am7(11))
        Color(0xFFE3A93C), // 4: Sunbaked Ochre (C9sus)
    )

    fun colorFor(colorIndex: Int): Color =
        TileColors[colorIndex.mod(TileColors.size)]
}
