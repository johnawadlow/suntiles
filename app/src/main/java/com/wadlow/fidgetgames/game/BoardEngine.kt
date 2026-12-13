package com.wadlow.fidgetgames.game

import kotlin.math.abs
import kotlin.random.Random

data class GridPos(val row: Int, val col: Int) {
    fun isAdjacentTo(other: GridPos): Boolean =
        abs(row - other.row) + abs(col - other.col) == 1
}

data class Tile(
    val id: Long,
    val colorIndex: Int,
)

data class RefillStep(
    val board: List<List<Tile>>,
    val spawnedStartRows: Map<Long, Int>,
)

data class ColorMatchGroup(
    val colorIndex: Int,
    val matchSize: Int,
)

data class MatchClearMetadata(
    val colorGroups: List<ColorMatchGroup>,
    val matchSize: Int,
    val cascadeStep: Int,
    val avgColNormalized: Float,
)

class BoardEngine(
    val rows: Int = DEFAULT_ROWS,
    val cols: Int = DEFAULT_COLS,
    val colorCount: Int = DEFAULT_COLOR_COUNT,
    private val random: Random = Random.Default,
) {
    private var nextTileId: Long = 1L

    fun allocateTile(colorIndex: Int): Tile = Tile(id = nextTileId++, colorIndex = colorIndex)

    fun createPlayableBoard(): List<List<Tile>> {
        while (true) {
            val board = generateMatchFreeBoard()
            if (hasValidMove(board)) return board
        }
    }

    private fun generateMatchFreeBoard(): List<List<Tile>> {
        val grid = Array(rows) { arrayOfNulls<Tile>(cols) }
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val forbiddenLeft = if (col >= 2 &&
                    grid[row][col - 1]!!.colorIndex == grid[row][col - 2]!!.colorIndex
                ) {
                    grid[row][col - 1]!!.colorIndex
                } else {
                    -1
                }

                val forbiddenUp = if (row >= 2 &&
                    grid[row - 1][col]!!.colorIndex == grid[row - 2][col]!!.colorIndex
                ) {
                    grid[row - 1][col]!!.colorIndex
                } else {
                    -1
                }

                val candidates = (0 until colorCount).filter { it != forbiddenLeft && it != forbiddenUp }
                val chosenColor = candidates[random.nextInt(candidates.size)]
                grid[row][col] = allocateTile(chosenColor)
            }
        }
        return List(rows) { r -> List(cols) { c -> grid[r][c]!! } }
    }

    fun isInBounds(pos: GridPos): Boolean =
        pos.row in 0 until rows && pos.col in 0 until cols

    fun swap(board: List<List<Tile>>, a: GridPos, b: GridPos): List<List<Tile>> {
        require(isInBounds(a) && isInBounds(b)) { "Positions out of bounds: $a, $b" }
        require(a.isAdjacentTo(b)) { "Positions must be orthogonally adjacent: $a, $b" }

        val mutable = board.map { it.toMutableList() }
        val temp = mutable[a.row][a.col]
        mutable[a.row][a.col] = mutable[b.row][b.col]
        mutable[b.row][b.col] = temp
        return mutable
    }

    fun findMatches(board: List<List<Tile>>): Set<GridPos> {
        val matched = mutableSetOf<GridPos>()

        for (row in 0 until rows) {
            var runStart = 0
            while (runStart < cols) {
                val color = board[row][runStart].colorIndex
                var runEnd = runStart + 1
                while (runEnd < cols && board[row][runEnd].colorIndex == color) {
                    runEnd++
                }
                if (runEnd - runStart >= 3) {
                    for (c in runStart until runEnd) {
                        matched.add(GridPos(row, c))
                    }
                }
                runStart = runEnd
            }
        }

        for (col in 0 until cols) {
            var runStart = 0
            while (runStart < rows) {
                val color = board[runStart][col].colorIndex
                var runEnd = runStart + 1
                while (runEnd < rows && board[runEnd][col].colorIndex == color) {
                    runEnd++
                }
                if (runEnd - runStart >= 3) {
                    for (r in runStart until runEnd) {
                        matched.add(GridPos(r, col))
                    }
                }
                runStart = runEnd
            }
        }

        return matched
    }

    fun describeClear(
        board: List<List<Tile>>,
        matches: Set<GridPos>,
        cascadeStep: Int,
    ): MatchClearMetadata {
        require(matches.isNotEmpty()) { "Matches must not be empty" }
        val countsByColor = LinkedHashMap<Int, Int>()
        var colSum = 0
        for (pos in matches) {
            val color = board[pos.row][pos.col].colorIndex
            countsByColor[color] = (countsByColor[color] ?: 0) + 1
            colSum += pos.col
        }
        val colorGroups = countsByColor.entries
            .sortedBy { it.key }
            .map { (color, count) -> ColorMatchGroup(colorIndex = color, matchSize = count) }
        val avgColNormalized = if (cols > 1) {
            (colSum.toFloat() / matches.size) / (cols - 1).toFloat()
        } else {
            0.5f
        }
        return MatchClearMetadata(
            colorGroups = colorGroups,
            matchSize = matches.size,
            cascadeStep = cascadeStep,
            avgColNormalized = avgColNormalized.coerceIn(0f, 1f),
        )
    }

    fun isValidSwap(board: List<List<Tile>>, a: GridPos, b: GridPos): Boolean {
        if (!isInBounds(a) || !isInBounds(b) || !a.isAdjacentTo(b)) return false
        if (board[a.row][a.col].colorIndex == board[b.row][b.col].colorIndex) return false
        return findMatches(swap(board, a, b)).isNotEmpty()
    }

    fun hasValidMove(board: List<List<Tile>>): Boolean {
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val here = GridPos(row, col)
                if (col + 1 < cols && isValidSwap(board, here, GridPos(row, col + 1))) {
                    return true
                }
                if (row + 1 < rows && isValidSwap(board, here, GridPos(row + 1, col))) {
                    return true
                }
            }
        }
        return false
    }

    fun collapseAndRefill(board: List<List<Tile>>, cleared: Set<GridPos>): RefillStep {
        val columns = Array(cols) { emptyList<Tile>() }
        val spawnedStartRows = mutableMapOf<Long, Int>()

        for (col in 0 until cols) {
            val survivors = mutableListOf<Tile>()
            for (row in 0 until rows) {
                if (GridPos(row, col) !in cleared) {
                    survivors.add(board[row][col])
                }
            }
            val spawnCount = rows - survivors.size
            val spawned = List(spawnCount) { idx ->
                val tile = allocateTile(random.nextInt(colorCount))
                spawnedStartRows[tile.id] = idx - spawnCount
                tile
            }
            columns[col] = spawned + survivors
        }

        val newBoard = List(rows) { row ->
            List(cols) { col -> columns[col][row] }
        }
        return RefillStep(board = newBoard, spawnedStartRows = spawnedStartRows)
    }

    companion object {
        const val DEFAULT_ROWS = 9
        const val DEFAULT_COLS = 7
        const val DEFAULT_COLOR_COUNT = 5
    }
}
