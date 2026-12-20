package com.wadlow.fidgetgames.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wadlow.fidgetgames.ui.PopPace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class VisualTile(
    val id: Long,
    val colorIndex: Int,
    val kind: TileKind = TileKind.STANDARD,
    val row: Int,
    val col: Int,
    val initialRow: Float = row.toFloat(),
    val isClearing: Boolean = false,
    val clearDelayMs: Int = 0,
    val isJustForged: Boolean = false,
)

data class InvalidNudge(
    val tileAId: Long,
    val tileBId: Long,
    val dx: Float,
    val dy: Float,
)

class GameController(
    private val scope: CoroutineScope,
    private val popPaceProvider: () -> PopPace = { PopPace.RELAXED },
    private val onTileSelect: () -> Unit = {},
    private val onSwapCommit: () -> Unit = {},
    private val onInvalidNudgeApex: () -> Unit = {},
    private val onMatchClear: (
        clear: MatchClearMetadata,
        strumMs: Int,
    ) -> Unit = { _, _ -> },
    private val onSunburstActivate: (
        activation: SunburstActivation,
        rippleStepMs: Int,
    ) -> Unit = { _, _ -> },
    private val engine: BoardEngine = BoardEngine(),
) {
    val gridRows: Int get() = engine.rows
    val gridCols: Int get() = engine.cols

    private var board: List<List<Tile>> = engine.createPlayableBoard()

    var visualTiles by mutableStateOf(toVisualTiles(board))
        private set

    var selectedPos by mutableStateOf<GridPos?>(null)
        private set

    var isBusy by mutableStateOf(false)
        private set

    var moveDurationMs by mutableIntStateOf(popPaceProvider().swapMs)
        private set

    var invalidNudge by mutableStateOf<InvalidNudge?>(null)
        private set

    val nudgeProgress = Animatable(0f)
    val boardAlpha = Animatable(1f)

    fun onTileTap(pos: GridPos) {
        if (isBusy || !engine.isInBounds(pos)) return
        val current = selectedPos
        when {
            current == null -> {
                selectedPos = pos
                onTileSelect()
            }
            current == pos -> selectedPos = null
            current.isAdjacentTo(pos) -> {
                selectedPos = null
                attemptSwap(current, pos)
            }
            else -> {
                selectedPos = pos
                onTileSelect()
            }
        }
    }

    fun onDirectionalFlick(from: GridPos, to: GridPos) {
        if (isBusy || !engine.isInBounds(from) || !engine.isInBounds(to)) return
        if (!from.isAdjacentTo(to)) return
        selectedPos = null
        attemptSwap(from, to)
    }

    private fun attemptSwap(a: GridPos, b: GridPos) {
        if (isBusy) return
        if (engine.isValidSwap(board, a, b)) {
            runValidSwapAndCascade(a, b)
        } else {
            runInvalidNudge(a, b)
        }
    }

    private fun runInvalidNudge(a: GridPos, b: GridPos) {
        isBusy = true
        val tileA = board[a.row][a.col]
        val tileB = board[b.row][b.col]
        invalidNudge = InvalidNudge(
            tileAId = tileA.id,
            tileBId = tileB.id,
            dx = (b.col - a.col).toFloat(),
            dy = (b.row - a.row).toFloat(),
        )
        scope.launch {
            try {
                nudgeProgress.snapTo(0f)
                nudgeProgress.animateTo(
                    targetValue = INVALID_NUDGE_DISTANCE,
                    animationSpec = tween(INVALID_NUDGE_HALF_MS, easing = FastOutSlowInEasing),
                )
                onInvalidNudgeApex()
                nudgeProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(INVALID_NUDGE_HALF_MS, easing = FastOutSlowInEasing),
                )
            } finally {
                invalidNudge = null
                isBusy = false
            }
        }
    }

    private fun runValidSwapAndCascade(a: GridPos, b: GridPos) {
        isBusy = true
        onSwapCommit()
        scope.launch {
            try {
                val initialPace = popPaceProvider()
                val wasSunburstSwap = engine.isSunburstSwap(board, a, b)

                moveDurationMs = initialPace.swapMs
                board = engine.swap(board, a, b)
                visualTiles = toVisualTiles(board)
                delay(initialPace.swapMs.toLong())

                var cascadeStep = 0
                var swappedPair: Pair<GridPos, GridPos>? = a to b

                if (wasSunburstSwap) {
                    val pace = popPaceProvider()
                    val activation = engine.resolveSunburstActivation(board, a, b)
                    val clearDelays = buildRippleDelays(activation, pace)
                    val maxDelayMs = clearDelays.values.maxOrNull() ?: 0

                    onSunburstActivate(activation, pace.rippleStepMs)
                    visualTiles = toVisualTiles(
                        grid = board,
                        clearing = activation.clearedPositions,
                        clearDelays = clearDelays,
                    )
                    delay((maxDelayMs + pace.clearTotalMs).toLong())

                    moveDurationMs = pace.dropMs
                    val refill = engine.collapseAndRefill(board, activation.clearedPositions)
                    board = refill.board
                    visualTiles = toVisualTiles(board, spawnedStartRows = refill.spawnedStartRows)
                    delay(pace.dropSettleMs.toLong())

                    cascadeStep = 1
                    swappedPair = null
                }

                while (true) {
                    val matchDetails = engine.findMatchDetails(board, swappedPair)
                    if (matchDetails.matchedPositions.isEmpty()) break
                    swappedPair = null
                    cascadeStep++

                    val pace = popPaceProvider()
                    val clearMeta = engine.describeClear(board, matchDetails.matchedPositions, cascadeStep)

                    if (matchDetails.sunburstSpawns.isNotEmpty()) {
                        board = engine.applySunburstSpawns(board, matchDetails.sunburstSpawns)
                    }

                    val clearDelays = buildMatchClearDelays(matchDetails.clearPositions, pace)
                    val maxClearDelayMs = clearDelays.values.maxOrNull() ?: 0

                    onMatchClear(clearMeta, pace.strumMs)
                    visualTiles = toVisualTiles(
                        grid = board,
                        clearing = matchDetails.clearPositions,
                        clearDelays = clearDelays,
                        forged = matchDetails.sunburstSpawns,
                    )
                    delay((maxClearDelayMs + pace.clearTotalMs).toLong())

                    moveDurationMs = pace.dropMs
                    val refill = engine.collapseAndRefill(board, matchDetails.clearPositions)
                    board = refill.board
                    visualTiles = toVisualTiles(board, spawnedStartRows = refill.spawnedStartRows)
                    delay(pace.dropSettleMs.toLong())
                }

                if (!engine.hasValidMove(board)) {
                    delay(DEADLOCK_PAUSE_MS.toLong())
                    boardAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(DEADLOCK_FADE_MS, easing = FastOutSlowInEasing),
                    )
                    board = engine.createPlayableBoard()
                    visualTiles = toVisualTiles(board)
                    boardAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(DEADLOCK_FADE_MS, easing = FastOutSlowInEasing),
                    )
                }
            } finally {
                isBusy = false
            }
        }
    }

    private fun buildRippleDelays(
        activation: SunburstActivation,
        pace: PopPace,
    ): Map<GridPos, Int> {
        val delays = HashMap<GridPos, Int>(activation.clearedPositions.size)
        for (pos in activation.clearedPositions) {
            delays[pos] = 0
        }
        for (wave in activation.waves) {
            for (rt in wave.tiles) {
                val ringDelay = (rt.distance * pace.rippleStepMs).toInt().coerceAtMost(pace.maxRippleMs)
                delays[rt.pos] = wave.waveDelayMsOffset + ringDelay
            }
        }
        return delays
    }

    private fun toVisualTiles(
        grid: List<List<Tile>>,
        clearing: Set<GridPos> = emptySet(),
        clearDelays: Map<GridPos, Int> = emptyMap(),
        forged: Set<GridPos> = emptySet(),
        spawnedStartRows: Map<Long, Int> = emptyMap(),
    ): List<VisualTile> = buildList(engine.rows * engine.cols) {
        for (row in grid.indices) {
            for (col in grid[row].indices) {
                val tile = grid[row][col]
                val pos = GridPos(row, col)
                add(
                    VisualTile(
                        id = tile.id,
                        colorIndex = tile.colorIndex,
                        kind = tile.kind,
                        row = row,
                        col = col,
                        initialRow = spawnedStartRows[tile.id]?.toFloat() ?: row.toFloat(),
                        isClearing = pos in clearing,
                        clearDelayMs = clearDelays[pos] ?: 0,
                        isJustForged = pos in forged,
                    )
                )
            }
        }
    }

    companion object {
        private const val INVALID_NUDGE_HALF_MS = 140
        private const val INVALID_NUDGE_DISTANCE = 0.42f
        private const val DEADLOCK_PAUSE_MS = 350
        private const val DEADLOCK_FADE_MS = 220

        internal fun buildMatchClearDelays(
            clearPositions: Set<GridPos>,
            pace: PopPace,
        ): Map<GridPos, Int> {
            if (clearPositions.isEmpty()) return emptyMap()
            val delays = HashMap<GridPos, Int>(clearPositions.size)
            val unvisited = clearPositions.toMutableSet()
            val queue = ArrayDeque<GridPos>()

            while (unvisited.isNotEmpty()) {
                val seed = unvisited.first()
                unvisited.remove(seed)
                queue.add(seed)
                val cluster = mutableListOf<GridPos>()

                while (queue.isNotEmpty()) {
                    val cur = queue.removeFirst()
                    cluster.add(cur)
                    val neighbors = arrayOf(
                        GridPos(cur.row - 1, cur.col),
                        GridPos(cur.row + 1, cur.col),
                        GridPos(cur.row, cur.col - 1),
                        GridPos(cur.row, cur.col + 1),
                    )
                    for (n in neighbors) {
                        if (unvisited.remove(n)) {
                            queue.add(n)
                        }
                    }
                }

                cluster.sortWith(compareBy<GridPos> { it.row }.thenBy { it.col })
                for (index in cluster.indices) {
                    val delayMs = (index * pace.matchTileStepMs).coerceAtMost(pace.maxMatchStaggerMs)
                    delays[cluster[index]] = delayMs
                }
            }

            return delays
        }
    }
}
