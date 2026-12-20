package com.wadlow.fidgetgames

import com.wadlow.fidgetgames.game.BoardEngine
import com.wadlow.fidgetgames.game.ColorMatchGroup
import com.wadlow.fidgetgames.game.GridPos
import com.wadlow.fidgetgames.game.Tile
import com.wadlow.fidgetgames.game.TileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BoardEngineTest {

    private fun boardFromColors(engine: BoardEngine, rows: List<List<Int>>): List<List<Tile>> =
        rows.map { row -> row.map { color -> engine.allocateTile(color) } }

    private fun deadlockedColors(
        rows: Int = BoardEngine.DEFAULT_ROWS,
        cols: Int = BoardEngine.DEFAULT_COLS,
    ): List<List<Int>> =
        List(rows) { r -> List(cols) { c -> (2 * r + c) % 5 } }

    @Test
    fun initialBoardHas7x9DimensionsNoMatchesNo2x2AndAtLeastOneValidMove() {
        repeat(50) { seed ->
            val engine = BoardEngine(random = Random(seed))
            val board = engine.createPlayableBoard()

            assertEquals(9, engine.rows)
            assertEquals(7, engine.cols)
            assertEquals(9, board.size)
            assertTrue(board.all { it.size == 7 })

            val allTiles = board.flatten()
            assertEquals(63, allTiles.map { it.id }.toSet().size)
            assertTrue(allTiles.all { it.kind == TileKind.STANDARD && it.colorIndex in 0 until 5 })
            assertTrue("Initial board must have no matches (seed=$seed)", engine.findMatches(board).isEmpty())
            assertTrue("Initial board must have at least one valid move (seed=$seed)", engine.hasValidMove(board))

            for (r in 0 until engine.rows - 1) {
                for (c in 0 until engine.cols - 1) {
                    val color = board[r][c].colorIndex
                    val isSquare = board[r][c + 1].colorIndex == color &&
                        board[r + 1][c].colorIndex == color &&
                        board[r + 1][c + 1].colorIndex == color
                    assertFalse("Initial board must forbid 2x2 block at ($r,$c) (seed=$seed)", isSquare)
                }
            }
        }
    }

    @Test
    fun detectsHorizontalRunsOfThreeFourAndFiveWithoutSpawningSunburst() {
        val engine = BoardEngine(random = Random(1))
        val colors = deadlockedColors().map { it.toMutableList() }
        // 3-match in row 0
        colors[0][0] = 0; colors[0][1] = 0; colors[0][2] = 0
        // 4-match in row 2
        colors[2][2] = 1; colors[2][3] = 1; colors[2][4] = 1; colors[2][5] = 1
        // 5-match in bottom row 8
        for (c in 1..5) colors[8][c] = 4

        val board = boardFromColors(engine, colors)
        val details = engine.findMatchDetails(board)

        val expected = setOf(
            GridPos(0, 0), GridPos(0, 1), GridPos(0, 2),
            GridPos(2, 2), GridPos(2, 3), GridPos(2, 4), GridPos(2, 5),
            GridPos(8, 1), GridPos(8, 2), GridPos(8, 3), GridPos(8, 4), GridPos(8, 5),
        )
        assertEquals(expected, details.matchedPositions)
        assertEquals(expected, details.clearPositions)
        assertTrue("Line runs (including 4-in-a-row) must not spawn Sunburst", details.sunburstSpawns.isEmpty())
    }

    @Test
    fun detectsVerticalRunsAndLTIntersectionsAcrossFull9Rows() {
        val engine = BoardEngine(random = Random(2))
        val colors = deadlockedColors().map { it.toMutableList() }

        // L-shape at top-left: row 0 cols 0..2 and col 0 rows 0..2 (color 3)
        colors[0][0] = 3; colors[0][1] = 3; colors[0][2] = 3
        colors[0][3] = 1
        colors[1][0] = 3; colors[2][0] = 3
        colors[1][1] = 0 // Avoid accidental 2x2 with (0,0),(0,1),(1,0)

        // T-shape anchored near bottom: row 6 cols 3..5 and col 4 rows 6..8 (color 2)
        colors[6][3] = 2; colors[6][4] = 2; colors[6][5] = 2
        colors[7][4] = 2; colors[8][4] = 2
        colors[7][3] = 0 // Avoid accidental 2x2 with (6,3),(6,4),(7,4)

        val board = boardFromColors(engine, colors)
        val matches = engine.findMatches(board)

        val expected = setOf(
            GridPos(0, 0), GridPos(0, 1), GridPos(0, 2), GridPos(1, 0), GridPos(2, 0),
            GridPos(6, 3), GridPos(6, 4), GridPos(6, 5), GridPos(7, 4), GridPos(8, 4),
        )
        assertEquals(expected, matches)
    }

    @Test
    fun detects2x2SquareAndAppliesAnchorPriorityRules() {
        val engine = BoardEngine(random = Random(11))
        val colors = deadlockedColors().map { it.toMutableList() }
        // 2x2 block of color 0 at (3,2), (3,3), (4,2), (4,3)
        colors[3][2] = 0; colors[3][3] = 0
        colors[4][2] = 0; colors[4][3] = 0
        colors[3][4] = 2 // Prevent extending into horizontal 3-run
        val board = boardFromColors(engine, colors)

        val squareCells = setOf(GridPos(3, 2), GridPos(3, 3), GridPos(4, 2), GridPos(4, 3))

        // Priority 1: swappedPair.second inside 2x2
        val resSecond = engine.findMatchDetails(board, swappedPair = GridPos(4, 1) to GridPos(4, 2))
        assertEquals(squareCells, resSecond.matchedPositions)
        assertEquals(setOf(GridPos(4, 2)), resSecond.sunburstSpawns)
        assertEquals(squareCells - GridPos(4, 2), resSecond.clearPositions)

        // Priority 2: swappedPair.first inside 2x2 when second is outside
        val resFirst = engine.findMatchDetails(board, swappedPair = GridPos(3, 3) to GridPos(3, 4))
        assertEquals(setOf(GridPos(3, 3)), resFirst.sunburstSpawns)

        // Priority 3: cascade (swappedPair == null) -> top-left cell
        val resCascade = engine.findMatchDetails(board, swappedPair = null)
        assertEquals(setOf(GridPos(3, 2)), resCascade.sunburstSpawns)
    }

    @Test
    fun overlapping2x2And3InARowMorphsAnchorAndClearsAllOtherCells() {
        val engine = BoardEngine(random = Random(12))
        val colors = deadlockedColors().map { it.toMutableList() }
        // 2x2 at (2,1)..(3,2) plus (2,3) extending into a horizontal 3-in-a-row of color 1
        colors[2][1] = 1; colors[2][2] = 1; colors[2][3] = 1
        colors[3][1] = 1; colors[3][2] = 1
        colors[3][0] = 4 // Keep row 3 col 0 distinct from color 1
        val board = boardFromColors(engine, colors)

        val expectedAll = setOf(
            GridPos(2, 1), GridPos(2, 2), GridPos(2, 3),
            GridPos(3, 1), GridPos(3, 2),
        )
        val details = engine.findMatchDetails(board, swappedPair = GridPos(3, 3) to GridPos(3, 2))
        assertEquals(expectedAll, details.matchedPositions)
        assertEquals(setOf(GridPos(3, 2)), details.sunburstSpawns)
        assertEquals(expectedAll - GridPos(3, 2), details.clearPositions)

        val morphed = engine.applySunburstSpawns(board, details.sunburstSpawns)
        assertEquals(TileKind.SUNBURST, morphed[3][2].kind)
        assertEquals(BoardEngine.SUNBURST_COLOR_INDEX, morphed[3][2].colorIndex)
        assertEquals(board[3][2].id, morphed[3][2].id)
    }

    @Test
    fun connectedOverlapping2x2ClusterCapsAtOneSunburstWhileDisjointSpawnsTwo() {
        val engine = BoardEngine(random = Random(13))
        val colors = deadlockedColors().map { it.toMutableList() }

        // 2x3 overlapping cluster of color 2 at rows 1..2, cols 1..3 (two overlapping 2x2 blocks)
        colors[1][1] = 2; colors[1][2] = 2; colors[1][3] = 2
        colors[2][1] = 2; colors[2][2] = 2; colors[2][3] = 2

        // Disjoint 2x2 of color 4 at rows 6..7, cols 4..5
        colors[6][4] = 4; colors[6][5] = 4
        colors[7][4] = 4; colors[7][5] = 4

        val board = boardFromColors(engine, colors)
        val details = engine.findMatchDetails(board, swappedPair = null)

        assertEquals(2, details.sunburstSpawns.size)
        assertTrue(GridPos(1, 1) in details.sunburstSpawns)
        assertTrue(GridPos(6, 4) in details.sunburstSpawns)
    }

    @Test
    fun sunburstIsNeutralInColorRunsAndAlwaysValidToSwap() {
        val engine = BoardEngine(random = Random(14))
        val deadBoard = boardFromColors(engine, deadlockedColors()).map { it.toMutableList() }
        assertFalse(engine.hasValidMove(deadBoard))

        // Place a Sunburst at (4, 3) surrounded by non-matching colors
        deadBoard[4][3] = engine.allocateSunburstTile()
        // Even next to two matching tiles of color 0, Sunburst does not form a 3-run
        deadBoard[4][1] = engine.allocateTile(0)
        deadBoard[4][2] = engine.allocateTile(0)
        assertTrue(engine.findMatches(deadBoard).isEmpty())

        assertTrue(engine.isValidSwap(deadBoard, GridPos(4, 3), GridPos(4, 4)))
        assertTrue(engine.isValidSwap(deadBoard, GridPos(4, 4), GridPos(4, 3)))
        assertTrue(engine.hasValidMove(deadBoard))
    }

    @Test
    fun sunburstColorActivationClearsSunburstAndAllTargetColorTilesRadially() {
        val engine = BoardEngine(random = Random(15))
        val board = boardFromColors(engine, deadlockedColors()).map { it.toMutableList() }

        val targetColor = board[4][4].colorIndex
        board[4][3] = engine.allocateSunburstTile()
        val expectedColorPositions = mutableSetOf<GridPos>()
        for (r in 0 until engine.rows) {
            for (c in 0 until engine.cols) {
                if (board[r][c].kind == TileKind.STANDARD && board[r][c].colorIndex == targetColor) {
                    expectedColorPositions.add(GridPos(r, c))
                }
            }
        }

        val swapped = engine.swap(board, GridPos(4, 3), GridPos(4, 4))
        // After swap: Sunburst is at (4,4), target colored tile is at (4,3)
        val activation = engine.resolveSunburstActivation(swapped, GridPos(4, 3), GridPos(4, 4))

        assertFalse(activation.isTwinSunwash)
        assertEquals(1, activation.waves.size)
        assertEquals(targetColor, activation.waves[0].colorIndex)
        assertEquals(GridPos(4, 4), activation.waves[0].origin)
        assertEquals(0, activation.waves[0].waveDelayMsOffset)
        assertEquals(expectedColorPositions.size + 1, activation.clearedPositions.size)
        assertTrue(GridPos(4, 4) in activation.clearedPositions)
        assertTrue(GridPos(4, 3) in activation.clearedPositions)

        val distances = activation.waves[0].tiles.map { it.distance }
        assertEquals("Radial ripple tiles must be sorted outward by distance", distances.sorted(), distances)
    }

    @Test
    fun twinSunburstActivationClearsTwoMostPopulousColorsWith140msOffset() {
        val engine = BoardEngine(random = Random(16))
        val colors = MutableList(engine.rows) { r -> MutableList(engine.cols) { c -> (r + c) % 3 } }
        // Make color 4 clearly #1 most populous (20 tiles) and color 3 clearly #2 (15 tiles)
        var placed4 = 0
        var placed3 = 0
        for (r in 0 until engine.rows) {
            for (c in 0 until engine.cols) {
                when {
                    placed4 < 25 -> {
                        colors[r][c] = 4
                        placed4++
                    }
                    placed3 < 18 -> {
                        colors[r][c] = 3
                        placed3++
                    }
                }
            }
        }
        val board = boardFromColors(engine, colors).map { it.toMutableList() }
        board[4][3] = engine.allocateSunburstTile()
        board[4][4] = engine.allocateSunburstTile()

        val activation = engine.resolveSunburstActivation(board, GridPos(4, 3), GridPos(4, 4))

        assertTrue(activation.isTwinSunwash)
        assertEquals(2, activation.waves.size)
        assertEquals(4, activation.waves[0].colorIndex)
        assertEquals(0, activation.waves[0].waveDelayMsOffset)
        assertEquals(3, activation.waves[1].colorIndex)
        assertEquals(BoardEngine.TWIN_SUNWASH_SECOND_WAVE_OFFSET_MS, activation.waves[1].waveDelayMsOffset)
        assertTrue(GridPos(4, 3) in activation.clearedPositions)
        assertTrue(GridPos(4, 4) in activation.clearedPositions)
        assertEquals(
            2 + activation.waves[0].tiles.size + activation.waves[1].tiles.size,
            activation.clearedPositions.size,
        )
    }

    @Test
    fun validatesSwapsAndRectangularBoundsAccurately() {
        val engine = BoardEngine(random = Random(3))
        val colors = deadlockedColors().map { it.toMutableList() }
        // Place two 0s at (7, 1), (7, 2) and a third 0 at (6, 3) so swapping (6, 3) <-> (7, 3) makes a 3-match
        colors[7][1] = 0
        colors[7][2] = 0
        colors[6][3] = 0
        colors[7][3] = 4

        val board = boardFromColors(engine, colors)
        assertTrue(engine.findMatches(board).isEmpty())

        assertTrue(engine.isValidSwap(board, GridPos(6, 3), GridPos(7, 3)))
        assertTrue(engine.isValidSwap(board, GridPos(7, 3), GridPos(6, 3)))

        assertTrue(engine.isInBounds(GridPos(8, 6)))
        assertFalse(engine.isInBounds(GridPos(9, 0)))
        assertFalse(engine.isInBounds(GridPos(0, 7)))

        assertFalse(engine.isValidSwap(board, GridPos(0, 0), GridPos(0, 1)))
        assertFalse(engine.isValidSwap(board, GridPos(7, 1), GridPos(7, 2)))
        assertFalse(engine.isValidSwap(board, GridPos(6, 3), GridPos(7, 2)))
        assertFalse(engine.isValidSwap(board, GridPos(8, 6), GridPos(9, 6)))
        assertFalse(engine.isValidSwap(board, GridPos(0, 6), GridPos(0, 7)))
    }

    @Test
    fun collapseAndRefillPreservesSurvivingIdsAndSpawnsAboveRowZero() {
        val engine = BoardEngine(random = Random(42))
        val board = boardFromColors(engine, deadlockedColors())

        val cleared = setOf(GridPos(5, 2), GridPos(6, 2), GridPos(7, 2))
        val clearedIds = cleared.map { board[it.row][it.col].id }.toSet()

        val oldRow0Col2 = board[0][2]
        val oldRow1Col2 = board[1][2]
        val oldRow4Col2 = board[4][2]
        val oldRow8Col2 = board[8][2]
        val untouchedTile = board[7][0]

        val step = engine.collapseAndRefill(board, cleared)
        val newBoard = step.board

        assertEquals(oldRow0Col2, newBoard[3][2])
        assertEquals(oldRow1Col2, newBoard[4][2])
        assertEquals(oldRow4Col2, newBoard[7][2])
        assertEquals(oldRow8Col2, newBoard[8][2])
        assertEquals(untouchedTile, newBoard[7][0])

        assertEquals(3, step.spawnedStartRows.size)
        assertEquals(-3, step.spawnedStartRows[newBoard[0][2].id])
        assertEquals(-2, step.spawnedStartRows[newBoard[1][2].id])
        assertEquals(-1, step.spawnedStartRows[newBoard[2][2].id])

        val newIds = newBoard.flatten().map { it.id }.toSet()
        assertEquals(63, newIds.size)
        assertTrue(newIds.intersect(clearedIds).isEmpty())
        assertNotEquals(oldRow0Col2.id, newBoard[0][2].id)
    }

    @Test
    fun detectsDeadlockAndValidMoveRecovery() {
        val engine = BoardEngine(random = Random(99))
        val deadColors = deadlockedColors().map { it.toMutableList() }
        val deadBoard = boardFromColors(engine, deadColors)

        assertTrue(engine.findMatches(deadBoard).isEmpty())
        assertFalse("Expected zero valid moves on deadlocked board", engine.hasValidMove(deadBoard))

        deadColors[8][2] = 0
        deadColors[8][3] = 0
        deadColors[7][4] = 0
        deadColors[8][4] = 3
        val playableBoard = boardFromColors(engine, deadColors)

        assertTrue(engine.findMatches(playableBoard).isEmpty())
        assertTrue("Expected at least one valid move", engine.hasValidMove(playableBoard))
    }

    @Test
    fun describeClearComputesColorsSizeCascadeNormalizedColumnAndAvgRow() {
        val engine = BoardEngine(random = Random(7))
        val colors = deadlockedColors().map { it.toMutableList() }

        colors[0][0] = 1; colors[1][0] = 1; colors[2][0] = 1
        colors[4][6] = 4; colors[5][6] = 4; colors[6][6] = 4; colors[7][6] = 4

        val board = boardFromColors(engine, colors)

        val leftMatches = setOf(GridPos(0, 0), GridPos(1, 0), GridPos(2, 0))
        val leftMeta = engine.describeClear(board, leftMatches, cascadeStep = 1)
        assertEquals(listOf(ColorMatchGroup(colorIndex = 1, matchSize = 3)), leftMeta.colorGroups)
        assertEquals(3, leftMeta.matchSize)
        assertEquals(1, leftMeta.cascadeStep)
        assertEquals(0f, leftMeta.avgColNormalized, 0.0001f)
        assertEquals(1f, leftMeta.avgRow, 0.0001f)

        val rightMatches = setOf(GridPos(4, 6), GridPos(5, 6), GridPos(6, 6), GridPos(7, 6))
        val rightMeta = engine.describeClear(board, rightMatches, cascadeStep = 2)
        assertEquals(listOf(ColorMatchGroup(colorIndex = 4, matchSize = 4)), rightMeta.colorGroups)
        assertEquals(4, rightMeta.matchSize)
        assertEquals(2, rightMeta.cascadeStep)
        assertEquals(1f, rightMeta.avgColNormalized, 0.0001f)
        assertEquals(5.5f, rightMeta.avgRow, 0.0001f)

        val combinedMeta = engine.describeClear(board, leftMatches + rightMatches, cascadeStep = 3)
        assertEquals(
            listOf(
                ColorMatchGroup(colorIndex = 1, matchSize = 3),
                ColorMatchGroup(colorIndex = 4, matchSize = 4),
            ),
            combinedMeta.colorGroups,
        )
        assertEquals(7, combinedMeta.matchSize)
        assertEquals(3, combinedMeta.cascadeStep)
        assertEquals(4f / 7f, combinedMeta.avgColNormalized, 0.0001f)
    }
}
