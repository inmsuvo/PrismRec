package com.suvo.prismrec.ui

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RangeSlider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.suvo.prismrec.core.VideoEditorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun VideoEditorScreen(
    file: File,
    onBack: () -> Unit,
    onShare: (File) -> Unit,
    onExportCreated: (File) -> Unit
) {
    val context = LocalContext.current
    var meta by remember(file) {
        mutableStateOf(VideoEditorEngine.VideoMeta(0L, 1080, 1920, 0, false, false, false))
    }
    var filmstrip by remember(file) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var sysWave by remember(file) { mutableStateOf(FloatArray(0)) }
    var micWave by remember(file) { mutableStateOf(FloatArray(0)) }
    var bookmarks by remember(file) { mutableStateOf<List<Long>>(emptyList()) }

    var mediaPlayer by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(file) { mutableStateOf(false) }
    var currentMs by remember(file) { mutableLongStateOf(0L) }
    var playbackSpeed by remember(file) { mutableFloatStateOf(1.0f) }
    var extraRotationDeg by remember(file) { mutableIntStateOf(0) }

    // Layer 1: Video Trim + Middle Cut
    var videoTrim by remember(file) { mutableStateOf(0f..1f) }
    var middleCutEnabled by remember(file) { mutableStateOf(false) }
    var middleCutRange by remember(file) { mutableStateOf(0.35f..0.60f) }

    // Layer 2: Device / System Audio
    var sysMuted by remember(file) { mutableStateOf(false) }
    var sysGain by remember(file) { mutableFloatStateOf(1.0f) }
    var sysTrim by remember(file) { mutableStateOf(0f..1f) }

    // Layer 3: Microphone Audio
    var micMuted by remember(file) { mutableStateOf(false) }
    var micGain by remember(file) { mutableFloatStateOf(1.0f) }
    var micTrim by remember(file) { mutableStateOf(0f..1f) }

    var isExporting by remember(file) { mutableStateOf(false) }
    var exportProgress by remember(file) { mutableFloatStateOf(0f) }

    LaunchedEffect(file) {
        val loadedMeta = withContext(Dispatchers.IO) { VideoEditorEngine.probe(file) }
        meta = loadedMeta
        videoTrim = 0f..1f
        sysTrim = 0f..1f
        micTrim = 0f..1f
        bookmarks = withContext(Dispatchers.IO) { VideoEditorEngine.loadBookmarksMs(file) }
        filmstrip = withContext(Dispatchers.IO) { VideoEditorEngine.extractFilmstrip(file, 8) }
        if (loadedMeta.hasSysStem) {
            sysWave = withContext(Dispatchers.IO) {
                VideoEditorEngine.extractWaveform(VideoEditorEngine.getSysStemFile(file), 44)
            }
        }
        if (loadedMeta.hasMicStem) {
            micWave = withContext(Dispatchers.IO) {
                VideoEditorEngine.extractWaveform(VideoEditorEngine.getMicStemFile(file), 44)
            }
        }
    }

    val totalMs = meta.durationMs.coerceAtLeast(1L)
    val trimStartMs = (videoTrim.start * totalMs).toLong()
    val trimEndMs = (videoTrim.endInclusive * totalMs).toLong().coerceAtLeast(trimStartMs + 300L)
    val cutStartMs = (middleCutRange.start * totalMs).toLong()
    val cutEndMs = (middleCutRange.endInclusive * totalMs).toLong()
    val effectiveCutMs = if (middleCutEnabled && cutStartMs > trimStartMs + 150L && cutEndMs < trimEndMs - 150L && cutEndMs > cutStartMs + 200L) {
        (cutEndMs - cutStartMs)
    } else 0L
    val finalOutputMs = (trimEndMs - trimStartMs - effectiveCutMs).coerceAtLeast(0L)

    LaunchedEffect(mediaPlayer, isPlaying, videoTrim, middleCutEnabled, middleCutRange, meta.durationMs) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        while (isPlaying) {
            try {
                if (mp.isPlaying) {
                    val pos = mp.currentPosition.toLong()
                    currentMs = pos
                    if (middleCutEnabled && pos in cutStartMs until cutEndMs && cutEndMs < trimEndMs) {
                        mp.seekTo(cutEndMs.toInt())
                        currentMs = cutEndMs
                    } else if (pos >= trimEndMs && trimEndMs > trimStartMs) {
                        mp.seekTo(trimStartMs.toInt())
                        currentMs = trimStartMs
                    }
                } else {
                    isPlaying = false
                }
            } catch (_: Throwable) {
                isPlaying = false
            }
            delay(50L)
        }
    }

    DisposableEffect(file) {
        onDispose {
            try {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            } catch (_: Throwable) {
            }
            mediaPlayer = null
        }
    }

    val videoAspect = remember(meta, extraRotationDeg) {
        val totalRot = (meta.rotation + extraRotationDeg) % 360
        val w = if (totalRot == 90 || totalRot == 270) meta.height else meta.width
        val h = if (totalRot == 90 || totalRot == 270) meta.width else meta.height
        (w.toFloat() / h.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 1.85f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrismTokens.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = PrismTokens.TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.name,
                        color = PrismTokens.TextPrimary,
                        fontFamily = PrismFonts.Display,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${meta.width}x${meta.height} · Out ${formatMs(finalOutputMs)}",
                        color = PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Mono,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { extraRotationDeg = (extraRotationDeg + 90) % 360 }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                        contentDescription = "Rotate",
                        tint = PrismTokens.TextPrimary
                    )
                }
                IconButton(onClick = { onShare(file) }) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share",
                        tint = PrismTokens.TextPrimary
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(16.dp))
                    .clickable {
                        val mp = mediaPlayer ?: return@clickable
                        try {
                            if (mp.isPlaying) {
                                mp.pause()
                                isPlaying = false
                            } else {
                                if (currentMs < trimStartMs || currentMs >= trimEndMs) {
                                    mp.seekTo(trimStartMs.toInt())
                                }
                                mp.start()
                                isPlaying = true
                            }
                        } catch (_: Throwable) {
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    try {
                                        val mp = MediaPlayer()
                                        mp.setDataSource(file.absolutePath)
                                        mp.setSurface(Surface(st))
                                        mp.isLooping = false
                                        mp.setOnPreparedListener { player ->
                                            player.seekTo(1)
                                            currentMs = 0L
                                        }
                                        mp.setOnCompletionListener {
                                            isPlaying = false
                                        }
                                        mp.prepareAsync()
                                        mediaPlayer = mp
                                    } catch (_: Throwable) {
                                    }
                                }
                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    try { mediaPlayer?.release() } catch (_: Throwable) {}
                                    mediaPlayer = null
                                    return true
                                }
                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(videoAspect)
                        .graphicsLayer { rotationZ = extraRotationDeg.toFloat() }
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isPlaying,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(PrismTokens.Bg.copy(alpha = 0.72f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            PrismPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(PrismTokens.Accent)
                                .bounceClick {
                                    val mp = mediaPlayer ?: return@bounceClick
                                    try {
                                        if (mp.isPlaying) {
                                            mp.pause()
                                            isPlaying = false
                                        } else {
                                            if (currentMs < trimStartMs || currentMs >= trimEndMs) {
                                                mp.seekTo(trimStartMs.toInt())
                                            }
                                            mp.start()
                                            isPlaying = true
                                        }
                                    } catch (_: Throwable) {
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "PlayPause",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "${formatMs(currentMs)} / ${formatMs(totalMs)}",
                            color = PrismTokens.TextPrimary,
                            fontFamily = PrismFonts.Mono,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
                            val label = if (spd == 1.0f) "1x" else if (spd == 2.0f) "2x" else "${spd}x"
                            PrismOptionChip(
                                label = label,
                                selected = playbackSpeed == spd,
                                onClick = {
                                    playbackSpeed = spd
                                    val mp = mediaPlayer
                                    if (mp != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        try {
                                            val wasPlaying = mp.isPlaying
                                            mp.playbackParams = PlaybackParams().setSpeed(spd)
                                            if (!wasPlaying) mp.pause()
                                        } catch (_: Throwable) {
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                Slider(
                    value = (currentMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        val seekMs = (frac * totalMs).toLong()
                        currentMs = seekMs
                        try { mediaPlayer?.seekTo(seekMs.toInt()) } catch (_: Throwable) {}
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = PrismTokens.Accent,
                        activeTrackColor = PrismTokens.Accent,
                        inactiveTrackColor = PrismTokens.Hairline
                    )
                )

                if (bookmarks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        bookmarks.forEachIndexed { idx, markMs ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(PrismTokens.SurfaceRaised)
                                    .border(1.dp, PrismTokens.Amber.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .bounceClick {
                                        currentMs = markMs
                                        try { mediaPlayer?.seekTo(markMs.toInt()) } catch (_: Throwable) {}
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Bookmark, null, tint = PrismTokens.Amber, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("#${idx + 1} ${formatMs(markMs)}", color = PrismTokens.TextPrimary, fontFamily = PrismFonts.Mono, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // LAYER 1: VIDEO TRACK (TRIM + MIDDLE CUT)
            PrismPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrismSectionTitle("Layer 1 · Video Track", "Trim start/end & split middle cut")
                    Text(
                        text = String.format(Locale.US, "%.1fs", finalOutputMs / 1000f),
                        color = PrismTokens.Amber,
                        fontFamily = PrismFonts.Mono,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (filmstrip.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(10.dp))
                    ) {
                        filmstrip.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                RangeSlider(
                    value = videoTrim,
                    onValueChange = { next ->
                        val minSpan = (500f / totalMs.toFloat()).coerceAtMost(0.4f)
                        val s = next.start.coerceIn(0f, 1f - minSpan)
                        val e = next.endInclusive.coerceIn(s + minSpan, 1f)
                        videoTrim = s..e
                        val previewPos = (s * totalMs).toLong()
                        currentMs = previewPos
                        try { mediaPlayer?.seekTo(previewPos.toInt()) } catch (_: Throwable) {}
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = PrismTokens.Amber,
                        activeTrackColor = PrismTokens.Amber,
                        inactiveTrackColor = PrismTokens.Hairline
                    )
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("IN  ${formatMs(trimStartMs)}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 11.sp)
                    Text("OUT  ${formatMs(trimEndMs)}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 11.sp)
                }

                PrismDivider()

                PrismToggleRow(
                    title = "Middle Cut (Remove Segment)",
                    subtitle = "Cut out a mistake from the middle of the clip",
                    checked = middleCutEnabled,
                    onCheckedChange = { middleCutEnabled = it }
                )

                AnimatedVisibility(
                    visible = middleCutEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        RangeSlider(
                            value = middleCutRange,
                            onValueChange = { next ->
                                val s = next.start.coerceIn(videoTrim.start + 0.02f, videoTrim.endInclusive - 0.05f)
                                val e = next.endInclusive.coerceIn(s + 0.03f, videoTrim.endInclusive - 0.02f)
                                middleCutRange = s..e
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = PrismTokens.Accent,
                                activeTrackColor = PrismTokens.Accent,
                                inactiveTrackColor = PrismTokens.Hairline
                            )
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("CUT IN  ${formatMs(cutStartMs)}", color = PrismTokens.Accent, fontFamily = PrismFonts.Mono, fontSize = 11.sp)
                            Text("REMOVE ${formatMs((cutEndMs - cutStartMs).coerceAtLeast(0L))}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 11.sp)
                            Text("CUT OUT  ${formatMs(cutEndMs)}", color = PrismTokens.Accent, fontFamily = PrismFonts.Mono, fontSize = 11.sp)
                        }
                    }
                }
            }

            // LAYER 2: DEVICE / SYSTEM AUDIO TRACK
            PrismPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrismSectionTitle(
                        title = "Layer 2 · Device Audio",
                        subtitle = if (meta.hasSysStem) "Independent internal stem ready" else "Embedded clip audio"
                    )
                    IconButton(onClick = { sysMuted = !sysMuted }) {
                        Icon(
                            imageVector = if (sysMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute Device Audio",
                            tint = if (sysMuted) PrismTokens.Accent else PrismTokens.Success
                        )
                    }
                }

                if (sysWave.isNotEmpty()) {
                    WaveformStrip(
                        samples = sysWave,
                        color = if (sysMuted) PrismTokens.Hairline else PrismTokens.Success
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                if (!sysMuted) {
                    PrismSliderRow(
                        title = "Device Volume",
                        valueLabel = "${(sysGain * 100).roundToInt()}%",
                        value = sysGain,
                        range = 0f..2.0f,
                        onValueChange = { sysGain = it }
                    )
                    if (meta.hasSysStem) {
                        RangeSlider(
                            value = sysTrim,
                            onValueChange = { sysTrim = it },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = PrismTokens.Success,
                                activeTrackColor = PrismTokens.Success,
                                inactiveTrackColor = PrismTokens.Hairline
                            )
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("SYS IN  ${formatMs((sysTrim.start * totalMs).toLong())}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 10.sp)
                            Text("SYS OUT  ${formatMs((sysTrim.endInclusive * totalMs).toLong())}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 10.sp)
                        }
                    }
                }
            }

            // LAYER 3: MICROPHONE AUDIO TRACK
            PrismPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrismSectionTitle(
                        title = "Layer 3 · Microphone Audio",
                        subtitle = if (meta.hasMicStem) "Independent mic voiceover stem" else "Record a new clip for separate mic stem"
                    )
                    IconButton(onClick = { micMuted = !micMuted }) {
                        Icon(
                            imageVector = if (micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = "Mute Mic",
                            tint = if (micMuted) PrismTokens.Accent else Color(0xFF38BDF8)
                        )
                    }
                }

                if (micWave.isNotEmpty()) {
                    WaveformStrip(
                        samples = micWave,
                        color = if (micMuted) PrismTokens.Hairline else Color(0xFF38BDF8)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                if (!micMuted && meta.hasMicStem) {
                    PrismSliderRow(
                        title = "Mic Volume",
                        valueLabel = "${(micGain * 100).roundToInt()}%",
                        value = micGain,
                        range = 0f..2.0f,
                        onValueChange = { micGain = it }
                    )
                    RangeSlider(
                        value = micTrim,
                        onValueChange = { micTrim = it },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF38BDF8),
                            activeTrackColor = Color(0xFF38BDF8),
                            inactiveTrackColor = PrismTokens.Hairline
                        )
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("MIC IN  ${formatMs((micTrim.start * totalMs).toLong())}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 10.sp)
                        Text("MIC OUT  ${formatMs((micTrim.endInclusive * totalMs).toLong())}", color = PrismTokens.TextSecondary, fontFamily = PrismFonts.Mono, fontSize = 10.sp)
                    }
                }
            }

            // EXPORT BUTTON
            PrismPanel {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isExporting) PrismTokens.SurfaceRaised else PrismTokens.Accent)
                        .bounceClick(enabled = !isExporting) {
                            isExporting = true
                            exportProgress = 0f
                            val spec = VideoEditorEngine.EditSpec().apply {
                                videoTrimStartMs = trimStartMs
                                videoTrimEndMs = trimEndMs
                                this.middleCutEnabled = middleCutEnabled
                                this.cutStartMs = cutStartMs
                                this.cutEndMs = cutEndMs
                                this.extraRotationDeg = extraRotationDeg
                                this.sysMuted = sysMuted
                                this.sysGain = sysGain
                                this.sysTrimStartMs = (sysTrim.start * totalMs).toLong()
                                this.sysTrimEndMs = (sysTrim.endInclusive * totalMs).toLong()
                                this.micMuted = micMuted
                                this.micGain = micGain
                                this.micTrimStartMs = (micTrim.start * totalMs).toLong()
                                this.micTrimEndMs = (micTrim.endInclusive * totalMs).toLong()
                            }
                            VideoEditorEngine.exportMultiTrackAsync(
                                context,
                                file,
                                spec,
                                object : VideoEditorEngine.ExportCallback {
                                    override fun onProgress(progress: Float) {
                                        exportProgress = progress
                                    }

                                    override fun onComplete(outputFile: File) {
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            isExporting = false
                                            Toast.makeText(context, "Exported: ${outputFile.name}", Toast.LENGTH_SHORT).show()
                                            onExportCreated(outputFile)
                                        }
                                    }

                                    override fun onError(message: String) {
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            isExporting = false
                                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.ContentCut, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isExporting) "Rendering Multi-Track Export..." else "Export Edited Video",
                        color = Color.White,
                        fontFamily = PrismFonts.Display,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                AnimatedVisibility(visible = isExporting) {
                    LinearProgressIndicator(
                        progress = { exportProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = PrismTokens.Accent,
                        trackColor = PrismTokens.Hairline
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun WaveformStrip(samples: FloatArray, color: Color) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(PrismTokens.SurfaceRaised)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        if (samples.isEmpty()) return@Canvas
        val stepX = size.width / samples.size.toFloat()
        val midY = size.height * 0.5f
        for (i in samples.indices) {
            val h = (samples[i].coerceIn(0.08f, 1f) * size.height * 0.85f)
            val x = i * stepX + stepX * 0.5f
            drawLine(
                color = color,
                start = Offset(x, midY - h * 0.5f),
                end = Offset(x, midY + h * 0.5f),
                strokeWidth = (stepX * 0.55f).coerceIn(2f, 6f),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
