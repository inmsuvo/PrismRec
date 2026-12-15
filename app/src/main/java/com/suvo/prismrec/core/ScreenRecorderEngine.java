package com.suvo.prismrec.core;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.net.Uri;
import android.opengl.Matrix;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.Surface;
import android.view.WindowManager;

import androidx.core.content.ContextCompat;

import com.suvo.prismrec.R;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ScreenRecorderEngine {

    public interface Callback {
        void onStage(String stage);
        void onStarted(String fileName);
        void onStopped(File outputFile, String error);
        void onTick(long elapsedMs, boolean paused, float currentZoom);
    }

    private final Context context;
    private final RecorderConfig config;
    private final Callback callback;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean micMuted = new AtomicBoolean(false);
    private final AtomicBoolean sysAudioMuted = new AtomicBoolean(false);
    private final AtomicBoolean frameAvailable = new AtomicBoolean(false);
    private final AtomicBoolean stoppedBySystem = new AtomicBoolean(false);
    private final Object muxerLock = new Object();

    private MediaProjection mediaProjection;
    private MediaProjection.Callback projectionCallback;
    private VirtualDisplay virtualDisplay;
    private NativeEngine nativeEngine;
    private SurfaceTexture surfaceTexture;
    private HandlerThread frameCallbackThread;
    private Surface inputSurface;

    private MediaCodec videoCodec;
    private MediaCodec audioCodec;
    private MediaMuxer muxer;
    private int videoTrackIndex = -1;
    private int audioTrackIndex = -1;
    private boolean muxerStarted = false;
    private boolean audioEnabled = false;
    private long lastVideoPtsUs = -1L;
    private long lastAudioPtsUs = -1L;
    private long lastRenderPtsNs = -1L;
    private long muxerWaitStartMs = 0L;

    private Thread renderThread;
    private Thread audioThread;
    private TouchCaptureManager touchCapture;
    private TelemetryLogger telemetry;

    private int outWidth = 1080;
    private int outHeight = 1920;
    private int activeFps = 60;
    private int screenDpi = 420;
    private File outputFile;
    private long pauseStartNs = 0L;
    private long totalPausedNs = 0L;
    private long startWallMs = 0L;
    private volatile boolean multiTouchActive = false;
    private volatile boolean imeVisible = false;
    private volatile float imeTopNorm = 0.58f;
    private volatile long textSuppressUntilMs = 0L;
    private volatile boolean keyboardTouchActive = false;
    private volatile boolean lastCursorSuppressed = false;
    private volatile boolean hardwareMouseConnected = false;
    private volatile int activeCursorShape = NativeEngine.CURSOR_SHAPE_ARROW;
    private volatile long cursorShapeUntilMs = 0L;

    public ScreenRecorderEngine(Context context, RecorderConfig config, Callback callback) {
        this.context = context.getApplicationContext();
        this.config = config.copy();
        this.callback = callback;
    }

    public NativeEngine getNativeEngine() {
        return nativeEngine;
    }

    public boolean isRunning() {
        return running.get();
    }

    public boolean isPaused() {
        return paused.get();
    }

    public void start(MediaProjection projection, boolean hasAudioPermission) {
        if (!running.compareAndSet(false, true)) return;
        this.mediaProjection = projection;
        this.audioEnabled = hasAudioPermission && (config.recordInternalAudio || config.recordMicAudio);
        this.activeFps = Math.max(24, config.fps);
        this.startWallMs = System.currentTimeMillis();

        projectionCallback = new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stoppedBySystem.set(true);
                stop();
            }
        };
        mediaProjection.registerCallback(projectionCallback, new Handler(Looper.getMainLooper()));

        resolveOutputSize();
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File dir = new File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "PrismRec");
        if (!dir.exists()) dir.mkdirs();
        outputFile = new File(dir, "PrismRec_" + ts + ".mp4");

        telemetry = new TelemetryLogger();
        telemetry.start();

        renderThread = new Thread(() -> runVideoPipeline(hasAudioPermission), "PrismRec-Render");
        renderThread.start();
    }

    public void togglePause() {
        if (!running.get()) return;
        if (paused.compareAndSet(false, true)) {
            pauseStartNs = System.nanoTime();
            telemetry.logEvent("pause", 0.5f, 0.5f, "paused");
        } else if (paused.compareAndSet(true, false)) {
            totalPausedNs += Math.max(0L, System.nanoTime() - pauseStartNs);
            telemetry.logEvent("resume", 0.5f, 0.5f, "resumed");
        }
    }

    public void addBookmark() {
        if (!running.get()) return;
        telemetry.logEvent("bookmark", 0.5f, 0.5f, "chapter");
    }

    public void toggleManualZoom() {
        if (nativeEngine != null) {
            nativeEngine.toggleManualZoom();
            telemetry.logEvent("manual_zoom", 0.5f, 0.5f, "toggle");
        }
    }

    public boolean toggleMicMute() {
        boolean next = !micMuted.get();
        micMuted.set(next);
        return next;
    }

    public boolean toggleSysAudioMute() {
        boolean next = !sysAudioMuted.get();
        sysAudioMuted.set(next);
        return next;
    }

    public boolean isMicMuted() {
        return micMuted.get();
    }

    public boolean isSysAudioMuted() {
        return sysAudioMuted.get();
    }

    public void stop() {
        if (!running.compareAndSet(true, false)) return;
        if (touchCapture != null) {
            touchCapture.stop();
        }
    }

    private void setDynamicCursorShape(int shape, long holdMs) {
        NativeEngine ne = nativeEngine;
        activeCursorShape = shape;
        cursorShapeUntilMs = holdMs > 0L ? (System.currentTimeMillis() + holdMs) : 0L;
        if (ne != null) {
            ne.setCursorShape(shape);
        }
    }

    private void updateCursorSuppression() {
        NativeEngine ne = nativeEngine;
        if (ne == null) return;
        long now = System.currentTimeMillis();
        if (activeCursorShape != NativeEngine.CURSOR_SHAPE_ARROW
            && cursorShapeUntilMs > 0L && now >= cursorShapeUntilMs) {
            activeCursorShape = NativeEngine.CURSOR_SHAPE_ARROW;
            cursorShapeUntilMs = 0L;
            ne.setCursorShape(NativeEngine.CURSOR_SHAPE_ARROW);
        }
        boolean suppress = (config.autoHideCursorMultiTouch && multiTouchActive)
            || (config.autoHideCursorTyping && (keyboardTouchActive || now < textSuppressUntilMs));
        if (suppress != lastCursorSuppressed) {
            lastCursorSuppressed = suppress;
            ne.setCursorSuppressed(suppress);
        }
    }

    private void uploadCursorDrawable(NativeEngine ne, int shapeSlot, int resId) {
        try {
            Drawable d = ContextCompat.getDrawable(context, resId);
            if (d == null) return;
            final int size = 192;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, size, size);
            d.draw(canvas);
            ByteBuffer buf = ByteBuffer.allocate(size * size * 4);
            bmp.copyPixelsToBuffer(buf);
            bmp.recycle();
            ne.setCursorBitmap(shapeSlot, buf.array(), size, size);
        } catch (Throwable ignored) {
        }
    }

    private void uploadGlossyCursorTexture() {
        NativeEngine ne = nativeEngine;
        if (ne == null) return;
        uploadCursorDrawable(ne, NativeEngine.CURSOR_SHAPE_ARROW, R.drawable.ic_cursor_ios_gloss);
        uploadCursorDrawable(ne, NativeEngine.CURSOR_SHAPE_IBEAM, R.drawable.ic_cursor_ios_ibeam);
        uploadCursorDrawable(ne, NativeEngine.CURSOR_SHAPE_HAND, R.drawable.ic_cursor_ios_hand);
    }

    private void emitStage(String stage) {
        if (callback != null) callback.onStage(stage);
    }

    private void resolveOutputSize() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm != null && wm.getDefaultDisplay() != null) {
            wm.getDefaultDisplay().getRealMetrics(dm);
        } else {
            dm.widthPixels = 1080;
            dm.heightPixels = 2400;
            dm.densityDpi = 420;
        }
        screenDpi = Math.max(160, dm.densityDpi);

        int srcW = Math.max(2, dm.widthPixels);
        int srcH = Math.max(2, dm.heightPixels);
        int targetShort = config.resolutionPreset;

        if (targetShort == RecorderConfig.RESOLUTION_NATIVE) {
            outWidth = align16(srcW);
            outHeight = align16(srcH);
        } else {
            boolean portrait = srcH >= srcW;
            float aspect = portrait ? (srcH / (float) srcW) : (srcW / (float) srcH);
            if (portrait) {
                outWidth = align16(targetShort);
                outHeight = align16(Math.round(targetShort * aspect));
            } else {
                outHeight = align16(targetShort);
                outWidth = align16(Math.round(targetShort * aspect));
            }
        }
    }

    private static int align16(int v) {
        return Math.max(16, (v + 8) / 16 * 16);
    }

    private MediaCodec configureVideoEncoderWithFallback() throws Exception {
        String primaryMime = (config.codec == RecorderConfig.CODEC_HEVC)
            ? MediaFormat.MIMETYPE_VIDEO_HEVC
            : MediaFormat.MIMETYPE_VIDEO_AVC;

        String[] mimes = primaryMime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC)
            ? new String[]{MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC}
            : new String[]{MediaFormat.MIMETYPE_VIDEO_AVC};

        Throwable lastErr = null;
        for (String mime : mimes) {
            int[] fpsCandidates = activeFps > 30 ? new int[]{activeFps, 30} : new int[]{activeFps};
            for (int tryFps : fpsCandidates) {
                MediaCodec codec = null;
                try {
                    codec = MediaCodec.createEncoderByType(mime);
                    MediaCodecInfo.VideoCapabilities caps =
                        codec.getCodecInfo().getCapabilitiesForType(mime).getVideoCapabilities();

                    int w = outWidth;
                    int h = outHeight;
                    float scale = 1.0f;
                    while (caps != null && !caps.isSizeSupported(w, h) && scale > 0.45f) {
                        scale -= 0.1f;
                        w = align16(Math.round(outWidth * scale));
                        h = align16(Math.round(outHeight * scale));
                    }

                    MediaFormat fmt = MediaFormat.createVideoFormat(mime, w, h);
                    fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
                    int bps = Math.max(4, config.bitrateMbps) * 1_000_000;
                    if (tryFps < activeFps) {
                        bps = Math.min(bps, 12_000_000);
                    }
                    fmt.setInteger(MediaFormat.KEY_BIT_RATE, bps);
                    fmt.setInteger(MediaFormat.KEY_FRAME_RATE, tryFps);
                    fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

                    codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                    outWidth = w;
                    outHeight = h;
                    activeFps = tryFps;
                    return codec;
                } catch (Throwable t) {
                    lastErr = t;
                    if (codec != null) {
                        try { codec.release(); } catch (Throwable ignored) {}
                    }
                }
            }
        }
        throw new IllegalStateException("MediaCodec configure failed: " +
            (lastErr != null ? lastErr.getClass().getSimpleName() + " " + lastErr.getMessage() : "unknown"));
    }

    private void runVideoPipeline(boolean hasAudioPermission) {
        String errorMsg = null;
        try {
            emitStage("Configuring MediaCodec (" + outWidth + "x" + outHeight + ")");
            videoCodec = configureVideoEncoderWithFallback();
            Surface encoderSurface = videoCodec.createInputSurface();
            videoCodec.start();

            emitStage("Starting MediaMuxer");
            muxer = new MediaMuxer(outputFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            emitStage("Initializing OpenGL ES Engine");
            nativeEngine = new NativeEngine();
            int oesTexId = nativeEngine.initSurface(encoderSurface, outWidth, outHeight);
            if (oesTexId <= 0) {
                throw new IllegalStateException("OpenGL ES compositor failed (code " + oesTexId + ")");
            }
            nativeEngine.applyConfig(config);
            uploadGlossyCursorTexture();

            frameCallbackThread = new HandlerThread("PrismRec-SurfaceCB");
            frameCallbackThread.start();
            Handler cbHandler = new Handler(frameCallbackThread.getLooper());

            surfaceTexture = new SurfaceTexture(oesTexId);
            surfaceTexture.setDefaultBufferSize(outWidth, outHeight);
            surfaceTexture.setOnFrameAvailableListener(st -> frameAvailable.set(true), cbHandler);
            inputSurface = new Surface(surfaceTexture);

            emitStage("Creating VirtualDisplay");
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "PrismRecDisplay",
                outWidth,
                outHeight,
                screenDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                cbHandler
            );

            touchCapture = new TouchCaptureManager(new TouchCaptureManager.Callback() {
                @Override
                public void onTouchDown(float nx, float ny) {
                    if (config.autoHideCursorTyping && imeVisible && ny >= (imeTopNorm - 0.03f)) {
                        keyboardTouchActive = true;
                        textSuppressUntilMs = System.currentTimeMillis() + 900L;
                        updateCursorSuppression();
                        return;
                    }
                    if (keyboardTouchActive) {
                        keyboardTouchActive = false;
                        textSuppressUntilMs = 0L;
                        updateCursorSuppression();
                    }
                    if (nativeEngine != null) nativeEngine.onTouchDown(nx, ny);
                    telemetry.logEvent("touch_down", nx, ny, null);
                }

                @Override
                public void onTouchMove(float nx, float ny) {
                    if (keyboardTouchActive) return;
                    if (nativeEngine != null) nativeEngine.onTouchMove(nx, ny);
                }

                @Override
                public void onTouchUp(float nx, float ny) {
                    if (keyboardTouchActive) {
                        keyboardTouchActive = false;
                        return;
                    }
                    if (nativeEngine != null) nativeEngine.onTouchUp(nx, ny);
                    telemetry.logEvent("touch_up", nx, ny, null);
                }

                @Override
                public void onPointerHover(float nx, float ny) {
                    if (nativeEngine != null) nativeEngine.onPointerHover(nx, ny);
                }

                @Override
                public void onHardwareMouseChanged(boolean connected) {
                    hardwareMouseConnected = connected;
                    if (nativeEngine != null) {
                        nativeEngine.setHardwareMouseActive(config.autoHideCursorHardwareMouse && connected);
                    }
                }

                @Override
                public void onElementFocus(float nx, float ny) {
                    if (config.autoHideCursorTyping && imeVisible && ny >= (imeTopNorm - 0.03f)) {
                        textSuppressUntilMs = System.currentTimeMillis() + 900L;
                        updateCursorSuppression();
                        return;
                    }
                    if (nativeEngine != null) nativeEngine.onElementFocus(nx, ny);
                    telemetry.logEvent("element_focus", nx, ny, null);
                }

                @Override
                public void onPasswordFieldBounds(float l, float t, float r, float b) {
                    if (nativeEngine != null) nativeEngine.addBlurRect(l, t, r, b, true);
                }

                @Override
                public void onPasswordFieldCleared() {
                    if (nativeEngine != null) nativeEngine.clearBlurRects(true);
                }

                @Override
                public void onMultiTouchChanged(boolean active) {
                    multiTouchActive = active;
                    updateCursorSuppression();
                }

                @Override
                public void onTypingContextChanged(boolean visible, float topNorm, boolean textAction) {
                    imeVisible = visible;
                    imeTopNorm = topNorm;
                    if (!visible) {
                        keyboardTouchActive = false;
                    }
                    if (textAction) {
                        setDynamicCursorShape(NativeEngine.CURSOR_SHAPE_IBEAM, 2200L);
                    }
                    updateCursorSuppression();
                }

                @Override
                public void onCursorShapeHint(int shape) {
                    if (shape == NativeEngine.CURSOR_SHAPE_IBEAM) {
                        setDynamicCursorShape(NativeEngine.CURSOR_SHAPE_IBEAM, 2200L);
                    } else if (shape == NativeEngine.CURSOR_SHAPE_HAND) {
                        setDynamicCursorShape(NativeEngine.CURSOR_SHAPE_HAND, 850L);
                    } else {
                        setDynamicCursorShape(NativeEngine.CURSOR_SHAPE_ARROW, 0L);
                    }
                }
            });
            touchCapture.start(context, config.touchCaptureMode, config.autoBlurPasswords, outWidth, outHeight);

            if (audioEnabled && hasAudioPermission) {
                audioThread = new Thread(this::runAudioPipeline, "PrismRec-Audio");
                audioThread.start();
            }

            if (callback != null) {
                callback.onStarted(outputFile.getName());
            }

            float[] texMatrix = new float[16];
            Matrix.setIdentityM(texMatrix, 0);
            MediaCodec.BufferInfo vInfo = new MediaCodec.BufferInfo();
            long framePeriodNs = 1_000_000_000L / Math.max(15, activeFps);
            long startNs = System.nanoTime();
            long lastStepNs = startNs;
            long lastTickMs = 0L;

            while (running.get()) {
                long nowNs = System.nanoTime();
                float dtSec = (nowNs - lastStepNs) / 1_000_000_000.0f;
                lastStepNs = nowNs;

                if (!paused.get()) {
                    if (frameAvailable.compareAndSet(true, false)) {
                        try {
                            surfaceTexture.updateTexImage();
                            surfaceTexture.getTransformMatrix(texMatrix);
                        } catch (Throwable ignored) {
                        }
                    }
                    long ptsNs = Math.max(0L, nowNs - startNs - totalPausedNs);
                    if (lastRenderPtsNs >= 0L && ptsNs <= lastRenderPtsNs) {
                        ptsNs = lastRenderPtsNs + 1_000_000L;
                    }
                    lastRenderPtsNs = ptsNs;
                    updateCursorSuppression();
                    nativeEngine.renderFrame(texMatrix, ptsNs, dtSec);
                    try {
                        drainCodec(videoCodec, vInfo, true, false);
                    } catch (MediaCodec.CodecException ce) {
                        if (!ce.isTransient()) throw ce;
                    }
                }

                long nowMs = System.currentTimeMillis();
                if (callback != null && nowMs - lastTickMs >= 200L) {
                    lastTickMs = nowMs;
                    long elapsedMs = Math.max(0L, (nowNs - startNs - totalPausedNs) / 1_000_000L);
                    callback.onTick(elapsedMs, paused.get(), nativeEngine.getCurrentZoom());
                }

                long spentNs = System.nanoTime() - nowNs;
                long sleepNs = framePeriodNs - spentNs;
                if (sleepNs > 500_000L) {
                    try {
                        Thread.sleep(sleepNs / 1_000_000L, (int) (sleepNs % 1_000_000L));
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }

            videoCodec.signalEndOfInputStream();
            drainCodec(videoCodec, vInfo, true, true);

            if (audioThread != null) {
                try {
                    audioThread.join(2000L);
                } catch (InterruptedException ignored) {
                }
            }
        } catch (Throwable t) {
            String msg = t.getMessage();
            errorMsg = t.getClass().getSimpleName() + (msg != null && !msg.isEmpty() ? ": " + msg : "");
        } finally {
            cleanupResources();
            if (errorMsg == null && stoppedBySystem.get()) {
                long dur = System.currentTimeMillis() - startWallMs;
                if (dur < 1500L) {
                    errorMsg = "Android stopped MediaProjection immediately after launch";
                }
            }
            if (errorMsg == null && outputFile != null && outputFile.exists() && outputFile.length() > 0) {
                exportToMediaStore(outputFile);
                if (config.saveTelemetrySidecar && telemetry != null) {
                    File sidecar = new File(outputFile.getParentFile(),
                        outputFile.getName().replace(".mp4", ".prismrec.json"));
                    telemetry.writeToFile(sidecar, outWidth, outHeight, activeFps);
                }
            }
            if (callback != null) {
                callback.onStopped(outputFile, errorMsg);
            }
        }
    }

    @SuppressLint("MissingPermission")
    private void runAudioPipeline() {
        AudioRecord internalRec = null;
        AudioRecord micRec = null;
        try {
            int sampleRate = 48000;
            int chMask = AudioFormat.CHANNEL_IN_STEREO;
            int bufSize = Math.max(4096, AudioRecord.getMinBufferSize(
                sampleRate, chMask, AudioFormat.ENCODING_PCM_16BIT) * 2);

            if (config.recordInternalAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaProjection != null) {
                try {
                    AudioPlaybackCaptureConfiguration captureCfg = new AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build();
                    AudioFormat aFmt = new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(chMask)
                        .build();
                    internalRec = new AudioRecord.Builder()
                        .setAudioFormat(aFmt)
                        .setBufferSizeInBytes(bufSize)
                        .setAudioPlaybackCaptureConfig(captureCfg)
                        .build();
                    if (internalRec.getState() == AudioRecord.STATE_INITIALIZED) {
                        internalRec.startRecording();
                    } else {
                        internalRec.release();
                        internalRec = null;
                    }
                } catch (Throwable ignored) {
                    internalRec = null;
                }
            }

            if (config.recordMicAudio) {
                try {
                    micRec = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        chMask,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    );
                    if (micRec.getState() == AudioRecord.STATE_INITIALIZED) {
                        micRec.startRecording();
                    } else {
                        micRec.release();
                        micRec = null;
                    }
                } catch (Throwable ignored) {
                    micRec = null;
                }
            }

            if (internalRec == null && micRec == null) {
                audioEnabled = false;
                tryStartMuxer();
                return;
            }

            MediaFormat aFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 2);
            aFmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            aFmt.setInteger(MediaFormat.KEY_BIT_RATE, 192_000);
            aFmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufSize * 2);

            audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            audioCodec.configure(aFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            audioCodec.start();

            File sysStemFile = (internalRec != null && outputFile != null)
                ? new File(outputFile.getParentFile(), outputFile.getName().replace(".mp4", "_sys.wav"))
                : null;
            File micStemFile = (micRec != null && outputFile != null)
                ? new File(outputFile.getParentFile(), outputFile.getName().replace(".mp4", "_mic.wav"))
                : null;
            BufferedOutputStream sysOut = null;
            BufferedOutputStream micOut = null;
            long sysDataBytes = 0L;
            long micDataBytes = 0L;
            try {
                if (sysStemFile != null) {
                    sysOut = new BufferedOutputStream(new FileOutputStream(sysStemFile), 32768);
                    sysOut.write(new byte[44]);
                }
                if (micStemFile != null) {
                    micOut = new BufferedOutputStream(new FileOutputStream(micStemFile), 32768);
                    micOut.write(new byte[44]);
                }
            } catch (Throwable ignored) {
            }

            short[] intPcm = new short[2048];
            short[] micPcm = new short[2048];
            byte[] mixBytes = new byte[4096];
            byte[] sysBytes = new byte[4096];
            byte[] micBytes = new byte[4096];
            MediaCodec.BufferInfo aInfo = new MediaCodec.BufferInfo();
            long totalSamples = 0L;

            while (running.get()) {
                int nInt = (internalRec != null) ? internalRec.read(intPcm, 0, intPcm.length) : 0;
                int nMic = (micRec != null) ? micRec.read(micPcm, 0, micPcm.length) : 0;
                int count = Math.max(Math.max(nInt, 0), Math.max(nMic, 0));
                if (count <= 0) continue;
                if (paused.get()) continue;

                float sysGain = sysAudioMuted.get() ? 0.0f : config.internalAudioGain;
                float micGain = micMuted.get() ? 0.0f : config.micAudioGain;

                for (int i = 0; i < count; i++) {
                    float sVal = (i < nInt) ? (intPcm[i] * sysGain) : 0.0f;
                    float mVal = (i < nMic) ? (micPcm[i] * micGain) : 0.0f;
                    int sClamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sVal)));
                    int mClamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(mVal)));
                    int mixClamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sVal + mVal)));

                    mixBytes[i * 2] = (byte) (mixClamped & 0xFF);
                    mixBytes[i * 2 + 1] = (byte) ((mixClamped >> 8) & 0xFF);
                    sysBytes[i * 2] = (byte) (sClamped & 0xFF);
                    sysBytes[i * 2 + 1] = (byte) ((sClamped >> 8) & 0xFF);
                    micBytes[i * 2] = (byte) (mClamped & 0xFF);
                    micBytes[i * 2 + 1] = (byte) ((mClamped >> 8) & 0xFF);
                }

                int bytesLenWrite = count * 2;
                if (sysOut != null) {
                    try { sysOut.write(sysBytes, 0, bytesLenWrite); sysDataBytes += bytesLenWrite; } catch (Throwable ignored) {}
                }
                if (micOut != null) {
                    try { micOut.write(micBytes, 0, bytesLenWrite); micDataBytes += bytesLenWrite; } catch (Throwable ignored) {}
                }

                int inIdx = audioCodec.dequeueInputBuffer(10_000L);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = audioCodec.getInputBuffer(inIdx);
                    if (inBuf != null) {
                        inBuf.clear();
                        int bytesLen = Math.min(count * 2, inBuf.remaining());
                        inBuf.put(mixBytes, 0, bytesLen);
                        long ptsUs = (totalSamples * 1_000_000L) / (sampleRate * 2L);
                        totalSamples += (bytesLen / 2);
                        audioCodec.queueInputBuffer(inIdx, 0, bytesLen, ptsUs, 0);
                    }
                }
                drainCodec(audioCodec, aInfo, false, false);
            }

            int endIdx = audioCodec.dequeueInputBuffer(10_000L);
            if (endIdx >= 0) {
                audioCodec.queueInputBuffer(endIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
            drainCodec(audioCodec, aInfo, false, true);
            finalizeWavStem(sysOut, sysStemFile, sysDataBytes, sampleRate, 2);
            finalizeWavStem(micOut, micStemFile, micDataBytes, sampleRate, 2);
        } catch (Throwable ignored) {
            audioEnabled = false;
            tryStartMuxer();
        } finally {
            if (internalRec != null) {
                try { internalRec.stop(); } catch (Throwable ignored) {}
                internalRec.release();
            }
            if (micRec != null) {
                try { micRec.stop(); } catch (Throwable ignored) {}
                micRec.release();
            }
        }
    }

    private static void finalizeWavStem(BufferedOutputStream out, File wavFile, long dataBytes, int sampleRate, int channels) {
        if (out != null) {
            try { out.flush(); out.close(); } catch (Throwable ignored) {}
        }
        if (wavFile == null || !wavFile.exists()) return;
        if (dataBytes <= 0L) {
            wavFile.delete();
            return;
        }
        try (RandomAccessFile raf = new RandomAccessFile(wavFile, "rw")) {
            int byteRate = sampleRate * channels * 2;
            long totalLen = dataBytes + 36L;
            byte[] header = new byte[44];
            header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
            header[4] = (byte) (totalLen & 0xFF);
            header[5] = (byte) ((totalLen >> 8) & 0xFF);
            header[6] = (byte) ((totalLen >> 16) & 0xFF);
            header[7] = (byte) ((totalLen >> 24) & 0xFF);
            header[8] = 'W'; header[9] = 'A'; header[10] = 'V'; header[11] = 'E';
            header[12] = 'f'; header[13] = 'm'; header[14] = 't'; header[15] = ' ';
            header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0;
            header[20] = 1; header[21] = 0;
            header[22] = (byte) channels; header[23] = 0;
            header[24] = (byte) (sampleRate & 0xFF);
            header[25] = (byte) ((sampleRate >> 8) & 0xFF);
            header[26] = (byte) ((sampleRate >> 16) & 0xFF);
            header[27] = (byte) ((sampleRate >> 24) & 0xFF);
            header[28] = (byte) (byteRate & 0xFF);
            header[29] = (byte) ((byteRate >> 8) & 0xFF);
            header[30] = (byte) ((byteRate >> 16) & 0xFF);
            header[31] = (byte) ((byteRate >> 24) & 0xFF);
            header[32] = (byte) (channels * 2); header[33] = 0;
            header[34] = 16; header[35] = 0;
            header[36] = 'd'; header[37] = 'a'; header[38] = 't'; header[39] = 'a';
            header[40] = (byte) (dataBytes & 0xFF);
            header[41] = (byte) ((dataBytes >> 8) & 0xFF);
            header[42] = (byte) ((dataBytes >> 16) & 0xFF);
            header[43] = (byte) ((dataBytes >> 24) & 0xFF);
            raf.seek(0);
            raf.write(header);
        } catch (Throwable ignored) {
        }
    }

    private void tryStartMuxer() {
        synchronized (muxerLock) {
            if (muxerStarted || muxer == null) return;
            boolean videoReady = videoTrackIndex >= 0;
            if (videoReady && muxerWaitStartMs == 0L) {
                muxerWaitStartMs = System.currentTimeMillis();
            }
            boolean audioTimedOut = muxerWaitStartMs > 0L && (System.currentTimeMillis() - muxerWaitStartMs) > 1500L;
            if (audioTimedOut && audioTrackIndex < 0) {
                audioEnabled = false;
            }
            boolean audioReady = !audioEnabled || audioTrackIndex >= 0;
            if (videoReady && audioReady) {
                muxer.start();
                muxerStarted = true;
            }
        }
    }

    private void drainCodec(MediaCodec codec, MediaCodec.BufferInfo info, boolean isVideo, boolean endOfStream) {
        if (codec == null) return;
        int loops = 0;
        while (loops++ < 120) {
            int status = codec.dequeueOutputBuffer(info, endOfStream ? 10_000L : 0L);
            if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break;
            } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized (muxerLock) {
                    if (!muxerStarted && muxer != null) {
                        if (isVideo) {
                            videoTrackIndex = muxer.addTrack(codec.getOutputFormat());
                        } else {
                            audioTrackIndex = muxer.addTrack(codec.getOutputFormat());
                        }
                        tryStartMuxer();
                    }
                }
            } else if (status >= 0) {
                ByteBuffer outBuf = codec.getOutputBuffer(status);
                if (outBuf != null && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                    synchronized (muxerLock) {
                        if (!muxerStarted && muxer != null && isVideo && videoTrackIndex >= 0) {
                            tryStartMuxer();
                        }
                        if (muxerStarted && muxer != null) {
                            int track = isVideo ? videoTrackIndex : audioTrackIndex;
                            if (track >= 0) {
                                if (isVideo) {
                                    if (info.presentationTimeUs <= lastVideoPtsUs) {
                                        info.presentationTimeUs = lastVideoPtsUs + 1L;
                                    }
                                    lastVideoPtsUs = info.presentationTimeUs;
                                } else {
                                    if (info.presentationTimeUs <= lastAudioPtsUs) {
                                        info.presentationTimeUs = lastAudioPtsUs + 1L;
                                    }
                                    lastAudioPtsUs = info.presentationTimeUs;
                                }
                                outBuf.position(info.offset);
                                outBuf.limit(info.offset + info.size);
                                try {
                                    muxer.writeSampleData(track, outBuf, info);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    }
                }
                codec.releaseOutputBuffer(status, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            }
        }
    }

    private void exportToMediaStore(File src) {
        try {
            ContentResolver cr = context.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, src.getName());
            cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/PrismRec");
            cv.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                try (java.io.OutputStream os = cr.openOutputStream(uri);
                     java.io.FileInputStream fis = new java.io.FileInputStream(src)) {
                    if (os != null) {
                        byte[] buf = new byte[65536];
                        int r;
                        while ((r = fis.read(buf)) != -1) {
                            os.write(buf, 0, r);
                        }
                    }
                }
                cv.clear();
                cv.put(MediaStore.Video.Media.IS_PENDING, 0);
                cr.update(uri, cv, null, null);
            }
        } catch (Throwable ignored) {
        }
    }

    private void cleanupResources() {
        if (touchCapture != null) {
            touchCapture.stop();
            touchCapture = null;
        }
        if (virtualDisplay != null) {
            try { virtualDisplay.release(); } catch (Throwable ignored) {}
            virtualDisplay = null;
        }
        if (inputSurface != null) {
            try { inputSurface.release(); } catch (Throwable ignored) {}
            inputSurface = null;
        }
        if (surfaceTexture != null) {
            try { surfaceTexture.release(); } catch (Throwable ignored) {}
            surfaceTexture = null;
        }
        if (frameCallbackThread != null) {
            try { frameCallbackThread.quitSafely(); } catch (Throwable ignored) {}
            frameCallbackThread = null;
        }
        if (nativeEngine != null) {
            try { nativeEngine.destroy(); } catch (Throwable ignored) {}
            nativeEngine = null;
        }
        if (videoCodec != null) {
            try { videoCodec.stop(); } catch (Throwable ignored) {}
            try { videoCodec.release(); } catch (Throwable ignored) {}
            videoCodec = null;
        }
        if (audioCodec != null) {
            try { audioCodec.stop(); } catch (Throwable ignored) {}
            try { audioCodec.release(); } catch (Throwable ignored) {}
            audioCodec = null;
        }
        synchronized (muxerLock) {
            if (muxer != null) {
                if (muxerStarted) {
                    try { muxer.stop(); } catch (Throwable ignored) {}
                }
                try { muxer.release(); } catch (Throwable ignored) {}
                muxer = null;
                muxerStarted = false;
            }
        }
        if (mediaProjection != null) {
            if (projectionCallback != null) {
                try { mediaProjection.unregisterCallback(projectionCallback); } catch (Throwable ignored) {}
                projectionCallback = null;
            }
            try { mediaProjection.stop(); } catch (Throwable ignored) {}
            mediaProjection = null;
        }
    }
}
