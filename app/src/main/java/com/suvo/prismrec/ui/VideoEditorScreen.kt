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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCut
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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

@Composable
fun VideoEditorScreen(
    file: File,
    onBack: () -> Unit,
    onShare: (File) -> Unit,
    onExportCreated: (File) -> Unit
) {
    val context = LocalContext.current
    var meta by remember(file) { mutableStateOf(VideoEditorEngine.VideoMeta(0L, 1080, 1920, 0, false)) }
    var filmstrip by remember(file) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var bookmarks by remember(file) { mutableStateOf<List<Long>>(emptyList()) }

    var mediaPlayer by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(file) { mutableStateOf(false) }
    var currentMs by remember(file) { mutableLongStateOf(0L) }
    var playbackSpeed by remember(file) { mutableFloatStateOf(1.0f) }

    var trimRange by remember(file) { mutableStateOf(0f..1f) }
    var muteAudio by remember(file) { mutableStateOf(false) }
    var isExporting by remember(file) { mutableStateOf(false) }
    var exportProgress by remember(file) { mutableFloatStateOf(0f) }

    LaunchedEffect(file) {
        val loadedMeta = withContext(Dispatchers.IO) { VideoEditorEngine.probe(file) }
        meta = loadedMeta
        trimRange = 0f..1f
        bookmarks = withContext(Dispatchers.IO) { VideoEditorEngine.loadBookmarksMs(file) }
        filmstrip = withContext(Dispatchers.IO) { VideoEditorEngine.extractFilmstrip(file, 8) }
    }

    LaunchedEffect(mediaPlayer, isPlaying, trimRange, meta.durationMs) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        val total = meta.durationMs.coerceAtLeast(1L)
        while (isPlaying) {
            try {
                if (mp.isPlaying) {
                    val pos = mp.currentPosition.toLong()
                    currentMs = pos
                    val endLimit = (trimRange.endInclusive * total).toLong()
                    val startLimit = (trimRange.start * total).toLong()
                    if (pos >= endLimit && endLimit > startLimit) {
                        mp.seekTo(startLimit.toInt())
                        currentMs = startLimit
                    }
                } else {
                    isPlaying = false
                }
            } catch (_: Throwable) {
                isPlaying = false
            }
            delay(60L)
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

    val totalMs = meta.durationMs.coerceAtLeast(1L)
    val trimStartMs = (trimRange.start * totalMs).toLong()
    val trimEndMs = (trimRange.endInclusive * totalMs).toLong().coerceAtLeast(trimStartMs + 300L)
    val selectedDurMs = (trimEndMs - trimStartMs).coerceAtLeast(0L)

    val videoAspect = remember(meta) {
        val w = if (meta.rotation == 90 || meta.rotation == 270) meta.height else meta.width
        val h = if (meta.rotation == 90 || meta.rotation == 270) meta.width else meta.height
        (w.toFloat() / h.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 1.85f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrismTokens.Bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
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
                        text = "${meta.width}x${meta.height} · ${formatMs(totalMs)}",
                        color = PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Mono,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
            IconButton(onClick = { onShare(file) }) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share",
                    tint = PrismTokens.TextPrimary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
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
                                    try {
                                        mediaPlayer?.release()
                                    } catch (_: Throwable) {
                                    }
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
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isPlaying,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(PrismTokens.Bg.copy(alpha = 0.72f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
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

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                            val params = PlaybackParams().setSpeed(spd)
                                            mp.playbackParams = params
                                            if (!wasPlaying) mp.pause()
                                        } catch (_: Throwable) {
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Slider(
                    value = (currentMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        val seekMs = (frac * totalMs).toLong()
                        currentMs = seekMs
                        try {
                            mediaPlayer?.seekTo(seekMs.toInt())
                        } catch (_: Throwable) {
                        }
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
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp),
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
                                        try {
                                            mediaPlayer?.seekTo(markMs.toInt())
                                        } catch (_: Throwable) {
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = PrismTokens.Amber,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "#${idx + 1} ${formatMs(markMs)}",
                                    color = PrismTokens.TextPrimary,
                                    fontFamily = PrismFonts.Mono,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            PrismPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrismSectionTitle(
                        title = "Trim & Export",
                        subtitle = "Lossless keyframe cut without quality loss"
                    )
                    Text(
                        text = String.format(Locale.US, "%.1fs", selectedDurMs / 1000f),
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
                            .height(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(10.dp))
                    ) {
                        filmstrip.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }

                RangeSlider(
                    value = trimRange,
                    onValueChange = { next ->
                        val minSpan = (500f / totalMs.toFloat()).coerceAtMost(0.5f)
                        val s = next.start.coerceIn(0f, 1f - minSpan)
                        val e = next.endInclusive.coerceIn(s + minSpan, 1f)
                        trimRange = s..e
                        val previewPos = (s * totalMs).toLong()
                        currentMs = previewPos
                        try {
                            mediaPlayer?.seekTo(previewPos.toInt())
                        } catch (_: Throwable) {
                        }
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = PrismTokens.Amber,
                        activeTrackColor = PrismTokens.Amber,
                        inactiveTrackColor = PrismTokens.Hairline
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "IN  ${formatMs(trimStartMs)}",
                        color = PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Mono,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "OUT  ${formatMs(trimEndMs)}",
                        color = PrismTokens.TextSecondary,
                        fontFamily = PrismFonts.Mono,
                        fontSize = 11.sp
                    )
                }

                PrismDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (muteAudio) PrismTokens.Accent.copy(alpha = 0.16f) else PrismTokens.SurfaceRaised)
                            .border(
                                1.dp,
                                if (muteAudio) PrismTokens.Accent else PrismTokens.Hairline,
                                RoundedCornerShape(11.dp)
                            )
                            .bounceClick {
                                muteAudio = !muteAudio
                                try {
                                    val vol = if (muteAudio) 0f else 1f
                                    mediaPlayer?.setVolume(vol, vol)
                                } catch (_: Throwable) {
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (muteAudio) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute",
                            tint = if (muteAudio) PrismTokens.Accent else PrismTokens.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (muteAudio) "Muted" else "Audio",
                            color = PrismTokens.TextPrimary,
                            fontFamily = PrismFonts.Body,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (isExporting) PrismTokens.SurfaceRaised else PrismTokens.Accent)
                            .bounceClick(enabled = !isExporting) {
                                isExporting = true
                                exportProgress = 0f
                                VideoEditorEngine.trimAndExportAsync(
                                    context,
                                    file,
                                    trimStartMs,
                                    trimEndMs,
                                    muteAudio,
                                    object : VideoEditorEngine.ExportCallback {
                                        override fun onProgress(progress: Float) {
                                            exportProgress = progress
                                        }

                                        override fun onComplete(outputFile: File) {
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                isExporting = false
                                                Toast.makeText(
                                                    context,
                                                    "Saved: ${outputFile.name}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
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
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isExporting) "Exporting..." else "Save Trimmed Clip",
                            color = Color.White,
                            fontFamily = PrismFonts.Display,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                AnimatedVisibility(visible = isExporting) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        LinearProgressIndicator(
                            progress = { exportProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = PrismTokens.Accent,
                            trackColor = PrismTokens.Hairline
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
