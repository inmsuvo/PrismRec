package com.suvo.prismrec.core;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public final class PrismAccessibilityService extends AccessibilityService {

    public interface Listener {
        void onElementTap(float normX, float normY);
        void onPasswordFieldBounds(float left, float top, float right, float bottom);
        void onPasswordFieldCleared();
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

        AccessibilityNodeInfo src = event.getSource();
        if (src == null) return;

        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm != null && wm.getDefaultDisplay() != null) {
            wm.getDefaultDisplay().getRealMetrics(dm);
        }
        float w = Math.max(1.0f, dm.widthPixels);
        float h = Math.max(1.0f, dm.heightPixels);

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
        } else if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            cb.onPasswordFieldCleared();
        }

        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED
            || type == AccessibilityEvent.TYPE_VIEW_FOCUSED
            || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
            || type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            if (!bounds.isEmpty()) {
                float cx = bounds.exactCenterX() / w;
                float cy = bounds.exactCenterY() / h;
                cb.onElementTap(cx, cy);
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
