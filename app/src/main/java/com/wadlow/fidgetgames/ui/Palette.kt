package com.wadlow.fidgetgames.ui

import androidx.compose.ui.graphics.Color

object FidgetPalette {
    val SkyTop = SuntileThemes.NoonSky.top
    val SkyMid = SuntileThemes.NoonSky.mid
    val LimestoneBottom = SuntileThemes.NoonSky.bottom

    // Day ceramic highlights & shadows
    val DayTopCatchlight = Color(0xFFFFF9F0).copy(alpha = 0.26f)
    val DayInnerChamferLight = Color.White.copy(alpha = 0.07f)
    val DayInnerChamferDark = Color(0xFF1A140F).copy(alpha = 0.06f)
    val DaySunShadow = Color(0xFF221B15)

    // Night (2700K candlelit) ceramic highlights & shadows
    val NightTopCatchlight = Color(0xFFFFE8C6).copy(alpha = 0.20f)
    val NightInnerChamferLight = Color(0xFFFFEAD0).copy(alpha = 0.08f)
    val NightInnerChamferDark = Color(0xFF080B10).copy(alpha = 0.22f)
    val NightContactShadow = Color(0xFF070A0F)

    // Day Sunburst (Glazed Travertine + Brushed Brass)
    val DaySunburstDish = Color(0xFF2A2118).copy(alpha = 0.05f)
    val DaySunburstRing = Color(0xFFB88B4A)
    val DaySunburstRay = Color(0xFFB88B4A)
    val DaySunburstGoldDot = Color(0xFFD4A85B)

    // Night Sunburst (Decision 1B: Moonlit Limestone + Antique Bronze)
    val NightSunburstDish = Color(0xFF1A1714).copy(alpha = 0.18f)
    val NightSunburstRing = Color(0xFF7A5C2E)
    val NightSunburstRay = Color(0xFF8C6B38)
    val NightSunburstHairline = Color(0xFF7A5C2E)
    val NightSunburstCenterDot = Color(0xFFB58C4C)

    val SelectionRing = SuntileThemes.NoonSky.selectionRing
    val MuteIcon = SuntileThemes.NoonSky.iconTint.copy(alpha = 0.45f)
    val TileColors = SuntileThemes.PalmSprings.dayColors

    fun colorFor(colorIndex: Int): Color =
        SuntileThemes.PalmSprings.colorFor(colorIndex)
}
