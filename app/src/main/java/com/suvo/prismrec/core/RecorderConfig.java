package com.suvo.prismrec.core;

public final class RecorderConfig {

    public static final int RESOLUTION_720P = 720;
    public static final int RESOLUTION_1080P = 1080;
    public static final int RESOLUTION_NATIVE = 0;

    public static final int CODEC_H264 = 0;
    public static final int CODEC_HEVC = 1;

    public static final int CURSOR_MAC_ARROW = 0;
    public static final int CURSOR_STUDIO_POINTER = 1;
    public static final int CURSOR_FOCUS_RING = 2;
    public static final int CURSOR_MINIMAL_DOT = 3;

    public static final int TOOL_PEN = 0;
    public static final int TOOL_HIGHLIGHTER = 1;
    public static final int TOOL_ARROW = 2;
    public static final int TOOL_RECTANGLE = 3;
    public static final int TOOL_LASER = 4;

    public static final int TOUCH_MODE_AUTO = 0;
    public static final int TOUCH_MODE_SHIZUKU = 1;
    public static final int TOUCH_MODE_ACCESSIBILITY = 2;

    public static final int PILL_MODE_STANDARD = 0;
    public static final int PILL_MODE_GHOST_ERASE = 1;
    public static final int PILL_MODE_STEALTH = 2;

    public static final int PILL_ICON_DOT = 0;
    public static final int PILL_ICON_APP_LOGO = 1;
    public static final int PILL_ICON_RING = 2;
    public static final int PILL_ICON_CUSTOM = 3;

    public int resolutionPreset = RESOLUTION_1080P;
    public int fps = 60;
    public int bitrateMbps = 18;
    public int codec = CODEC_H264;
    public int countdownSec = 3;

    public boolean recordInternalAudio = true;
    public boolean recordMicAudio = true;
    public float internalAudioGain = 1.0f;
    public float micAudioGain = 1.0f;

    public boolean cursorEnabled = true;
    public int cursorStyle = CURSOR_MAC_ARROW;
    public float cursorSizePx = 30.0f;
    public float cursorSpringSpeed = 16.0f;
    public boolean cursorClickRipple = true;
    public boolean cursorSwipeTrail = true;
    public boolean cursorShadow = true;
    public int cursorAccentArgb = 0xFFFF521B;
    public int touchCaptureMode = TOUCH_MODE_AUTO;
    public boolean autoHideCursorTyping = true;
    public boolean autoHideCursorMultiTouch = true;
    public boolean autoHideCursorHardwareMouse = true;

    public boolean autoZoomEnabled = true;
    public float autoZoomScale = 1.65f;
    public float autoZoomSpeed = 6.5f;
    public float autoZoomIdleResetSec = 1.8f;
    public boolean autoZoomFollowCursor = true;

    public boolean liveDrawEnabled = true;
    public int defaultDrawTool = TOOL_PEN;
    public float drawStrokeWidthPx = 8.0f;
    public int drawColorArgb = 0xFFFF521B;
    public float laserFadeSec = 2.0f;

    public boolean autoBlurPasswords = true;
    public boolean showFloatingControls = true;
    public int pillVisibilityMode = PILL_MODE_STANDARD;
    public int pillIconStyle = PILL_ICON_DOT;
    public String customPillIconPath = "";
    public int pillSizeDp = 46;
    public float floatingPillOpacity = 0.50f;
    public boolean pillShowDraw = true;
    public boolean pillShowMicMute = true;
    public boolean pillShowSysMute = true;
    public boolean pillShowZoom = true;
    public boolean pillShowBookmark = false;
    public boolean pillShowPause = true;

    public boolean saveTelemetrySidecar = true;

    public boolean studioCanvasEnabled = false;
    public float studioCanvasPadding = 0.055f;
    public float studioCornerRadius = 0.032f;
    public int studioCanvasTheme = 0;

    // Post-recording GPU Motion Blur
    public boolean postMotionBlurEnabled = false;
    public float postMotionBlurStrength = 0.50f;

    public RecorderConfig copy() {
        RecorderConfig c = new RecorderConfig();
        c.resolutionPreset = this.resolutionPreset;
        c.fps = this.fps;
        c.bitrateMbps = this.bitrateMbps;
        c.codec = this.codec;
        c.countdownSec = this.countdownSec;
        c.recordInternalAudio = this.recordInternalAudio;
        c.recordMicAudio = this.recordMicAudio;
        c.internalAudioGain = this.internalAudioGain;
        c.micAudioGain = this.micAudioGain;
        c.cursorEnabled = this.cursorEnabled;
        c.cursorStyle = this.cursorStyle;
        c.cursorSizePx = this.cursorSizePx;
        c.cursorSpringSpeed = this.cursorSpringSpeed;
        c.cursorClickRipple = this.cursorClickRipple;
        c.cursorSwipeTrail = this.cursorSwipeTrail;
        c.cursorShadow = this.cursorShadow;
        c.cursorAccentArgb = this.cursorAccentArgb;
        c.touchCaptureMode = this.touchCaptureMode;
        c.autoHideCursorTyping = this.autoHideCursorTyping;
        c.autoHideCursorMultiTouch = this.autoHideCursorMultiTouch;
        c.autoHideCursorHardwareMouse = this.autoHideCursorHardwareMouse;
        c.autoZoomEnabled = this.autoZoomEnabled;
        c.autoZoomScale = this.autoZoomScale;
        c.autoZoomSpeed = this.autoZoomSpeed;
        c.autoZoomIdleResetSec = this.autoZoomIdleResetSec;
        c.autoZoomFollowCursor = this.autoZoomFollowCursor;
        c.liveDrawEnabled = this.liveDrawEnabled;
        c.defaultDrawTool = this.defaultDrawTool;
        c.drawStrokeWidthPx = this.drawStrokeWidthPx;
        c.drawColorArgb = this.drawColorArgb;
        c.laserFadeSec = this.laserFadeSec;
        c.autoBlurPasswords = this.autoBlurPasswords;
        c.showFloatingControls = this.showFloatingControls;
        c.pillVisibilityMode = this.pillVisibilityMode;
        c.pillIconStyle = this.pillIconStyle;
        c.customPillIconPath = this.customPillIconPath;
        c.pillSizeDp = this.pillSizeDp;
        c.floatingPillOpacity = this.floatingPillOpacity;
        c.pillShowDraw = this.pillShowDraw;
        c.pillShowMicMute = this.pillShowMicMute;
        c.pillShowSysMute = this.pillShowSysMute;
        c.pillShowZoom = this.pillShowZoom;
        c.pillShowBookmark = this.pillShowBookmark;
        c.pillShowPause = this.pillShowPause;
        c.saveTelemetrySidecar = this.saveTelemetrySidecar;
        c.studioCanvasEnabled = this.studioCanvasEnabled;
        c.studioCanvasPadding = this.studioCanvasPadding;
        c.studioCornerRadius = this.studioCornerRadius;
        c.studioCanvasTheme = this.studioCanvasTheme;
        c.postMotionBlurEnabled = this.postMotionBlurEnabled;
        c.postMotionBlurStrength = this.postMotionBlurStrength;
        return c;
    }

    public static RecorderConfig tutorialPreset() {
        RecorderConfig c = new RecorderConfig();
        c.resolutionPreset = RESOLUTION_1080P;
        c.fps = 60;
        c.bitrateMbps = 18;
        c.cursorEnabled = true;
        c.cursorStyle = CURSOR_MAC_ARROW;
        c.cursorClickRipple = true;
        c.cursorSwipeTrail = true;
        c.autoZoomEnabled = true;
        c.autoZoomScale = 1.65f;
        c.autoZoomIdleResetSec = 1.8f;
        c.liveDrawEnabled = true;
        c.studioCanvasEnabled = false;
        return c;
    }

    public static RecorderConfig reelsPreset() {
        RecorderConfig c = new RecorderConfig();
        c.resolutionPreset = RESOLUTION_1080P;
        c.fps = 60;
        c.bitrateMbps = 22;
        c.cursorEnabled = true;
        c.cursorStyle = CURSOR_STUDIO_POINTER;
        c.cursorClickRipple = true;
        c.cursorSwipeTrail = true;
        c.autoZoomEnabled = true;
        c.autoZoomScale = 1.85f;
        c.autoZoomSpeed = 8.0f;
        c.autoZoomIdleResetSec = 1.6f;
        c.studioCanvasEnabled = true;
        c.studioCanvasPadding = 0.045f;
        c.studioCanvasTheme = 2;
        return c;
    }

    public static RecorderConfig raw1080pPreset() {
        RecorderConfig c = new RecorderConfig();
        c.resolutionPreset = RESOLUTION_1080P;
        c.fps = 60;
        c.bitrateMbps = 20;
        c.cursorEnabled = false;
        c.autoZoomEnabled = false;
        c.studioCanvasEnabled = false;
        c.liveDrawEnabled = true;
        return c;
    }
}
