package com.suvo.prismrec.core;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.SurfaceTexture;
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

import java.io.File;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ScreenRecorderEngine {

    public interface Callback {
        void onStarted(String fileName);
        void onStopped(File outputFile, String error);
        void onTick(long elapsedMs, boolean paused, float currentZoom);
    }

    private final Context context;
    private final RecorderConfig config;
    private final Callback callback;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean frameAvailable = new AtomicBoolean(false);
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

    private Thread renderThread;
    private Thread audioThread;
    private TouchCaptureManager touchCapture;
    private TelemetryLogger telemetry;

    private int outWidth = 1080;
    private int outHeight = 1920;
    private int screenDpi = 420;
    private File outputFile;
    private long pauseStartNs = 0L;
    private long totalPausedNs = 0L;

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

        projectionCallback = new MediaProjection.Callback() {
            @Override
            public void onStop() {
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

    public void stop() {
        if (!running.compareAndSet(true, false)) return;
        if (touchCapture != null) {
            touchCapture.stop();
        }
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

    private void runVideoPipeline(boolean hasAudioPermission) {
        String errorMsg = null;
        try {
            String mime = (config.codec == RecorderConfig.CODEC_HEVC)
                ? MediaFormat.MIMETYPE_VIDEO_HEVC
                : MediaFormat.MIMETYPE_VIDEO_AVC;

            MediaFormat vFmt = MediaFormat.createVideoFormat(mime, outWidth, outHeight);
            vFmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            vFmt.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(4, config.bitrateMbps) * 1_000_000);
            vFmt.setInteger(MediaFormat.KEY_FRAME_RATE, config.fps);
            vFmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

            videoCodec = MediaCodec.createEncoderByType(mime);
            videoCodec.configure(vFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            Surface encoderSurface = videoCodec.createInputSurface();
            videoCodec.start();

            muxer = new MediaMuxer(outputFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            nativeEngine = new NativeEngine();
            int oesTexId = nativeEngine.initSurface(encoderSurface, outWidth, outHeight);
            if (oesTexId <= 0) {
                throw new IllegalStateException("OpenGL ES compositor init failed");
            }
            nativeEngine.applyConfig(config);

            frameCallbackThread = new HandlerThread("PrismRec-SurfaceCB");
            frameCallbackThread.start();
            Handler cbHandler = new Handler(frameCallbackThread.getLooper());

            surfaceTexture = new SurfaceTexture(oesTexId);
            surfaceTexture.setDefaultBufferSize(outWidth, outHeight);
            surfaceTexture.setOnFrameAvailableListener(st -> frameAvailable.set(true), cbHandler);
            inputSurface = new Surface(surfaceTexture);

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
                    if (nativeEngine != null) nativeEngine.onTouchDown(nx, ny);
                    telemetry.logEvent("touch_down", nx, ny, null);
                }

                @Override
                public void onTouchMove(float nx, float ny) {
                    if (nativeEngine != null) nativeEngine.onTouchMove(nx, ny);
                }

                @Override
                public void onTouchUp(float nx, float ny) {
                    if (nativeEngine != null) nativeEngine.onTouchUp(nx, ny);
                    telemetry.logEvent("touch_up", nx, ny, null);
                }

                @Override
                public void onElementFocus(float nx, float ny) {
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
            });
            touchCapture.start(config.touchCaptureMode, config.autoBlurPasswords);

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
            long framePeriodNs = 1_000_000_000L / Math.max(15, config.fps);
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
                    nativeEngine.renderFrame(texMatrix, ptsNs, dtSec);
                    drainCodec(videoCodec, vInfo, true, false);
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
            errorMsg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
        } finally {
            cleanupResources();
            if (errorMsg == null && outputFile != null && outputFile.exists() && outputFile.length() > 0) {
                exportToMediaStore(outputFile);
                if (config.saveTelemetrySidecar && telemetry != null) {
                    File sidecar = new File(outputFile.getParentFile(),
                        outputFile.getName().replace(".mp4", ".prismrec.json"));
                    telemetry.writeToFile(sidecar, outWidth, outHeight, config.fps);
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

            short[] intPcm = new short[2048];
            short[] micPcm = new short[2048];
            byte[] mixBytes = new byte[4096];
            MediaCodec.BufferInfo aInfo = new MediaCodec.BufferInfo();
            long totalSamples = 0L;

            while (running.get()) {
                int nInt = (internalRec != null) ? internalRec.read(intPcm, 0, intPcm.length) : 0;
                int nMic = (micRec != null) ? micRec.read(micPcm, 0, micPcm.length) : 0;
                int count = Math.max(Math.max(nInt, 0), Math.max(nMic, 0));
                if (count <= 0) continue;
                if (paused.get()) continue;

                for (int i = 0; i < count; i++) {
                    float v = 0.0f;
                    if (i < nInt) v += intPcm[i] * config.internalAudioGain;
                    if (i < nMic) v += micPcm[i] * config.micAudioGain;
                    int clamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
                    mixBytes[i * 2] = (byte) (clamped & 0xFF);
                    mixBytes[i * 2 + 1] = (byte) ((clamped >> 8) & 0xFF);
                }

                int inIdx = audioCodec.dequeueInputBuffer(10_000L);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = audioCodec.getInputBuffer(inIdx);
                    if (inBuf != null) {
                        inBuf.clear();
                        int bytesLen = count * 2;
                        inBuf.put(mixBytes, 0, bytesLen);
                        long ptsUs = (totalSamples * 1_000_000L) / (sampleRate * 2L);
                        totalSamples += count;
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

    private void tryStartMuxer() {
        synchronized (muxerLock) {
            if (muxerStarted || muxer == null) return;
            boolean videoReady = videoTrackIndex >= 0;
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
                        if (muxerStarted && muxer != null) {
                            int track = isVideo ? videoTrackIndex : audioTrackIndex;
                            if (track >= 0) {
                                outBuf.position(info.offset);
                                outBuf.limit(info.offset + info.size);
                                muxer.writeSampleData(track, outBuf, info);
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
