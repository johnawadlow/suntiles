package com.wadlow.fidgetgames

import com.wadlow.fidgetgames.game.BoardEngine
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

    private fun deadlockedColors(size: Int = 7): List<List<Int>> =
        List(size) { r -> List(size) { c -> (2 * r + c) % 5 } }

    @Test
    fun initialBoardHasNoMatchesAndAtLeastOneValidMove() {
        repeat(50) { seed ->
            val engine = BoardEngine(random = Random(seed))
            val board = engine.createPlayableBoard()

            assertEquals(7, board.size)
            assertTrue(board.all { it.size == 7 })

            val allTiles = board.flatten()
            assertEquals(49, allTiles.map { it.id }.toSet().size)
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
        // 5-match in row 5
        for (c in 1..5) colors[5][c] = 4

        val board = boardFromColors(engine, colors)
        val matches = engine.findMatches(board)

        val expected = setOf(
            GridPos(0, 0), GridPos(0, 1), GridPos(0, 2),
            GridPos(2, 2), GridPos(2, 3), GridPos(2, 4), GridPos(2, 5),
            GridPos(5, 1), GridPos(5, 2), GridPos(5, 3), GridPos(5, 4), GridPos(5, 5),
        )
        assertEquals(expected, matches)
    }

    @Test
    fun detectsVerticalRunsAndLTIntersections() {
        val engine = BoardEngine(random = Random(2))
        val colors = deadlockedColors().map { it.toMutableList() }

        // L-shape at top-left: row 0 cols 0..2 and col 0 rows 0..2 (color 3)
        colors[0][0] = 3; colors[0][1] = 3; colors[0][2] = 3
        colors[0][3] = 1
        colors[1][0] = 3; colors[2][0] = 3

        // T-shape centered at (4, 4): row 4 cols 3..5 and col 4 rows 4..6 (color 2)
        colors[4][3] = 2; colors[4][4] = 2; colors[4][5] = 2
        colors[5][4] = 2; colors[6][4] = 2

        val board = boardFromColors(engine, colors)
        val matches = engine.findMatches(board)

        val expected = setOf(
            GridPos(0, 0), GridPos(0, 1), GridPos(0, 2), GridPos(1, 0), GridPos(2, 0),
            GridPos(4, 3), GridPos(4, 4), GridPos(4, 5), GridPos(5, 4), GridPos(6, 4),
        )
        assertEquals(expected, matches)
    }

    @Test
    fun validatesSwapsAccurately() {
        val engine = BoardEngine(random = Random(3))
        val colors = deadlockedColors().map { it.toMutableList() }
        // Place two 0s at (3, 1), (3, 2) and a third 0 at (2, 3) so swapping (2, 3) <-> (3, 3) makes a 3-match
        colors[3][1] = 0
        colors[3][2] = 0
        colors[2][3] = 0
        colors[3][3] = 4

        val board = boardFromColors(engine, colors)
        assertTrue(engine.findMatches(board).isEmpty())

        assertTrue(engine.isValidSwap(board, GridPos(2, 3), GridPos(3, 3)))
        assertTrue(engine.isValidSwap(board, GridPos(3, 3), GridPos(2, 3)))

        // Adjacent swap that makes no match
        assertFalse(engine.isValidSwap(board, GridPos(0, 0), GridPos(0, 1)))
        // Same-color adjacent swap
        assertFalse(engine.isValidSwap(board, GridPos(3, 1), GridPos(3, 2)))
        // Non-adjacent / diagonal swap
        assertFalse(engine.isValidSwap(board, GridPos(2, 3), GridPos(3, 2)))
        // Out of bounds
        assertFalse(engine.isValidSwap(board, GridPos(0, 0), GridPos(-1, 0)))
    }

    @Test
    fun collapseAndRefillPreservesSurvivingIdsAndSpawnsAboveRowZero() {
        val engine = BoardEngine(random = Random(42))
        val board = boardFromColors(engine, deadlockedColors())

        // Clear 3 tiles vertically in column 2: rows 3, 4, 5
        val cleared = setOf(GridPos(3, 2), GridPos(4, 2), GridPos(5, 2))
        val clearedIds = cleared.map { board[it.row][it.col].id }.toSet()

        val oldRow0Col2 = board[0][2]
        val oldRow1Col2 = board[1][2]
        val oldRow2Col2 = board[2][2]
        val oldRow6Col2 = board[6][2]
        val untouchedTile = board[4][0]

        val step = engine.collapseAndRefill(board, cleared)
        val newBoard = step.board

        // Surviving tiles in column 2 dropped down by 3 rows, keeping exact IDs
        assertEquals(oldRow0Col2, newBoard[3][2])
        assertEquals(oldRow1Col2, newBoard[4][2])
        assertEquals(oldRow2Col2, newBoard[5][2])
        assertEquals(oldRow6Col2, newBoard[6][2])

        // Untouched columns stayed identical
        assertEquals(untouchedTile, newBoard[4][0])

        // Three new tiles spawned at rows 0, 1, 2 with negative start rows -3, -2, -1
        assertEquals(3, step.spawnedStartRows.size)
        assertEquals(-3, step.spawnedStartRows[newBoard[0][2].id])
        assertEquals(-2, step.spawnedStartRows[newBoard[1][2].id])
        assertEquals(-1, step.spawnedStartRows[newBoard[2][2].id])

        // No cleared ID reused; all 49 IDs unique
        val newIds = newBoard.flatten().map { it.id }.toSet()
        assertEquals(49, newIds.size)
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

        // Introduce a valid move without creating a pre-existing match: swap (4, 4) <-> (5, 4)
        deadColors[5][2] = 0
        deadColors[5][3] = 0
        deadColors[4][4] = 0
        deadColors[5][4] = 3
        val playableBoard = boardFromColors(engine, deadColors)

        assertTrue(engine.findMatches(playableBoard).isEmpty())
        assertTrue("Expected at least one valid move", engine.hasValidMove(playableBoard))
    }
}
