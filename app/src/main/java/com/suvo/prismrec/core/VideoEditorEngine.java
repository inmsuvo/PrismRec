package com.suvo.prismrec.core;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class VideoEditorEngine {

    public static final class VideoMeta {
        public final long durationMs;
        public final int width;
        public final int height;
        public final int rotation;
        public final boolean hasAudio;

        public VideoMeta(long durationMs, int width, int height, int rotation, boolean hasAudio) {
            this.durationMs = durationMs;
            this.width = width;
            this.height = height;
            this.rotation = rotation;
            this.hasAudio = hasAudio;
        }
    }

    public interface ExportCallback {
        void onProgress(float progress);
        void onComplete(File outputFile);
        void onError(String message);
    }

    private VideoEditorEngine() {}

    public static VideoMeta probe(File file) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            long dur = parseLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), 0L);
            int w = (int) parseLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), 1080L);
            int h = (int) parseLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT), 1920L);
            int rot = (int) parseLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION), 0L);
            String audio = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            boolean hasAudio = "yes".equalsIgnoreCase(audio);
            return new VideoMeta(Math.max(0L, dur), w, h, rot, hasAudio);
        } catch (Throwable t) {
            return new VideoMeta(0L, 1080, 1920, 0, false);
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    public static Bitmap extractSingleThumb(File file) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            Bitmap raw = mmr.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (raw == null) {
                raw = mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            }
            if (raw == null) return null;
            return scaleDown(raw, 180);
        } catch (Throwable t) {
            return null;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    public static List<Bitmap> extractFilmstrip(File file, int frameCount) {
        List<Bitmap> frames = new ArrayList<>();
        int count = Math.max(2, Math.min(12, frameCount));
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            long durMs = parseLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), 0L);
            if (durMs <= 0L) return frames;
            long stepUs = (durMs * 1000L) / count;
            for (int i = 0; i < count; i++) {
                long timeUs = Math.min(durMs * 1000L - 1000L, i * stepUs + stepUs / 2L);
                Bitmap bmp = mmr.getFrameAtTime(Math.max(0L, timeUs), MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (bmp != null) {
                    frames.add(scaleDown(bmp, 140));
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        return frames;
    }

    public static List<Long> loadBookmarksMs(File mp4File) {
        List<Long> marks = new ArrayList<>();
        if (mp4File == null) return marks;
        File sidecar = new File(mp4File.getParentFile(), mp4File.getName().replace(".mp4", ".prismrec.json"));
        if (!sidecar.exists() || !sidecar.isFile()) return marks;
        try (FileInputStream fis = new FileInputStream(sidecar)) {
            byte[] data = new byte[(int) Math.min(sidecar.length(), 2 * 1024 * 1024)];
            int read = fis.read(data);
            if (read <= 0) return marks;
            String jsonStr = new String(data, 0, read, StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(jsonStr);
            JSONArray events = root.optJSONArray("events");
            if (events == null) return marks;
            for (int i = 0; i < events.length(); i++) {
                JSONObject ev = events.optJSONObject(i);
                if (ev != null && "bookmark".equals(ev.optString("type"))) {
                    long tMs = ev.optLong("tMs", -1L);
                    if (tMs >= 0L) marks.add(tMs);
                }
            }
        } catch (Throwable ignored) {
        }
        return marks;
    }

    public static void trimAndExportAsync(
        Context context,
        File inputFile,
        long startMs,
        long endMs,
        boolean muteAudio,
        ExportCallback callback
    ) {
        Context appCtx = context.getApplicationContext();
        new Thread(() -> {
            MediaExtractor extractor = null;
            MediaMuxer muxer = null;
            File outFile = null;
            try {
                if (inputFile == null || !inputFile.exists()) {
                    callback.onError("Source clip not found");
                    return;
                }
                long safeStartMs = Math.max(0L, startMs);
                long safeEndMs = Math.max(safeStartMs + 300L, endMs);
                long startUs = safeStartMs * 1000L;
                long endUs = safeEndMs * 1000L;
                long totalUs = Math.max(1L, endUs - startUs);

                String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                File outDir = inputFile.getParentFile();
                if (outDir == null || !outDir.exists()) {
                    outDir = new File(appCtx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "PrismRec");
                    if (!outDir.exists()) outDir.mkdirs();
                }
                outFile = new File(outDir, "PrismRec_Edit_" + ts + ".mp4");

                extractor = new MediaExtractor();
                extractor.setDataSource(inputFile.getAbsolutePath());

                int trackCount = extractor.getTrackCount();
                muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

                VideoMeta meta = probe(inputFile);
                if (meta.rotation != 0) {
                    try { muxer.setOrientationHint(meta.rotation); } catch (Throwable ignored) {}
                }

                Map<Integer, Integer> trackMap = new HashMap<>();
                int maxBufferSize = 256 * 1024;
                for (int i = 0; i < trackCount; i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    boolean isVideo = mime.startsWith("video/");
                    boolean isAudio = mime.startsWith("audio/");
                    if (isVideo || (isAudio && !muteAudio)) {
                        extractor.selectTrack(i);
                        int dstTrack = muxer.addTrack(format);
                        trackMap.put(i, dstTrack);
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            int sz = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE);
                            if (sz > maxBufferSize) maxBufferSize = sz;
                        }
                    }
                }

                if (trackMap.isEmpty()) {
                    callback.onError("No playable tracks found in clip");
                    return;
                }

                muxer.start();
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

                ByteBuffer buffer = ByteBuffer.allocate(Math.min(maxBufferSize, 2 * 1024 * 1024));
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                Map<Integer, Long> firstPtsByTrack = new HashMap<>();
                long basePtsUs = -1L;

                while (true) {
                    info.offset = 0;
                    info.size = extractor.readSampleData(buffer, 0);
                    if (info.size < 0) break;

                    long sampleTimeUs = extractor.getSampleTime();
                    if (sampleTimeUs > endUs) {
                        break;
                    }

                    int srcTrack = extractor.getSampleTrackIndex();
                    Integer dstTrack = trackMap.get(srcTrack);
                    if (dstTrack != null && sampleTimeUs >= 0) {
                        if (basePtsUs < 0L) {
                            basePtsUs = sampleTimeUs;
                        }
                        if (!firstPtsByTrack.containsKey(srcTrack)) {
                            firstPtsByTrack.put(srcTrack, Math.max(basePtsUs, sampleTimeUs));
                        }
                        long relPts = Math.max(0L, sampleTimeUs - basePtsUs);
                        info.presentationTimeUs = relPts;
                        int sampleFlags = extractor.getSampleFlags();
                        int codecFlags = 0;
                        if ((sampleFlags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            codecFlags |= MediaCodec.BUFFER_FLAG_KEY_FRAME;
                        }
                        info.flags = codecFlags;
                        muxer.writeSampleData(dstTrack, buffer, info);

                        float p = Math.max(0f, Math.min(1f, (sampleTimeUs - startUs) / (float) totalUs));
                        callback.onProgress(p);
                    }
                    extractor.advance();
                }

                muxer.stop();
                muxer.release();
                muxer = null;

                exportToMediaStore(appCtx, outFile);
                callback.onProgress(1f);
                callback.onComplete(outFile);
            } catch (Throwable t) {
                if (outFile != null && outFile.exists()) {
                    outFile.delete();
                }
                callback.onError(t.getClass().getSimpleName() + ": " + (t.getMessage() != null ? t.getMessage() : "Trim failed"));
            } finally {
                if (muxer != null) {
                    try { muxer.stop(); } catch (Throwable ignored) {}
                    try { muxer.release(); } catch (Throwable ignored) {}
                }
                if (extractor != null) {
                    try { extractor.release(); } catch (Throwable ignored) {}
                }
            }
        }, "PrismRec-EditorExport").start();
    }

    private static void exportToMediaStore(Context context, File file) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, file.getName());
            cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/PrismRec");
            cv.put(MediaStore.Video.Media.IS_PENDING, 1);

            Uri uri = context.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return;
            try (OutputStream out = context.getContentResolver().openOutputStream(uri);
                 FileInputStream in = new FileInputStream(file)) {
                if (out != null) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
            }
            cv.clear();
            cv.put(MediaStore.Video.Media.IS_PENDING, 0);
            context.getContentResolver().update(uri, cv, null, null);
        } catch (Throwable ignored) {
        }
    }

    private static Bitmap scaleDown(Bitmap src, int maxDim) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxDim && h <= maxDim) return src;
        float ratio = Math.min(maxDim / (float) w, maxDim / (float) h);
        Bitmap scaled = Bitmap.createScaledBitmap(
            src,
            Math.max(1, Math.round(w * ratio)),
            Math.max(1, Math.round(h * ratio)),
            true
        );
        if (scaled != src) src.recycle();
        return scaled;
    }

    private static long parseLong(String s, long fallback) {
        if (s == null || s.isEmpty()) return fallback;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
