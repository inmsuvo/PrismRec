package com.suvo.prismrec.core;

import android.view.Surface;

public final class NativeEngine {
    static {
        System.loadLibrary("prismrec_engine");
    }

    private long handle;

    public NativeEngine() {
        this.handle = nativeCreate();
    }

    public int initSurface(Surface encoderSurface, int width, int height) {
        if (handle == 0) return -1;
        return nativeInitSurface(handle, encoderSurface, width, height);
    }

    public void applyConfig(RecorderConfig cfg) {
        if (handle == 0 || cfg == null) return;
        nativeUpdateCursorSettings(
            handle,
            cfg.cursorEnabled,
            cfg.cursorStyle,
            cfg.cursorSizePx,
            cfg.cursorSpringSpeed,
            cfg.cursorClickRipple,
            cfg.cursorSwipeTrail,
            cfg.cursorShadow,
            cfg.cursorAccentArgb
        );
        nativeUpdateZoomSettings(
            handle,
            cfg.autoZoomEnabled,
            cfg.autoZoomScale,
            cfg.autoZoomSpeed,
            cfg.autoZoomIdleResetSec,
            cfg.autoZoomFollowCursor
        );
        nativeUpdateCanvasSettings(
            handle,
            cfg.studioCanvasEnabled,
            cfg.studioCanvasPadding,
            cfg.studioCornerRadius,
            cfg.studioCanvasTheme
        );
    }

    public void setPillEraseMask(boolean enabled, float cx, float cy, float rx, float ry, float alpha) {
        if (handle != 0) nativeSetPillEraseMask(handle, enabled, cx, cy, rx, ry, alpha);
    }

    public void setCursorSuppressed(boolean suppressed) {
        if (handle != 0) nativeSetCursorSuppressed(handle, suppressed);
    }

    public void setHardwareMouseActive(boolean active) {
        if (handle != 0) nativeSetHardwareMouseActive(handle, active);
    }

    public void onPointerHover(float nx, float ny) {
        if (handle != 0) nativeOnPointerHover(handle, nx, ny);
    }

    public static final int CURSOR_SHAPE_ARROW = 0;
    public static final int CURSOR_SHAPE_IBEAM = 1;
    public static final int CURSOR_SHAPE_HAND = 2;

    public void setCursorBitmap(int shapeSlot, byte[] rgba, int width, int height) {
        if (handle != 0 && rgba != null && width > 0 && height > 0) {
            nativeSetCursorBitmap(handle, shapeSlot, rgba, width, height);
        }
    }

    public void setCursorShape(int shape) {
        if (handle != 0) nativeSetCursorShape(handle, shape);
    }

    public void onTouchDown(float nx, float ny) {
        if (handle != 0) nativeOnTouchDown(handle, nx, ny);
    }

    public void onTouchMove(float nx, float ny) {
        if (handle != 0) nativeOnTouchMove(handle, nx, ny);
    }

    public void onTouchUp(float nx, float ny) {
        if (handle != 0) nativeOnTouchUp(handle, nx, ny);
    }

    public void onElementFocus(float nx, float ny) {
        if (handle != 0) nativeOnElementFocus(handle, nx, ny);
    }

    public void toggleManualZoom() {
        if (handle != 0) nativeToggleManualZoom(handle);
    }

    public void beginStroke(int tool, int colorArgb, float widthPx, float laserFadeSec, float nx, float ny) {
        if (handle != 0) nativeBeginStroke(handle, tool, colorArgb, widthPx, laserFadeSec, nx, ny);
    }

    public void appendStrokePoint(float nx, float ny) {
        if (handle != 0) nativeAppendStrokePoint(handle, nx, ny);
    }

    public void endStroke() {
        if (handle != 0) nativeEndStroke(handle);
    }

    public void undoStroke() {
        if (handle != 0) nativeUndoStroke(handle);
    }

    public void clearStrokes() {
        if (handle != 0) nativeClearStrokes(handle);
    }

    public void addBlurRect(float left, float top, float right, float bottom, boolean autoPassword) {
        if (handle != 0) nativeAddBlurRect(handle, left, top, right, bottom, autoPassword);
    }

    public void clearBlurRects(boolean onlyAutoPassword) {
        if (handle != 0) nativeClearBlurRects(handle, onlyAutoPassword);
    }

    public void renderFrame(float[] texMatrix, long presentationTimeNs, float dtSec) {
        if (handle != 0) nativeRenderFrame(handle, texMatrix, presentationTimeNs, dtSec);
    }

    public float getCurrentZoom() {
        return handle != 0 ? nativeGetCurrentZoom(handle) : 1.0f;
    }

    public void destroy() {
        if (handle != 0) {
            nativeDestroy(handle);
            handle = 0;
        }
    }

    private static native long nativeCreate();
    private static native int nativeInitSurface(long handle, Surface surface, int width, int height);
    private static native void nativeDestroy(long handle);
    private static native void nativeUpdateCursorSettings(
        long handle, boolean enabled, int style, float sizePx, float springSpeed,
        boolean clickRipple, boolean swipeTrail, boolean shadowEnabled, int accentArgb);
    private static native void nativeUpdateZoomSettings(
        long handle, boolean enabled, float targetScale, float smoothSpeed,
        float idleResetSec, boolean followCursor);
    private static native void nativeUpdateCanvasSettings(
        long handle, boolean enabled, float padding, float cornerRadius, int themeIndex);
    private static native void nativeSetPillEraseMask(
        long handle, boolean enabled, float cx, float cy, float rx, float ry, float alpha);
    private static native void nativeSetCursorSuppressed(long handle, boolean suppressed);
    private static native void nativeSetHardwareMouseActive(long handle, boolean active);
    private static native void nativeOnPointerHover(long handle, float nx, float ny);
    private static native void nativeSetCursorBitmap(long handle, int shapeSlot, byte[] rgba, int width, int height);
    private static native void nativeSetCursorShape(long handle, int shape);
    private static native void nativeOnTouchDown(long handle, float nx, float ny);
    private static native void nativeOnTouchMove(long handle, float nx, float ny);
    private static native void nativeOnTouchUp(long handle, float nx, float ny);
    private static native void nativeOnElementFocus(long handle, float nx, float ny);
    private static native void nativeToggleManualZoom(long handle);
    private static native void nativeBeginStroke(
        long handle, int tool, int colorArgb, float widthPx, float laserFadeSec, float nx, float ny);
    private static native void nativeAppendStrokePoint(long handle, float nx, float ny);
    private static native void nativeEndStroke(long handle);
    private static native void nativeUndoStroke(long handle);
    private static native void nativeClearStrokes(long handle);
    private static native void nativeAddBlurRect(
        long handle, float left, float top, float right, float bottom, boolean autoPassword);
    private static native void nativeClearBlurRects(long handle, boolean onlyAutoPassword);
    private static native void nativeRenderFrame(
        long handle, float[] texMatrix, long presentationTimeNs, float dtSec);
    private static native float nativeGetCurrentZoom(long handle);
}
