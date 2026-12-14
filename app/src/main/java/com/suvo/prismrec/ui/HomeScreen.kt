package com.suvo.prismrec.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suvo.prismrec.core.RecorderConfig
import com.suvo.prismrec.core.VideoEditorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StudioUiState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val currentZoom: Float = 1.0f,
    val lastError: String = "",
    val shizukuReady: Boolean = false,
    val accessibilityReady: Boolean = false,
    val overlayReady: Boolean = false,
    val recordings: List<File> = emptyList()
)

@Composable
fun HomeScreen(
    config: RecorderConfig,
    state: StudioUiState,
    onConfigChange: (RecorderConfig) -> Unit,
    onStartOrStop: () -> Unit,
    onTogglePause: () -> Unit,
    onRequestShizuku: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestOverlay: () -> Unit,
    onOpenEditor: (File) -> Unit,
    onDeleteFile: (File) -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "tally")
    val tallyAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "tallyAlpha"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PrismTokens.Bg),
        contentPadding = PaddingValues(PrismTokens.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(PrismTokens.SectionGap)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "PrismRec",
                        color = PrismTokens.TextPrimary,
                        fontFamily = PrismFonts.Display,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Native OpenGL ES · Smooth Cursor",
                        color = PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Body,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val resText = when (config.resolutionPreset) {
                    RecorderConfig.RESOLUTION_720P -> "720p"
                    RecorderConfig.RESOLUTION_NATIVE -> "NATIVE"
                    else -> "1080p"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(PrismTokens.SurfaceRaised)
                        .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "$resText · ${config.fps}fps",
                        color = PrismTokens.Amber,
                        fontFamily = PrismFonts.Mono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        item {
            AnimatedVisibility(
                visible = state.lastError.isNotBlank(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PrismTokens.Accent.copy(alpha = 0.14f))
                        .border(1.dp, PrismTokens.Accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = state.lastError,
                        color = PrismTokens.TextPrimary,
                        fontFamily = PrismFonts.Body,
                        fontSize = 12.sp
                    )
                }
            }
        }

        item {
            PrismPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .graphicsLayer {
                                        alpha = if (state.isRecording && !state.isPaused) tallyAlpha else 1f
                                    }
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            state.isRecording && !state.isPaused -> PrismTokens.Accent
                                            state.isPaused -> PrismTokens.Amber
                                            else -> PrismTokens.TextSecondary
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    state.isRecording && state.isPaused -> "PAUSED"
                                    state.isRecording -> "RECORDING LIVE"
                                    else -> "STANDBY"
                                },
                                color = if (state.isRecording) PrismTokens.Accent else PrismTokens.TextSecondary,
                                fontFamily = PrismFonts.Mono,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = formatDuration(state.elapsedMs),
                            color = PrismTokens.TextPrimary,
                            fontFamily = PrismFonts.Mono,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    AnimatedVisibility(
                        visible = state.isRecording,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(PrismTokens.SurfaceRaised)
                                .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.2fx", state.currentZoom),
                                color = PrismTokens.Amber,
                                fontFamily = PrismFonts.Mono,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val ctaBg by animateColorAsState(
                    targetValue = if (state.isRecording) PrismTokens.SurfaceRaised else PrismTokens.Accent,
                    animationSpec = tween(220),
                    label = "ctaBg"
                )
                val ctaBorder by animateColorAsState(
                    targetValue = if (state.isRecording) PrismTokens.Accent else Color.Transparent,
                    animationSpec = tween(220),
                    label = "ctaBorder"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(ctaBg)
                            .border(1.dp, ctaBorder, RoundedCornerShape(13.dp))
                            .bounceClick(scaleDown = 0.97f, onClick = onStartOrStop),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (state.isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (state.isRecording) PrismTokens.Accent else Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.isRecording) "Stop Capture" else "Start Recording",
                            color = Color.White,
                            fontFamily = PrismFonts.Display,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    AnimatedVisibility(visible = state.isRecording) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(PrismTokens.SurfaceRaised)
                                .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(13.dp))
                                .bounceClick(onClick = onTogglePause),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = "Pause",
                                tint = PrismTokens.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            PrismPanel {
                PrismSectionTitle(
                    title = "Input & Overlay Status",
                    subtitle = "Shizuku for pixel-exact touch stream, Accessibility as fallback"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadgeButton(
                        label = "Shizuku",
                        active = state.shizukuReady,
                        onClick = onRequestShizuku,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadgeButton(
                        label = "Access",
                        active = state.accessibilityReady,
                        onClick = onOpenAccessibility,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadgeButton(
                        label = "Overlay",
                        active = state.overlayReady,
                        onClick = onRequestOverlay,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            PrismPanel {
                PrismSectionTitle(
                    title = "Studio Profiles",
                    subtitle = "Switch presets or toggle live modules"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrismOptionChip(
                        label = "Tutorial",
                        selected = config.cursorEnabled && config.autoZoomEnabled && config.studioCanvasEnabled && config.studioCanvasTheme == 0,
                        onClick = { onConfigChange(RecorderConfig.tutorialPreset()) },
                        modifier = Modifier.weight(1f)
                    )
                    PrismOptionChip(
                        label = "Reels 9:16",
                        selected = config.studioCanvasEnabled && config.studioCanvasTheme == 2,
                        onClick = { onConfigChange(RecorderConfig.reelsPreset()) },
                        modifier = Modifier.weight(1f)
                    )
                    PrismOptionChip(
                        label = "Raw 1080p",
                        selected = !config.cursorEnabled && !config.autoZoomEnabled && !config.studioCanvasEnabled,
                        onClick = { onConfigChange(RecorderConfig.raw1080pPreset()) },
                        modifier = Modifier.weight(1f)
                    )
                }

                PrismDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrismOptionChip(
                        label = if (config.cursorEnabled) "Cursor · ON" else "Cursor · OFF",
                        selected = config.cursorEnabled,
                        accent = PrismTokens.Success,
                        onClick = { onConfigChange(config.copy().apply { cursorEnabled = !cursorEnabled }) },
                        modifier = Modifier.weight(1f)
                    )
                    PrismOptionChip(
                        label = if (config.autoZoomEnabled) "Zoom · ON" else "Zoom · OFF",
                        selected = config.autoZoomEnabled,
                        accent = PrismTokens.Success,
                        onClick = { onConfigChange(config.copy().apply { autoZoomEnabled = !autoZoomEnabled }) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrismOptionChip(
                        label = if (config.liveDrawEnabled) "Draw · ON" else "Draw · OFF",
                        selected = config.liveDrawEnabled,
                        accent = PrismTokens.Success,
                        onClick = { onConfigChange(config.copy().apply { liveDrawEnabled = !liveDrawEnabled }) },
                        modifier = Modifier.weight(1f)
                    )
                    PrismOptionChip(
                        label = if (config.studioCanvasEnabled) "Canvas · ON" else "Canvas · OFF",
                        selected = config.studioCanvasEnabled,
                        accent = PrismTokens.Success,
                        onClick = { onConfigChange(config.copy().apply { studioCanvasEnabled = !studioCanvasEnabled }) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Captures",
                    color = PrismTokens.TextPrimary,
                    fontFamily = PrismFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${state.recordings.size} clips · tap to preview & edit",
                    color = PrismTokens.TextSecondary,
                    fontFamily = PrismFonts.Mono,
                    fontSize = 11.sp
                )
            }
        }

        if (state.recordings.isEmpty()) {
            item {
                PrismPanel {
                    Text(
                        text = "No captures yet. Hit Start Recording to create your first 1080p clip.",
                        color = PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Body,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(state.recordings, key = { it.absolutePath }) { file ->
                CaptureClipCard(
                    file = file,
                    onOpenEditor = { onOpenEditor(file) },
                    onDelete = { onDeleteFile(file) }
                )
            }
        }
    }
}

@Composable
private fun CaptureClipCard(
    file: File,
    onOpenEditor: () -> Unit,
    onDelete: () -> Unit
) {
    var thumb by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var durationMs by remember(file.absolutePath) { mutableStateOf(0L) }

    LaunchedEffect(file.absolutePath) {
        val loaded = withContext(Dispatchers.IO) {
            val t = VideoEditorEngine.extractSingleThumb(file)
            val m = VideoEditorEngine.probe(file)
            Pair(t, m.durationMs)
        }
        thumb = loaded.first
        durationMs = loaded.second
    }

    PrismPanel(
        modifier = Modifier.bounceClick(scaleDown = 0.98f, onClick = onOpenEditor)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PrismTokens.SurfaceRaised)
                    .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = PrismTokens.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Text(
                    text = file.name,
                    color = PrismTokens.TextPrimary,
                    fontFamily = PrismFonts.Body,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "%s · %.1f MB",
                        formatDuration(durationMs),
                        file.length() / (1024f * 1024f)
                    ),
                    color = PrismTokens.TextSecondary,
                    fontFamily = PrismFonts.Mono,
                    fontSize = 11.sp
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onOpenEditor) {
                    Icon(
                        imageVector = Icons.Default.ContentCut,
                        contentDescription = "Preview & Edit",
                        tint = PrismTokens.Amber
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete",
                        tint = PrismTokens.Accent
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadgeButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = if (active) PrismTokens.Success else PrismTokens.Amber,
        animationSpec = tween(200),
        label = "dotColor"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) PrismTokens.Success.copy(alpha = 0.45f) else PrismTokens.Hairline,
        animationSpec = tween(200),
        label = "badgeBorder"
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PrismTokens.SurfaceRaised)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .bounceClick(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = PrismTokens.TextPrimary,
            fontFamily = PrismFonts.Body,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
