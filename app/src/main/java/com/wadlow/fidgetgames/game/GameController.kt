package com.wadlow.fidgetgames.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class VisualTile(
    val id: Long,
    val colorIndex: Int,
    val row: Int,
    val col: Int,
    val initialRow: Float = row.toFloat(),
    val isClearing: Boolean = false,
)

data class InvalidNudge(
    val tileAId: Long,
    val tileBId: Long,
    val dx: Float,
    val dy: Float,
)

class GameController(
    private val scope: CoroutineScope,
    private val onTileSelect: () -> Unit = {},
    private val onSwapCommit: () -> Unit = {},
    private val onInvalidNudgeApex: () -> Unit = {},
    private val onMatchClear: (
        colorGroups: List<ColorMatchGroup>,
        cascadeStep: Int,
        avgColNormalized: Float,
    ) -> Unit = { _, _, _ -> },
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

    var moveDurationMs by mutableIntStateOf(SWAP_DURATION_MS)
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
                moveDurationMs = SWAP_DURATION_MS
                board = engine.swap(board, a, b)
                visualTiles = toVisualTiles(board)
                delay(SWAP_DURATION_MS.toLong())

                var cascadeStep = 0
                while (true) {
                    val matches = engine.findMatches(board)
                    if (matches.isEmpty()) break
                    cascadeStep++

                    val clear = engine.describeClear(board, matches, cascadeStep)
                    onMatchClear(
                        clear.colorGroups,
                        clear.cascadeStep,
                        clear.avgColNormalized,
                    )
                    visualTiles = toVisualTiles(board, clearing = matches)
                    delay(CLEAR_DURATION_MS.toLong())

                    moveDurationMs = DROP_DURATION_MS
                    val refill = engine.collapseAndRefill(board, matches)
                    board = refill.board
                    visualTiles = toVisualTiles(board, spawnedStartRows = refill.spawnedStartRows)
                    delay(DROP_SETTLE_MS.toLong())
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

    private fun toVisualTiles(
        grid: List<List<Tile>>,
        clearing: Set<GridPos> = emptySet(),
        spawnedStartRows: Map<Long, Int> = emptyMap(),
    ): List<VisualTile> = buildList(engine.rows * engine.cols) {
        for (row in grid.indices) {
            for (col in grid[row].indices) {
                val tile = grid[row][col]
                add(
                    VisualTile(
                        id = tile.id,
                        colorIndex = tile.colorIndex,
                        row = row,
                        col = col,
                        initialRow = spawnedStartRows[tile.id]?.toFloat() ?: row.toFloat(),
                        isClearing = GridPos(row, col) in clearing,
                    )
                )
            }
        }
    }

    companion object {
        const val SWAP_DURATION_MS = 170
        const val CLEAR_DURATION_MS = 180
        const val DROP_DURATION_MS = 200
        private const val DROP_SETTLE_MS = 215
        private const val INVALID_NUDGE_HALF_MS = 140
        private const val INVALID_NUDGE_DISTANCE = 0.42f
        private const val DEADLOCK_PAUSE_MS = 350
        private const val DEADLOCK_FADE_MS = 220
    }
}
