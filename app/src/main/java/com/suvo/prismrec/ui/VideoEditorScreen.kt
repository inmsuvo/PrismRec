package com.suvo.prismrec.ui

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.suvo.prismrec.core.VideoEditorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun VideoEditorScreen(
    file: File,
    onBack: () -> Unit,
    onShare: (File) -> Unit,
    onExportCreated: (File) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var meta by remember(file) { mutableStateOf<VideoEditorEngine.VideoMeta?>(null) }
    var filmstrip by remember(file) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var sysWave by remember(file) { mutableStateOf(FloatArray(0)) }
    var micWave by remember(file) { mutableStateOf(FloatArray(0)) }
    var bookmarks by remember(file) { mutableStateOf<List<Long>>(emptyList()) }

    var mediaPlayer by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember(file) { mutableStateOf<Surface?>(null) }
    var isPrepared by remember(file) { mutableStateOf(false) }
    var isPlaying by remember(file) { mutableStateOf(false) }
    var currentPosMs by remember(file) { mutableLongStateOf(0L) }
    var durationMs by remember(file) { mutableLongStateOf(1000L) }
    var playbackSpeed by remember(file) { mutableFloatStateOf(1.0f) }
    var extraRotationDeg by remember(file) { mutableIntStateOf(0) }

    // Layer 1: Video trim & middle cut
    var videoStartMs by remember(file) { mutableLongStateOf(0L) }
    var videoEndMs by remember(file) { mutableLongStateOf(1000L) }
    var cutEnabled by remember(file) { mutableStateOf(false) }
    var cutStartMs by remember(file) { mutableLongStateOf(0L) }
    var cutEndMs by remember(file) { mutableLongStateOf(0L) }

    // Layer 2: Device Audio
    var sysMuted by remember(file) { mutableStateOf(false) }
    var sysVolume by remember(file) { mutableFloatStateOf(1.0f) }
    var sysStartMs by remember(file) { mutableLongStateOf(0L) }
    var sysEndMs by remember(file) { mutableLongStateOf(1000L) }

    // Layer 3: Mic Audio
    var micMuted by remember(file) { mutableStateOf(false) }
    var micVolume by remember(file) { mutableFloatStateOf(1.0f) }
    var micStartMs by remember(file) { mutableLongStateOf(0L) }
    var micEndMs by remember(file) { mutableLongStateOf(1000L) }

    // Active NLE UI state (0=Video, 1=Device Audio, 2=Mic Audio)
    var selectedTrack by remember { mutableIntStateOf(0) }
    // Bottom tool tab: 0=Cut, 1=Trim, 2=Audio, 3=Speed, 4=Marks
    var activeToolTab by remember { mutableIntStateOf(0) }
    // Audio sub-selector inside Audio tool strip: 0=Device, 1=Mic
    var audioPanelTrack by remember { mutableIntStateOf(0) }

    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }

    fun stopAndReleasePlayer() {
        val mp = mediaPlayer
        mediaPlayer = null
        isPlaying = false
        isPrepared = false
        if (mp != null) {
            try {
                if (mp.isPlaying) mp.pause()
            } catch (_: Throwable) {}
            try {
                mp.stop()
            } catch (_: Throwable) {}
            try {
                mp.reset()
            } catch (_: Throwable) {}
            try {
                mp.release()
            } catch (_: Throwable) {}
        }
        val surf = activeSurface
        activeSurface = null
        if (surf != null) {
            try {
                surf.release()
            } catch (_: Throwable) {}
        }
    }

    fun exitEditorCleanly() {
        stopAndReleasePlayer()
        onBack()
    }

    BackHandler(enabled = true) {
        exitEditorCleanly()
    }

    DisposableEffect(lifecycleOwner, mediaPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                try {
                    mediaPlayer?.let { mp ->
                        if (mp.isPlaying) {
                            mp.pause()
                            isPlaying = false
                        }
                    }
                } catch (_: Throwable) {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(file) {
        onDispose {
            stopAndReleasePlayer()
        }
    }

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            val probed = VideoEditorEngine.probe(file)
            val frames = VideoEditorEngine.extractFilmstrip(file, 8)
            val sWave = VideoEditorEngine.extractWaveform(VideoEditorEngine.getSysStemFile(file), 48)
            val mWave = VideoEditorEngine.extractWaveform(VideoEditorEngine.getMicStemFile(file), 48)
            val marks = VideoEditorEngine.loadBookmarksMs(file)
            withContext(Dispatchers.Main) {
                meta = probed
                filmstrip = frames
                sysWave = sWave
                micWave = mWave
                bookmarks = marks
                val d = max(1000L, probed.durationMs)
                durationMs = d
                videoStartMs = 0L
                videoEndMs = d
                sysStartMs = 0L
                sysEndMs = d
                micStartMs = 0L
                micEndMs = d
                cutStartMs = (d * 0.35f).toLong()
                cutEndMs = (d * 0.65f).toLong()
            }
        }
    }

    fun seekToMs(targetMs: Long) {
        val clamped = targetMs.coerceIn(0L, durationMs)
        currentPosMs = clamped
        val mp = mediaPlayer ?: return
        if (!isPrepared) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(clamped.toInt())
            }
        } catch (_: Throwable) {}
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        if (!isPrepared) return
        try {
            if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
            } else {
                if (currentPosMs < videoStartMs || currentPosMs >= videoEndMs - 120L) {
                    seekToMs(videoStartMs)
                }
                mp.start()
                isPlaying = true
            }
        } catch (_: Throwable) {}
    }

    LaunchedEffect(sysMuted, micMuted, sysVolume, micVolume, isPrepared, mediaPlayer) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        try {
            val v = if (sysMuted && micMuted) 0f else ((if (sysMuted) 0f else sysVolume) + (if (micMuted) 0f else micVolume)).coerceIn(0f, 1f)
            mp.setVolume(v, v)
        } catch (_: Throwable) {}
    }

    LaunchedEffect(playbackSpeed, isPrepared, mediaPlayer) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val wasPlaying = mp.isPlaying
                val params = mp.playbackParams ?: PlaybackParams()
                params.speed = playbackSpeed
                mp.playbackParams = params
                if (!wasPlaying && mp.isPlaying) {
                    mp.pause()
                }
            } catch (_: Throwable) {}
        }
    }

    LaunchedEffect(isPlaying, videoStartMs, videoEndMs, cutEnabled, cutStartMs, cutEndMs) {
        while (isPlaying) {
            val mp = mediaPlayer
            if (mp != null && isPrepared) {
                try {
                    val pos = mp.currentPosition.toLong().coerceIn(0L, durationMs)
                    if (cutEnabled && cutEndMs > cutStartMs + 150L && pos >= cutStartMs && pos < cutEndMs) {
                        seekToMs(cutEndMs)
                    } else if (pos >= videoEndMs - 60L) {
                        mp.pause()
                        isPlaying = false
                        seekToMs(videoStartMs)
                    } else {
                        currentPosMs = pos
                    }
                } catch (_: Throwable) {
                    isPlaying = false
                }
            }
            delay(45L)
        }
    }

    val cutDurationMs = if (cutEnabled && cutEndMs > cutStartMs + 200L) (cutEndMs - cutStartMs) else 0L
    val outputDurationMs = max(0L, (videoEndMs - videoStartMs) - cutDurationMs)
    val videoAspect = remember(meta, extraRotationDeg) {
        val m = meta
        if (m != null && m.width > 0 && m.height > 0) {
            val totalRot = (m.rotation + extraRotationDeg) % 360
            val swap = totalRot == 90 || totalRot == 270
            val w = if (swap) m.height else m.width
            val h = if (swap) m.width else m.height
            (w.toFloat() / h.toFloat()).coerceIn(0.42f, 2.2f)
        } else {
            9f / 16f
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrismTokens.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. PINNED TOP BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(PrismTokens.Surface)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { exitEditorCleanly() }) {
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
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Out ${formatEditorTime(outputDurationMs)} · ${meta?.width ?: 1080}×${meta?.height ?: 1920}",
                    color = PrismTokens.TextSecondary,
                    fontFamily = PrismFonts.Mono,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = { extraRotationDeg = (extraRotationDeg + 90) % 360 }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateRight,
                    contentDescription = "Rotate",
                    tint = if (extraRotationDeg != 0) PrismTokens.Amber else PrismTokens.TextSecondary
                )
            }
            IconButton(onClick = {
                stopAndReleasePlayer()
                onShare(file)
            }) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share",
                    tint = PrismTokens.TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isExporting) PrismTokens.SurfaceRaised else PrismTokens.Accent)
                    .clickable(enabled = !isExporting) {
                        isExporting = true
                        exportProgress = 0.05f
                        try {
                            mediaPlayer?.let { if (it.isPlaying) it.pause() }
                            isPlaying = false
                        } catch (_: Throwable) {}
                        val spec = VideoEditorEngine.EditSpec().apply {
                            videoTrimStartMs = videoStartMs
                            videoTrimEndMs = videoEndMs
                            middleCutEnabled = cutEnabled && cutEndMs > cutStartMs + 200L
                            this.cutStartMs = cutStartMs
                            this.cutEndMs = cutEndMs
                            this.extraRotationDeg = extraRotationDeg
                            this.sysMuted = sysMuted
                            this.sysGain = sysVolume
                            this.sysTrimStartMs = sysStartMs
                            this.sysTrimEndMs = sysEndMs
                            this.micMuted = micMuted
                            this.micGain = micVolume
                            this.micTrimStartMs = micStartMs
                            this.micTrimEndMs = micEndMs
                        }
                        VideoEditorEngine.exportMultiTrackAsync(
                            context,
                            file,
                            spec,
                            object : VideoEditorEngine.ExportCallback {
                                override fun onProgress(progress: Float) {
                                    exportProgress = progress.coerceIn(0f, 1f)
                                }

                                override fun onComplete(outputFile: File) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        isExporting = false
                                        Toast.makeText(context, "Exported: ${outputFile.name}", Toast.LENGTH_SHORT).show()
                                        stopAndReleasePlayer()
                                        onExportCreated(outputFile)
                                    }
                                }

                                override fun onError(message: String) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        isExporting = false
                                        Toast.makeText(context, "Export failed: $message", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isExporting) "${(exportProgress * 100).roundToInt()}%" else "Export",
                    color = Color.White,
                    fontFamily = PrismFonts.Display,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (isExporting) {
            LinearProgressIndicator(
                progress = { exportProgress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = PrismTokens.Accent,
                trackColor = PrismTokens.SurfaceRaised
            )
        }

        // 2. PINNED VIDEO PREVIEW STAGE (NEVER SCROLLS AWAY)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF0A0A09))
                .clickable { togglePlayPause() },
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 6.dp)
                    .aspectRatio(videoAspect)
                    .graphicsLayer { rotationZ = extraRotationDeg.toFloat() },
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                stopAndReleasePlayer()
                                val surf = Surface(st)
                                activeSurface = surf
                                val mp = MediaPlayer()
                                try {
                                    mp.setDataSource(file.absolutePath)
                                    mp.setSurface(surf)
                                    mp.setOnPreparedListener { prepared ->
                                        isPrepared = true
                                        val d = max(1000L, prepared.duration.toLong())
                                        durationMs = d
                                        if (videoEndMs <= 1000L) videoEndMs = d
                                        if (sysEndMs <= 1000L) sysEndMs = d
                                        if (micEndMs <= 1000L) micEndMs = d
                                        prepared.seekTo(videoStartMs.toInt())
                                    }
                                    mp.setOnCompletionListener {
                                        isPlaying = false
                                        seekToMs(videoStartMs)
                                    }
                                    mp.prepareAsync()
                                    mediaPlayer = mp
                                } catch (_: Throwable) {
                                    try { mp.release() } catch (_: Throwable) {}
                                }
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                stopAndReleasePlayer()
                                return true
                            }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                    }
                }
            )

            if (!isPlaying) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA111110))
                        .border(1.dp, Color(0x55FFFFFF), CircleShape),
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

        // 3. COMPACT TRANSPORT BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PrismTokens.Surface)
                .border(0.5.dp, PrismTokens.Hairline)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(PrismTokens.Accent)
                    .clickable { togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "${formatEditorTime(currentPosMs)} / ${formatEditorTime(durationMs)}",
                color = PrismTokens.TextPrimary,
                fontFamily = PrismFonts.Mono,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.weight(1f))
            if (cutEnabled && cutEndMs > cutStartMs + 150L) {
                Text(
                    text = "CUT ${formatEditorTime(cutStartMs)}–${formatEditorTime(cutEndMs)}",
                    color = PrismTokens.Accent,
                    fontFamily = PrismFonts.Mono,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(PrismTokens.Accent.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = "${playbackSpeed}x",
                color = PrismTokens.Amber,
                fontFamily = PrismFonts.Mono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(PrismTokens.SurfaceRaised)
                    .clickable {
                        playbackSpeed = when (playbackSpeed) {
                            0.5f -> 1.0f
                            1.0f -> 1.5f
                            1.5f -> 2.0f
                            else -> 0.5f
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // 4. PINNED 3-TRACK SCRUBBABLE NLE TIMELINE (ALL 3 LAYERS VISIBLE TOGETHER)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141412))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            val density = LocalDensity.current
            val trackWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val playheadFrac = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(durationMs, trackWidthPx) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            seekToMs((frac * durationMs).toLong())
                        }
                    }
                    .pointerInput(durationMs, trackWidthPx) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                            seekToMs((frac * durationMs).toLong())
                        }
                    }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // TRACK 1: VIDEO FILMSTRIP
                    val vBorder = if (selectedTrack == 0) PrismTokens.Amber else PrismTokens.Hairline
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(PrismTokens.SurfaceRaised)
                            .border(1.2.dp, vBorder, RoundedCornerShape(8.dp))
                            .clickable { selectedTrack = 0 }
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            if (filmstrip.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize().background(PrismTokens.SurfaceRaised))
                            } else {
                                filmstrip.forEach { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                        }
                        // Visual Trim Curtain + Middle Cut Red Overlay
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val startX = (videoStartMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val endX = (videoEndMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            if (startX > 0f) {
                                drawRect(Color(0xBB0A0A09), Offset.Zero, androidx.compose.ui.geometry.Size(startX, size.height))
                                drawLine(PrismTokens.Amber, Offset(startX, 0f), Offset(startX, size.height), strokeWidth = 5f)
                            }
                            if (endX < size.width) {
                                drawRect(Color(0xBB0A0A09), Offset(endX, 0f), androidx.compose.ui.geometry.Size(size.width - endX, size.height))
                                drawLine(PrismTokens.Amber, Offset(endX, 0f), Offset(endX, size.height), strokeWidth = 5f)
                            }
                            if (cutEnabled && cutEndMs > cutStartMs + 150L) {
                                val c1 = (cutStartMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                                val c2 = (cutEndMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                                drawRect(
                                    Color(0x99FF3B1F),
                                    Offset(c1, 0f),
                                    androidx.compose.ui.geometry.Size((c2 - c1).coerceAtLeast(2f), size.height)
                                )
                                drawLine(Color.White, Offset(c1, 0f), Offset(c1, size.height), strokeWidth = 3f)
                                drawLine(Color.White, Offset(c2, 0f), Offset(c2, size.height), strokeWidth = 3f)
                            }
                        }
                        Text(
                            text = "VIDEO",
                            color = Color.White,
                            fontFamily = PrismFonts.Mono,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xAA111110))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }

                    // TRACK 2: DEVICE AUDIO
                    AudioTrackStrip(
                        label = "DEVICE",
                        wave = sysWave,
                        accent = PrismTokens.Success,
                        muted = sysMuted,
                        volume = sysVolume,
                        startMs = sysStartMs,
                        endMs = sysEndMs,
                        durationMs = durationMs,
                        selected = selectedTrack == 1,
                        onClick = {
                            selectedTrack = 1
                            audioPanelTrack = 0
                        }
                    )

                    // TRACK 3: MIC AUDIO
                    AudioTrackStrip(
                        label = "MIC",
                        wave = micWave,
                        accent = Color(0xFF38BDF8),
                        muted = micMuted,
                        volume = micVolume,
                        startMs = micStartMs,
                        endMs = micEndMs,
                        durationMs = durationMs,
                        selected = selectedTrack == 2,
                        onClick = {
                            selectedTrack = 2
                            audioPanelTrack = 1
                        }
                    )
                }

                // FULL-HEIGHT VERMILION PLAYHEAD LINE ACROSS ALL 3 TRACKS
                Box(
                    modifier = Modifier
                        .matchParentSize()
                ) {
                    val xPx = (playheadFrac * trackWidthPx).roundToInt()
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(xPx - 1, 0) }
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(xPx - 6, -3) }
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(PrismTokens.Accent)
                            .border(1.5.dp, Color.White, CircleShape)
                    )
                }
            }
        }

        // 5. CONTEXTUAL SINGLE-ROW CONTROL STRIP (NO SCROLLING!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .background(PrismTokens.Surface)
                .border(0.5.dp, PrismTokens.Hairline)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            when (activeToolTab) {
                0 -> {
                    // SPLIT / MIDDLE CUT AT PLAYHEAD
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EditorActionChip(
                            label = "Cut Start",
                            active = cutEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                cutStartMs = currentPosMs.coerceIn(videoStartMs + 100L, max(videoStartMs + 100L, videoEndMs - 300L))
                                if (cutEndMs <= cutStartMs + 200L) {
                                    cutEndMs = (cutStartMs + 1500L).coerceAtMost(videoEndMs - 100L)
                                }
                                cutEnabled = true
                            }
                        )
                        EditorActionChip(
                            label = "Cut End",
                            active = cutEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val target = currentPosMs.coerceIn(videoStartMs + 300L, max(videoStartMs + 300L, videoEndMs - 100L))
                                if (target <= cutStartMs + 150L) {
                                    cutStartMs = (target - 1500L).coerceAtLeast(videoStartMs + 100L)
                                }
                                cutEndMs = target
                                cutEnabled = true
                            }
                        )
                        EditorActionChip(
                            label = if (cutEnabled) "Clear Cut" else "No Cut",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = { cutEnabled = false }
                        )
                    }
                }

                1 -> {
                    // TRIM IN / OUT AT PLAYHEAD FOR SELECTED TRACK
                    val trackName = when (selectedTrack) {
                        1 -> "Device"
                        2 -> "Mic"
                        else -> "Video"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EditorActionChip(
                            label = "$trackName In",
                            active = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                when (selectedTrack) {
                                    1 -> sysStartMs = currentPosMs.coerceAtMost(max(0L, sysEndMs - 200L))
                                    2 -> micStartMs = currentPosMs.coerceAtMost(max(0L, micEndMs - 200L))
                                    else -> videoStartMs = currentPosMs.coerceAtMost(max(0L, videoEndMs - 300L))
                                }
                            }
                        )
                        EditorActionChip(
                            label = "$trackName Out",
                            active = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                when (selectedTrack) {
                                    1 -> sysEndMs = currentPosMs.coerceAtLeast(sysStartMs + 200L)
                                    2 -> micEndMs = currentPosMs.coerceAtLeast(micStartMs + 200L)
                                    else -> videoEndMs = currentPosMs.coerceAtLeast(videoStartMs + 300L)
                                }
                            }
                        )
                        EditorActionChip(
                            label = "Reset",
                            active = false,
                            modifier = Modifier.weight(0.75f),
                            onClick = {
                                when (selectedTrack) {
                                    1 -> { sysStartMs = 0L; sysEndMs = durationMs }
                                    2 -> { micStartMs = 0L; micEndMs = durationMs }
                                    else -> { videoStartMs = 0L; videoEndMs = durationMs }
                                }
                            }
                        )
                    }
                }

                2 -> {
                    // AUDIO MIXER FOR DEVICE & MIC TRACKS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EditorActionChip(
                            label = "Device",
                            active = audioPanelTrack == 0,
                            onClick = { audioPanelTrack = 0; selectedTrack = 1 }
                        )
                        EditorActionChip(
                            label = "Mic",
                            active = audioPanelTrack == 1,
                            onClick = { audioPanelTrack = 1; selectedTrack = 2 }
                        )
                        val isSys = audioPanelTrack == 0
                        val muted = if (isSys) sysMuted else micMuted
                        val vol = if (isSys) sysVolume else micVolume
                        IconButton(
                            onClick = {
                                if (isSys) sysMuted = !sysMuted else micMuted = !micMuted
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (isSys) {
                                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp
                                } else {
                                    if (muted) Icons.Default.MicOff else Icons.Default.Mic
                                },
                                contentDescription = "Mute",
                                tint = if (muted) PrismTokens.Accent else PrismTokens.Success
                            )
                        }
                        Slider(
                            value = vol,
                            onValueChange = {
                                if (isSys) sysVolume = it else micVolume = it
                            },
                            valueRange = 0f..2f,
                            enabled = !muted,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = PrismTokens.Amber,
                                activeTrackColor = PrismTokens.Accent,
                                inactiveTrackColor = PrismTokens.SurfaceRaised
                            )
                        )
                        Text(
                            text = if (muted) "0%" else "${(vol * 100).roundToInt()}%",
                            color = PrismTokens.TextPrimary,
                            fontFamily = PrismFonts.Mono,
                            fontSize = 11.sp,
                            modifier = Modifier.width(36.dp)
                        )
                    }
                }

                3 -> {
                    // SPEED PRESETS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { sp ->
                            EditorActionChip(
                                label = "${sp}x",
                                active = playbackSpeed == sp,
                                modifier = Modifier.weight(1f),
                                onClick = { playbackSpeed = sp }
                            )
                        }
                    }
                }

                else -> {
                    // CHAPTER BOOKMARKS
                    if (bookmarks.isEmpty()) {
                        Text(
                            text = "No bookmarks in this clip",
                            color = PrismTokens.TextSecondary,
                            fontFamily = PrismFonts.Body,
                            fontSize = 12.sp
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            bookmarks.forEachIndexed { idx, tMs ->
                                EditorActionChip(
                                    label = "#${idx + 1} ${formatEditorTime(tMs)}",
                                    active = kotlin.math.abs(currentPosMs - tMs) < 500L,
                                    onClick = { seekToMs(tMs) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. PINNED BOTTOM NLE TOOL BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(PrismTokens.Bg)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val toolTabs = listOf("Cut", "Trim", "Audio", "Speed", "Marks")
            toolTabs.forEachIndexed { idx, label ->
                val active = activeToolTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 3.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) PrismTokens.Accent.copy(alpha = 0.18f) else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (active) PrismTokens.Accent else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { activeToolTab = idx }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) PrismTokens.Accent else PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Display,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioTrackStrip(
    label: String,
    wave: FloatArray,
    accent: Color,
    muted: Boolean,
    volume: Float,
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    selected: Boolean,
    onClick: () -> Unit
) {
    val borderCol = if (selected) accent else PrismTokens.Hairline
    val barCol = if (muted) PrismTokens.TextSecondary.copy(alpha = 0.28f) else accent.copy(alpha = 0.85f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(PrismTokens.Surface)
            .border(1.dp, borderCol, RoundedCornerShape(7.dp))
            .clickable { onClick() }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 3.dp)) {
            val count = if (wave.isNotEmpty()) wave.size else 36
            val step = size.width / count.toFloat()
            val midY = size.height / 2f
            for (i in 0 until count) {
                val amp = if (wave.isNotEmpty()) wave[i].coerceIn(0.08f, 1f) else 0.14f
                val halfH = (amp * midY * (if (muted) 0.35f else volume.coerceIn(0.2f, 1.3f))).coerceAtMost(midY)
                val x = i * step + step * 0.5f
                drawLine(
                    color = barCol,
                    start = Offset(x, midY - halfH),
                    end = Offset(x, midY + halfH),
                    strokeWidth = (step * 0.45f).coerceAtLeast(2f)
                )
            }
            val sX = (startMs.toFloat() / max(1L, durationMs).toFloat()).coerceIn(0f, 1f) * size.width
            val eX = (endMs.toFloat() / max(1L, durationMs).toFloat()).coerceIn(0f, 1f) * size.width
            if (sX > 0f) {
                drawRect(Color(0xAA0A0A09), Offset.Zero, androidx.compose.ui.geometry.Size(sX, size.height))
            }
            if (eX < size.width) {
                drawRect(Color(0xAA0A0A09), Offset(eX, 0f), androidx.compose.ui.geometry.Size(size.width - eX, size.height))
            }
        }
        Text(
            text = if (muted) "$label · MUTE" else "$label · ${(volume * 100).roundToInt()}%",
            color = if (muted) PrismTokens.TextSecondary else Color.White,
            fontFamily = PrismFonts.Mono,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xB0111110))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun EditorActionChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) PrismTokens.Accent.copy(alpha = 0.20f) else PrismTokens.SurfaceRaised)
            .border(1.dp, if (active) PrismTokens.Accent else PrismTokens.Hairline, RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) PrismTokens.TextPrimary else PrismTokens.TextSecondary,
            fontFamily = PrismFonts.Body,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

private fun formatEditorTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
