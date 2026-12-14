package com.suvo.prismrec.core;

import android.content.Context;
import android.content.SharedPreferences;

public final class ConfigStore {
    private static final String PREFS = "prismrec_config_v5";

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
        c.autoHideCursorTyping = prefs.getBoolean("autoHideCursorTyping", c.autoHideCursorTyping);
        c.autoHideCursorMultiTouch = prefs.getBoolean("autoHideCursorMultiTouch", c.autoHideCursorMultiTouch);
        c.autoHideCursorHardwareMouse = prefs.getBoolean("autoHideCursorHardwareMouse", c.autoHideCursorHardwareMouse);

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
        c.pillVisibilityMode = prefs.getInt("pillVisibilityMode", c.pillVisibilityMode);
        c.pillIconStyle = prefs.getInt("pillIconStyle", c.pillIconStyle);
        c.customPillIconPath = prefs.getString("customPillIconPath", c.customPillIconPath);
        c.pillSizeDp = prefs.getInt("pillSizeDp", c.pillSizeDp);
        c.floatingPillOpacity = prefs.getFloat("floatingPillOpacity", c.floatingPillOpacity);
        c.pillShowDraw = prefs.getBoolean("pillShowDraw", c.pillShowDraw);
        c.pillShowMicMute = prefs.getBoolean("pillShowMicMute", c.pillShowMicMute);
        c.pillShowSysMute = prefs.getBoolean("pillShowSysMute", c.pillShowSysMute);
        c.pillShowZoom = prefs.getBoolean("pillShowZoom", c.pillShowZoom);
        c.pillShowBookmark = prefs.getBoolean("pillShowBookmark", c.pillShowBookmark);
        c.pillShowPause = prefs.getBoolean("pillShowPause", c.pillShowPause);
        c.saveTelemetrySidecar = prefs.getBoolean("saveTelemetrySidecar", c.saveTelemetrySidecar);

        c.studioCanvasEnabled = prefs.getBoolean("studioCanvasEnabled", c.studioCanvasEnabled);
        c.studioCanvasPadding = prefs.getFloat("studioCanvasPadding", c.studioCanvasPadding);
        c.studioCornerRadius = prefs.getFloat("studioCornerRadius", c.studioCornerRadius);
        c.studioCanvasTheme = prefs.getInt("studioCanvasTheme", c.studioCanvasTheme);
        c.postMotionBlurEnabled = prefs.getBoolean("postMotionBlurEnabled", c.postMotionBlurEnabled);
        c.postMotionBlurStrength = prefs.getFloat("postMotionBlurStrength", c.postMotionBlurStrength);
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
            .putBoolean("autoHideCursorTyping", c.autoHideCursorTyping)
            .putBoolean("autoHideCursorMultiTouch", c.autoHideCursorMultiTouch)
            .putBoolean("autoHideCursorHardwareMouse", c.autoHideCursorHardwareMouse)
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
            .putInt("pillVisibilityMode", c.pillVisibilityMode)
            .putInt("pillIconStyle", c.pillIconStyle)
            .putString("customPillIconPath", c.customPillIconPath != null ? c.customPillIconPath : "")
            .putInt("pillSizeDp", c.pillSizeDp)
            .putFloat("floatingPillOpacity", c.floatingPillOpacity)
            .putBoolean("pillShowDraw", c.pillShowDraw)
            .putBoolean("pillShowMicMute", c.pillShowMicMute)
            .putBoolean("pillShowSysMute", c.pillShowSysMute)
            .putBoolean("pillShowZoom", c.pillShowZoom)
            .putBoolean("pillShowBookmark", c.pillShowBookmark)
            .putBoolean("pillShowPause", c.pillShowPause)
            .putBoolean("saveTelemetrySidecar", c.saveTelemetrySidecar)
            .putBoolean("studioCanvasEnabled", c.studioCanvasEnabled)
            .putFloat("studioCanvasPadding", c.studioCanvasPadding)
            .putFloat("studioCornerRadius", c.studioCornerRadius)
            .putInt("studioCanvasTheme", c.studioCanvasTheme)
            .putBoolean("postMotionBlurEnabled", c.postMotionBlurEnabled)
            .putFloat("postMotionBlurStrength", c.postMotionBlurStrength)
            .apply();
    }
}
