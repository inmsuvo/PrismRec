package com.suvo.prismrec.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suvo.prismrec.core.RecorderConfig
import java.io.File
import java.util.Locale

data class StudioUiState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val currentZoom: Float = 1.0f,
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
    onPlayFile: (File) -> Unit,
    onDeleteFile: (File) -> Unit
) {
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
                Column {
                    Text(
                        text = "PrismRec Studio",
                        color = PrismTokens.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    )
                    Text(
                        text = "1080p Native OpenGL ES · Smooth Cursor Engine",
                        color = PrismTokens.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                val resText = when (config.resolutionPreset) {
                    RecorderConfig.RESOLUTION_720P -> "720p"
                    RecorderConfig.RESOLUTION_NATIVE -> "NATIVE"
                    else -> "1080p"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(PrismTokens.SurfaceElevated)
                        .border(1.dp, PrismTokens.Border, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "$resText · ${config.fps}fps",
                        color = PrismTokens.Accent,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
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
                    Column {
                        Text(
                            text = if (state.isRecording) {
                                if (state.isPaused) "PAUSED" else "RECORDING LIVE"
                            } else {
                                "READY TO CAPTURE"
                            },
                            color = if (state.isRecording) PrismTokens.RecordRed else PrismTokens.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = formatDuration(state.elapsedMs),
                            color = PrismTokens.TextPrimary,
                            fontSize = 32.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (state.isRecording) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(PrismTokens.Accent.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, "ZOOM %.2fx", state.currentZoom),
                                color = PrismTokens.Accent,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onStartOrStop,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isRecording) PrismTokens.SurfaceElevated else PrismTokens.RecordRed,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = if (state.isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (state.isRecording) PrismTokens.RecordRed else Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.isRecording) "Stop Recording" else "Start Recording",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (state.isRecording) {
                        Button(
                            onClick = onTogglePause,
                            modifier = Modifier.height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrismTokens.SurfaceElevated,
                                contentColor = PrismTokens.TextPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            PrismPanel {
                PrismSectionTitle(
                    title = "Touch & Overlay Engine",
                    subtitle = "Enable Shizuku for pixel-exact cursor tracking, or Accessibility as fallback"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadgeButton(
                        label = if (state.shizukuReady) "Shizuku ON" else "Setup Shizuku",
                        active = state.shizukuReady,
                        onClick = onRequestShizuku,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadgeButton(
                        label = if (state.accessibilityReady) "Access ON" else "Accessibility",
                        active = state.accessibilityReady,
                        onClick = onOpenAccessibility,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadgeButton(
                        label = if (state.overlayReady) "Overlay ON" else "Overlay",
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
                    title = "Quick Presets",
                    subtitle = "One-tap studio profiles"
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

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrismOptionChip(
                        label = if (config.cursorEnabled) "Cursor: ON" else "Cursor: OFF",
                        selected = config.cursorEnabled,
                        onClick = {
                            onConfigChange(config.copy().apply { cursorEnabled = !cursorEnabled })
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PrismOptionChip(
                        label = if (config.autoZoomEnabled) "Auto-Zoom: ON" else "Auto-Zoom: OFF",
                        selected = config.autoZoomEnabled,
                        onClick = {
                            onConfigChange(config.copy().apply { autoZoomEnabled = !autoZoomEnabled })
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrismOptionChip(
                        label = if (config.liveDrawEnabled) "Live Draw: ON" else "Live Draw: OFF",
                        selected = config.liveDrawEnabled,
                        onClick = {
                            onConfigChange(config.copy().apply { liveDrawEnabled = !liveDrawEnabled })
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PrismOptionChip(
                        label = if (config.studioCanvasEnabled) "Canvas: ON" else "Canvas: OFF",
                        selected = config.studioCanvasEnabled,
                        onClick = {
                            onConfigChange(config.copy().apply { studioCanvasEnabled = !studioCanvasEnabled })
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Text(
                text = "Recent Recordings (${state.recordings.size})",
                color = PrismTokens.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (state.recordings.isEmpty()) {
            item {
                PrismPanel {
                    Text(
                        text = "No recordings yet. Tap Start Recording to create your first 1080p studio capture.",
                        color = PrismTokens.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(state.recordings, key = { it.absolutePath }) { file ->
                PrismPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                color = PrismTokens.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f MB", file.length() / (1024f * 1024f)),
                                color = PrismTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Row {
                            IconButton(onClick = { onPlayFile(file) }) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play",
                                    tint = PrismTokens.Accent
                                )
                            }
                            IconButton(onClick = { onDeleteFile(file) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = PrismTokens.RecordRed
                                )
                            }
                        }
                    }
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
    val dotColor = if (active) PrismTokens.Success else PrismTokens.Warning
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PrismTokens.SurfaceElevated)
            .border(1.dp, if (active) PrismTokens.Success.copy(alpha = 0.4f) else PrismTokens.Border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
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
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
