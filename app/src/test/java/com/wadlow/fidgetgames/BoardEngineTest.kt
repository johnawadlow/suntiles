package com.wadlow.fidgetgames

import com.wadlow.fidgetgames.game.BoardEngine
import com.wadlow.fidgetgames.game.ColorMatchGroup
import com.wadlow.fidgetgames.game.GridPos
import com.wadlow.fidgetgames.game.Tile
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
    fun initialBoardHas7x9DimensionsNoMatchesAndAtLeastOneValidMove() {
        repeat(50) { seed ->
            val engine = BoardEngine(random = Random(seed))
            val board = engine.createPlayableBoard()

            assertEquals(9, engine.rows)
            assertEquals(7, engine.cols)
            assertEquals(9, board.size)
            assertTrue(board.all { it.size == 7 })

            val allTiles = board.flatten()
            assertEquals(63, allTiles.map { it.id }.toSet().size)
            assertTrue(allTiles.all { it.colorIndex in 0 until 5 })
            assertTrue("Initial board must have no matches (seed=$seed)", engine.findMatches(board).isEmpty())
            assertTrue("Initial board must have at least one valid move (seed=$seed)", engine.hasValidMove(board))
        }
    }

    @Test
    fun detectsHorizontalRunsOfThreeFourAndFive() {
        val engine = BoardEngine(random = Random(1))
        val colors = deadlockedColors().map { it.toMutableList() }
        // 3-match in row 0
        colors[0][0] = 0; colors[0][1] = 0; colors[0][2] = 0
        // 4-match in row 2
        colors[2][2] = 1; colors[2][3] = 1; colors[2][4] = 1; colors[2][5] = 1
        // 5-match in bottom row 8
        for (c in 1..5) colors[8][c] = 4

        val board = boardFromColors(engine, colors)
        val matches = engine.findMatches(board)

        val expected = setOf(
            GridPos(0, 0), GridPos(0, 1), GridPos(0, 2),
            GridPos(2, 2), GridPos(2, 3), GridPos(2, 4), GridPos(2, 5),
            GridPos(8, 1), GridPos(8, 2), GridPos(8, 3), GridPos(8, 4), GridPos(8, 5),
        )
        assertEquals(expected, matches)
    }

    @Test
    fun detectsVerticalRunsAndLTIntersectionsAcrossFull9Rows() {
        val engine = BoardEngine(random = Random(2))
        val colors = deadlockedColors().map { it.toMutableList() }

        // L-shape at top-left: row 0 cols 0..2 and col 0 rows 0..2 (color 3)
        colors[0][0] = 3; colors[0][1] = 3; colors[0][2] = 3
        colors[0][3] = 1
        colors[1][0] = 3; colors[2][0] = 3

        // T-shape anchored near bottom: row 6 cols 3..5 and col 4 rows 6..8 (color 2)
        colors[6][3] = 2; colors[6][4] = 2; colors[6][5] = 2
        colors[7][4] = 2; colors[8][4] = 2

        val board = boardFromColors(engine, colors)
        val matches = engine.findMatches(board)

        val expected = setOf(
            GridPos(0, 0), GridPos(0, 1), GridPos(0, 2), GridPos(1, 0), GridPos(2, 0),
            GridPos(6, 3), GridPos(6, 4), GridPos(6, 5), GridPos(7, 4), GridPos(8, 4),
        )
        assertEquals(expected, matches)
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

        // Rectangular bounds checks (rows 0..8, cols 0..6)
        assertTrue(engine.isInBounds(GridPos(8, 6)))
        assertFalse(engine.isInBounds(GridPos(9, 0)))
        assertFalse(engine.isInBounds(GridPos(0, 7)))

        // Adjacent swap that makes no match
        assertFalse(engine.isValidSwap(board, GridPos(0, 0), GridPos(0, 1)))
        // Same-color adjacent swap
        assertFalse(engine.isValidSwap(board, GridPos(7, 1), GridPos(7, 2)))
        // Non-adjacent / diagonal swap
        assertFalse(engine.isValidSwap(board, GridPos(6, 3), GridPos(7, 2)))
        // Out of bounds
        assertFalse(engine.isValidSwap(board, GridPos(8, 6), GridPos(9, 6)))
        assertFalse(engine.isValidSwap(board, GridPos(0, 6), GridPos(0, 7)))
    }

    @Test
    fun collapseAndRefillPreservesSurvivingIdsAndSpawnsAboveRowZero() {
        val engine = BoardEngine(random = Random(42))
        val board = boardFromColors(engine, deadlockedColors())

        // Clear 3 tiles vertically in column 2: rows 5, 6, 7
        val cleared = setOf(GridPos(5, 2), GridPos(6, 2), GridPos(7, 2))
        val clearedIds = cleared.map { board[it.row][it.col].id }.toSet()

        val oldRow0Col2 = board[0][2]
        val oldRow1Col2 = board[1][2]
        val oldRow4Col2 = board[4][2]
        val oldRow8Col2 = board[8][2]
        val untouchedTile = board[7][0]

        val step = engine.collapseAndRefill(board, cleared)
        val newBoard = step.board

        // Surviving tiles in column 2 dropped down by 3 rows, keeping exact IDs
        assertEquals(oldRow0Col2, newBoard[3][2])
        assertEquals(oldRow1Col2, newBoard[4][2])
        assertEquals(oldRow4Col2, newBoard[7][2])
        assertEquals(oldRow8Col2, newBoard[8][2])

        // Untouched columns stayed identical
        assertEquals(untouchedTile, newBoard[7][0])

        // Three new tiles spawned at rows 0, 1, 2 with negative start rows -3, -2, -1
        assertEquals(3, step.spawnedStartRows.size)
        assertEquals(-3, step.spawnedStartRows[newBoard[0][2].id])
        assertEquals(-2, step.spawnedStartRows[newBoard[1][2].id])
        assertEquals(-1, step.spawnedStartRows[newBoard[2][2].id])

        // No cleared ID reused; all 63 IDs unique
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

        // Introduce a valid move without creating a pre-existing match: swap (7, 4) <-> (8, 4)
        deadColors[8][2] = 0
        deadColors[8][3] = 0
        deadColors[7][4] = 0
        deadColors[8][4] = 3
        val playableBoard = boardFromColors(engine, deadColors)

        assertTrue(engine.findMatches(playableBoard).isEmpty())
        assertTrue("Expected at least one valid move", engine.hasValidMove(playableBoard))
    }

    @Test
    fun describeClearComputesColorsSizeCascadeAndNormalizedColumn() {
        val engine = BoardEngine(random = Random(7))
        val colors = deadlockedColors().map { it.toMutableList() }

        // Left-edge vertical 3-match in col 0 (color 1)
        colors[0][0] = 1; colors[1][0] = 1; colors[2][0] = 1
        // Right-edge vertical 4-match in col 6 (color 4)
        colors[4][6] = 4; colors[5][6] = 4; colors[6][6] = 4; colors[7][6] = 4

        val board = boardFromColors(engine, colors)

        val leftMatches = setOf(GridPos(0, 0), GridPos(1, 0), GridPos(2, 0))
        val leftMeta = engine.describeClear(board, leftMatches, cascadeStep = 1)
        assertEquals(listOf(ColorMatchGroup(colorIndex = 1, matchSize = 3)), leftMeta.colorGroups)
        assertEquals(3, leftMeta.matchSize)
        assertEquals(1, leftMeta.cascadeStep)
        assertEquals(0f, leftMeta.avgColNormalized, 0.0001f)

        val rightMatches = setOf(GridPos(4, 6), GridPos(5, 6), GridPos(6, 6), GridPos(7, 6))
        val rightMeta = engine.describeClear(board, rightMatches, cascadeStep = 2)
        assertEquals(listOf(ColorMatchGroup(colorIndex = 4, matchSize = 4)), rightMeta.colorGroups)
        assertEquals(4, rightMeta.matchSize)
        assertEquals(2, rightMeta.cascadeStep)
        assertEquals(1f, rightMeta.avgColNormalized, 0.0001f)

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
        // Average column = (0*3 + 6*4) / 7 = 24/7; normalized by (7 - 1 = 6) => 4/7
        assertEquals(4f / 7f, combinedMeta.avgColNormalized, 0.0001f)
    }
}
