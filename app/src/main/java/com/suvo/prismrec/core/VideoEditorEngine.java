package com.suvo.prismrec.core;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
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
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class VideoEditorEngine {

    public static final class VideoMeta {
        public final long durationMs;
        public final int width;
        public final int height;
        public final int rotation;
        public final boolean hasAudio;
        public final boolean hasSysStem;
        public final boolean hasMicStem;

        public VideoMeta(long durationMs, int width, int height, int rotation,
                         boolean hasAudio, boolean hasSysStem, boolean hasMicStem) {
            this.durationMs = durationMs;
            this.width = width;
            this.height = height;
            this.rotation = rotation;
            this.hasAudio = hasAudio;
            this.hasSysStem = hasSysStem;
            this.hasMicStem = hasMicStem;
        }
    }

    public static final class EditSpec {
        public long videoTrimStartMs = 0L;
        public long videoTrimEndMs = 0L;
        public boolean middleCutEnabled = false;
        public long cutStartMs = 0L;
        public long cutEndMs = 0L;
        public int extraRotationDeg = 0;

        public boolean sysMuted = false;
        public float sysGain = 1.0f;
        public long sysTrimStartMs = 0L;
        public long sysTrimEndMs = 0L;

        public boolean micMuted = false;
        public float micGain = 1.0f;
        public long micTrimStartMs = 0L;
        public long micTrimEndMs = 0L;
        public List<long[]> customSegmentsMs = null;
    }

    public interface ExportCallback {
        void onProgress(float progress);
        void onComplete(File outputFile);
        void onError(String message);
    }

    private VideoEditorEngine() {}

    public static File getSysStemFile(File mp4) {
        if (mp4 == null) return null;
        return new File(mp4.getParentFile(), mp4.getName().replace(".mp4", "_sys.wav"));
    }

    public static File getMicStemFile(File mp4) {
        if (mp4 == null) return null;
        return new File(mp4.getParentFile(), mp4.getName().replace(".mp4", "_mic.wav"));
    }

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
            File sysF = getSysStemFile(file);
            File micF = getMicStemFile(file);
            boolean hasSys = sysF != null && sysF.exists() && sysF.length() > 128;
            boolean hasMic = micF != null && micF.exists() && micF.length() > 128;
            return new VideoMeta(Math.max(0L, dur), w, h, rot, hasAudio, hasSys, hasMic);
        } catch (Throwable t) {
            return new VideoMeta(0L, 1080, 1920, 0, false, false, false);
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    public static float[] extractWaveform(File wavFile, int bars) {
        int count = Math.max(8, Math.min(80, bars));
        float[] out = new float[count];
        if (wavFile == null || !wavFile.exists() || wavFile.length() <= 44) {
            return out;
        }
        try (RandomAccessFile raf = new RandomAccessFile(wavFile, "r")) {
            long dataLen = wavFile.length() - 44L;
            long step = Math.max(4L, dataLen / count);
            byte[] chunk = new byte[1024];
            for (int i = 0; i < count; i++) {
                long pos = 44L + (i * step);
                if (pos >= wavFile.length() - 2) break;
                raf.seek(pos);
                int read = raf.read(chunk, 0, (int) Math.min(chunk.length, wavFile.length() - pos));
                if (read < 2) continue;
                int peak = 0;
                for (int b = 0; b + 1 < read; b += 2) {
                    int sample = (chunk[b] & 0xFF) | (chunk[b + 1] << 8);
                    int abs = Math.abs(sample);
                    if (abs > peak) peak = abs;
                }
                out[i] = Math.min(1f, peak / 24000f);
            }
        } catch (Throwable ignored) {
        }
        return out;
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

    public static void exportMultiTrackAsync(
        Context context,
        File inputFile,
        EditSpec spec,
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
                VideoMeta meta = probe(inputFile);
                long startMs = Math.max(0L, spec.videoTrimStartMs);
                long endMs = Math.max(startMs + 300L, spec.videoTrimEndMs > 0 ? spec.videoTrimEndMs : meta.durationMs);

                List<long[]> keptSegmentsMs = new ArrayList<>();
                if (spec.customSegmentsMs != null && !spec.customSegmentsMs.isEmpty()) {
                    for (long[] seg : spec.customSegmentsMs) {
                        if (seg != null && seg.length >= 2) {
                            long s = Math.max(0L, seg[0]);
                            long e = Math.min(meta.durationMs, seg[1]);
                            if (e > s + 120L) {
                                keptSegmentsMs.add(new long[]{s, e});
                            }
                        }
                    }
                }
                if (keptSegmentsMs.isEmpty()) {
                    if (spec.middleCutEnabled && spec.cutStartMs > startMs + 150L && spec.cutEndMs < endMs - 150L
                        && spec.cutEndMs > spec.cutStartMs + 200L) {
                        keptSegmentsMs.add(new long[]{startMs, spec.cutStartMs});
                        keptSegmentsMs.add(new long[]{spec.cutEndMs, endMs});
                    } else {
                        keptSegmentsMs.add(new long[]{startMs, endMs});
                    }
                }

                String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                File outDir = inputFile.getParentFile();
                if (outDir == null || !outDir.exists()) {
                    outDir = new File(appCtx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "PrismRec");
                    if (!outDir.exists()) outDir.mkdirs();
                }
                outFile = new File(outDir, "PrismRec_Edit_" + ts + ".mp4");

                File sysStem = getSysStemFile(inputFile);
                File micStem = getMicStemFile(inputFile);
                boolean hasDualStems = (sysStem != null && sysStem.exists() && sysStem.length() > 128)
                    || (micStem != null && micStem.exists() && micStem.length() > 128);
                boolean wantAnyAudio = !(spec.sysMuted && spec.micMuted);

                extractor = new MediaExtractor();
                extractor.setDataSource(inputFile.getAbsolutePath());

                int videoSrcTrack = -1;
                int audioSrcTrack = -1;
                MediaFormat videoFormat = null;
                MediaFormat embeddedAudioFormat = null;
                int maxBufferSize = 256 * 1024;

                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat f = extractor.getTrackFormat(i);
                    String mime = f.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (mime.startsWith("video/") && videoSrcTrack < 0) {
                        videoSrcTrack = i;
                        videoFormat = f;
                    } else if (mime.startsWith("audio/") && audioSrcTrack < 0) {
                        audioSrcTrack = i;
                        embeddedAudioFormat = f;
                    }
                    if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        int sz = f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE);
                        if (sz > maxBufferSize) maxBufferSize = sz;
                    }
                }

                if (videoSrcTrack < 0 || videoFormat == null) {
                    callback.onError("No video track found");
                    return;
                }

                muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                int finalRot = (meta.rotation + spec.extraRotationDeg) % 360;
                if (finalRot != 0) {
                    try { muxer.setOrientationHint(finalRot); } catch (Throwable ignored) {}
                }

                int dstVideoTrack = muxer.addTrack(videoFormat);
                int dstAudioTrack = -1;
                MediaCodec aacEncoder = null;

                if (wantAnyAudio && hasDualStems) {
                    MediaFormat aacFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48000, 2);
                    aacFmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                    aacFmt.setInteger(MediaFormat.KEY_BIT_RATE, 192_000);
                    aacFmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
                    aacEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                    aacEncoder.configure(aacFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                    aacEncoder.start();

                    MediaFormat outAudioFmt = probeEncoderOutputFormat(aacEncoder);
                    if (outAudioFmt != null) {
                        dstAudioTrack = muxer.addTrack(outAudioFmt);
                    }
                } else if (wantAnyAudio && audioSrcTrack >= 0 && embeddedAudioFormat != null) {
                    dstAudioTrack = muxer.addTrack(embeddedAudioFormat);
                }

                muxer.start();

                ByteBuffer buffer = ByteBuffer.allocate(Math.min(maxBufferSize, 2 * 1024 * 1024));
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

                // 1. Copy spliced video track across keptSegmentsMs
                extractor.selectTrack(videoSrcTrack);
                long videoTimelineOffsetUs = 0L;
                long totalKeptMs = 0L;
                for (long[] seg : keptSegmentsMs) totalKeptMs += Math.max(1L, seg[1] - seg[0]);

                long processedMs = 0L;
                for (long[] seg : keptSegmentsMs) {
                    long segStartUs = seg[0] * 1000L;
                    long segEndUs = seg[1] * 1000L;
                    extractor.seekTo(segStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    long segFirstPtsUs = -1L;
                    long segLastPtsUs = segStartUs;

                    while (true) {
                        info.offset = 0;
                        info.size = extractor.readSampleData(buffer, 0);
                        if (info.size < 0) break;
                        long sampleUs = extractor.getSampleTime();
                        if (sampleUs > segEndUs) break;
                        if (sampleUs >= 0) {
                            if (segFirstPtsUs < 0L) segFirstPtsUs = sampleUs;
                            long outPtsUs = videoTimelineOffsetUs + Math.max(0L, sampleUs - segFirstPtsUs);
                            segLastPtsUs = sampleUs;
                            info.presentationTimeUs = outPtsUs;
                            int sf = extractor.getSampleFlags();
                            info.flags = ((sf & MediaExtractor.SAMPLE_FLAG_SYNC) != 0)
                                ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                            muxer.writeSampleData(dstVideoTrack, buffer, info);
                        }
                        extractor.advance();
                    }
                    if (segFirstPtsUs >= 0L) {
                        videoTimelineOffsetUs += Math.max(33_333L, (segLastPtsUs - segFirstPtsUs) + 16_666L);
                    }
                    processedMs += Math.max(1L, seg[1] - seg[0]);
                    callback.onProgress(0.55f * (processedMs / (float) Math.max(1L, totalKeptMs)));
                }
                extractor.unselectTrack(videoSrcTrack);

                // 2. Audio Layer Export: Dual WAV Stem Remix OR Embedded Audio Splice
                if (dstAudioTrack >= 0) {
                    if (hasDualStems && aacEncoder != null) {
                        encodeRemixedWavStems(
                            sysStem, micStem, spec, keptSegmentsMs, aacEncoder, muxer, dstAudioTrack, callback);
                    } else if (audioSrcTrack >= 0) {
                        extractor.selectTrack(audioSrcTrack);
                        long audioOffsetUs = 0L;
                        for (long[] seg : keptSegmentsMs) {
                            long segStartUs = seg[0] * 1000L;
                            long segEndUs = seg[1] * 1000L;
                            extractor.seekTo(segStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                            long segFirstUs = -1L;
                            long segLastUs = segStartUs;
                            while (true) {
                                info.offset = 0;
                                info.size = extractor.readSampleData(buffer, 0);
                                if (info.size < 0) break;
                                long sampleUs = extractor.getSampleTime();
                                if (sampleUs > segEndUs) break;
                                if (sampleUs >= segStartUs) {
                                    if (segFirstUs < 0L) segFirstUs = sampleUs;
                                    info.presentationTimeUs = audioOffsetUs + Math.max(0L, sampleUs - segFirstUs);
                                    segLastUs = sampleUs;
                                    info.flags = 0;
                                    muxer.writeSampleData(dstAudioTrack, buffer, info);
                                }
                                extractor.advance();
                            }
                            if (segFirstUs >= 0L) {
                                audioOffsetUs += Math.max(21_333L, (segLastUs - segFirstUs) + 21_333L);
                            }
                        }
                        extractor.unselectTrack(audioSrcTrack);
                    }
                }

                if (aacEncoder != null) {
                    try { aacEncoder.stop(); } catch (Throwable ignored) {}
                    try { aacEncoder.release(); } catch (Throwable ignored) {}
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
                callback.onError(t.getClass().getSimpleName() + ": " + (t.getMessage() != null ? t.getMessage() : "Export failed"));
            } finally {
                if (muxer != null) {
                    try { muxer.stop(); } catch (Throwable ignored) {}
                    try { muxer.release(); } catch (Throwable ignored) {}
                }
                if (extractor != null) {
                    try { extractor.release(); } catch (Throwable ignored) {}
                }
            }
        }, "PrismRec-MultiTrackExport").start();
    }

    private static MediaFormat probeEncoderOutputFormat(MediaCodec aacEncoder) {
        byte[] silence = new byte[4096];
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        for (int tries = 0; tries < 10; tries++) {
            int inIdx = aacEncoder.dequeueInputBuffer(20_000L);
            if (inIdx >= 0) {
                ByteBuffer inBuf = aacEncoder.getInputBuffer(inIdx);
                if (inBuf != null) {
                    inBuf.clear();
                    inBuf.put(silence);
                    aacEncoder.queueInputBuffer(inIdx, 0, silence.length, 0L, 0);
                }
            }
            int outIdx = aacEncoder.dequeueOutputBuffer(bi, 20_000L);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                return aacEncoder.getOutputFormat();
            } else if (outIdx >= 0) {
                aacEncoder.releaseOutputBuffer(outIdx, false);
            }
        }
        return null;
    }

    private static void encodeRemixedWavStems(
        File sysFile,
        File micFile,
        EditSpec spec,
        List<long[]> keptSegmentsMs,
        MediaCodec aacEncoder,
        MediaMuxer muxer,
        int dstAudioTrack,
        ExportCallback callback
    ) {
        final int sampleRate = 48000;
        final int channels = 2;
        final int bytesPerMs = (sampleRate * channels * 2) / 1000;
        RandomAccessFile sysRaf = null;
        RandomAccessFile micRaf = null;
        try {
            if (sysFile != null && sysFile.exists() && sysFile.length() > 44) {
                sysRaf = new RandomAccessFile(sysFile, "r");
            }
            if (micFile != null && micFile.exists() && micFile.length() > 44) {
                micRaf = new RandomAccessFile(micFile, "r");
            }

            byte[] sysChunk = new byte[4096];
            byte[] micChunk = new byte[4096];
            byte[] mixChunk = new byte[4096];
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            long totalOutSamples = 0L;

            for (int segIdx = 0; segIdx < keptSegmentsMs.size(); segIdx++) {
                long[] seg = keptSegmentsMs.get(segIdx);
                long segStartMs = seg[0];
                long segEndMs = seg[1];
                long curMs = segStartMs;
                long chunkMs = Math.max(1L, 4096L / bytesPerMs);

                while (curMs < segEndMs) {
                    long sliceMs = Math.min(chunkMs, segEndMs - curMs);
                    int byteCount = (int) Math.min(4096L, (sliceMs * bytesPerMs) & ~3L);
                    if (byteCount <= 0) break;

                    boolean readSys = sysRaf != null && !spec.sysMuted
                        && curMs >= spec.sysTrimStartMs
                        && (spec.sysTrimEndMs <= 0 || curMs <= spec.sysTrimEndMs);
                    boolean readMic = micRaf != null && !spec.micMuted
                        && curMs >= spec.micTrimStartMs
                        && (spec.micTrimEndMs <= 0 || curMs <= spec.micTrimEndMs);

                    int nSys = 0;
                    if (readSys) {
                        long off = 44L + (curMs * bytesPerMs);
                        if (off < sysRaf.length()) {
                            sysRaf.seek(off);
                            nSys = Math.max(0, sysRaf.read(sysChunk, 0, byteCount));
                        }
                    }
                    int nMic = 0;
                    if (readMic) {
                        long off = 44L + (curMs * bytesPerMs);
                        if (off < micRaf.length()) {
                            micRaf.seek(off);
                            nMic = Math.max(0, micRaf.read(micChunk, 0, byteCount));
                        }
                    }

                    for (int b = 0; b + 1 < byteCount; b += 2) {
                        float v = 0f;
                        if (b + 1 < nSys) {
                            short s = (short) ((sysChunk[b] & 0xFF) | (sysChunk[b + 1] << 8));
                            v += s * spec.sysGain;
                        }
                        if (b + 1 < nMic) {
                            short m = (short) ((micChunk[b] & 0xFF) | (micChunk[b + 1] << 8));
                            v += m * spec.micGain;
                        }
                        int clamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
                        mixChunk[b] = (byte) (clamped & 0xFF);
                        mixChunk[b + 1] = (byte) ((clamped >> 8) & 0xFF);
                    }

                    int inIdx = aacEncoder.dequeueInputBuffer(20_000L);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = aacEncoder.getInputBuffer(inIdx);
                        if (inBuf != null) {
                            inBuf.clear();
                            inBuf.put(mixChunk, 0, byteCount);
                            long ptsUs = (totalOutSamples * 1_000_000L) / (sampleRate * (long) channels);
                            totalOutSamples += (byteCount / 2);
                            aacEncoder.queueInputBuffer(inIdx, 0, byteCount, ptsUs, 0);
                        }
                    }
                    drainAacToMuxer(aacEncoder, bi, muxer, dstAudioTrack, false);
                    curMs += sliceMs;
                }
                callback.onProgress(0.60f + 0.35f * ((segIdx + 1f) / keptSegmentsMs.size()));
            }

            int endIdx = aacEncoder.dequeueInputBuffer(20_000L);
            if (endIdx >= 0) {
                aacEncoder.queueInputBuffer(endIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
            drainAacToMuxer(aacEncoder, bi, muxer, dstAudioTrack, true);
        } catch (Throwable ignored) {
        } finally {
            if (sysRaf != null) try { sysRaf.close(); } catch (Throwable ignored) {}
            if (micRaf != null) try { micRaf.close(); } catch (Throwable ignored) {}
        }
    }

    private static void drainAacToMuxer(MediaCodec codec, MediaCodec.BufferInfo bi,
                                        MediaMuxer muxer, int trackIdx, boolean eos) {
        int loops = 0;
        while (loops++ < 60) {
            int outIdx = codec.dequeueOutputBuffer(bi, eos ? 10_000L : 0L);
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!eos) break;
            } else if (outIdx >= 0) {
                ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                if (outBuf != null && bi.size > 0 && (bi.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    outBuf.position(bi.offset);
                    outBuf.limit(bi.offset + bi.size);
                    muxer.writeSampleData(trackIdx, outBuf, bi);
                }
                codec.releaseOutputBuffer(outIdx, false);
                if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }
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
