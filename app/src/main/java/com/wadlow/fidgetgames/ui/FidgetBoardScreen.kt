package com.wadlow.fidgetgames.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wadlow.fidgetgames.audio.SoundEngine
import com.wadlow.fidgetgames.game.BoardEngine
import com.wadlow.fidgetgames.game.GameController
import com.wadlow.fidgetgames.game.GridPos
import com.wadlow.fidgetgames.game.InvalidNudge
import com.wadlow.fidgetgames.game.TileKind
import com.wadlow.fidgetgames.game.VisualTile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val HorizontalMargin = 16.dp
private val TrayPadding = 10.dp
private val TrayOuterRadius = 14.dp
private val TileGutter = 6.dp
private val TileCornerRadius = 8.dp
private val SelectionBleed = 8.dp
private const val VerticalCenterBias = 0.54f
private const val FlickThresholdFraction = 0.30f
private const val ModeCrossfadeMs = 350

@Composable
fun FidgetBoardScreen() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val systemIsDark = isSystemInDarkTheme()

    val preferences = remember(context) { SuntilePreferences(context.applicationContext) }
    var settings by remember { mutableStateOf(preferences.load()) }
    var showOptions by remember { mutableStateOf(false) }

    val updateSettings: (SuntileSettings) -> Unit = remember(preferences) {
        { next ->
            settings = next
            preferences.save(next)
        }
    }

    val currentSettings by rememberUpdatedState(settings)
    val isNight = settings.isNightMode(systemIsDark)
    val tileTheme = settings.activeTileTheme(isNight)
    val skyTheme = settings.activeSkyTheme(isNight)

    // Dynamically keep edge-to-edge status/nav bar icons and window background aligned with SkyTheme
    SideEffect {
        val window = context.findActivity()?.window
        if (window != null) {
            window.decorView.setBackgroundColor(skyTheme.mid.toArgb())
            val insetsController = WindowInsetsControllerCompat(window, view)
            insetsController.isAppearanceLightStatusBars = skyTheme.lightSystemBars
            insetsController.isAppearanceLightNavigationBars = skyTheme.lightSystemBars
        }
    }

    val haptics = remember(context, view) { HapticsEngine(context.applicationContext, view) }
    val soundEngine = remember { SoundEngine() }

    LaunchedEffect(haptics, settings.hapticsEnabled) {
        haptics.enabled = settings.hapticsEnabled
    }

    LaunchedEffect(soundEngine, settings.musicEnabled) {
        soundEngine.setMusicEnabled(settings.musicEnabled)
    }

    LaunchedEffect(soundEngine, settings.sfxEnabled) {
        soundEngine.setSfxEnabled(settings.sfxEnabled)
    }

    DisposableEffect(lifecycleOwner, soundEngine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> soundEngine.resume()
                Lifecycle.Event.ON_PAUSE -> soundEngine.pause()
                Lifecycle.Event.ON_DESTROY -> soundEngine.release()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            soundEngine.resume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            soundEngine.release()
        }
    }

    val controller = remember(scope, haptics, soundEngine) {
        GameController(
            scope = scope,
            popPaceProvider = { currentSettings.popPace },
            onTileSelect = haptics::onTileTapSelect,
            onSwapCommit = haptics::onSwapCommit,
            onInvalidNudgeApex = haptics::onInvalidNudge,
            onMatchClear = { clearMeta, strumMs ->
                haptics.onMatchClear(clearMeta.cascadeStep)
                soundEngine.playMatchClear(
                    colorGroups = clearMeta.colorGroups,
                    cascadeStep = clearMeta.cascadeStep,
                    avgColNormalized = clearMeta.avgColNormalized,
                    avgRow = clearMeta.avgRow,
                    strumMs = strumMs,
                )
            },
            onSunburstActivate = { activation, rippleStepMs ->
                haptics.onSunburstActivate()
                val denom = (BoardEngine.DEFAULT_COLS - 1).toFloat()
                val audioStepMs = (rippleStepMs + 14).coerceIn(55, 75)
                for (wave in activation.waves) {
                    val colsNorm = wave.tiles.map { (it.pos.col / denom).coerceIn(0f, 1f) }
                    soundEngine.playColorRipple(
                        colorIndex = wave.colorIndex,
                        tileColsNormalized = colsNorm,
                        waveDelayMs = wave.waveDelayMsOffset,
                        stepMs = audioStepMs,
                    )
                }
            },
        )
    }

    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val topInset = safeInsets.calculateTopPadding()
    val bottomInset = safeInsets.calculateBottomPadding()

    // Smooth 350ms live-preview crossfade across Day <-> Night and palettes/skies
    val colorSpec = tween<Color>(ModeCrossfadeMs, easing = FastOutSlowInEasing)
    val floatSpec = tween<Float>(ModeCrossfadeMs, easing = FastOutSlowInEasing)

    val nightFraction by animateFloatAsState(
        targetValue = if (isNight) 1f else 0f,
        animationSpec = floatSpec,
        label = "nightFraction",
    )

    val skyTop by animateColorAsState(skyTheme.top, colorSpec, label = "skyTop")
    val skyMid by animateColorAsState(skyTheme.mid, colorSpec, label = "skyMid")
    val skyBottom by animateColorAsState(skyTheme.bottom, colorSpec, label = "skyBottom")
    val trayTint by animateColorAsState(skyTheme.trayTint, colorSpec, label = "trayTint")
    val groutWellTint by animateColorAsState(skyTheme.groutWellTint, colorSpec, label = "groutWellTint")
    val groutWellCatchlight by animateColorAsState(skyTheme.groutWellCatchlight, colorSpec, label = "groutCatch")
    val trayTopShadow by animateColorAsState(skyTheme.trayTopShadow, colorSpec, label = "trayTopShadow")
    val trayBottomCatchlight by animateColorAsState(skyTheme.trayBottomCatchlight, colorSpec, label = "trayBottomCatch")
    val iconTint by animateColorAsState(skyTheme.iconTint, colorSpec, label = "iconTint")
    val iconActiveAlpha by animateFloatAsState(skyTheme.iconActiveAlpha, floatSpec, label = "iconAlpha")
    val selectionRingColor by animateColorAsState(skyTheme.selectionRing, colorSpec, label = "selectionRing")
    val sunburstBase by animateColorAsState(skyTheme.sunburstBody, colorSpec, label = "sunburstBody")

    val animatedTileColors = List(BoardEngine.DEFAULT_COLOR_COUNT) { idx ->
        animateColorAsState(
            targetValue = tileTheme.colorFor(idx, isNight = isNight),
            animationSpec = colorSpec,
            label = "tileColor$idx",
        ).value
    }
    val animatedSwatches = remember(animatedTileColors, isNight) {
        animatedTileColors.map { CeramicSwatch.fromBase(it, isNight = isNight) }
    }
    val sunburstSwatch = remember(sunburstBase, isNight) {
        CeramicSwatch.fromBase(sunburstBase, isNight = isNight)
    }

    // Shared 3.2s breathing luminance (Day 0.78..0.96, Night 0.74..0.94)
    val infiniteTransition = rememberInfiniteTransition(label = "sunburstBreath")
    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sunburstBreathPhase",
    )
    val breathMin = 0.78f + (0.74f - 0.78f) * nightFraction
    val breathMax = 0.96f + (0.94f - 0.96f) * nightFraction
    val sunburstBreath = breathMin + (breathMax - breathMin) * breathPhase

    val skyBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to skyTop,
            0.48f to skyMid,
            1.0f to skyBottom,
        ),
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(skyBrush),
    ) {
        val rows = controller.gridRows
        val cols = controller.gridCols
        val availableWidth = (maxWidth - (HorizontalMargin + TrayPadding) * 2).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - topInset - bottomInset - 64.dp - TrayPadding * 2).coerceAtLeast(0.dp)
        val tileFromWidth = (availableWidth - TileGutter * (cols - 1)) / cols
        val tileFromHeight = (availableHeight - TileGutter * (rows - 1)) / rows
        val tileSize = minOf(tileFromWidth, tileFromHeight).coerceAtLeast(0.dp)

        val boardWidth = tileSize * cols + TileGutter * (cols - 1)
        val boardHeight = tileSize * rows + TileGutter * (rows - 1)
        val trayWidth = boardWidth + TrayPadding * 2
        val trayHeight = boardHeight + TrayPadding * 2

        val minTop = topInset + 48.dp + TrayPadding
        val maxTop = (maxHeight - bottomInset - 16.dp - TrayPadding - boardHeight).coerceAtLeast(minTop)
        val desiredTop = maxHeight * VerticalCenterBias - boardHeight / 2f
        val boardTop = desiredTop.coerceIn(minTop, maxTop)

        val density = LocalDensity.current
        val tileSizePx = with(density) { tileSize.toPx() }
        val gutterPx = with(density) { TileGutter.toPx() }
        val cellStridePx = tileSizePx + gutterPx
        val bleedPx = with(density) { SelectionBleed.toPx() }
        val trayPadPx = with(density) { TrayPadding.toPx() }

        TopCornerControls(
            musicEnabled = settings.musicEnabled,
            sfxEnabled = settings.sfxEnabled,
            iconTint = iconTint,
            iconActiveAlpha = iconActiveAlpha,
            onToggleMusic = {
                updateSettings(settings.copy(musicEnabled = !settings.musicEnabled))
            },
            onToggleSfx = {
                updateSettings(settings.copy(sfxEnabled = !settings.sfxEnabled))
            },
            onOpenOptions = { showOptions = true },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 10.dp),
        )

        // Layer 0: Recessed Travertine (Day) / Basalt (Night) Tray + Whisper/Carved Grout Wells
        Canvas(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = boardTop - TrayPadding)
                .size(width = trayWidth, height = trayHeight)
                .graphicsLayer { alpha = controller.boardAlpha.value },
        ) {
            val outerRadiusPx = TrayOuterRadius.toPx()
            val outerCorner = CornerRadius(outerRadiusPx, outerRadiusPx)
            val strokePx = 1.dp.toPx()
            val insetCorner = CornerRadius(
                (outerRadiusPx - strokePx / 2f).coerceAtLeast(0f),
                (outerRadiusPx - strokePx / 2f).coerceAtLeast(0f),
            )
            val insetTopLeft = Offset(strokePx / 2f, strokePx / 2f)
            val insetSize = Size(size.width - strokePx, size.height - strokePx)

            drawRoundRect(
                color = trayTint,
                cornerRadius = outerCorner,
            )

            val topShadowBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to trayTopShadow,
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = outerRadiusPx * 1.4f,
            )
            drawRoundRect(
                brush = topShadowBrush,
                topLeft = insetTopLeft,
                size = insetSize,
                cornerRadius = insetCorner,
                style = Stroke(width = strokePx),
            )

            val bottomCatchBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    1f to trayBottomCatchlight,
                ),
                startY = (size.height - outerRadiusPx * 1.4f).coerceAtLeast(0f),
                endY = size.height,
            )
            drawRoundRect(
                brush = bottomCatchBrush,
                topLeft = insetTopLeft,
                size = insetSize,
                cornerRadius = insetCorner,
                style = Stroke(width = strokePx),
            )

            // Whisper (Day) / Carved (Night) grout wells at every cell
            val wellRadiusPx = TileCornerRadius.toPx()
            val wellCorner = CornerRadius(wellRadiusPx, wellRadiusPx)
            val wellSize = Size(tileSizePx, tileSizePx)
            val microStrokePx = 0.75.dp.toPx()
            val drawWellCatchlight = groutWellCatchlight.alpha > 0.002f

            for (r in 0 until rows) {
                val y = trayPadPx + r * cellStridePx
                for (c in 0 until cols) {
                    val x = trayPadPx + c * cellStridePx
                    drawRoundRect(
                        color = groutWellTint,
                        topLeft = Offset(x, y),
                        size = wellSize,
                        cornerRadius = wellCorner,
                    )
                    if (drawWellCatchlight) {
                        val wellCatchBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                1f to groutWellCatchlight,
                            ),
                            startY = y + tileSizePx - wellRadiusPx,
                            endY = y + tileSizePx,
                        )
                        drawRoundRect(
                            brush = wellCatchBrush,
                            topLeft = Offset(x + microStrokePx / 2f, y + microStrokePx / 2f),
                            size = Size(tileSizePx - microStrokePx, tileSizePx - microStrokePx),
                            cornerRadius = CornerRadius(
                                (wellRadiusPx - microStrokePx / 2f).coerceAtLeast(0f),
                                (wellRadiusPx - microStrokePx / 2f).coerceAtLeast(0f),
                            ),
                            style = Stroke(width = microStrokePx),
                        )
                    }
                }
            }
        }

        // Interactive 7x9 Ceramic Tile Board
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = boardTop)
                .size(width = boardWidth, height = boardHeight)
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
                .pointerInput(rows, cols, tileSizePx, cellStridePx) {
                    val flickThresholdPx = tileSizePx * FlickThresholdFraction
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (controller.isBusy || showOptions) return@awaitEachGesture

                        val startCol = (down.position.x / cellStridePx)
                            .toInt()
                            .coerceIn(0, cols - 1)
                        val startRow = (down.position.y / cellStridePx)
                            .toInt()
                            .coerceIn(0, rows - 1)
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
            val popPace = settings.popPace

            for (tile in controller.visualTiles) {
                key(tile.id) {
                    val isSelected = !tile.isClearing &&
                        selectedPos?.row == tile.row &&
                        selectedPos.col == tile.col
                    val swatch = if (tile.kind == TileKind.SUNBURST) {
                        sunburstSwatch
                    } else {
                        animatedSwatches[tile.colorIndex.mod(animatedSwatches.size)]
                    }
                    AnimatedBoardTile(
                        tile = tile,
                        swatch = swatch,
                        nightFraction = nightFraction,
                        selectionRingColor = selectionRingColor,
                        sunburstBreath = sunburstBreath,
                        tileSize = tileSize,
                        cellStridePx = cellStridePx,
                        moveDurationMs = moveDurationMs,
                        popPace = popPace,
                        isSelected = isSelected,
                        nudge = nudge,
                        nudgeProgress = nudgeProgress,
                    )
                }
            }
        }

        OptionsSheetOverlay(
            visible = showOptions,
            settings = settings,
            isNight = isNight,
            onUpdateSettings = updateSettings,
            onDismiss = { showOptions = false },
        )
    }
}

@Composable
private fun TopCornerControls(
    musicEnabled: Boolean,
    sfxEnabled: Boolean,
    iconTint: Color,
    iconActiveAlpha: Float,
    onToggleMusic: () -> Unit,
    onToggleSfx: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTint = iconTint.copy(alpha = iconActiveAlpha)
    val offTint = iconTint.copy(alpha = 0.26f)

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        CornerIconButton(
            contentDescription = if (musicEnabled) "Mute music" else "Enable music",
            role = Role.Switch,
            onClick = onToggleMusic,
        ) {
            val tint = if (musicEnabled) activeTint else offTint
            drawBeamedNoteIcon(tint = tint, showSlash = !musicEnabled)
        }

        CornerIconButton(
            contentDescription = if (sfxEnabled) "Mute sound effects" else "Enable sound effects",
            role = Role.Switch,
            onClick = onToggleSfx,
        ) {
            val tint = if (sfxEnabled) activeTint else offTint
            drawSpeakerIcon(tint = tint, enabled = sfxEnabled)
        }

        CornerIconButton(
            contentDescription = "Open options",
            role = Role.Button,
            onClick = onOpenOptions,
        ) {
            drawRamsGearIcon(tint = activeTint)
        }
    }
}

@Composable
private fun CornerIconButton(
    contentDescription: String,
    role: Role,
    onClick: () -> Unit,
    onDraw: DrawScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .semantics {
                this.contentDescription = contentDescription
                this.role = role
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Canvas(modifier = Modifier.size(20.dp), onDraw = onDraw)
    }
}

private fun DrawScope.drawBeamedNoteIcon(tint: Color, showSlash: Boolean) {
    val strokePx = 1.7.dp.toPx()
    val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val w = size.width
    val h = size.height

    val path = Path().apply {
        moveTo(w * 0.34f, h * 0.72f)
        lineTo(w * 0.34f, h * 0.24f)
        lineTo(w * 0.80f, h * 0.16f)
        lineTo(w * 0.80f, h * 0.64f)
    }
    drawPath(path = path, color = tint, style = stroke)

    drawCircle(color = tint, radius = w * 0.115f, center = Offset(w * 0.25f, h * 0.74f), style = stroke)
    drawCircle(color = tint, radius = w * 0.115f, center = Offset(w * 0.71f, h * 0.66f), style = stroke)

    if (showSlash) {
        drawLine(
            color = tint,
            start = Offset(w * 0.14f, h * 0.16f),
            end = Offset(w * 0.86f, h * 0.86f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawSpeakerIcon(tint: Color, enabled: Boolean) {
    val strokePx = 1.7.dp.toPx()
    val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val w = size.width
    val h = size.height

    val speaker = Path().apply {
        moveTo(w * 0.14f, h * 0.38f)
        lineTo(w * 0.34f, h * 0.38f)
        lineTo(w * 0.56f, h * 0.20f)
        lineTo(w * 0.56f, h * 0.80f)
        lineTo(w * 0.34f, h * 0.62f)
        lineTo(w * 0.14f, h * 0.62f)
        close()
    }
    drawPath(path = speaker, color = tint, style = stroke)

    if (enabled) {
        drawArc(
            color = tint,
            startAngle = -42f,
            sweepAngle = 84f,
            useCenter = false,
            topLeft = Offset(w * 0.52f, h * 0.30f),
            size = Size(w * 0.24f, h * 0.40f),
            style = stroke,
        )
        drawArc(
            color = tint,
            startAngle = -44f,
            sweepAngle = 88f,
            useCenter = false,
            topLeft = Offset(w * 0.60f, h * 0.18f),
            size = Size(w * 0.36f, h * 0.64f),
            style = stroke,
        )
    } else {
        drawLine(
            color = tint,
            start = Offset(w * 0.16f, h * 0.16f),
            end = Offset(w * 0.88f, h * 0.86f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawRamsGearIcon(tint: Color) {
    val strokePx = 1.7.dp.toPx()
    val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val rInner = size.minDimension * 0.16f
    val rRing = size.minDimension * 0.33f
    val rToothEnd = size.minDimension * 0.46f

    drawCircle(color = tint, radius = rRing, center = Offset(cx, cy), style = stroke)
    drawCircle(color = tint, radius = rInner, center = Offset(cx, cy), style = stroke)

    for (i in 0 until 6) {
        val angle = (i * 60.0) * (PI / 180.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        drawLine(
            color = tint,
            start = Offset(cx + dx * rRing, cy + dy * rRing),
            end = Offset(cx + dx * rToothEnd, cy + dy * rToothEnd),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun AnimatedBoardTile(
    tile: VisualTile,
    swatch: CeramicSwatch,
    nightFraction: Float,
    selectionRingColor: Color,
    sunburstBreath: Float,
    tileSize: Dp,
    cellStridePx: Float,
    moveDurationMs: Int,
    popPace: PopPace,
    isSelected: Boolean,
    nudge: InvalidNudge?,
    nudgeProgress: Float,
) {
    val animRow = remember { Animatable(tile.initialRow) }
    val animCol = remember { Animatable(tile.col.toFloat()) }
    val clearScale = remember { Animatable(1f) }
    val forgeScale = remember { Animatable(1f) }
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

    LaunchedEffect(tile.isJustForged) {
        if (tile.isJustForged) {
            forgeScale.snapTo(0.88f)
            forgeScale.animateTo(1.05f, tween(120, easing = FastOutSlowInEasing))
            forgeScale.animateTo(1.0f, tween(120, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(tile.isClearing, tile.clearDelayMs) {
        if (tile.isClearing) {
            if (tile.clearDelayMs > 0) {
                delay(tile.clearDelayMs.toLong())
            }
            clearScale.animateTo(
                targetValue = 1.03f,
                animationSpec = tween(popPace.ackHoldMs, easing = FastOutSlowInEasing),
            )
            val meltSpec = tween<Float>(
                durationMillis = popPace.meltMs,
                easing = FastOutSlowInEasing,
            )
            launch { clearScale.animateTo(0.72f, meltSpec) }
            launch { tileAlpha.animateTo(0f, meltSpec) }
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
        tile.isJustForged -> 2.5f
        nudge != null && (nudge.tileAId == tile.id || nudge.tileBId == tile.id) -> 2f
        tile.isClearing -> 0f
        else -> 1f
    }

    val scale = (1f + 0.06f * selectionProgress) * clearScale.value * forgeScale.value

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

        // Layer 1: Grounded Sun (Day) / Contact (Night) Shadow
        val shadowBase = lerp(FidgetPalette.DaySunShadow, FidgetPalette.NightContactShadow, nightFraction)
        val primaryLiftDp = 1.5f + 0.5f * nightFraction // Day: 2->3.5dp, Night: 2->4dp
        val primaryShadowY = (2f + primaryLiftDp * selectionProgress).dp.toPx()
        val primaryBaseAlpha = 0.14f + (0.42f - 0.14f) * nightFraction
        val primarySelAlpha = 0.18f + (0.48f - 0.18f) * nightFraction
        val primaryShadowAlpha = primaryBaseAlpha + (primarySelAlpha - primaryBaseAlpha) * selectionProgress

        val secondaryShadowY = (3.5f + 1.5f * selectionProgress).dp.toPx()
        val secondaryBaseAlpha = 0.06f + (0.18f - 0.06f) * nightFraction
        val secondarySelAlpha = 0.08f + (0.22f - 0.08f) * nightFraction
        val secondaryShadowAlpha = secondaryBaseAlpha + (secondarySelAlpha - secondaryBaseAlpha) * selectionProgress

        drawRoundRect(
            color = shadowBase.copy(alpha = secondaryShadowAlpha),
            topLeft = Offset(0f, secondaryShadowY),
            size = size,
            cornerRadius = cornerRadius,
        )
        drawRoundRect(
            color = shadowBase.copy(alpha = primaryShadowAlpha),
            topLeft = Offset(0f, primaryShadowY),
            size = size,
            cornerRadius = cornerRadius,
        )

        // Layer 2: Fired Ceramic Footing (y + 1.5dp; Day -16%, Night -28%)
        val footingOffsetPx = 1.5.dp.toPx()
        drawRoundRect(
            color = swatch.footing,
            topLeft = Offset(0f, footingOffsetPx),
            size = size,
            cornerRadius = cornerRadius,
        )

        // Layer 3: Matte Satin (Day) / Candlelit Satin (Night) Glaze Face
        val glazeBrush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to swatch.glazeHighlight,
                0.55f to swatch.base,
                1.0f to swatch.glazeShadow,
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        drawRoundRect(
            brush = glazeBrush,
            cornerRadius = cornerRadius,
        )

        // Layer 4: Kiln-Chamfered Edge (Day cream / Night warm 2700K)
        val catchStrokePx = 1.dp.toPx()
        val catchCorner = CornerRadius(
            (radiusPx - catchStrokePx / 2f).coerceAtLeast(0f),
            (radiusPx - catchStrokePx / 2f).coerceAtLeast(0f),
        )
        val topCatchColor = lerp(FidgetPalette.DayTopCatchlight, FidgetPalette.NightTopCatchlight, nightFraction)
        val catchFadeStop = 0.40f - 0.02f * nightFraction
        val catchBrush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to topCatchColor,
                catchFadeStop to Color.Transparent,
            ),
            start = Offset.Zero,
            end = Offset(size.width * 0.45f, size.height),
        )
        drawRoundRect(
            brush = catchBrush,
            topLeft = Offset(catchStrokePx / 2f, catchStrokePx / 2f),
            size = Size(size.width - catchStrokePx, size.height - catchStrokePx),
            cornerRadius = catchCorner,
            style = Stroke(width = catchStrokePx),
        )

        val innerInset = 2.5.dp.toPx()
        val innerStroke = 0.75.dp.toPx()
        val innerCorner = CornerRadius(
            (radiusPx - innerInset).coerceAtLeast(0f),
            (radiusPx - innerInset).coerceAtLeast(0f),
        )
        val innerLight = lerp(FidgetPalette.DayInnerChamferLight, FidgetPalette.NightInnerChamferLight, nightFraction)
        val innerDark = lerp(FidgetPalette.DayInnerChamferDark, FidgetPalette.NightInnerChamferDark, nightFraction)
        val innerChamferBrush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to innerLight,
                0.5f to Color.Transparent,
                1.0f to innerDark,
            ),
            start = Offset(innerInset, innerInset),
            end = Offset(size.width - innerInset, size.height - innerInset),
        )
        drawRoundRect(
            brush = innerChamferBrush,
            topLeft = Offset(innerInset, innerInset),
            size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
            cornerRadius = innerCorner,
            style = Stroke(width = innerStroke),
        )

        if (tile.kind == TileKind.SUNBURST) {
            drawSunburstInlay(breath = sunburstBreath, nightFraction = nightFraction)
        }

        if (selectionProgress > 0.01f) {
            val ringWidthDp = 2.5f - 0.5f * nightFraction // Day: 2.5dp, Night: 2.0dp
            val ringWidth = ringWidthDp.dp.toPx()
            val ringAlpha = (0.82f - 0.04f * nightFraction) * selectionProgress // Day 82%, Night 78%
            drawRoundRect(
                color = selectionRingColor.copy(alpha = ringAlpha),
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

private fun DrawScope.drawSunburstInlay(breath: Float, nightFraction: Float) {
    val tilePx = size.minDimension
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val center = Offset(cx, cy)

    val dishColor = lerp(FidgetPalette.DaySunburstDish, FidgetPalette.NightSunburstDish, nightFraction)
    val ringColor = lerp(FidgetPalette.DaySunburstRing, FidgetPalette.NightSunburstRing, nightFraction)
        .copy(alpha = breath)
    val rayColor = lerp(FidgetPalette.DaySunburstRay, FidgetPalette.NightSunburstRay, nightFraction)
        .copy(alpha = breath)
    val hairlineColor = lerp(FidgetPalette.DaySunburstRing, FidgetPalette.NightSunburstHairline, nightFraction)
        .copy(alpha = breath)
    val centerDotColor = lerp(FidgetPalette.DaySunburstGoldDot, FidgetPalette.NightSunburstCenterDot, nightFraction)
        .copy(alpha = (breath + 0.04f).coerceAtMost(1f))

    drawCircle(
        color = dishColor,
        radius = tilePx * 0.36f,
        center = center,
    )

    drawCircle(
        color = ringColor,
        radius = tilePx * 0.28f,
        center = center,
        style = Stroke(width = 1.2.dp.toPx()),
    )

    val outerTip = tilePx * 0.36f
    val innerTip = tilePx * 0.095f
    val waistRadius = tilePx * 0.175f
    val waistHalfWidth = tilePx * 0.036f

    for (i in 0 until 4) {
        val angle = i * (PI / 2.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val px = -dy
        val py = dx

        val ray = Path().apply {
            moveTo(cx + dx * innerTip, cy + dy * innerTip)
            lineTo(cx + dx * waistRadius + px * waistHalfWidth, cy + dy * waistRadius + py * waistHalfWidth)
            lineTo(cx + dx * outerTip, cy + dy * outerTip)
            lineTo(cx + dx * waistRadius - px * waistHalfWidth, cy + dy * waistRadius - py * waistHalfWidth)
            close()
        }
        drawPath(path = ray, color = rayColor)
    }

    val diagStart = tilePx * 0.11f
    val diagEnd = tilePx * 0.24f
    val hairlinePx = 1.0.dp.toPx()
    for (i in 0 until 4) {
        val angle = (i * 90.0 + 45.0) * (PI / 180.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        drawLine(
            color = hairlineColor,
            start = Offset(cx + dx * diagStart, cy + dy * diagStart),
            end = Offset(cx + dx * diagEnd, cy + dy * diagEnd),
            strokeWidth = hairlinePx,
            cap = StrokeCap.Round,
        )
    }

    drawCircle(
        color = centerDotColor,
        radius = tilePx * 0.068f,
        center = center,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
