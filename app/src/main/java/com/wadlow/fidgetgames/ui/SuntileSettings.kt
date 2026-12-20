package com.wadlow.fidgetgames.ui

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class AppearanceMode(
    val id: String,
    val displayName: String,
) {
    DAY("day", "Day"),
    NIGHT("night", "Night"),
    SYSTEM("system", "System");

    companion object {
        fun fromId(id: String?): AppearanceMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class PopPace(
    val id: String,
    val displayName: String,
    val swapMs: Int,
    val ackHoldMs: Int,
    val meltMs: Int,
    val dropMs: Int,
    val settleMs: Int,
    val matchTileStepMs: Int,
    val maxMatchStaggerMs: Int,
    val strumMs: Int,
    val rippleStepMs: Int,
    val maxRippleMs: Int,
) {
    CRISP(
        id = "crisp",
        displayName = "Crisp",
        swapMs = 165,
        ackHoldMs = 45,
        meltMs = 195,
        dropMs = 220,
        settleMs = 30,
        matchTileStepMs = 55,
        maxMatchStaggerMs = 385,
        strumMs = 55,
        rippleStepMs = 32,
        maxRippleMs = 200,
    ),
    RELAXED(
        id = "relaxed",
        displayName = "Relaxed",
        swapMs = 210,
        ackHoldMs = 70,
        meltMs = 290,
        dropMs = 290,
        settleMs = 80,
        matchTileStepMs = 85,
        maxMatchStaggerMs = 510,
        strumMs = 85,
        rippleStepMs = 48,
        maxRippleMs = 300,
    ),
    SLOW_DRIFT(
        id = "slow_drift",
        displayName = "Slow Drift",
        swapMs = 250,
        ackHoldMs = 95,
        meltMs = 375,
        dropMs = 360,
        settleMs = 120,
        matchTileStepMs = 120,
        maxMatchStaggerMs = 660,
        strumMs = 120,
        rippleStepMs = 64,
        maxRippleMs = 400,
    );

    val clearTotalMs: Int get() = ackHoldMs + meltMs
    val dropSettleMs: Int get() = dropMs + settleMs

    companion object {
        fun fromId(id: String?): PopPace =
            entries.firstOrNull { it.id == id } ?: RELAXED
    }
}

data class CeramicSwatch(
    val base: Color,
    val footing: Color,
    val glazeHighlight: Color,
    val glazeShadow: Color,
) {
    companion object {
        fun fromBase(base: Color, isNight: Boolean = false): CeramicSwatch = if (isNight) {
            val lightened = lerp(base, Color.White, 0.05f)
            CeramicSwatch(
                base = base,
                footing = darkenColor(base, 0.28f),
                glazeHighlight = lerp(lightened, Color(0xFFFFE4BA), 0.04f),
                glazeShadow = darkenColor(base, 0.08f),
            )
        } else {
            CeramicSwatch(
                base = base,
                footing = darkenColor(base, 0.16f),
                glazeHighlight = lerp(base, Color(0xFFFFF8EE), 0.04f),
                glazeShadow = darkenColor(base, 0.05f),
            )
        }
    }
}

private fun darkenColor(color: Color, fraction: Float): Color =
    lerp(color, Color(0xFF100C09), fraction)

data class TileTheme(
    val id: String,
    val displayName: String,
    val dayColors: List<Color>,
    val nightColors: List<Color>,
) {
    val colors: List<Color> get() = dayColors

    fun colorsFor(isNight: Boolean): List<Color> = if (isNight) nightColors else dayColors

    fun colorFor(colorIndex: Int, isNight: Boolean = false): Color {
        val list = colorsFor(isNight)
        return list[colorIndex.mod(list.size)]
    }
}

data class SkyTheme(
    val id: String,
    val displayName: String,
    val top: Color,
    val mid: Color,
    val bottom: Color,
    val iconTint: Color,
    val iconActiveAlpha: Float,
    val trayTint: Color,
    val groutWellTint: Color,
    val groutWellCatchlight: Color,
    val trayTopShadow: Color,
    val trayBottomCatchlight: Color,
    val selectionRing: Color,
    val sheetSurface: Color,
    val sheetOnSurface: Color,
    val sheetMutedText: Color,
    val sheetDivider: Color,
    val sheetChipSurface: Color,
    val sheetAccent: Color,
    val sunburstBody: Color,
    val isDark: Boolean,
    val lightSystemBars: Boolean,
)

object SuntileThemes {
    val PalmSprings = TileTheme(
        id = "palm_springs",
        displayName = "Palm Springs",
        dayColors = listOf(
            Color(0xFF395B99),
            Color(0xFFC6513B),
            Color(0xFFA66A9E),
            Color(0xFF3EA69E),
            Color(0xFFE3A93C),
        ),
        nightColors = listOf(
            Color(0xFF4B72B0),
            Color(0xFFB85845),
            Color(0xFF9C6D96),
            Color(0xFF3E928C),
            Color(0xFFC99944),
        ),
    )

    val HeathKiln = TileTheme(
        id = "heath_kiln",
        displayName = "Heath Kiln",
        dayColors = listOf(
            Color(0xFF334E68),
            Color(0xFFB85038),
            Color(0xFF6B8E78),
            Color(0xFF7E5274),
            Color(0xFFD49A3A),
        ),
        nightColors = listOf(
            Color(0xFF486B8A),
            Color(0xFFAD5742),
            Color(0xFF648772),
            Color(0xFF8A6082),
            Color(0xFFBC8C40),
        ),
    )

    val MoonlitCactus = TileTheme(
        id = "moonlit_cactus",
        displayName = "Moonlit Cactus",
        dayColors = listOf(
            Color(0xFF3C618A),
            Color(0xFFBD5845),
            Color(0xFF4F8A77),
            Color(0xFF965B7C),
            Color(0xFFCFA046),
        ),
        nightColors = listOf(
            Color(0xFF4F749E),
            Color(0xFFB55E4B),
            Color(0xFF5A8F7D),
            Color(0xFF9E6684),
            Color(0xFFC4964C),
        ),
    )

    val BauhausBreeze = TileTheme(
        id = "bauhaus_breeze",
        displayName = "Bauhaus Breeze",
        dayColors = listOf(
            Color(0xFF2F558C),
            Color(0xFFC84638),
            Color(0xFF2E8A84),
            Color(0xFF5E6472),
            Color(0xFFE2AC30),
        ),
        nightColors = listOf(
            Color(0xFF476EA6),
            Color(0xFFB54B3E),
            Color(0xFF347A75),
            Color(0xFF6E7482),
            Color(0xFFC79836),
        ),
    )

    val CanyonTwilight = TileTheme(
        id = "canyon_twilight",
        displayName = "Canyon Twilight",
        dayColors = listOf(
            Color(0xFF4468B5),
            Color(0xFFC45746),
            Color(0xFFA96EA6),
            Color(0xFF52A8A1),
            Color(0xFFDDA94B),
        ),
        nightColors = listOf(
            Color(0xFF5579C2),
            Color(0xFFB25849),
            Color(0xFF9D6A9A),
            Color(0xFF48948E),
            Color(0xFFC49644),
        ),
    )

    val dayTileThemes: List<TileTheme> = listOf(
        PalmSprings,
        HeathKiln,
        BauhausBreeze,
        CanyonTwilight,
    )

    val nightTileThemes: List<TileTheme> = listOf(
        PalmSprings,
        HeathKiln,
        MoonlitCactus,
        BauhausBreeze,
        CanyonTwilight,
    )

    val allTileThemes: List<TileTheme> = listOf(
        PalmSprings,
        HeathKiln,
        MoonlitCactus,
        BauhausBreeze,
        CanyonTwilight,
    )

    val NoonSky = daySky(
        id = "noon_sky",
        displayName = "Noon Sky",
        top = Color(0xFF76B4D4),
        mid = Color(0xFFC9DCE0),
        bottom = Color(0xFFE4CEB1),
        iconTint = Color(0xFF1E2C36),
    )

    val GoldenHour = daySky(
        id = "golden_hour",
        displayName = "Golden Hour",
        top = Color(0xFFD68867),
        mid = Color(0xFFE5B596),
        bottom = Color(0xFFDFC7A9),
        iconTint = Color(0xFF2F211B),
    )

    val DesertMist = daySky(
        id = "desert_mist",
        displayName = "Desert Mist",
        top = Color(0xFF8BA8A4),
        mid = Color(0xFFC4D2CC),
        bottom = Color(0xFFDDD4C3),
        iconTint = Color(0xFF1E2B2A),
    )

    val MidnightPool = nightSky(
        id = "midnight_pool",
        displayName = "Midnight Pool",
        top = Color(0xFF142030),
        mid = Color(0xFF1E2E3E),
        bottom = Color(0xFF273139),
    )

    val DesertDusk = nightSky(
        id = "desert_dusk",
        displayName = "Desert Dusk",
        top = Color(0xFF1A1D2E),
        mid = Color(0xFF2B2738),
        bottom = Color(0xFF3A2C2E),
    )

    val WalnutLounge = nightSky(
        id = "walnut_lounge",
        displayName = "Walnut Lounge",
        top = Color(0xFF1C1917),
        mid = Color(0xFF26211D),
        bottom = Color(0xFF302821),
    )

    val daySkyThemes: List<SkyTheme> = listOf(
        NoonSky,
        GoldenHour,
        DesertMist,
    )

    val nightSkyThemes: List<SkyTheme> = listOf(
        MidnightPool,
        DesertDusk,
        WalnutLounge,
    )

    val allSkyThemes: List<SkyTheme> = daySkyThemes + nightSkyThemes

    fun tileThemesFor(isNight: Boolean): List<TileTheme> =
        if (isNight) nightTileThemes else dayTileThemes

    fun skyThemesFor(isNight: Boolean): List<SkyTheme> =
        if (isNight) nightSkyThemes else daySkyThemes

    fun tileThemeById(id: String?): TileTheme =
        allTileThemes.firstOrNull { it.id == id } ?: PalmSprings

    fun daySkyById(id: String?): SkyTheme =
        daySkyThemes.firstOrNull { it.id == id } ?: NoonSky

    fun nightSkyById(id: String?): SkyTheme =
        nightSkyThemes.firstOrNull { it.id == id } ?: MidnightPool

    private fun daySky(
        id: String,
        displayName: String,
        top: Color,
        mid: Color,
        bottom: Color,
        iconTint: Color,
    ): SkyTheme = SkyTheme(
        id = id,
        displayName = displayName,
        top = top,
        mid = mid,
        bottom = bottom,
        iconTint = iconTint,
        iconActiveAlpha = 0.45f,
        trayTint = Color(0xFF1E2A30).copy(alpha = 0.07f),
        groutWellTint = Color(0xFF1E1914).copy(alpha = 0.045f),
        groutWellCatchlight = Color.Transparent,
        trayTopShadow = Color(0xFF1E1914).copy(alpha = 0.09f),
        trayBottomCatchlight = Color.White.copy(alpha = 0.18f),
        selectionRing = Color(0xFF2D2620),
        sheetSurface = Color(0xFFF5EFE6).copy(alpha = 0.96f),
        sheetOnSurface = Color(0xFF231F1B),
        sheetMutedText = Color(0xFF5C5349),
        sheetDivider = Color(0xFF231F1B).copy(alpha = 0.10f),
        sheetChipSurface = Color(0xFF231F1B).copy(alpha = 0.06f),
        sheetAccent = Color(0xFF3EA69E),
        sunburstBody = Color(0xFFF1E9DC),
        isDark = false,
        lightSystemBars = true,
    )

    private fun nightSky(
        id: String,
        displayName: String,
        top: Color,
        mid: Color,
        bottom: Color,
    ): SkyTheme = SkyTheme(
        id = id,
        displayName = displayName,
        top = top,
        mid = mid,
        bottom = bottom,
        iconTint = Color(0xFFEFE7DA),
        iconActiveAlpha = 0.54f,
        trayTint = Color(0xFF0B1017).copy(alpha = 0.44f),
        groutWellTint = Color(0xFF080C12).copy(alpha = 0.34f),
        groutWellCatchlight = Color(0xFFEAD8BE).copy(alpha = 0.05f),
        trayTopShadow = Color(0xFF05080C).copy(alpha = 0.48f),
        trayBottomCatchlight = Color(0xFFEBDAC2).copy(alpha = 0.10f),
        selectionRing = Color(0xFFEFE6D8),
        sheetSurface = Color(0xFF1D2630).copy(alpha = 0.96f),
        sheetOnSurface = Color(0xFFEFE7DA),
        sheetMutedText = Color(0xFFA7B0B9),
        sheetDivider = Color(0xFFEFE7DA).copy(alpha = 0.11f),
        sheetChipSurface = Color(0xFFEFE7DA).copy(alpha = 0.07f),
        sheetAccent = Color(0xFFC99944),
        sunburstBody = Color(0xFFC6BEB0),
        isDark = true,
        lightSystemBars = false,
    )
}

data class SuntileSettings(
    val appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    val dayPaletteId: String = SuntileThemes.PalmSprings.id,
    val nightPaletteId: String = SuntileThemes.PalmSprings.id,
    val daySkyId: String = SuntileThemes.NoonSky.id,
    val nightSkyId: String = SuntileThemes.MidnightPool.id,
    val popPace: PopPace = PopPace.RELAXED,
    val musicEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
) {
    fun isNightMode(systemIsDark: Boolean): Boolean = when (appearanceMode) {
        AppearanceMode.DAY -> false
        AppearanceMode.NIGHT -> true
        AppearanceMode.SYSTEM -> systemIsDark
    }

    fun activeTileTheme(isNight: Boolean): TileTheme =
        SuntileThemes.tileThemeById(if (isNight) nightPaletteId else dayPaletteId)

    fun activeSkyTheme(isNight: Boolean): SkyTheme =
        if (isNight) SuntileThemes.nightSkyById(nightSkyId) else SuntileThemes.daySkyById(daySkyId)

    fun withActivePalette(paletteId: String, isNight: Boolean): SuntileSettings =
        if (isNight) copy(nightPaletteId = paletteId) else copy(dayPaletteId = paletteId)

    fun withActiveSky(skyId: String, isNight: Boolean): SuntileSettings =
        if (isNight) copy(nightSkyId = skyId) else copy(daySkyId = skyId)
}

class SuntilePreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): SuntileSettings = SuntileSettings(
        appearanceMode = AppearanceMode.fromId(
            prefs.getString(KEY_APPEARANCE_MODE, AppearanceMode.SYSTEM.id),
        ),
        dayPaletteId = prefs.getString(KEY_DAY_PALETTE, SuntileThemes.PalmSprings.id)
            ?: SuntileThemes.PalmSprings.id,
        nightPaletteId = prefs.getString(KEY_NIGHT_PALETTE, SuntileThemes.PalmSprings.id)
            ?: SuntileThemes.PalmSprings.id,
        daySkyId = prefs.getString(KEY_DAY_SKY, SuntileThemes.NoonSky.id)
            ?: SuntileThemes.NoonSky.id,
        nightSkyId = prefs.getString(KEY_NIGHT_SKY, SuntileThemes.MidnightPool.id)
            ?: SuntileThemes.MidnightPool.id,
        popPace = PopPace.fromId(prefs.getString(KEY_POP_PACE, PopPace.RELAXED.id)),
        musicEnabled = prefs.getBoolean(KEY_MUSIC_ENABLED, true),
        sfxEnabled = prefs.getBoolean(KEY_SFX_ENABLED, true),
        hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true),
    )

    fun save(settings: SuntileSettings) {
        prefs.edit()
            .putString(KEY_APPEARANCE_MODE, settings.appearanceMode.id)
            .putString(KEY_DAY_PALETTE, settings.dayPaletteId)
            .putString(KEY_NIGHT_PALETTE, settings.nightPaletteId)
            .putString(KEY_DAY_SKY, settings.daySkyId)
            .putString(KEY_NIGHT_SKY, settings.nightSkyId)
            .putString(KEY_POP_PACE, settings.popPace.id)
            .putBoolean(KEY_MUSIC_ENABLED, settings.musicEnabled)
            .putBoolean(KEY_SFX_ENABLED, settings.sfxEnabled)
            .putBoolean(KEY_HAPTICS_ENABLED, settings.hapticsEnabled)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "suntile_settings"
        private const val KEY_APPEARANCE_MODE = "appearance_mode"
        private const val KEY_DAY_PALETTE = "day_palette_id"
        private const val KEY_NIGHT_PALETTE = "night_palette_id"
        private const val KEY_DAY_SKY = "day_sky_id"
        private const val KEY_NIGHT_SKY = "night_sky_id"
        private const val KEY_POP_PACE = "pop_pace"
        private const val KEY_MUSIC_ENABLED = "music_enabled"
        private const val KEY_SFX_ENABLED = "sfx_enabled"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    }
}
