package com.wadlow.fidgetgames.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val SheetCrossfadeMs = 350

@Composable
fun OptionsSheetOverlay(
    visible: Boolean,
    settings: SuntileSettings,
    isNight: Boolean,
    onUpdateSettings: (SuntileSettings) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skyTheme = settings.activeSkyTheme(isNight)
    val activeTileTheme = settings.activeTileTheme(isNight)
    val animSpec = tween<Color>(SheetCrossfadeMs, easing = FastOutSlowInEasing)

    val surfaceColor by animateColorAsState(skyTheme.sheetSurface, animSpec, label = "sheetSurface")
    val onSurfaceColor by animateColorAsState(skyTheme.sheetOnSurface, animSpec, label = "sheetOnSurface")
    val mutedColor by animateColorAsState(skyTheme.sheetMutedText, animSpec, label = "sheetMuted")
    val chipSurface by animateColorAsState(skyTheme.sheetChipSurface, animSpec, label = "sheetChip")
    val dividerColor by animateColorAsState(skyTheme.sheetDivider, animSpec, label = "sheetDivider")
    val accentColor by animateColorAsState(skyTheme.sheetAccent, animSpec, label = "sheetAccent")

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.12f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                initialOffsetY = { it },
            ),
            exit = slideOutVertically(
                animationSpec = tween(210, easing = FastOutSlowInEasing),
                targetOffsetY = { it },
            ),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            var dragAccumulator by remember { mutableFloatStateOf(0f) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.54f)
                    .heightIn(min = 360.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(surfaceColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .pointerInput(onDismiss) {
                        detectVerticalDragGestures(
                            onDragStart = { dragAccumulator = 0f },
                            onDragEnd = {
                                if (dragAccumulator > 84f) onDismiss()
                                dragAccumulator = 0f
                            },
                            onDragCancel = { dragAccumulator = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                if (dragAmount > 0f) dragAccumulator += dragAmount
                            },
                        )
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(onSurfaceColor.copy(alpha = 0.22f)),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Top architectural 3-segment Day | Night | System pill
                    AppearanceModeSelector(
                        selectedMode = settings.appearanceMode,
                        isNight = isNight,
                        onSurface = onSurfaceColor,
                        mutedColor = mutedColor,
                        chipSurface = chipSurface,
                        accentColor = accentColor,
                        onSelect = { mode ->
                            onUpdateSettings(settings.copy(appearanceMode = mode))
                        },
                    )

                    SectionLabel(
                        text = if (isNight) "NIGHT VELVET PALETTE" else "TILE PALETTE",
                        color = mutedColor,
                    )
                    TilePaletteGrid(
                        themes = SuntileThemes.tileThemesFor(isNight),
                        selectedId = activeTileTheme.id,
                        isNight = isNight,
                        onSurface = onSurfaceColor,
                        chipSurface = chipSurface,
                        dividerColor = dividerColor,
                        accentColor = accentColor,
                        onSelect = { theme ->
                            onUpdateSettings(settings.withActivePalette(theme.id, isNight))
                        },
                    )

                    SectionLabel(
                        text = if (isNight) "NIGHT SKY" else "SKY & ATMOSPHERE",
                        color = mutedColor,
                    )
                    SkyThemeRow(
                        skies = SuntileThemes.skyThemesFor(isNight),
                        selectedId = skyTheme.id,
                        isNight = isNight,
                        onSurface = onSurfaceColor,
                        dividerColor = dividerColor,
                        accentColor = accentColor,
                        onSelect = { sky ->
                            onUpdateSettings(settings.withActiveSky(sky.id, isNight))
                        },
                    )

                    SectionLabel(text = "POP PACE", color = mutedColor)
                    PopPaceSelector(
                        selectedPace = settings.popPace,
                        onSurface = onSurfaceColor,
                        mutedColor = mutedColor,
                        chipSurface = chipSurface,
                        accentColor = accentColor,
                        isNight = isNight,
                        onSelect = { pace ->
                            onUpdateSettings(settings.copy(popPace = pace))
                        },
                    )

                    SectionLabel(text = "SOUND & TOUCH", color = mutedColor)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InlineTogglePill(
                            label = "Music",
                            enabled = settings.musicEnabled,
                            onSurface = onSurfaceColor,
                            mutedColor = mutedColor,
                            chipSurface = chipSurface,
                            accentColor = accentColor,
                            isNight = isNight,
                            onToggle = {
                                onUpdateSettings(settings.copy(musicEnabled = !settings.musicEnabled))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        InlineTogglePill(
                            label = "SFX",
                            enabled = settings.sfxEnabled,
                            onSurface = onSurfaceColor,
                            mutedColor = mutedColor,
                            chipSurface = chipSurface,
                            accentColor = accentColor,
                            isNight = isNight,
                            onToggle = {
                                onUpdateSettings(settings.copy(sfxEnabled = !settings.sfxEnabled))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        InlineTogglePill(
                            label = "Haptics",
                            enabled = settings.hapticsEnabled,
                            onSurface = onSurfaceColor,
                            mutedColor = mutedColor,
                            chipSurface = chipSurface,
                            accentColor = accentColor,
                            isNight = isNight,
                            onToggle = {
                                onUpdateSettings(settings.copy(hapticsEnabled = !settings.hapticsEnabled))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceModeSelector(
    selectedMode: AppearanceMode,
    isNight: Boolean,
    onSurface: Color,
    mutedColor: Color,
    chipSurface: Color,
    accentColor: Color,
    onSelect: (AppearanceMode) -> Unit,
) {
    val activeFill = if (isNight) accentColor else Color(0xFF2B2520)
    val activeText = if (isNight) Color(0xFF151C24) else Color(0xFFF6F0E6)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(chipSurface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (mode in AppearanceMode.entries) {
            val isSelected = mode == selectedMode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) activeFill else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(mode) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.displayName,
                    color = if (isSelected) activeText else mutedColor,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
    )
}

@Composable
private fun TilePaletteGrid(
    themes: List<TileTheme>,
    selectedId: String,
    isNight: Boolean,
    onSurface: Color,
    chipSurface: Color,
    dividerColor: Color,
    accentColor: Color,
    onSelect: (TileTheme) -> Unit,
) {
    val rows = themes.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (rowThemes in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (theme in rowThemes) {
                    val isSelected = theme.id == selectedId
                    val borderColor = if (isSelected) {
                        if (isNight) accentColor else onSurface.copy(alpha = 0.65f)
                    } else {
                        dividerColor
                    }
                    val borderWidth = if (isSelected) 1.5.dp else 1.dp

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(chipSurface)
                            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) { onSelect(theme) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (c in theme.colorsFor(isNight)) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(c),
                                )
                            }
                        }
                        Text(
                            text = theme.displayName,
                            color = onSurface,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (rowThemes.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SkyThemeRow(
    skies: List<SkyTheme>,
    selectedId: String,
    isNight: Boolean,
    onSurface: Color,
    dividerColor: Color,
    accentColor: Color,
    onSelect: (SkyTheme) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (sky in skies) {
            val isSelected = sky.id == selectedId
            val borderColor = if (isSelected) {
                if (isNight) accentColor else onSurface.copy(alpha = 0.72f)
            } else {
                dividerColor
            }
            val borderWidth = if (isSelected) 1.75.dp else 1.dp

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                    ) { onSelect(sky) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to sky.top,
                                    0.48f to sky.mid,
                                    1.0f to sky.bottom,
                                ),
                            ),
                        )
                        .border(borderWidth, borderColor, RoundedCornerShape(10.dp)),
                )
                Text(
                    text = sky.displayName,
                    color = onSurface.copy(alpha = if (isSelected) 1f else 0.72f),
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PopPaceSelector(
    selectedPace: PopPace,
    onSurface: Color,
    mutedColor: Color,
    chipSurface: Color,
    accentColor: Color,
    isNight: Boolean,
    onSelect: (PopPace) -> Unit,
) {
    val activeFill = if (isNight) accentColor else Color(0xFF2B2520)
    val activeText = if (isNight) Color(0xFF151C24) else Color(0xFFF6F0E6)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(chipSurface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (pace in PopPace.entries) {
            val isSelected = pace == selectedPace
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) activeFill else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(pace) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = pace.displayName,
                    color = if (isSelected) activeText else mutedColor,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun InlineTogglePill(
    label: String,
    enabled: Boolean,
    onSurface: Color,
    mutedColor: Color,
    chipSurface: Color,
    accentColor: Color,
    isNight: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeBg = if (isNight) accentColor.copy(alpha = 0.16f) else Color(0xFF2B2520).copy(alpha = 0.10f)
    val activeBorder = if (isNight) accentColor.copy(alpha = 0.55f) else onSurface.copy(alpha = 0.24f)
    val indicatorColor = if (enabled) accentColor else onSurface.copy(alpha = 0.22f)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) activeBg else chipSurface)
            .border(
                width = 1.dp,
                color = if (enabled) activeBorder else Color.Transparent,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(role = Role.Switch) { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(indicatorColor),
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            color = if (enabled) onSurface else mutedColor,
            fontSize = 12.sp,
            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
