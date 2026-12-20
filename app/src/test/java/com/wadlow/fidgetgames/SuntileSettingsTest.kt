package com.wadlow.fidgetgames

import com.wadlow.fidgetgames.game.GameController
import com.wadlow.fidgetgames.game.GridPos
import com.wadlow.fidgetgames.ui.AppearanceMode
import com.wadlow.fidgetgames.ui.CeramicSwatch
import com.wadlow.fidgetgames.ui.PopPace
import com.wadlow.fidgetgames.ui.SuntileSettings
import com.wadlow.fidgetgames.ui.SuntileThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuntileSettingsTest {

    @Test
    fun appearanceModeResolvesSystemDayAndNightAccurately() {
        val defaults = SuntileSettings()
        assertEquals(AppearanceMode.SYSTEM, defaults.appearanceMode)
        assertEquals(PopPace.RELAXED, defaults.popPace)
        assertTrue(defaults.musicEnabled)
        assertTrue(defaults.sfxEnabled)
        assertTrue(defaults.hapticsEnabled)

        assertFalse(defaults.isNightMode(systemIsDark = false))
        assertTrue(defaults.isNightMode(systemIsDark = true))

        val forcedDay = defaults.copy(appearanceMode = AppearanceMode.DAY)
        assertFalse(forcedDay.isNightMode(systemIsDark = true))

        val forcedNight = defaults.copy(appearanceMode = AppearanceMode.NIGHT)
        assertTrue(forcedNight.isNightMode(systemIsDark = false))
    }

    @Test
    fun dayAndNightPalettesAndSkiesPersistIndependently() {
        val settings = SuntileSettings()
            .withActivePalette(SuntileThemes.HeathKiln.id, isNight = false)
            .withActiveSky(SuntileThemes.GoldenHour.id, isNight = false)
            .withActivePalette(SuntileThemes.MoonlitCactus.id, isNight = true)
            .withActiveSky(SuntileThemes.WalnutLounge.id, isNight = true)

        assertEquals(SuntileThemes.HeathKiln.id, settings.activeTileTheme(isNight = false).id)
        assertEquals(SuntileThemes.GoldenHour.id, settings.activeSkyTheme(isNight = false).id)
        assertTrue(settings.activeSkyTheme(isNight = false).lightSystemBars)

        assertEquals(SuntileThemes.MoonlitCactus.id, settings.activeTileTheme(isNight = true).id)
        assertEquals(SuntileThemes.WalnutLounge.id, settings.activeSkyTheme(isNight = true).id)
        assertFalse(settings.activeSkyTheme(isNight = true).lightSystemBars)
    }

    @Test
    fun nightCeramicFootingIsDeeperThanDayAndAllNightPalettesHaveVelvetTwins() {
        for (theme in SuntileThemes.allTileThemes) {
            assertEquals(5, theme.dayColors.size)
            assertEquals(5, theme.nightColors.size)
            assertNotEquals(
                "Night Velvet palette ${theme.displayName} must differ from Day glaze",
                theme.dayColors,
                theme.nightColors,
            )
        }

        val sampleBase = SuntileThemes.PalmSprings.colorFor(0, isNight = false)
        val daySwatch = CeramicSwatch.fromBase(sampleBase, isNight = false)
        val nightSwatch = CeramicSwatch.fromBase(sampleBase, isNight = true)
        assertTrue(
            "Night footing (-28%) must be darker than Day footing (-16%)",
            nightSwatch.footing.red < daySwatch.footing.red &&
                nightSwatch.footing.blue < daySwatch.footing.blue,
        )
    }

    @Test
    fun popPaceTimingsAndOneByOneMatchStaggerMatchIteration31() {
        assertEquals(55, PopPace.CRISP.matchTileStepMs)
        assertEquals(55, PopPace.CRISP.strumMs)
        assertEquals(240, PopPace.CRISP.clearTotalMs)
        assertEquals(250, PopPace.CRISP.dropSettleMs)
        assertEquals(385, PopPace.CRISP.maxMatchStaggerMs)

        assertEquals(85, PopPace.RELAXED.matchTileStepMs)
        assertEquals(85, PopPace.RELAXED.strumMs)
        assertEquals(360, PopPace.RELAXED.clearTotalMs)
        assertEquals(370, PopPace.RELAXED.dropSettleMs)
        assertEquals(510, PopPace.RELAXED.maxMatchStaggerMs)

        assertEquals(120, PopPace.SLOW_DRIFT.matchTileStepMs)
        assertEquals(120, PopPace.SLOW_DRIFT.strumMs)
        assertEquals(470, PopPace.SLOW_DRIFT.clearTotalMs)
        assertEquals(480, PopPace.SLOW_DRIFT.dropSettleMs)
        assertEquals(660, PopPace.SLOW_DRIFT.maxMatchStaggerMs)
    }

    @Test
    fun buildMatchClearDelaysStaggersConnectedClustersSequentiallyAndCapsCleanly() {
        // Disjoint horizontal 4-match + vertical 3-match
        val horiz = setOf(GridPos(2, 1), GridPos(2, 2), GridPos(2, 3), GridPos(2, 4))
        val vert = setOf(GridPos(5, 6), GridPos(6, 6), GridPos(7, 6))
        val delays = GameController.buildMatchClearDelays(horiz + vert, PopPace.RELAXED)

        assertEquals(0, delays[GridPos(2, 1)])
        assertEquals(85, delays[GridPos(2, 2)])
        assertEquals(170, delays[GridPos(2, 3)])
        assertEquals(255, delays[GridPos(2, 4)])

        assertEquals(0, delays[GridPos(5, 6)])
        assertEquals(85, delays[GridPos(6, 6)])
        assertEquals(170, delays[GridPos(7, 6)])

        // Large connected cluster caps at maxMatchStaggerMs
        val bigRun = (0..8).map { GridPos(it, 0) }.toSet()
        val capped = GameController.buildMatchClearDelays(bigRun, PopPace.RELAXED)
        assertEquals(PopPace.RELAXED.maxMatchStaggerMs, capped[GridPos(8, 0)])
    }
}
