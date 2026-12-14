package com.suvo.prismrec.core

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class EditorClipSpec(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val speed: Float = 1.0f,
    val muted: Boolean = false
) {
    val rawDurationMs: Long get() = max(250L, endMs - startMs)
    val effectiveDurationMs: Long get() = max(150L, (rawDurationMs / speed.coerceIn(0.25f, 4.0f)).toLong())
}

enum class AspectPreset(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    PORTRAIT_9_16("9:16", 9f / 16f),
    LANDSCAPE_16_9("16:9", 16f / 9f),
    SQUARE_1_1("1:1", 1f),
    SOCIAL_4_5("4:5", 4f / 5f)
}

enum class FilterPreset(val label: String) {
    ORIGINAL("Original"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    CINEMA("Cinema"),
    BW("B&W")
}

enum class TextPosition(val label: String, val normY: Float) {
    TOP("Top", 0.16f),
    CENTER("Center", 0.50f),
    BOTTOM("Bottom", 0.82f)
}

data class TextOverlaySpec(
    val text: String = "",
    val colorArgb: Int = Color.WHITE,
    val hasBackground: Boolean = true,
    val position: TextPosition = TextPosition.BOTTOM,
    val sizeScale: Float = 1.0f
)

data class Media3ProjectSpec(
    val clips: List<EditorClipSpec>,
    val aspectPreset: AspectPreset = AspectPreset.ORIGINAL,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val zoomCrop: Float = 1.0f,
    val rotationDeg: Int = 0,
    val flipHorizontal: Boolean = false,
    val filterPreset: FilterPreset = FilterPreset.ORIGINAL,
    val brightness: Float = 0.0f,   // -0.5 .. +0.5
    val contrast: Float = 0.0f,     // -0.5 .. +0.5
    val saturation: Float = 0.0f,   // -100 .. +100
    val motionBlurEnabled: Boolean = false,
    val motionBlurStrength: Float = 0.65f,
    val textOverlay: TextOverlaySpec = TextOverlaySpec()
)

@OptIn(UnstableApi::class)
object Media3EditorEngine {

    interface Callback {
        fun onProgress(progress: Float)
        fun onComplete(outputFile: File)
        fun onError(reason: String)
    }

    fun buildSharedVideoEffects(
        spec: Media3ProjectSpec,
        sourceWidth: Int,
        sourceHeight: Int
    ): List<Effect> {
        val effects = mutableListOf<Effect>()

        // 1a. Explicit Interactive Frame Crop (normalized 0..1 -> Media3 NDC -1..+1)
        val hasCustomCrop = spec.cropLeft > 0.005f || spec.cropTop > 0.005f ||
            spec.cropRight < 0.995f || spec.cropBottom < 0.995f
        if (hasCustomCrop) {
            val cL = spec.cropLeft.coerceIn(0f, 0.85f)
            val cR = spec.cropRight.coerceIn(cL + 0.15f, 1f)
            val cT = spec.cropTop.coerceIn(0f, 0.85f)
            val cB = spec.cropBottom.coerceIn(cT + 0.15f, 1f)
            val ndcLeft = cL * 2f - 1f
            val ndcRight = cR * 2f - 1f
            val ndcBottom = (1f - cB) * 2f - 1f
            val ndcTop = (1f - cT) * 2f - 1f
            effects.add(Crop(ndcLeft, ndcRight, ndcBottom, ndcTop))
        }

        // 1b. Center Zoom Crop
        if (spec.zoomCrop > 1.02f) {
            val inv = (1f / spec.zoomCrop.coerceIn(1.0f, 2.5f)).coerceIn(0.35f, 1.0f)
            effects.add(Crop(-inv, inv, -inv, inv))
        }

        // 2. Rotate & Mirror Flip
        val rot = ((spec.rotationDeg % 360) + 360) % 360
        if (rot != 0 || spec.flipHorizontal) {
            val scaleX = if (spec.flipHorizontal) -1f else 1f
            effects.add(
                ScaleAndRotateTransformation.Builder()
                    .setRotationDegrees((-rot).toFloat())
                    .setScale(scaleX, 1f)
                    .build()
            )
        }

        // 3. Aspect Ratio Canvas
        spec.aspectPreset.ratio?.let { targetRatio ->
            effects.add(
                Presentation.createForAspectRatio(
                    targetRatio,
                    Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                )
            )
        }

        // 4. Color Filter Preset
        when (spec.filterPreset) {
            FilterPreset.ORIGINAL -> Unit
            FilterPreset.BW -> effects.add(RgbFilter.createGrayscaleFilter())
            FilterPreset.VIVID -> {
                effects.add(HslAdjustment.Builder().adjustSaturation(32f).build())
                effects.add(Contrast(0.14f))
            }
            FilterPreset.WARM -> {
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(1.12f)
                        .setGreenScale(1.03f)
                        .setBlueScale(0.88f)
                        .build()
                )
            }
            FilterPreset.COOL -> {
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(0.88f)
                        .setGreenScale(1.01f)
                        .setBlueScale(1.15f)
                        .build()
                )
            }
            FilterPreset.CINEMA -> {
                effects.add(Contrast(0.22f))
                effects.add(HslAdjustment.Builder().adjustSaturation(-15f).build())
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(1.06f)
                        .setGreenScale(1.00f)
                        .setBlueScale(0.92f)
                        .build()
                )
            }
        }

        // 5. Manual Adjust (Brightness, Contrast, Saturation)
        if (abs(spec.brightness) > 0.01f) {
            effects.add(Brightness(spec.brightness.coerceIn(-0.8f, 0.8f)))
        }
        if (abs(spec.contrast) > 0.01f) {
            effects.add(Contrast(spec.contrast.coerceIn(-0.8f, 0.8f)))
        }
        if (abs(spec.saturation) > 1.0f) {
            effects.add(HslAdjustment.Builder().adjustSaturation(spec.saturation.coerceIn(-100f, 100f)).build())
        }

        // 5b. GPU Optical-Flow Directional Motion Blur (applied before text so text stays crisp)
        if (spec.motionBlurEnabled && spec.motionBlurStrength > 0.05f) {
            effects.add(MotionBlurGlEffect(spec.motionBlurStrength.coerceIn(0.10f, 1.0f)))
        }

        // 6. Text Overlay Burn-In
        if (spec.textOverlay.text.isNotBlank()) {
            val w = max(720, sourceWidth.coerceAtMost(1440))
            val h = max(720, sourceHeight.coerceAtMost(1920))
            val bmp = renderTextOverlayBitmap(w, h, spec.textOverlay)
            val overlay = BitmapOverlay.createStaticBitmapOverlay(bmp)
            effects.add(OverlayEffect(ImmutableList.of<TextureOverlay>(overlay)))
        }

        return effects
    }

    fun exportProject(
        context: Context,
        inputFile: File,
        spec: Media3ProjectSpec,
        sourceWidth: Int,
        sourceHeight: Int,
        callback: Callback
    ) {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())

        mainHandler.post {
            try {
                if (!inputFile.exists()) {
                    callback.onError("Source video file not found")
                    return@post
                }
                val validClips = spec.clips.filter { it.endMs > it.startMs + 120L }
                if (validClips.isEmpty()) {
                    callback.onError("No valid clips to export")
                    return@post
                }

                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val outDir = inputFile.parentFile ?: File(
                    appCtx.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                    "PrismRec"
                ).apply { mkdirs() }
                if (!outDir.exists()) outDir.mkdirs()
                val outFile = File(outDir, "PrismRec_Edit_$ts.mp4")

                val sharedVideoEffects = buildSharedVideoEffects(spec, sourceWidth, sourceHeight)
                val uri = Uri.fromFile(inputFile)

                val editedItems = validClips.map { clip ->
                    val mediaItem = MediaItem.Builder()
                        .setUri(uri)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(clip.startMs)
                                .setEndPositionMs(clip.endMs)
                                .build()
                        )
                        .build()

                    val clipVideoEffects = mutableListOf<Effect>()
                    val clipAudioProcessors = mutableListOf<AudioProcessor>()

                    if (abs(clip.speed - 1.0f) > 0.02f) {
                        val spd = clip.speed.coerceIn(0.25f, 4.0f)
                        clipVideoEffects.add(SpeedChangeEffect(spd))
                        val sonic = SonicAudioProcessor()
                        sonic.setSpeed(spd)
                        clipAudioProcessors.add(sonic)
                    }
                    clipVideoEffects.addAll(sharedVideoEffects)

                    EditedMediaItem.Builder(mediaItem)
                        .setRemoveAudio(clip.muted)
                        .setEffects(Effects(clipAudioProcessors, clipVideoEffects))
                        .build()
                }

                val sequence = EditedMediaItemSequence(editedItems)
                val composition = Composition.Builder(listOf(sequence)).build()

                val progressHolder = ProgressHolder()
                var finished = false

                val transformer = Transformer.Builder(appCtx)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            finished = true
                            Thread {
                                copyToPublicMediaStore(appCtx, outFile)
                                mainHandler.post {
                                    callback.onProgress(1f)
                                    callback.onComplete(outFile)
                                }
                            }.start()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            finished = true
                            if (outFile.exists()) outFile.delete()
                            callback.onError(
                                "Export failed: ${exportException.errorCodeName} (${exportException.message ?: "unknown"})"
                            )
                        }
                    })
                    .build()

                transformer.start(composition, outFile.absolutePath)

                val poller = object : Runnable {
                    override fun run() {
                        if (finished) return
                        try {
                            val state = transformer.getProgress(progressHolder)
                            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                                callback.onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                            }
                        } catch (_: Throwable) {
                        }
                        if (!finished) {
                            mainHandler.postDelayed(this, 120L)
                        }
                    }
                }
                mainHandler.postDelayed(poller, 120L)
            } catch (t: Throwable) {
                callback.onError("${t.javaClass.simpleName}: ${t.message ?: "Export error"}")
            }
        }
    }

    fun applyMotionBlurPostProcess(
        context: Context,
        inputFile: File,
        strength: Float,
        callback: Callback
    ) {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            try {
                if (!inputFile.exists()) {
                    callback.onError("Recorded file not found")
                    return@post
                }
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val outDir = inputFile.parentFile ?: File(
                    appCtx.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                    "PrismRec"
                ).apply { mkdirs() }
                if (!outDir.exists()) outDir.mkdirs()
                val outFile = File(outDir, "PrismRec_MB_$ts.mp4")

                val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
                val edited = EditedMediaItem.Builder(mediaItem)
                    .setEffects(Effects(emptyList(), listOf(MotionBlurGlEffect(strength.coerceIn(0.10f, 1.0f)))))
                    .build()

                val progressHolder = ProgressHolder()
                var finished = false

                val transformer = Transformer.Builder(appCtx)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            finished = true
                            Thread {
                                copyToPublicMediaStore(appCtx, outFile)
                                mainHandler.post {
                                    callback.onProgress(1f)
                                    callback.onComplete(outFile)
                                }
                            }.start()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            finished = true
                            if (outFile.exists()) outFile.delete()
                            callback.onError("Motion blur failed: ${exportException.errorCodeName}")
                        }
                    })
                    .build()

                transformer.start(edited, outFile.absolutePath)

                val poller = object : Runnable {
                    override fun run() {
                        if (finished) return
                        try {
                            val state = transformer.getProgress(progressHolder)
                            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                                callback.onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                            }
                        } catch (_: Throwable) {
                        }
                        if (!finished) {
                            mainHandler.postDelayed(this, 150L)
                        }
                    }
                }
                mainHandler.postDelayed(poller, 150L)
            } catch (t: Throwable) {
                callback.onError("${t.javaClass.simpleName}: ${t.message ?: "Motion blur error"}")
            }
        }
    }

    private fun renderTextOverlayBitmap(width: Int, height: Int, spec: TextOverlaySpec): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val text = spec.text.trim()
        if (text.isEmpty()) return bmp

        val textSizePx = (minOf(width, height) * 0.058f * spec.sizeScale.coerceIn(0.6f, 2.0f))
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.colorArgb
            textSize = textSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(6f, 0f, 3f, Color.argb(170, 0, 0, 0))
        }

        val cx = width * 0.5f
        val cy = height * spec.position.normY
        val fm = textPaint.fontMetrics
        val textH = fm.descent - fm.ascent
        val textW = textPaint.measureText(text)
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f

        if (spec.hasBackground) {
            val padX = textSizePx * 0.55f
            val padY = textSizePx * 0.28f
            val rect = RectF(
                (cx - textW * 0.5f - padX).coerceAtLeast(16f),
                (cy - textH * 0.5f - padY).coerceAtLeast(16f),
                (cx + textW * 0.5f + padX).coerceAtMost(width - 16f),
                (cy + textH * 0.5f + padY).coerceAtMost(height - 16f)
            )
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(178, 16, 16, 16)
            }
            canvas.drawRoundRect(rect, textSizePx * 0.35f, textSizePx * 0.35f, bgPaint)
        }

        canvas.drawText(text, cx, baseline, textPaint)
        return bmp
    }

    private fun copyToPublicMediaStore(context: Context, file: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/PrismRec")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input ->
                    input.copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (_: Throwable) {
        }
    }
}
