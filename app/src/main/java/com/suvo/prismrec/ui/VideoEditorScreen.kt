package com.suvo.prismrec.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.suvo.prismrec.core.AspectPreset
import com.suvo.prismrec.core.EditorClipSpec
import com.suvo.prismrec.core.FilterPreset
import com.suvo.prismrec.core.Media3EditorEngine
import com.suvo.prismrec.core.Media3ProjectSpec
import com.suvo.prismrec.core.TextOverlaySpec
import com.suvo.prismrec.core.TextPosition
import com.suvo.prismrec.core.VideoEditorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class EditorUndoState(
    val clips: List<EditorClipSpec>,
    val selectedClipId: Long,
    val aspectPreset: AspectPreset,
    val zoomCrop: Float,
    val rotationDeg: Int,
    val flipHorizontal: Boolean,
    val filterPreset: FilterPreset,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val motionBlurEnabled: Boolean,
    val motionBlurStrength: Float,
    val textOverlay: TextOverlaySpec
)

@OptIn(UnstableApi::class)
@Composable
fun VideoEditorScreen(
    file: File,
    onBack: () -> Unit,
    onShare: (File) -> Unit,
    onExportCreated: (File) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var meta by remember(file) { mutableStateOf<VideoEditorEngine.VideoMeta?>(null) }
    var filmstrip by remember(file) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var durationMs by remember(file) { mutableLongStateOf(1000L) }

    // ExoPlayer instance
    val exoPlayer = remember(file) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
        }
    }
    var isPlaying by remember(file) { mutableStateOf(false) }

    // Multi-clip project state
    var nextClipId by remember(file) { mutableLongStateOf(2L) }
    var clips by remember(file) { mutableStateOf(listOf(EditorClipSpec(1L, 0L, 1000L))) }
    var selectedClipId by remember(file) { mutableLongStateOf(1L) }
    var activeClipIndex by remember(file) { mutableIntStateOf(0) }
    var playheadOutMs by remember(file) { mutableLongStateOf(0L) }
    var lastSeekWallMs by remember(file) { mutableLongStateOf(0L) }

    // Visual editing parameters (all burned into MP4 via Media3 Transformer!)
    var aspectPreset by remember(file) { mutableStateOf(AspectPreset.ORIGINAL) }
    var zoomCrop by remember(file) { mutableFloatStateOf(1.0f) }
    var rotationDeg by remember(file) { mutableIntStateOf(0) }
    var flipHorizontal by remember(file) { mutableStateOf(false) }
    var filterPreset by remember(file) { mutableStateOf(FilterPreset.ORIGINAL) }
    var brightness by remember(file) { mutableFloatStateOf(0f) }
    var contrast by remember(file) { mutableFloatStateOf(0f) }
    var saturation by remember(file) { mutableFloatStateOf(0f) }
    var motionBlurEnabled by remember(file) { mutableStateOf(false) }
    var motionBlurStrength by remember(file) { mutableFloatStateOf(0.50f) }
    var textOverlay by remember(file) { mutableStateOf(TextOverlaySpec()) }

    // Undo / Redo
    var undoStack by remember(file) { mutableStateOf<List<EditorUndoState>>(emptyList()) }
    var redoStack by remember(file) { mutableStateOf<List<EditorUndoState>>(emptyList()) }

    // Timeline zoom & bottom tab (0=Edit, 1=Speed, 2=Canvas, 3=Text, 4=Filters, 5=Adjust)
    var timelineZoom by remember { mutableFloatStateOf(1.0f) }
    var activeTab by remember { mutableIntStateOf(0) }

    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }

    val scrollState = rememberScrollState()
    var programmaticScroll by remember { mutableStateOf(false) }

    val totalOutputMs = remember(clips) {
        max(250L, clips.sumOf { it.effectiveDurationMs })
    }

    val dpPerSec = 44f * timelineZoom
    val pxPerSec = with(density) { dpPerSec.dp.toPx() }.coerceAtLeast(20f)
    val totalTrackPx = ((totalOutputMs / 1000f) * pxPerSec).coerceAtLeast(1f)

    val latestClips by rememberUpdatedState(clips)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestPxPerSec by rememberUpdatedState(pxPerSec)

    val selectedClip = clips.firstOrNull { it.id == selectedClipId } ?: clips.firstOrNull()

    fun snapshot(): EditorUndoState = EditorUndoState(
        clips = clips,
        selectedClipId = selectedClipId,
        aspectPreset = aspectPreset,
        zoomCrop = zoomCrop,
        rotationDeg = rotationDeg,
        flipHorizontal = flipHorizontal,
        filterPreset = filterPreset,
        brightness = brightness,
        contrast = contrast,
        saturation = saturation,
        motionBlurEnabled = motionBlurEnabled,
        motionBlurStrength = motionBlurStrength,
        textOverlay = textOverlay
    )

    fun pushUndo() {
        undoStack = (undoStack + snapshot()).takeLast(25)
        redoStack = emptyList()
    }

    fun restore(s: EditorUndoState) {
        clips = s.clips
        selectedClipId = s.selectedClipId
        aspectPreset = s.aspectPreset
        zoomCrop = s.zoomCrop
        rotationDeg = s.rotationDeg
        flipHorizontal = s.flipHorizontal
        filterPreset = s.filterPreset
        brightness = s.brightness
        contrast = s.contrast
        saturation = s.saturation
        motionBlurEnabled = s.motionBlurEnabled
        motionBlurStrength = s.motionBlurStrength
        textOverlay = s.textOverlay
        val newTotal = max(250L, s.clips.sumOf { it.effectiveDurationMs })
        playheadOutMs = playheadOutMs.coerceIn(0L, newTotal)
    }

    fun mapOutputToClip(outMs: Long, segs: List<EditorClipSpec> = clips): Pair<Int, Long> {
        var acc = 0L
        val total = max(250L, segs.sumOf { it.effectiveDurationMs })
        val clamped = outMs.coerceIn(0L, total)
        for (i in segs.indices) {
            val seg = segs[i]
            val effDur = seg.effectiveDurationMs
            if (clamped <= acc + effDur || i == segs.lastIndex) {
                val offsetEff = (clamped - acc).coerceIn(0L, effDur)
                val rawOffset = (offsetEff * seg.speed).toLong().coerceIn(0L, seg.rawDurationMs)
                return Pair(i, seg.startMs + rawOffset)
            }
            acc += effDur
        }
        return Pair(0, segs.firstOrNull()?.startMs ?: 0L)
    }

    fun clipStartOutMs(index: Int, segs: List<EditorClipSpec> = clips): Long {
        var acc = 0L
        for (i in 0 until min(index, segs.size)) {
            acc += segs[i].effectiveDurationMs
        }
        return acc
    }

    fun applyClipPlaybackParams(clip: EditorClipSpec) {
        try {
            exoPlayer.volume = if (clip.muted) 0f else 1f
            exoPlayer.playbackParameters = PlaybackParameters(clip.speed.coerceIn(0.25f, 4.0f))
        } catch (_: Throwable) {
        }
    }

    fun seekToOutput(targetOutMs: Long, syncScroll: Boolean, throttle: Boolean = false) {
        val segs = latestClips
        val total = max(250L, segs.sumOf { it.effectiveDurationMs })
        val clamped = targetOutMs.coerceIn(0L, total)
        playheadOutMs = clamped
        val (idx, srcMs) = mapOutputToClip(clamped, segs)
        activeClipIndex = idx
        segs.getOrNull(idx)?.let { applyClipPlaybackParams(it) }

        if (syncScroll) {
            val targetPx = ((clamped / 1000f) * latestPxPerSec).roundToInt()
            scope.launch {
                programmaticScroll = true
                scrollState.scrollTo(targetPx)
                programmaticScroll = false
            }
        }

        val now = System.currentTimeMillis()
        if (throttle && (now - lastSeekWallMs) < 55L) return
        lastSeekWallMs = now
        try {
            exoPlayer.seekTo(srcMs)
        } catch (_: Throwable) {
        }
    }

    fun togglePlayPause() {
        if (isPlaying) {
            exoPlayer.pause()
            isPlaying = false
        } else {
            if (playheadOutMs >= totalOutputMs - 60L) {
                seekToOutput(0L, syncScroll = true, throttle = false)
            } else {
                val (idx, srcMs) = mapOutputToClip(playheadOutMs)
                activeClipIndex = idx
                clips.getOrNull(idx)?.let { applyClipPlaybackParams(it) }
                exoPlayer.seekTo(srcMs)
            }
            exoPlayer.play()
            isPlaying = true
        }
    }

    fun splitAtCenterPlayhead() {
        val (idx, srcMs) = mapOutputToClip(playheadOutMs)
        val seg = clips.getOrNull(idx) ?: return
        if (srcMs <= seg.startMs + 250L || srcMs >= seg.endMs - 250L) {
            Toast.makeText(context, "Scroll timeline so a clip is under the white line to split", Toast.LENGTH_SHORT).show()
            return
        }
        pushUndo()
        val left = seg.copy(endMs = srcMs)
        val rightId = nextClipId++
        val right = seg.copy(id = rightId, startMs = srcMs, endMs = seg.endMs)
        val updated = clips.toMutableList()
        updated[idx] = left
        updated.add(idx + 1, right)
        clips = updated
        selectedClipId = rightId
    }

    fun deleteSelectedClip() {
        if (clips.size <= 1) {
            Toast.makeText(context, "Keep at least 1 clip", Toast.LENGTH_SHORT).show()
            return
        }
        val idx = clips.indexOfFirst { it.id == selectedClipId }.takeIf { it >= 0 } ?: return
        pushUndo()
        val updated = clips.toMutableList()
        updated.removeAt(idx)
        clips = updated
        selectedClipId = updated[min(idx, updated.lastIndex)].id
        val newTotal = max(250L, updated.sumOf { it.effectiveDurationMs })
        seekToOutput(playheadOutMs.coerceIn(0L, newTotal), syncScroll = true, throttle = false)
    }

    fun duplicateSelectedClip() {
        val idx = clips.indexOfFirst { it.id == selectedClipId }.takeIf { it >= 0 } ?: return
        pushUndo()
        val copyId = nextClipId++
        val updated = clips.toMutableList()
        updated.add(idx + 1, clips[idx].copy(id = copyId))
        clips = updated
        selectedClipId = copyId
    }

    fun moveSelectedClip(delta: Int) {
        val idx = clips.indexOfFirst { it.id == selectedClipId }.takeIf { it >= 0 } ?: return
        val target = idx + delta
        if (target !in clips.indices) return
        pushUndo()
        val updated = clips.toMutableList()
        val item = updated.removeAt(idx)
        updated.add(target, item)
        clips = updated
    }

    fun updateSelectedClip(transform: (EditorClipSpec) -> EditorClipSpec) {
        val idx = clips.indexOfFirst { it.id == selectedClipId }.takeIf { it >= 0 } ?: return
        pushUndo()
        val updated = clips.toMutableList()
        updated[idx] = transform(updated[idx])
        clips = updated
        applyClipPlaybackParams(updated[idx])
    }

    // Load metadata & filmstrip
    LaunchedEffect(file) {
        val probed = withContext(Dispatchers.IO) { VideoEditorEngine.probe(file) }
        meta = probed
        val dur = max(1000L, probed.durationMs)
        durationMs = dur
        clips = listOf(EditorClipSpec(1L, 0L, dur))
        selectedClipId = 1L
        nextClipId = 2L
        playheadOutMs = 0L
        filmstrip = withContext(Dispatchers.IO) { VideoEditorEngine.extractFilmstrip(file, 24) }
    }

    // Lifecycle cleanup for ExoPlayer
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
                isPlaying = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    // Center-playhead user scroll -> smooth frame scrub!
    LaunchedEffect(scrollState.value, scrollState.isScrollInProgress) {
        if (!programmaticScroll && !isPlaying && scrollState.isScrollInProgress) {
            val outMs = ((scrollState.value / latestPxPerSec) * 1000f).toLong()
            seekToOutput(outMs, syncScroll = false, throttle = true)
        }
    }
    LaunchedEffect(scrollState.isScrollInProgress) {
        if (!scrollState.isScrollInProgress && !programmaticScroll && !isPlaying) {
            val outMs = ((scrollState.value / latestPxPerSec) * 1000f).toLong()
            seekToOutput(outMs, syncScroll = false, throttle = false)
        }
    }

    // Multi-clip playback loop -> glides timeline smoothly under center playhead!
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            val segs = latestClips
            val seg = segs.getOrNull(activeClipIndex)
            if (seg == null) {
                exoPlayer.pause()
                isPlaying = false
            } else {
                val pos = exoPlayer.currentPosition
                if (pos >= seg.endMs - 35L) {
                    if (activeClipIndex < segs.lastIndex) {
                        activeClipIndex += 1
                        val nextSeg = segs[activeClipIndex]
                        applyClipPlaybackParams(nextSeg)
                        exoPlayer.seekTo(nextSeg.startMs)
                        playheadOutMs = clipStartOutMs(activeClipIndex, segs)
                    } else {
                        exoPlayer.pause()
                        isPlaying = false
                        playheadOutMs = max(250L, segs.sumOf { it.effectiveDurationMs })
                    }
                } else {
                    val rawOff = (pos - seg.startMs).coerceIn(0L, seg.rawDurationMs)
                    val effOff = (rawOff / seg.speed).toLong().coerceIn(0L, seg.effectiveDurationMs)
                    playheadOutMs = clipStartOutMs(activeClipIndex, segs) + effOff
                }
                val targetScroll = ((playheadOutMs / 1000f) * latestPxPerSec).roundToInt()
                programmaticScroll = true
                scrollState.scrollTo(targetScroll)
                programmaticScroll = false
            }
            delay(33L)
        }
    }

    val rawW = meta?.width?.takeIf { it > 0 } ?: 1080
    val rawH = meta?.height?.takeIf { it > 0 } ?: 1920
    val nativeRot = meta?.rotation ?: 0
    val sourceAspect = if (nativeRot == 90 || nativeRot == 270) {
        rawH.toFloat() / rawW.toFloat()
    } else {
        rawW.toFloat() / rawH.toFloat()
    }.coerceIn(0.42f, 2.2f)
    val previewAspect = aspectPreset.ratio ?: sourceAspect

    // Live visual filter overlay tint for instant feedback (exact GPU shaders run on Media3 export)
    val previewTintColor = when (filterPreset) {
        FilterPreset.ORIGINAL -> Color.Transparent
        FilterPreset.VIVID -> Color(0x18FF6D00)
        FilterPreset.WARM -> Color(0x22FF9E44)
        FilterPreset.COOL -> Color(0x2238BDF8)
        FilterPreset.CINEMA -> Color(0x241B263B)
        FilterPreset.BW -> Color(0x55222222)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A09))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. TOP BAR (Back, Meta, Undo, Redo, Share, Export)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121210))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    exoPlayer.pause()
                    onBack()
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PrismTokens.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = file.nameWithoutExtension,
                    color = PrismTokens.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatTimeMs(totalOutputMs)}  •  ${clips.size} clip${if (clips.size == 1) "" else "s"}  •  ${aspectPreset.label}${if (motionBlurEnabled) "  •  MB ${(motionBlurStrength * 100).roundToInt()}%" else ""}",
                    color = PrismTokens.TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = PrismFonts.Mono
                )
            }
            IconButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        redoStack = (redoStack + snapshot()).takeLast(25)
                        val prev = undoStack.last()
                        undoStack = undoStack.dropLast(1)
                        restore(prev)
                    }
                },
                enabled = undoStack.isNotEmpty(),
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (undoStack.isNotEmpty()) PrismTokens.TextPrimary else Color(0xFF454542),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = {
                    if (redoStack.isNotEmpty()) {
                        undoStack = (undoStack + snapshot()).takeLast(25)
                        val next = redoStack.last()
                        redoStack = redoStack.dropLast(1)
                        restore(next)
                    }
                },
                enabled = redoStack.isNotEmpty(),
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (redoStack.isNotEmpty()) PrismTokens.TextPrimary else Color(0xFF454542),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = { onShare(file) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Share, contentDescription = "Share", tint = PrismTokens.TextSecondary, modifier = Modifier.size(17.dp))
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isExporting) PrismTokens.SurfaceRaised else PrismTokens.Accent)
                    .clickable(enabled = !isExporting) {
                        exoPlayer.pause()
                        isPlaying = false
                        isExporting = true
                        exportProgress = 0f
                        val project = Media3ProjectSpec(
                            clips = clips,
                            aspectPreset = aspectPreset,
                            zoomCrop = zoomCrop,
                            rotationDeg = rotationDeg,
                            flipHorizontal = flipHorizontal,
                            filterPreset = filterPreset,
                            brightness = brightness,
                            contrast = contrast,
                            saturation = saturation,
                            motionBlurEnabled = motionBlurEnabled,
                            motionBlurStrength = motionBlurStrength,
                            textOverlay = textOverlay
                        )
                        Media3EditorEngine.exportProject(
                            context = context,
                            inputFile = file,
                            spec = project,
                            sourceWidth = rawW,
                            sourceHeight = rawH,
                            callback = object : Media3EditorEngine.Callback {
                                override fun onProgress(progress: Float) {
                                    exportProgress = progress
                                }

                                override fun onComplete(outputFile: File) {
                                    isExporting = false
                                    Toast.makeText(context, "Exported: ${outputFile.name}", Toast.LENGTH_SHORT).show()
                                    onExportCreated(outputFile)
                                }

                                override fun onError(reason: String) {
                                    isExporting = false
                                    Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = if (isExporting) "${(exportProgress * 100).roundToInt()}%" else "Export",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (isExporting) {
            LinearProgressIndicator(
                progress = { exportProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = PrismTokens.Accent,
                trackColor = PrismTokens.SurfaceRaised
            )
        }

        // 2. LIVE EXOPLAYER PREVIEW STAGE (Aspect Ratio + Zoom + Rotate/Flip + Filter + Text Overlay)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .clickable { togglePlayPause() }
                .padding(vertical = 8.dp, horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(previewAspect, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0E0E0D))
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    update = { pv ->
                        pv.resizeMode = if (aspectPreset != AspectPreset.ORIGINAL) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = rotationDeg.toFloat()
                            scaleX = zoomCrop * (if (flipHorizontal) -1f else 1f)
                            scaleY = zoomCrop
                        }
                )

                // Live filter & brightness preview tint
                if (previewTintColor != Color.Transparent) {
                    Box(modifier = Modifier.fillMaxSize().background(previewTintColor))
                }
                if (abs(brightness) > 0.02f) {
                    val bCol = if (brightness > 0f) {
                        Color.White.copy(alpha = (brightness * 0.45f).coerceIn(0f, 0.35f))
                    } else {
                        Color.Black.copy(alpha = (-brightness * 0.55f).coerceIn(0f, 0.45f))
                    }
                    Box(modifier = Modifier.fillMaxSize().background(bCol))
                }

                // Live Text Overlay preview (matches exact Media3 burn-in position & style)
                if (textOverlay.text.isNotBlank()) {
                    val align = when (textOverlay.position) {
                        TextPosition.TOP -> Alignment.TopCenter
                        TextPosition.CENTER -> Alignment.Center
                        TextPosition.BOTTOM -> Alignment.BottomCenter
                    }
                    Box(
                        modifier = Modifier
                            .align(align)
                            .padding(vertical = 22.dp, horizontal = 12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (textOverlay.hasBackground) Color(0xB2101010) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = textOverlay.text.trim(),
                            color = Color(textOverlay.colorArgb),
                            fontSize = (15f * textOverlay.sizeScale).sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (!isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                        .border(1.dp, Color(0x44FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
        }

        // 3. TRANSPORT + QUICK SPLIT + ZOOM BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121210))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { seekToOutput(playheadOutMs - 100L, syncScroll = true, throttle = false) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "-0.1s", tint = PrismTokens.TextSecondary, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(PrismTokens.Accent)
                    .clickable { togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = { seekToOutput(playheadOutMs + 100L, syncScroll = true, throttle = false) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Filled.SkipNext, contentDescription = "+0.1s", tint = PrismTokens.TextSecondary, modifier = Modifier.size(18.dp))
            }

            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${formatTimePrecise(playheadOutMs)} / ${formatTimeMs(totalOutputMs)}",
                color = PrismTokens.TextPrimary,
                fontSize = 11.5.sp,
                fontFamily = PrismFonts.Mono,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.weight(1f))

            // Quick Split right at center playhead
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF22221E))
                    .border(1.dp, Color(0xFF3A3A34), RoundedCornerShape(8.dp))
                    .clickable { splitAtCenterPlayhead() }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.ContentCut, contentDescription = "Split", tint = PrismTokens.Accent, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Split", color = PrismTokens.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = { timelineZoom = (timelineZoom - 0.5f).coerceIn(0.5f, 3.5f) },
                modifier = Modifier.size(26.dp)
            ) {
                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom Out", tint = PrismTokens.TextSecondary, modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { timelineZoom = (timelineZoom + 0.5f).coerceIn(0.5f, 3.5f) },
                modifier = Modifier.size(26.dp)
            ) {
                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom In", tint = PrismTokens.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }

        // 4. CAPCUT-STYLE CENTER-PLAYHEAD SCROLLABLE TIMELINE
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(106.dp)
                .background(Color(0xFF0E0E0C))
        ) {
            val halfViewportDp = maxWidth / 2
            val totalSec = max(1, ceil(totalOutputMs / 1000.0).toInt())
            val stepSec = if (timelineZoom >= 1.5f) 1 else 2

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(scrollState)
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(halfViewportDp))

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        // Ruler aligned 1:1 with clip blocks
                        Box(
                            modifier = Modifier
                                .width(((totalOutputMs / 1000f) * dpPerSec).coerceAtLeast(60f).dp)
                                .height(20.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                for (s in 0..totalSec) {
                                    val x = s * pxPerSec
                                    if (x > size.width + 2f) break
                                    val major = (s % stepSec == 0)
                                    drawLine(
                                        color = if (major) Color(0xFF707068) else Color(0xFF343430),
                                        start = Offset(x, size.height - if (major) 8f else 4f),
                                        end = Offset(x, size.height),
                                        strokeWidth = if (major) 1.5f else 1f
                                    )
                                }
                            }
                            for (s in 0..totalSec step stepSec) {
                                val xPx = (s * pxPerSec).roundToInt()
                                Text(
                                    text = formatTimeMs(s * 1000L),
                                    color = Color(0xFF8A8A82),
                                    fontSize = 9.sp,
                                    fontFamily = PrismFonts.Mono,
                                    modifier = Modifier.offset { IntOffset(xPx + 2, 0) }
                                )
                            }
                        }

                        // Filmstrip clip blocks + cut junction '+' dividers
                        Row(
                            modifier = Modifier.height(64.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            clips.forEachIndexed { idx, clip ->
                                val clipW = max(56f, (clip.effectiveDurationMs / 1000f) * dpPerSec)
                                val isSel = clip.id == selectedClipId

                                Box(
                                    modifier = Modifier
                                        .width(clipW.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1A1A18))
                                        .border(
                                            width = if (isSel) 2.dp else 1.dp,
                                            color = if (isSel) Color.White else Color(0xFF3A3A35),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { selectedClipId = clip.id }
                                ) {
                                    // Filmstrip thumbnails sliced to clip's exact source range
                                    if (filmstrip.isNotEmpty()) {
                                        val sf = (clip.startMs.toFloat() / max(1L, durationMs).toFloat()).coerceIn(0f, 1f)
                                        val ef = (clip.endMs.toFloat() / max(1L, durationMs).toFloat()).coerceIn(sf, 1f)
                                        val i0 = (sf * (filmstrip.size - 1)).roundToInt().coerceIn(0, filmstrip.lastIndex)
                                        val i1 = (ef * (filmstrip.size - 1)).roundToInt().coerceIn(i0, filmstrip.lastIndex)
                                        val slice = filmstrip.subList(i0, i1 + 1)
                                        Row(modifier = Modifier.fillMaxSize()) {
                                            slice.forEach { bmp ->
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                                )
                                            }
                                        }
                                    }

                                    // Clip info pill (index, duration, speed, mute)
                                    val speedTag = if (abs(clip.speed - 1f) > 0.02f) " • ${clip.speed}x" else ""
                                    val muteTag = if (clip.muted) " • M" else ""
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(start = if (isSel) 16.dp else 4.dp, top = 3.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xBB000000))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "C${idx + 1} ${String.format(Locale.US, "%.1fs", clip.effectiveDurationMs / 1000f)}$speedTag$muteTag",
                                            color = Color.White,
                                            fontSize = 8.5.sp,
                                            fontFamily = PrismFonts.Mono
                                        )
                                    }

                                    // Stable Left & Right trim handles on selected clip
                                    if (isSel) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .width(14.dp)
                                                .fillMaxHeight()
                                                .background(Color.White)
                                                .pointerInput(clip.id) {
                                                    detectHorizontalDragGestures(
                                                        onDragStart = { pushUndo() },
                                                        onHorizontalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            val curList = latestClips
                                                            val cIdx = curList.indexOfFirst { it.id == clip.id }
                                                            if (cIdx >= 0) {
                                                                val cur = curList[cIdx]
                                                                val deltaMs = ((dragAmount / latestPxPerSec) * 1000f * cur.speed).toLong()
                                                                val nextStart = (cur.startMs + deltaMs).coerceIn(0L, cur.endMs - 250L)
                                                                if (nextStart != cur.startMs) {
                                                                    val updated = curList.toMutableList()
                                                                    updated[cIdx] = cur.copy(startMs = nextStart)
                                                                    clips = updated
                                                                }
                                                            }
                                                        }
                                                    )
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(2.5.dp)
                                                    .height(20.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF141414))
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .width(14.dp)
                                                .fillMaxHeight()
                                                .background(Color.White)
                                                .pointerInput(clip.id) {
                                                    detectHorizontalDragGestures(
                                                        onDragStart = { pushUndo() },
                                                        onHorizontalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            val curList = latestClips
                                                            val cIdx = curList.indexOfFirst { it.id == clip.id }
                                                            if (cIdx >= 0) {
                                                                val cur = curList[cIdx]
                                                                val deltaMs = ((dragAmount / latestPxPerSec) * 1000f * cur.speed).toLong()
                                                                val nextEnd = (cur.endMs + deltaMs).coerceIn(cur.startMs + 250L, latestDurationMs)
                                                                if (nextEnd != cur.endMs) {
                                                                    val updated = curList.toMutableList()
                                                                    updated[cIdx] = cur.copy(endMs = nextEnd)
                                                                    clips = updated
                                                                }
                                                            }
                                                        }
                                                    )
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(2.5.dp)
                                                    .height(20.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF141414))
                                            )
                                        }
                                    }
                                }

                                // CapCut-style cut junction marker between split clips
                                if (idx < clips.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 2.dp)
                                            .size(16.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF282824))
                                            .border(1.dp, Color(0xFF55554E), RoundedCornerShape(4.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = "Cut",
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(halfViewportDp))
                }
            }

            // STATIONARY CENTER PLAYHEAD LINE (True CapCut / VN behavior!)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .background(Color.White)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 2.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(PrismTokens.Accent)
                    .border(1.5.dp, Color.White, CircleShape)
            )
        }

        // 5. CONTEXTUAL EDITING PANEL (6 REAL FEATURE SETS)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141412))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            when (activeTab) {
                0 -> {
                    // EDIT: Split, Delete, Duplicate, Move L/R, Rotate, Flip, Mute Clip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NleTile(Icons.Filled.ContentCut, "Split", PrismTokens.Accent) { splitAtCenterPlayhead() }
                        NleTile(
                            Icons.Filled.DeleteOutline,
                            "Delete",
                            if (clips.size > 1) Color(0xFFEF4444) else Color(0xFF555550)
                        ) { deleteSelectedClip() }
                        NleTile(Icons.Filled.ContentCopy, "Duplicate", PrismTokens.TextPrimary) { duplicateSelectedClip() }
                        NleTile(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Move L", PrismTokens.TextPrimary) { moveSelectedClip(-1) }
                        NleTile(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Move R", PrismTokens.TextPrimary) { moveSelectedClip(1) }
                        NleTile(Icons.AutoMirrored.Filled.RotateRight, "Rotate", if (rotationDeg != 0) PrismTokens.Amber else PrismTokens.TextPrimary) {
                            pushUndo()
                            rotationDeg = (rotationDeg + 90) % 360
                        }
                        NleTile(Icons.Filled.Flip, "Flip", if (flipHorizontal) PrismTokens.Amber else PrismTokens.TextPrimary) {
                            pushUndo()
                            flipHorizontal = !flipHorizontal
                        }
                        val muted = selectedClip?.muted == true
                        NleTile(
                            if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            if (muted) "Unmute" else "Mute",
                            if (muted) Color(0xFFEF4444) else PrismTokens.TextPrimary
                        ) {
                            updateSelectedClip { it.copy(muted = !it.muted) }
                        }
                    }
                }

                1 -> {
                    // SPEED (Per-clip speed, exported via Media3 SpeedChangeEffect + SonicAudioProcessor)
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    val curSpeed = selectedClip?.speed ?: 1.0f
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        speeds.forEach { spd ->
                            val sel = abs(curSpeed - spd) < 0.02f
                            ChoiceChip("${spd}x", sel, Modifier.weight(1f)) {
                                updateSelectedClip { it.copy(speed = spd) }
                            }
                        }
                    }
                }

                2 -> {
                    // CANVAS: Aspect Ratio + Zoom/Crop
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AspectPreset.entries.forEach { preset ->
                                ChoiceChip(preset.label, aspectPreset == preset, Modifier.weight(1f)) {
                                    pushUndo()
                                    aspectPreset = preset
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Zoom ${String.format(Locale.US, "%.2fx", zoomCrop)}",
                                color = PrismTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = PrismFonts.Mono,
                                modifier = Modifier.width(74.dp)
                            )
                            Slider(
                                value = zoomCrop,
                                onValueChange = { zoomCrop = it },
                                valueRange = 1.0f..2.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = PrismTokens.Accent,
                                    inactiveTrackColor = Color(0xFF2A2A26)
                                ),
                                modifier = Modifier.weight(1f).height(24.dp)
                            )
                        }
                    }
                }

                3 -> {
                    // TEXT OVERLAY (Burned into exported MP4 via Media3 OverlayEffect!)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = textOverlay.text,
                                onValueChange = { textOverlay = textOverlay.copy(text = it) },
                                placeholder = { Text("Add text on video...", fontSize = 12.sp, color = Color(0xFF70706A)) },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrismTokens.Accent,
                                    unfocusedBorderColor = Color(0xFF34342E),
                                    cursorColor = PrismTokens.Accent
                                ),
                                modifier = Modifier.weight(1f).height(46.dp)
                            )
                            ChoiceChip(
                                label = if (textOverlay.hasBackground) "Box ON" else "Box OFF",
                                selected = textOverlay.hasBackground
                            ) {
                                textOverlay = textOverlay.copy(hasBackground = !textOverlay.hasBackground)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val palette = listOf(Color.White, Color(0xFFFFD60A), Color(0xFFFF521B), Color(0xFF38BDF8), Color(0xFF22C55E))
                            palette.forEach { col ->
                                val isCol = textOverlay.colorArgb == col.toArgb()
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(if (isCol) 2.dp else 1.dp, if (isCol) PrismTokens.Accent else Color(0xFF444440), CircleShape)
                                        .clickable { textOverlay = textOverlay.copy(colorArgb = col.toArgb()) }
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            TextPosition.entries.forEach { pos ->
                                ChoiceChip(pos.label, textOverlay.position == pos, Modifier.weight(1f)) {
                                    textOverlay = textOverlay.copy(position = pos)
                                }
                            }
                        }
                    }
                }

                4 -> {
                    // FILTERS + MOTION BLUR SWITCH (for any normal video in editor)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterPreset.entries.forEach { f ->
                                ChoiceChip(f.label, filterPreset == f) {
                                    pushUndo()
                                    filterPreset = f
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChoiceChip(
                                label = if (motionBlurEnabled) "Motion Blur: ON" else "Motion Blur: OFF",
                                selected = motionBlurEnabled
                            ) {
                                pushUndo()
                                motionBlurEnabled = !motionBlurEnabled
                            }
                            if (motionBlurEnabled) {
                                listOf("35%" to 0.35f, "50%" to 0.50f, "72%" to 0.72f).forEach { (lbl, v) ->
                                    ChoiceChip(lbl, abs(motionBlurStrength - v) < 0.05f, Modifier.weight(1f)) {
                                        pushUndo()
                                        motionBlurStrength = v
                                    }
                                }
                            } else {
                                Text(
                                    text = "Applies GPU shutter blur on Export",
                                    color = PrismTokens.TextSecondary,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                    }
                }

                else -> {
                    // ADJUST: Brightness, Contrast, Saturation + Reset
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        AdjustRow("Bright", brightness, -0.5f..0.5f) { brightness = it }
                        AdjustRow("Contr", contrast, -0.5f..0.5f) { contrast = it }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Sat ${saturation.roundToInt()}",
                                color = PrismTokens.TextSecondary,
                                fontSize = 10.5.sp,
                                fontFamily = PrismFonts.Mono,
                                modifier = Modifier.width(56.dp)
                            )
                            Slider(
                                value = saturation,
                                onValueChange = { saturation = it },
                                valueRange = -100f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = PrismTokens.Accent,
                                    inactiveTrackColor = Color(0xFF2A2A26)
                                ),
                                modifier = Modifier.weight(1f).height(22.dp)
                            )
                            IconButton(
                                onClick = {
                                    pushUndo()
                                    brightness = 0f
                                    contrast = 0f
                                    saturation = 0f
                                    filterPreset = FilterPreset.ORIGINAL
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Reset", tint = PrismTokens.Amber, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // 6. BOTTOM 6-TAB NAVIGATION BAR
        val tabs = listOf("Edit", "Speed", "Canvas", "Text", "Filters", "Adjust")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0E0E0C))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                val sel = activeTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sel) Color(0x28FF521B) else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (sel) PrismTokens.Accent else Color(0xFF242420),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { activeTab = idx }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (sel) PrismTokens.Accent else PrismTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun NleTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(60.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1F1F1B))
            .border(1.dp, Color(0xFF30302A), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(label, color = PrismTokens.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color(0x33FF521B) else Color(0xFF20201C))
            .border(1.dp, if (selected) PrismTokens.Accent else Color(0xFF32322D), RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) PrismTokens.Accent else PrismTokens.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun AdjustRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label ${(value * 100).roundToInt()}",
            color = PrismTokens.TextSecondary,
            fontSize = 10.5.sp,
            fontFamily = PrismFonts.Mono,
            modifier = Modifier.width(62.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = PrismTokens.Accent,
                inactiveTrackColor = Color(0xFF2A2A26)
            ),
            modifier = Modifier.weight(1f).height(22.dp)
        )
    }
}

private fun formatTimeMs(ms: Long): String {
    val sec = max(0L, ms / 1000L)
    return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L)
}

private fun formatTimePrecise(ms: Long): String {
    val clamped = max(0L, ms)
    val sec = clamped / 1000L
    val tenths = (clamped % 1000L) / 100L
    return String.format(Locale.US, "%02d:%02d.%d", sec / 60L, sec % 60L, tenths)
}
