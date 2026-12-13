package com.wadlow.fidgetgames.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.wadlow.fidgetgames.game.GameController
import com.wadlow.fidgetgames.game.GridPos
import com.wadlow.fidgetgames.game.InvalidNudge
import com.wadlow.fidgetgames.game.VisualTile
import kotlinx.coroutines.launch
import kotlin.math.abs

private val HorizontalMargin = 16.dp
private val TileGutter = 6.dp
private val TileCornerRadius = 10.dp
private val SelectionBleed = 6.dp
private const val VerticalCenterBias = 0.56f
private const val FlickThresholdFraction = 0.30f

@Composable
fun FidgetBoardScreen() {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val haptics = remember(view) { FidgetHaptics(view) }
    val controller = remember(scope, haptics) {
        GameController(
            scope = scope,
            onSwapCommitHaptic = haptics::onSwapCommit,
            onMatchClearHaptic = haptics::onMatchClear,
        )
    }

    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val topInset = safeInsets.calculateTopPadding()
    val bottomInset = safeInsets.calculateBottomPadding()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(FidgetPalette.Canvas),
    ) {
        val gridSize = controller.gridSize
        val availableWidth = (maxWidth - HorizontalMargin * 2).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - topInset - bottomInset - 32.dp).coerceAtLeast(0.dp)
        val boardSize = minOf(availableWidth, availableHeight)
        val tileSize = (boardSize - TileGutter * (gridSize - 1)) / gridSize

        val minTop = topInset + 16.dp
        val maxTop = (maxHeight - bottomInset - 16.dp - boardSize).coerceAtLeast(minTop)
        val desiredTop = maxHeight * VerticalCenterBias - boardSize / 2f
        val boardTop = desiredTop.coerceIn(minTop, maxTop)

        val density = LocalDensity.current
        val tileSizePx = with(density) { tileSize.toPx() }
        val gutterPx = with(density) { TileGutter.toPx() }
        val cellStridePx = tileSizePx + gutterPx
        val bleedPx = with(density) { SelectionBleed.toPx() }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = boardTop)
                .size(boardSize)
                .graphicsLayer { alpha = controller.boardAlpha.value }
                .drawWithContent {
                    clipRect(
                        left = -bleedPx,
                        top = -bleedPx,
                        right = size.width + bleedPx,
                        bottom = size.height + bleedPx,
                    ) {
                        this@drawWithContent.drawContent()
                    }
                }
                .pointerInput(gridSize, tileSizePx, cellStridePx) {
                    val flickThresholdPx = tileSizePx * FlickThresholdFraction
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (controller.isBusy) return@awaitEachGesture

                        val startCol = (down.position.x / cellStridePx)
                            .toInt()
                            .coerceIn(0, gridSize - 1)
                        val startRow = (down.position.y / cellStridePx)
                            .toInt()
                            .coerceIn(0, gridSize - 1)
                        val startPos = GridPos(startRow, startCol)
                        val pointerId = down.id
                        var committed = false

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break

                            if (!change.pressed) {
                                if (!committed && !change.isConsumed) {
                                    controller.onTileTap(startPos)
                                }
                                break
                            }

                            if (!committed) {
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (abs(dx) >= flickThresholdPx || abs(dy) >= flickThresholdPx) {
                                    committed = true
                                    change.consume()
                                    val targetPos = if (abs(dx) >= abs(dy)) {
                                        GridPos(startRow, startCol + if (dx > 0f) 1 else -1)
                                    } else {
                                        GridPos(startRow + if (dy > 0f) 1 else -1, startCol)
                                    }
                                    controller.onDirectionalFlick(startPos, targetPos)
                                }
                            } else {
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            val selectedPos = controller.selectedPos
            val nudge = controller.invalidNudge
            val nudgeProgress = controller.nudgeProgress.value
            val moveDurationMs = controller.moveDurationMs

            for (tile in controller.visualTiles) {
                key(tile.id) {
                    val isSelected = !tile.isClearing &&
                        selectedPos?.row == tile.row &&
                        selectedPos.col == tile.col
                    AnimatedBoardTile(
                        tile = tile,
                        tileSize = tileSize,
                        cellStridePx = cellStridePx,
                        moveDurationMs = moveDurationMs,
                        isSelected = isSelected,
                        nudge = nudge,
                        nudgeProgress = nudgeProgress,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedBoardTile(
    tile: VisualTile,
    tileSize: Dp,
    cellStridePx: Float,
    moveDurationMs: Int,
    isSelected: Boolean,
    nudge: InvalidNudge?,
    nudgeProgress: Float,
) {
    val animRow = remember { Animatable(tile.initialRow) }
    val animCol = remember { Animatable(tile.col.toFloat()) }
    val clearScale = remember { Animatable(1f) }
    val tileAlpha = remember { Animatable(if (tile.initialRow < 0f) 0f else 1f) }

    LaunchedEffect(tile.row, tile.col) {
        val spec = tween<Float>(durationMillis = moveDurationMs, easing = FastOutSlowInEasing)
        launch {
            if (animRow.value != tile.row.toFloat()) {
                animRow.animateTo(tile.row.toFloat(), spec)
            }
        }
        launch {
            if (animCol.value != tile.col.toFloat()) {
                animCol.animateTo(tile.col.toFloat(), spec)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (tile.initialRow < 0f) {
            tileAlpha.animateTo(1f, tween(150, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(tile.isClearing) {
        if (tile.isClearing) {
            val spec = tween<Float>(
                durationMillis = GameController.CLEAR_DURATION_MS,
                easing = FastOutSlowInEasing,
            )
            launch { clearScale.animateTo(0.66f, spec) }
            launch { tileAlpha.animateTo(0f, spec) }
        }
    }

    val selectionProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "selectionProgress",
    )

    val nudgeOffsetX: Float
    val nudgeOffsetY: Float
    when {
        nudge != null && nudge.tileAId == tile.id -> {
            nudgeOffsetX = nudge.dx * nudgeProgress * cellStridePx
            nudgeOffsetY = nudge.dy * nudgeProgress * cellStridePx
        }
        nudge != null && nudge.tileBId == tile.id -> {
            nudgeOffsetX = -nudge.dx * nudgeProgress * cellStridePx
            nudgeOffsetY = -nudge.dy * nudgeProgress * cellStridePx
        }
        else -> {
            nudgeOffsetX = 0f
            nudgeOffsetY = 0f
        }
    }

    val zOrder = when {
        isSelected -> 3f
        nudge != null && (nudge.tileAId == tile.id || nudge.tileBId == tile.id) -> 2f
        tile.isClearing -> 0f
        else -> 1f
    }

    val tileColor = remember(tile.colorIndex) { FidgetPalette.colorFor(tile.colorIndex) }
    val scale = (1f + 0.06f * selectionProgress) * clearScale.value

    Canvas(
        modifier = Modifier
            .zIndex(zOrder)
            .size(tileSize)
            .graphicsLayer {
                translationX = animCol.value * cellStridePx + nudgeOffsetX
                translationY = animRow.value * cellStridePx + nudgeOffsetY
                scaleX = scale
                scaleY = scale
                alpha = tileAlpha.value
            },
    ) {
        val radiusPx = TileCornerRadius.toPx()
        val cornerRadius = CornerRadius(radiusPx, radiusPx)
        val strokePx = 1.dp.toPx()

        drawRoundRect(
            color = tileColor,
            cornerRadius = cornerRadius,
        )

        val specularBrush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to FidgetPalette.TopSpecular,
                1f to Color.Transparent,
            ),
            startY = 0f,
            endY = radiusPx,
        )
        drawRoundRect(
            brush = specularBrush,
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(size.width - strokePx, size.height - strokePx),
            cornerRadius = CornerRadius(
                (radiusPx - strokePx / 2f).coerceAtLeast(0f),
                (radiusPx - strokePx / 2f).coerceAtLeast(0f),
            ),
            style = Stroke(width = strokePx),
        )

        if (selectionProgress > 0.01f) {
            val ringWidth = 2.dp.toPx()
            drawRoundRect(
                color = FidgetPalette.SelectionRing.copy(alpha = 0.72f * selectionProgress),
                topLeft = Offset(ringWidth / 2f, ringWidth / 2f),
                size = Size(size.width - ringWidth, size.height - ringWidth),
                cornerRadius = CornerRadius(
                    (radiusPx - ringWidth / 2f).coerceAtLeast(0f),
                    (radiusPx - ringWidth / 2f).coerceAtLeast(0f),
                ),
                style = Stroke(width = ringWidth),
            )
        }
    }
}
