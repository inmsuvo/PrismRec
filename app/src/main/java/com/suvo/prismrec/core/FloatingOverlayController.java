package com.suvo.prismrec.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class FloatingOverlayController {

    public interface Actions {
        void onTogglePause();
        void onToggleZoom();
        void onBookmark();
        void onStop();
        NativeEngine getEngine();
        RecorderConfig getConfig();
    }

    private final Context context;
    private final WindowManager windowManager;
    private final Actions actions;

    private LinearLayout pillRoot;
    private WindowManager.LayoutParams pillParams;
    private TextView pauseBtn;
    private TextView drawBtn;
    private TextView blurBtn;

    private View drawCanvasOverlay;
    private boolean drawModeActive = false;
    private boolean blurBoxMode = false;
    private int activeTool = RecorderConfig.TOOL_PEN;
    private float blurStartX = 0f;
    private float blurStartY = 0f;

    public FloatingOverlayController(Context context, Actions actions) {
        this.context = context.getApplicationContext();
        this.windowManager = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
        this.actions = actions;
    }

    public void show() {
        if (!Settings.canDrawOverlays(context) || pillRoot != null) return;
        RecorderConfig cfg = actions.getConfig();
        if (!cfg.showFloatingControls) return;
        activeTool = cfg.defaultDrawTool;

        pillRoot = new LinearLayout(context);
        pillRoot.setOrientation(LinearLayout.HORIZONTAL);
        pillRoot.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(8);
        pillRoot.setPadding(pad, dp(6), pad, dp(6));
        pillRoot.setAlpha(Math.max(0.25f, Math.min(1.0f, cfg.floatingPillOpacity)));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E6141821"));
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        pillRoot.setBackground(bg);

        TextView dragHandle = makePillBtn("::", "#94A3B8");
        drawBtn = makePillBtn("DRAW", "#00D1FF");
        blurBtn = makePillBtn("BLUR", "#A78BFA");
        TextView zoomBtn = makePillBtn("ZOOM", "#38BDF8");
        TextView markBtn = makePillBtn("MARK", "#FBBF24");
        pauseBtn = makePillBtn("II", "#F8FAFC");
        TextView stopBtn = makePillBtn("STOP", "#FF3B5C");

        drawBtn.setOnClickListener(v -> toggleDrawMode(false));
        blurBtn.setOnClickListener(v -> toggleDrawMode(true));
        zoomBtn.setOnClickListener(v -> actions.onToggleZoom());
        markBtn.setOnClickListener(v -> actions.onBookmark());
        pauseBtn.setOnClickListener(v -> actions.onTogglePause());
        stopBtn.setOnClickListener(v -> actions.onStop());

        pillRoot.addView(dragHandle);
        if (cfg.liveDrawEnabled) {
            pillRoot.addView(drawBtn);
            pillRoot.addView(blurBtn);
        }
        pillRoot.addView(zoomBtn);
        pillRoot.addView(markBtn);
        pillRoot.addView(pauseBtn);
        pillRoot.addView(stopBtn);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        pillParams = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        pillParams.gravity = Gravity.TOP | Gravity.START;
        pillParams.x = dp(16);
        pillParams.y = dp(120);

        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    startX = pillParams.x;
                    startY = pillParams.y;
                    touchX = e.getRawX();
                    touchY = e.getRawY();
                    return true;
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    pillParams.x = startX + Math.round(e.getRawX() - touchX);
                    pillParams.y = startY + Math.round(e.getRawY() - touchY);
                    if (pillRoot != null) {
                        windowManager.updateViewLayout(pillRoot, pillParams);
                    }
                    return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(pillRoot, pillParams);
        } catch (Throwable ignored) {
            pillRoot = null;
        }
    }

    public void updatePausedState(boolean isPaused) {
        if (pauseBtn != null) {
            pauseBtn.post(() -> pauseBtn.setText(isPaused ? "PLAY" : "II"));
        }
    }

    private void toggleDrawMode(boolean blurMode) {
        if (drawModeActive && blurBoxMode == blurMode) {
            closeDrawOverlay();
            return;
        }
        blurBoxMode = blurMode;
        if (!drawModeActive) {
            openDrawOverlay();
        }
        updateDrawButtons();
    }

    private void updateDrawButtons() {
        if (drawBtn != null) {
            drawBtn.setTextColor(Color.parseColor((drawModeActive && !blurBoxMode) ? "#10B981" : "#00D1FF"));
        }
        if (blurBtn != null) {
            blurBtn.setTextColor(Color.parseColor((drawModeActive && blurBoxMode) ? "#10B981" : "#A78BFA"));
        }
    }

    private void openDrawOverlay() {
        if (drawCanvasOverlay != null) return;
        drawModeActive = true;

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout topBar = new LinearLayout(context);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER);
        topBar.setPadding(dp(10), dp(42), dp(10), dp(10));
        topBar.setBackgroundColor(Color.parseColor("#CC0D0F14"));

        TextView toolCycle = makePillBtn(toolLabel(activeTool), "#00D1FF");
        TextView undoBtn = makePillBtn("UNDO", "#F8FAFC");
        TextView clearBtn = makePillBtn("CLEAR", "#FBBF24");
        TextView doneBtn = makePillBtn("DONE", "#10B981");

        toolCycle.setOnClickListener(v -> {
            activeTool = (activeTool + 1) % 5;
            toolCycle.setText(toolLabel(activeTool));
        });
        undoBtn.setOnClickListener(v -> {
            NativeEngine eng = actions.getEngine();
            if (eng != null) eng.undoStroke();
        });
        clearBtn.setOnClickListener(v -> {
            NativeEngine eng = actions.getEngine();
            if (eng != null) {
                eng.clearStrokes();
                eng.clearBlurRects(false);
            }
        });
        doneBtn.setOnClickListener(v -> closeDrawOverlay());

        topBar.addView(toolCycle);
        topBar.addView(undoBtn);
        topBar.addView(clearBtn);
        topBar.addView(doneBtn);

        View touchPad = new View(context);
        touchPad.setBackgroundColor(Color.TRANSPARENT);
        touchPad.setOnTouchListener((v, e) -> {
            NativeEngine eng = actions.getEngine();
            RecorderConfig cfg = actions.getConfig();
            if (eng == null) return false;
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            float nx = Math.max(0f, Math.min(1f, e.getRawX() / Math.max(1f, dm.widthPixels)));
            float ny = Math.max(0f, Math.min(1f, e.getRawY() / Math.max(1f, dm.heightPixels)));

            if (blurBoxMode) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    blurStartX = nx;
                    blurStartY = ny;
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    eng.addBlurRect(blurStartX, blurStartY, nx, ny, false);
                }
                return true;
            }

            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                eng.beginStroke(activeTool, cfg.drawColorArgb, cfg.drawStrokeWidthPx, cfg.laserFadeSec, nx, ny);
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                eng.appendStrokePoint(nx, ny);
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                eng.endStroke();
            }
            return true;
        });

        container.addView(topBar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        container.addView(touchPad, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        drawCanvasOverlay = container;
        try {
            windowManager.addView(drawCanvasOverlay, lp);
        } catch (Throwable ignored) {
            drawCanvasOverlay = null;
            drawModeActive = false;
        }
    }

    private void closeDrawOverlay() {
        drawModeActive = false;
        if (drawCanvasOverlay != null) {
            try {
                windowManager.removeView(drawCanvasOverlay);
            } catch (Throwable ignored) {
            }
            drawCanvasOverlay = null;
        }
        updateDrawButtons();
    }

    public void hide() {
        closeDrawOverlay();
        if (pillRoot != null) {
            try {
                windowManager.removeView(pillRoot);
            } catch (Throwable ignored) {
            }
            pillRoot = null;
        }
    }

    private TextView makePillBtn(String label, String colorHex) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(11f);
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setPadding(dp(8), dp(6), dp(8), dp(6));
        return tv;
    }

    private static String toolLabel(int tool) {
        switch (tool) {
            case RecorderConfig.TOOL_HIGHLIGHTER: return "MARK";
            case RecorderConfig.TOOL_ARROW: return "ARROW";
            case RecorderConfig.TOOL_RECTANGLE: return "BOX";
            case RecorderConfig.TOOL_LASER: return "LASER";
            default: return "PEN";
        }
    }

    private int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }
}
