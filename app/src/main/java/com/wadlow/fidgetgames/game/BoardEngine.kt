package com.wadlow.fidgetgames.game

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

enum class TileKind {
    STANDARD,
    SUNBURST,
}

data class GridPos(val row: Int, val col: Int) {
    fun isAdjacentTo(other: GridPos): Boolean =
        abs(row - other.row) + abs(col - other.col) == 1
}

data class Tile(
    val id: Long,
    val colorIndex: Int,
    val kind: TileKind = TileKind.STANDARD,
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
    val avgRow: Float = 4f,
)

data class MatchResult(
    val matchedPositions: Set<GridPos>,
    val clearPositions: Set<GridPos>,
    val sunburstSpawns: Set<GridPos>,
)

data class RippleTile(
    val pos: GridPos,
    val distance: Float,
)

data class RippleWave(
    val colorIndex: Int,
    val origin: GridPos,
    val tiles: List<RippleTile>,
    val waveDelayMsOffset: Int,
)

data class SunburstActivation(
    val clearedPositions: Set<GridPos>,
    val waves: List<RippleWave>,
    val isTwinSunwash: Boolean,
)

class BoardEngine(
    val rows: Int = DEFAULT_ROWS,
    val cols: Int = DEFAULT_COLS,
    val colorCount: Int = DEFAULT_COLOR_COUNT,
    private val random: Random = Random.Default,
) {
    private var nextTileId: Long = 1L

    fun allocateTile(colorIndex: Int): Tile =
        Tile(id = nextTileId++, colorIndex = colorIndex, kind = TileKind.STANDARD)

    fun allocateSunburstTile(): Tile =
        Tile(id = nextTileId++, colorIndex = SUNBURST_COLOR_INDEX, kind = TileKind.SUNBURST)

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

                val forbiddenSquare = if (row >= 1 && col >= 1) {
                    val tl = grid[row - 1][col - 1]!!.colorIndex
                    val tr = grid[row - 1][col]!!.colorIndex
                    val bl = grid[row][col - 1]!!.colorIndex
                    if (tl == tr && tl == bl) tl else -1
                } else {
                    -1
                }

                val candidates = (0 until colorCount).filter {
                    it != forbiddenLeft && it != forbiddenUp && it != forbiddenSquare
                }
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

    fun findMatches(board: List<List<Tile>>): Set<GridPos> =
        findMatchDetails(board).matchedPositions

    fun findMatchDetails(
        board: List<List<Tile>>,
        swappedPair: Pair<GridPos, GridPos>? = null,
    ): MatchResult {
        val matched = mutableSetOf<GridPos>()

        for (row in 0 until rows) {
            var runStart = 0
            while (runStart < cols) {
                val startTile = board[row][runStart]
                if (startTile.kind != TileKind.STANDARD) {
                    runStart++
                    continue
                }
                val color = startTile.colorIndex
                var runEnd = runStart + 1
                while (runEnd < cols) {
                    val next = board[row][runEnd]
                    if (next.kind == TileKind.STANDARD && next.colorIndex == color) {
                        runEnd++
                    } else {
                        break
                    }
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
                val startTile = board[runStart][col]
                if (startTile.kind != TileKind.STANDARD) {
                    runStart++
                    continue
                }
                val color = startTile.colorIndex
                var runEnd = runStart + 1
                while (runEnd < rows) {
                    val next = board[runEnd][col]
                    if (next.kind == TileKind.STANDARD && next.colorIndex == color) {
                        runEnd++
                    } else {
                        break
                    }
                }
                if (runEnd - runStart >= 3) {
                    for (r in runStart until runEnd) {
                        matched.add(GridPos(r, col))
                    }
                }
                runStart = runEnd
            }
        }

        data class SquareBlock(val colorIndex: Int, val cells: Set<GridPos>)

        val squares = mutableListOf<SquareBlock>()
        for (row in 0 until rows - 1) {
            for (col in 0 until cols - 1) {
                val tl = board[row][col]
                if (tl.kind != TileKind.STANDARD) continue
                val color = tl.colorIndex
                val tr = board[row][col + 1]
                val bl = board[row + 1][col]
                val br = board[row + 1][col + 1]
                if (tr.kind == TileKind.STANDARD && tr.colorIndex == color &&
                    bl.kind == TileKind.STANDARD && bl.colorIndex == color &&
                    br.kind == TileKind.STANDARD && br.colorIndex == color
                ) {
                    val cells = setOf(
                        GridPos(row, col),
                        GridPos(row, col + 1),
                        GridPos(row + 1, col),
                        GridPos(row + 1, col + 1),
                    )
                    squares.add(SquareBlock(color, cells))
                    matched.addAll(cells)
                }
            }
        }

        val sunburstSpawns = mutableSetOf<GridPos>()
        if (squares.isNotEmpty()) {
            val visited = BooleanArray(squares.size)
            val queue = ArrayDeque<Int>()

            for (i in squares.indices) {
                if (visited[i]) continue
                visited[i] = true
                queue.add(i)
                val clusterColor = squares[i].colorIndex
                val clusterCells = mutableSetOf<GridPos>()

                while (queue.isNotEmpty()) {
                    val idx = queue.removeFirst()
                    val current = squares[idx]
                    clusterCells.addAll(current.cells)
                    for (j in squares.indices) {
                        if (!visited[j] && squares[j].colorIndex == clusterColor) {
                            if (squares[j].cells.any { it in current.cells }) {
                                visited[j] = true
                                queue.add(j)
                            }
                        }
                    }
                }

                val anchor = when {
                    swappedPair != null && swappedPair.second in clusterCells -> swappedPair.second
                    swappedPair != null && swappedPair.first in clusterCells -> swappedPair.first
                    else -> clusterCells.minWith(compareBy<GridPos> { it.row }.thenBy { it.col })
                }
                sunburstSpawns.add(anchor)
            }
        }

        return MatchResult(
            matchedPositions = matched,
            clearPositions = matched - sunburstSpawns,
            sunburstSpawns = sunburstSpawns,
        )
    }

    fun isSunburstSwap(board: List<List<Tile>>, a: GridPos, b: GridPos): Boolean {
        if (!isInBounds(a) || !isInBounds(b) || !a.isAdjacentTo(b)) return false
        return board[a.row][a.col].kind == TileKind.SUNBURST ||
            board[b.row][b.col].kind == TileKind.SUNBURST
    }

    fun resolveSunburstActivation(
        boardAfterSwap: List<List<Tile>>,
        posA: GridPos,
        posB: GridPos,
    ): SunburstActivation {
        val tileA = boardAfterSwap[posA.row][posA.col]
        val tileB = boardAfterSwap[posB.row][posB.col]
        require(tileA.kind == TileKind.SUNBURST || tileB.kind == TileKind.SUNBURST) {
            "Expected at least one SUNBURST tile at $posA or $posB"
        }

        val cleared = mutableSetOf<GridPos>()
        val waves = mutableListOf<RippleWave>()

        if (tileA.kind == TileKind.SUNBURST && tileB.kind == TileKind.SUNBURST) {
            cleared.add(posA)
            cleared.add(posB)

            val counts = IntArray(colorCount)
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val t = boardAfterSwap[r][c]
                    if (t.kind == TileKind.STANDARD && t.colorIndex in 0 until colorCount) {
                        counts[t.colorIndex]++
                    }
                }
            }

            val topColors = (0 until colorCount)
                .filter { counts[it] > 0 }
                .sortedWith(compareByDescending<Int> { counts[it] }.thenBy { it })
                .take(2)

            topColors.forEachIndexed { waveIdx, colorIdx ->
                val origin = if (waveIdx == 0) posB else posA
                val offsetMs = if (waveIdx == 0) 0 else TWIN_SUNWASH_SECOND_WAVE_OFFSET_MS
                val waveTiles = collectColorTilesRadially(boardAfterSwap, colorIdx, origin)
                for (rt in waveTiles) cleared.add(rt.pos)
                waves.add(
                    RippleWave(
                        colorIndex = colorIdx,
                        origin = origin,
                        tiles = waveTiles,
                        waveDelayMsOffset = offsetMs,
                    )
                )
            }

            return SunburstActivation(
                clearedPositions = cleared,
                waves = waves,
                isTwinSunwash = true,
            )
        }

        val sunburstPos = if (tileA.kind == TileKind.SUNBURST) posA else posB
        val targetTile = if (tileA.kind == TileKind.SUNBURST) tileB else tileA
        cleared.add(sunburstPos)

        val waveTiles = collectColorTilesRadially(boardAfterSwap, targetTile.colorIndex, sunburstPos)
        for (rt in waveTiles) cleared.add(rt.pos)
        waves.add(
            RippleWave(
                colorIndex = targetTile.colorIndex,
                origin = sunburstPos,
                tiles = waveTiles,
                waveDelayMsOffset = 0,
            )
        )

        return SunburstActivation(
            clearedPositions = cleared,
            waves = waves,
            isTwinSunwash = false,
        )
    }

    private fun collectColorTilesRadially(
        board: List<List<Tile>>,
        targetColor: Int,
        origin: GridPos,
    ): List<RippleTile> {
        val result = mutableListOf<RippleTile>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val tile = board[r][c]
                if (tile.kind == TileKind.STANDARD && tile.colorIndex == targetColor) {
                    val dist = hypot((r - origin.row).toDouble(), (c - origin.col).toDouble()).toFloat()
                    result.add(RippleTile(GridPos(r, c), dist))
                }
            }
        }
        result.sortWith(
            compareBy<RippleTile> { it.distance }
                .thenBy { it.pos.row }
                .thenBy { it.pos.col }
        )
        return result
    }

    fun applySunburstSpawns(
        board: List<List<Tile>>,
        spawns: Set<GridPos>,
    ): List<List<Tile>> {
        if (spawns.isEmpty()) return board
        return List(rows) { r ->
            List(cols) { c ->
                val pos = GridPos(r, c)
                val tile = board[r][c]
                if (pos in spawns) {
                    tile.copy(colorIndex = SUNBURST_COLOR_INDEX, kind = TileKind.SUNBURST)
                } else {
                    tile
                }
            }
        }
    }

    fun describeClear(
        board: List<List<Tile>>,
        matches: Set<GridPos>,
        cascadeStep: Int,
    ): MatchClearMetadata {
        require(matches.isNotEmpty()) { "Matches must not be empty" }
        val countsByColor = LinkedHashMap<Int, Int>()
        var colSum = 0
        var rowSum = 0
        for (pos in matches) {
            val tile = board[pos.row][pos.col]
            if (tile.kind == TileKind.STANDARD && tile.colorIndex >= 0) {
                countsByColor[tile.colorIndex] = (countsByColor[tile.colorIndex] ?: 0) + 1
            }
            colSum += pos.col
            rowSum += pos.row
        }
        val colorGroups = countsByColor.entries
            .sortedBy { it.key }
            .map { (color, count) -> ColorMatchGroup(colorIndex = color, matchSize = count) }
        val avgColNormalized = if (cols > 1) {
            (colSum.toFloat() / matches.size) / (cols - 1).toFloat()
        } else {
            0.5f
        }
        val avgRow = rowSum.toFloat() / matches.size.toFloat()
        return MatchClearMetadata(
            colorGroups = colorGroups,
            matchSize = matches.size,
            cascadeStep = cascadeStep,
            avgColNormalized = avgColNormalized.coerceIn(0f, 1f),
            avgRow = avgRow,
        )
    }

    fun isValidSwap(board: List<List<Tile>>, a: GridPos, b: GridPos): Boolean {
        if (!isInBounds(a) || !isInBounds(b) || !a.isAdjacentTo(b)) return false
        val tileA = board[a.row][a.col]
        val tileB = board[b.row][b.col]
        if (tileA.kind == TileKind.SUNBURST || tileB.kind == TileKind.SUNBURST) return true
        if (tileA.colorIndex == tileB.colorIndex) return false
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

    fun collapseAndRefill(
        board: List<List<Tile>>,
        cleared: Set<GridPos>,
        sunburstSpawns: Set<GridPos> = emptySet(),
    ): RefillStep {
        val effectiveBoard = applySunburstSpawns(board, sunburstSpawns)
        val effectiveCleared = if (sunburstSpawns.isEmpty()) cleared else cleared - sunburstSpawns

        val columns = Array(cols) { emptyList<Tile>() }
        val spawnedStartRows = mutableMapOf<Long, Int>()

        for (col in 0 until cols) {
            val survivors = mutableListOf<Tile>()
            for (row in 0 until rows) {
                if (GridPos(row, col) !in effectiveCleared) {
                    survivors.add(effectiveBoard[row][col])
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
        const val SUNBURST_COLOR_INDEX = -1
        const val TWIN_SUNWASH_SECOND_WAVE_OFFSET_MS = 140
    }
}
