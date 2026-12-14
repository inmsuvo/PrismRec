package com.suvo.prismrec.core;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

public final class PrismAccessibilityService extends AccessibilityService {

    public interface Listener {
        void onElementTap(float normX, float normY);
        void onPasswordFieldBounds(float left, float top, float right, float bottom);
        void onPasswordFieldCleared();
        void onTypingContextChanged(boolean imeVisible, float imeTopNorm, boolean textAction);
        void onPointerHover(float normX, float normY);
        void onCursorShapeHint(int shape);
    }

    private static volatile Listener listener;
    private static volatile boolean running = false;

    public static void setListener(Listener l) {
        listener = l;
    }

    public static boolean isRunning() {
        return running;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        Listener cb = listener;
        if (cb == null || event == null) return;

        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm != null && wm.getDefaultDisplay() != null) {
            wm.getDefaultDisplay().getRealMetrics(dm);
        }
        float w = Math.max(1.0f, dm.widthPixels);
        float h = Math.max(1.0f, dm.heightPixels);

        boolean imeVisible = false;
        float imeTopNorm = 0.58f;
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                Rect wb = new Rect();
                for (AccessibilityWindowInfo win : windows) {
                    if (win != null && win.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        imeVisible = true;
                        win.getBoundsInScreen(wb);
                        if (!wb.isEmpty() && wb.top > 0) {
                            imeTopNorm = Math.max(0.25f, Math.min(0.92f, wb.top / h));
                        }
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        int type = event.getEventType();
        AccessibilityNodeInfo src = event.getSource();
        boolean textAction = (type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            || type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
            || (src != null && src.isEditable() && (type == AccessibilityEvent.TYPE_VIEW_FOCUSED
                || type == AccessibilityEvent.TYPE_VIEW_CLICKED
                || type == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)));
        cb.onTypingContextChanged(imeVisible, imeTopNorm, textAction);

        if (textAction) {
            cb.onCursorShapeHint(NativeEngine.CURSOR_SHAPE_IBEAM);
        } else if (src != null && (type == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER
            || type == AccessibilityEvent.TYPE_VIEW_CLICKED
            || type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED)) {
            if (src.isEditable()) {
                cb.onCursorShapeHint(NativeEngine.CURSOR_SHAPE_IBEAM);
            } else if (src.isClickable()) {
                cb.onCursorShapeHint(NativeEngine.CURSOR_SHAPE_HAND);
            } else {
                cb.onCursorShapeHint(NativeEngine.CURSOR_SHAPE_ARROW);
            }
        }

        if (src == null) return;

        Rect bounds = new Rect();
        src.getBoundsInScreen(bounds);

        if (src.isPassword()) {
            if (!bounds.isEmpty()) {
                cb.onPasswordFieldBounds(
                    bounds.left / w,
                    bounds.top / h,
                    bounds.right / w,
                    bounds.bottom / h
                );
            }
        } else if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            cb.onPasswordFieldCleared();
        }

        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED
            || type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            if (!bounds.isEmpty()) {
                float cx = bounds.exactCenterX() / w;
                float cy = bounds.exactCenterY() / h;
                cb.onElementTap(cx, cy);
            }
        } else if (type == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) {
            if (!bounds.isEmpty()) {
                float cx = bounds.exactCenterX() / w;
                float cy = bounds.exactCenterY() / h;
                cb.onPointerHover(cx, cy);
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        running = false;
        super.onDestroy();
    }
}
