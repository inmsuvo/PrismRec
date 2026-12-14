package com.suvo.prismrec.core;

import android.content.Context;
import android.content.SharedPreferences;

public final class ConfigStore {
    private static final String PREFS = "prismrec_config_v1";

    private final SharedPreferences prefs;

    public ConfigStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public RecorderConfig load() {
        RecorderConfig c = new RecorderConfig();
        c.resolutionPreset = prefs.getInt("resolutionPreset", c.resolutionPreset);
        c.fps = prefs.getInt("fps", c.fps);
        c.bitrateMbps = prefs.getInt("bitrateMbps", c.bitrateMbps);
        c.codec = prefs.getInt("codec", c.codec);
        c.countdownSec = prefs.getInt("countdownSec", c.countdownSec);

        c.recordInternalAudio = prefs.getBoolean("recordInternalAudio", c.recordInternalAudio);
        c.recordMicAudio = prefs.getBoolean("recordMicAudio", c.recordMicAudio);
        c.internalAudioGain = prefs.getFloat("internalAudioGain", c.internalAudioGain);
        c.micAudioGain = prefs.getFloat("micAudioGain", c.micAudioGain);

        c.cursorEnabled = prefs.getBoolean("cursorEnabled", c.cursorEnabled);
        c.cursorStyle = prefs.getInt("cursorStyle", c.cursorStyle);
        c.cursorSizePx = prefs.getFloat("cursorSizePx", c.cursorSizePx);
        c.cursorSpringSpeed = prefs.getFloat("cursorSpringSpeed", c.cursorSpringSpeed);
        c.cursorClickRipple = prefs.getBoolean("cursorClickRipple", c.cursorClickRipple);
        c.cursorSwipeTrail = prefs.getBoolean("cursorSwipeTrail", c.cursorSwipeTrail);
        c.cursorShadow = prefs.getBoolean("cursorShadow", c.cursorShadow);
        c.cursorAccentArgb = prefs.getInt("cursorAccentArgb", c.cursorAccentArgb);
        c.touchCaptureMode = prefs.getInt("touchCaptureMode", c.touchCaptureMode);

        c.autoZoomEnabled = prefs.getBoolean("autoZoomEnabled", c.autoZoomEnabled);
        c.autoZoomScale = prefs.getFloat("autoZoomScale", c.autoZoomScale);
        c.autoZoomSpeed = prefs.getFloat("autoZoomSpeed", c.autoZoomSpeed);
        c.autoZoomIdleResetSec = prefs.getFloat("autoZoomIdleResetSec", c.autoZoomIdleResetSec);
        c.autoZoomFollowCursor = prefs.getBoolean("autoZoomFollowCursor", c.autoZoomFollowCursor);

        c.liveDrawEnabled = prefs.getBoolean("liveDrawEnabled", c.liveDrawEnabled);
        c.defaultDrawTool = prefs.getInt("defaultDrawTool", c.defaultDrawTool);
        c.drawStrokeWidthPx = prefs.getFloat("drawStrokeWidthPx", c.drawStrokeWidthPx);
        c.drawColorArgb = prefs.getInt("drawColorArgb", c.drawColorArgb);
        c.laserFadeSec = prefs.getFloat("laserFadeSec", c.laserFadeSec);

        c.autoBlurPasswords = prefs.getBoolean("autoBlurPasswords", c.autoBlurPasswords);
        c.showFloatingControls = prefs.getBoolean("showFloatingControls", c.showFloatingControls);
        c.hidePillDuringRecording = prefs.getBoolean("hidePillDuringRecording", c.hidePillDuringRecording);
        c.floatingPillOpacity = prefs.getFloat("floatingPillOpacity", c.floatingPillOpacity);
        c.saveTelemetrySidecar = prefs.getBoolean("saveTelemetrySidecar", c.saveTelemetrySidecar);

        c.studioCanvasEnabled = prefs.getBoolean("studioCanvasEnabled", c.studioCanvasEnabled);
        c.studioCanvasPadding = prefs.getFloat("studioCanvasPadding", c.studioCanvasPadding);
        c.studioCornerRadius = prefs.getFloat("studioCornerRadius", c.studioCornerRadius);
        c.studioCanvasTheme = prefs.getInt("studioCanvasTheme", c.studioCanvasTheme);
        return c;
    }

    public void save(RecorderConfig c) {
        prefs.edit()
            .putInt("resolutionPreset", c.resolutionPreset)
            .putInt("fps", c.fps)
            .putInt("bitrateMbps", c.bitrateMbps)
            .putInt("codec", c.codec)
            .putInt("countdownSec", c.countdownSec)
            .putBoolean("recordInternalAudio", c.recordInternalAudio)
            .putBoolean("recordMicAudio", c.recordMicAudio)
            .putFloat("internalAudioGain", c.internalAudioGain)
            .putFloat("micAudioGain", c.micAudioGain)
            .putBoolean("cursorEnabled", c.cursorEnabled)
            .putInt("cursorStyle", c.cursorStyle)
            .putFloat("cursorSizePx", c.cursorSizePx)
            .putFloat("cursorSpringSpeed", c.cursorSpringSpeed)
            .putBoolean("cursorClickRipple", c.cursorClickRipple)
            .putBoolean("cursorSwipeTrail", c.cursorSwipeTrail)
            .putBoolean("cursorShadow", c.cursorShadow)
            .putInt("cursorAccentArgb", c.cursorAccentArgb)
            .putInt("touchCaptureMode", c.touchCaptureMode)
            .putBoolean("autoZoomEnabled", c.autoZoomEnabled)
            .putFloat("autoZoomScale", c.autoZoomScale)
            .putFloat("autoZoomSpeed", c.autoZoomSpeed)
            .putFloat("autoZoomIdleResetSec", c.autoZoomIdleResetSec)
            .putBoolean("autoZoomFollowCursor", c.autoZoomFollowCursor)
            .putBoolean("liveDrawEnabled", c.liveDrawEnabled)
            .putInt("defaultDrawTool", c.defaultDrawTool)
            .putFloat("drawStrokeWidthPx", c.drawStrokeWidthPx)
            .putInt("drawColorArgb", c.drawColorArgb)
            .putFloat("laserFadeSec", c.laserFadeSec)
            .putBoolean("autoBlurPasswords", c.autoBlurPasswords)
            .putBoolean("showFloatingControls", c.showFloatingControls)
            .putBoolean("hidePillDuringRecording", c.hidePillDuringRecording)
            .putFloat("floatingPillOpacity", c.floatingPillOpacity)
            .putBoolean("saveTelemetrySidecar", c.saveTelemetrySidecar)
            .putBoolean("studioCanvasEnabled", c.studioCanvasEnabled)
            .putFloat("studioCanvasPadding", c.studioCanvasPadding)
            .putFloat("studioCornerRadius", c.studioCornerRadius)
            .putInt("studioCanvasTheme", c.studioCanvasTheme)
            .apply();
    }
}
