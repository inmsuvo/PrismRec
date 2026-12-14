package com.suvo.prismrec.core;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class FloatingOverlayController {

    public interface Actions {
        void onTogglePause();
        void onToggleZoom();
        void onBookmark();
        void onStop();
        void onPillVisibilityChanged(boolean visible);
        NativeEngine getEngine();
        RecorderConfig getConfig();
    }

    private static final int ICON_RECORD_DOT = 0;
    private static final int ICON_DRAW = 1;
    private static final int ICON_BLUR = 2;
    private static final int ICON_ZOOM = 3;
    private static final int ICON_BOOKMARK = 4;
    private static final int ICON_PAUSE = 5;
    private static final int ICON_PLAY = 6;
    private static final int ICON_HIDE = 7;
    private static final int ICON_STOP = 8;
    private static final int ICON_COLLAPSE = 9;
    private static final int ICON_TOOL_PEN = 10;
    private static final int ICON_TOOL_HIGHLIGHT = 11;
    private static final int ICON_TOOL_ARROW = 12;
    private static final int ICON_TOOL_BOX = 13;
    private static final int ICON_TOOL_LASER = 14;
    private static final int ICON_UNDO = 15;
    private static final int ICON_CLEAR = 16;
    private static final int ICON_DONE = 17;

    private final Context context;
    private final WindowManager windowManager;
    private final Actions actions;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FrameLayout pillContainer;
    private IconGlyphView bubbleView;
    private LinearLayout expandedBar;
    private WindowManager.LayoutParams pillParams;

    private IconGlyphView drawBtn;
    private IconGlyphView blurBtn;
    private IconGlyphView zoomBtn;
    private IconGlyphView pauseBtn;

    private boolean pillVisible = false;
    private boolean expanded = false;
    private boolean pausedState = false;
    private boolean zoomState = false;
    private float idleOpacity = 0.45f;

    private FrameLayout drawOverlayRoot;
    private LiveDrawCanvasView liveDrawCanvas;
    private boolean drawModeActive = false;
    private boolean blurBoxMode = false;
    private int activeTool = RecorderConfig.TOOL_PEN;
    private int activeColorArgb = 0xFFFF521B;

    private ValueAnimator pulseAnimator;
    private float pulseFactor = 1.0f;

    private final Runnable autoCollapseRunnable = () -> {
        if (expanded && !drawModeActive) {
            setExpanded(false);
        }
    };

    private final Runnable autoDimRunnable = () -> {
        if (!expanded && pillContainer != null) {
            pillContainer.animate().alpha(idleOpacity).setDuration(350).start();
        }
    };

    public FloatingOverlayController(Context context, Actions actions) {
        this.context = context.getApplicationContext();
        this.windowManager = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
        this.actions = actions;
    }

    public boolean isPillVisible() {
        return pillVisible;
    }

    public void show() {
        if (!Settings.canDrawOverlays(context)) return;
        RecorderConfig cfg = actions.getConfig();
        if (!cfg.showFloatingControls || cfg.hidePillDuringRecording) {
            actions.onPillVisibilityChanged(false);
            return;
        }
        showPillWindow();
    }

    public void showPillWindow() {
        if (!Settings.canDrawOverlays(context)) return;
        if (pillContainer != null) {
            pillVisible = true;
            pillContainer.setVisibility(View.VISIBLE);
            pillContainer.setAlpha(1f);
            scheduleAutoDim();
            actions.onPillVisibilityChanged(true);
            return;
        }

        RecorderConfig cfg = actions.getConfig();
        activeTool = cfg.defaultDrawTool;
        activeColorArgb = cfg.drawColorArgb;
        idleOpacity = Math.max(0.22f, Math.min(0.95f, cfg.floatingPillOpacity));

        pillContainer = new FrameLayout(context);
        pillContainer.setClipChildren(false);
        pillContainer.setClipToPadding(false);

        bubbleView = new IconGlyphView(context, ICON_RECORD_DOT, Color.parseColor("#FF521B"));
        GradientDrawable bubbleBg = new GradientDrawable();
        bubbleBg.setShape(GradientDrawable.OVAL);
        bubbleBg.setColor(Color.parseColor("#E6161614"));
        bubbleBg.setStroke(dp(1.5f), Color.parseColor("#40FFFFFF"));
        bubbleView.setBackground(bubbleBg);
        bubbleView.setElevation(dp(6));
        int bubbleSize = dp(46);
        FrameLayout.LayoutParams bubbleLp = new FrameLayout.LayoutParams(bubbleSize, bubbleSize);
        pillContainer.addView(bubbleView, bubbleLp);

        expandedBar = buildExpandedToolbar(cfg);
        expandedBar.setVisibility(View.GONE);
        expandedBar.setAlpha(0f);
        expandedBar.setScaleX(0.82f);
        expandedBar.setScaleY(0.82f);
        pillContainer.addView(expandedBar, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));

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
        DisplayMetrics dm = getRealMetrics();
        pillParams.x = dm.widthPixels - bubbleSize - dp(12);
        pillParams.y = Math.round(dm.heightPixels * 0.28f);

        attachBubbleDragAndTap(bubbleView);

        try {
            windowManager.addView(pillContainer, pillParams);
            pillVisible = true;
            startPulseAnimation();
            scheduleAutoDim();
            actions.onPillVisibilityChanged(true);
        } catch (Throwable ignored) {
            pillContainer = null;
            pillVisible = false;
            actions.onPillVisibilityChanged(false);
        }
    }

    public void hidePillForCleanRecording() {
        setExpanded(false);
        if (pillContainer != null) {
            pillContainer.animate()
                .alpha(0f)
                .scaleX(0.6f)
                .scaleY(0.6f)
                .setDuration(180)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (pillContainer != null) {
                            pillContainer.setVisibility(View.GONE);
                            pillContainer.setScaleX(1f);
                            pillContainer.setScaleY(1f);
                        }
                    }
                })
                .start();
        }
        pillVisible = false;
        actions.onPillVisibilityChanged(false);
    }

    public void togglePillVisibility() {
        if (pillVisible) {
            hidePillForCleanRecording();
        } else {
            showPillWindow();
        }
    }

    private LinearLayout buildExpandedToolbar(RecorderConfig cfg) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F0181816"));
        bg.setCornerRadius(dp(26));
        bg.setStroke(dp(1), Color.parseColor("#38FFFFFF"));
        bar.setBackground(bg);
        bar.setElevation(dp(8));

        if (cfg.liveDrawEnabled) {
            drawBtn = makeToolbarIcon(ICON_DRAW, Color.parseColor("#F4F2EC"), false);
            drawBtn.setOnClickListener(v -> {
                toggleDrawMode(false);
                setExpanded(false);
            });
            bar.addView(drawBtn);

            blurBtn = makeToolbarIcon(ICON_BLUR, Color.parseColor("#E5A00D"), false);
            blurBtn.setOnClickListener(v -> {
                toggleDrawMode(true);
                setExpanded(false);
            });
            bar.addView(blurBtn);
        }

        zoomBtn = makeToolbarIcon(ICON_ZOOM, Color.parseColor("#F4F2EC"), false);
        zoomBtn.setOnClickListener(v -> {
            zoomState = !zoomState;
            zoomBtn.setTintColor(zoomState ? Color.parseColor("#E5A00D") : Color.parseColor("#F4F2EC"));
            actions.onToggleZoom();
            scheduleAutoCollapse();
        });
        bar.addView(zoomBtn);

        IconGlyphView markBtn = makeToolbarIcon(ICON_BOOKMARK, Color.parseColor("#F4F2EC"), false);
        markBtn.setOnClickListener(v -> {
            actions.onBookmark();
            markBtn.setTintColor(Color.parseColor("#34C77B"));
            mainHandler.postDelayed(() -> markBtn.setTintColor(Color.parseColor("#F4F2EC")), 450);
            scheduleAutoCollapse();
        });
        bar.addView(markBtn);

        pauseBtn = makeToolbarIcon(ICON_PAUSE, Color.parseColor("#F4F2EC"), false);
        pauseBtn.setOnClickListener(v -> {
            actions.onTogglePause();
            scheduleAutoCollapse();
        });
        bar.addView(pauseBtn);

        IconGlyphView hideBtn = makeToolbarIcon(ICON_HIDE, Color.parseColor("#A3A096"), false);
        hideBtn.setOnClickListener(v -> hidePillForCleanRecording());
        bar.addView(hideBtn);

        IconGlyphView stopBtn = makeToolbarIcon(ICON_STOP, Color.WHITE, true);
        stopBtn.setOnClickListener(v -> actions.onStop());
        bar.addView(stopBtn);

        IconGlyphView collapseBtn = makeToolbarIcon(ICON_COLLAPSE, Color.parseColor("#A3A096"), false);
        collapseBtn.setOnClickListener(v -> setExpanded(false));
        bar.addView(collapseBtn);

        return bar;
    }

    private IconGlyphView makeToolbarIcon(int iconType, int color, boolean filledAccent) {
        IconGlyphView iv = new IconGlyphView(context, iconType, color);
        int size = dp(36);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMargins(dp(3), 0, dp(3), 0);
        iv.setLayoutParams(lp);
        if (filledAccent) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.parseColor("#FF521B"));
            iv.setBackground(circle);
        }
        return iv;
    }

    private void attachBubbleDragAndTap(View target) {
        final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        target.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downRawX, downRawY;
            private boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        cancelTimers();
                        if (pillContainer != null) {
                            pillContainer.animate().alpha(1f).setDuration(120).start();
                        }
                        v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start();
                        startX = pillParams.x;
                        startY = pillParams.y;
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downRawX;
                        float dy = e.getRawY() - downRawY;
                        if (Math.hypot(dx, dy) > touchSlop) {
                            dragged = true;
                        }
                        if (dragged && pillContainer != null) {
                            DisplayMetrics dm = getRealMetrics();
                            int maxX = Math.max(0, dm.widthPixels - v.getWidth());
                            int maxY = Math.max(0, dm.heightPixels - v.getHeight());
                            pillParams.x = Math.max(0, Math.min(maxX, startX + Math.round(dx)));
                            pillParams.y = Math.max(dp(24), Math.min(maxY - dp(24), startY + Math.round(dy)));
                            try {
                                windowManager.updateViewLayout(pillContainer, pillParams);
                            } catch (Throwable ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140)
                            .setInterpolator(new OvershootInterpolator(1.6f)).start();
                        if (!dragged) {
                            setExpanded(true);
                        } else {
                            snapBubbleToEdge();
                            scheduleAutoDim();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void snapBubbleToEdge() {
        if (pillContainer == null || pillParams == null) return;
        DisplayMetrics dm = getRealMetrics();
        int width = Math.max(dp(46), pillContainer.getWidth());
        int targetX = (pillParams.x + width / 2 < dm.widthPixels / 2)
            ? dp(10)
            : Math.max(dp(10), dm.widthPixels - width - dp(10));
        int fromX = pillParams.x;
        ValueAnimator anim = ValueAnimator.ofInt(fromX, targetX);
        anim.setDuration(260);
        anim.setInterpolator(new OvershootInterpolator(1.1f));
        anim.addUpdateListener(a -> {
            if (pillContainer == null || pillParams == null) return;
            pillParams.x = (Integer) a.getAnimatedValue();
            try {
                windowManager.updateViewLayout(pillContainer, pillParams);
            } catch (Throwable ignored) {
            }
        });
        anim.start();
    }

    private void setExpanded(boolean expand) {
        if (pillContainer == null || expanded == expand) return;
        expanded = expand;
        cancelTimers();

        if (expand) {
            pillContainer.animate().alpha(1f).setDuration(140).start();
            bubbleView.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(130)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (expanded && bubbleView != null) {
                            bubbleView.setVisibility(View.GONE);
                        }
                    }
                }).start();

            expandedBar.setVisibility(View.VISIBLE);
            expandedBar.setAlpha(0f);
            expandedBar.setScaleX(0.84f);
            expandedBar.setScaleY(0.84f);
            expandedBar.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(new OvershootInterpolator(1.25f))
                .setListener(null)
                .start();

            mainHandler.post(() -> {
                if (pillContainer == null || pillParams == null) return;
                DisplayMetrics dm = getRealMetrics();
                expandedBar.measure(
                    View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST)
                );
                int barW = expandedBar.getMeasuredWidth();
                int clampedX = Math.max(dp(8), Math.min(dm.widthPixels - barW - dp(8), pillParams.x));
                pillParams.x = clampedX;
                try {
                    windowManager.updateViewLayout(pillContainer, pillParams);
                } catch (Throwable ignored) {
                }
            });
            scheduleAutoCollapse();
        } else {
            expandedBar.animate()
                .alpha(0f)
                .scaleX(0.82f)
                .scaleY(0.82f)
                .setDuration(150)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!expanded && expandedBar != null) {
                            expandedBar.setVisibility(View.GONE);
                            bubbleView.setVisibility(View.VISIBLE);
                            bubbleView.setAlpha(0f);
                            bubbleView.setScaleX(0.7f);
                            bubbleView.setScaleY(0.7f);
                            bubbleView.animate()
                                .alpha(1f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(200)
                                .setInterpolator(new OvershootInterpolator(1.3f))
                                .setListener(null)
                                .start();
                            snapBubbleToEdge();
                            scheduleAutoDim();
                        }
                    }
                }).start();
        }
    }

    private void startPulseAnimation() {
        stopPulseAnimation();
        pulseAnimator = ValueAnimator.ofFloat(0.45f, 1.0f);
        pulseAnimator.setDuration(750);
        pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
        pulseAnimator.addUpdateListener(a -> {
            pulseFactor = (Float) a.getAnimatedValue();
            if (bubbleView != null && bubbleView.getVisibility() == View.VISIBLE) {
                bubbleView.setPulseAlpha(pausedState ? 1.0f : pulseFactor);
            }
        });
        pulseAnimator.start();
    }

    private void stopPulseAnimation() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
    }

    private void scheduleAutoCollapse() {
        mainHandler.removeCallbacks(autoCollapseRunnable);
        mainHandler.postDelayed(autoCollapseRunnable, 4500L);
    }

    private void scheduleAutoDim() {
        mainHandler.removeCallbacks(autoDimRunnable);
        mainHandler.postDelayed(autoDimRunnable, 2600L);
    }

    private void cancelTimers() {
        mainHandler.removeCallbacks(autoCollapseRunnable);
        mainHandler.removeCallbacks(autoDimRunnable);
    }

    public void updatePausedState(boolean isPaused) {
        pausedState = isPaused;
        mainHandler.post(() -> {
            if (pauseBtn != null) {
                pauseBtn.setIconType(isPaused ? ICON_PLAY : ICON_PAUSE);
                pauseBtn.setTintColor(isPaused ? Color.parseColor("#E5A00D") : Color.parseColor("#F4F2EC"));
            }
            if (bubbleView != null) {
                bubbleView.setTintColor(isPaused ? Color.parseColor("#E5A00D") : Color.parseColor("#FF521B"));
            }
        });
    }

    private void toggleDrawMode(boolean blurMode) {
        if (drawModeActive && blurBoxMode == blurMode) {
            closeDrawOverlay();
            return;
        }
        blurBoxMode = blurMode;
        if (!drawModeActive) {
            openDrawOverlay();
        } else if (liveDrawCanvas != null) {
            liveDrawCanvas.setBlurBoxMode(blurBoxMode);
        }
        updateDrawButtons();
    }

    private void updateDrawButtons() {
        if (drawBtn != null) {
            drawBtn.setTintColor((drawModeActive && !blurBoxMode)
                ? Color.parseColor("#34C77B") : Color.parseColor("#F4F2EC"));
        }
        if (blurBtn != null) {
            blurBtn.setTintColor((drawModeActive && blurBoxMode)
                ? Color.parseColor("#34C77B") : Color.parseColor("#E5A00D"));
        }
    }

    private void openDrawOverlay() {
        if (drawOverlayRoot != null) return;
        drawModeActive = true;

        RecorderConfig cfg = actions.getConfig();
        activeColorArgb = cfg.drawColorArgb;

        drawOverlayRoot = new FrameLayout(context);
        drawOverlayRoot.setBackgroundColor(Color.TRANSPARENT);

        liveDrawCanvas = new LiveDrawCanvasView(context);
        liveDrawCanvas.setBlurBoxMode(blurBoxMode);
        drawOverlayRoot.addView(liveDrawCanvas, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout paletteBar = buildDrawPaletteBar();
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        barLp.topMargin = dp(42);
        drawOverlayRoot.addView(paletteBar, barLp);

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
        try {
            windowManager.addView(drawOverlayRoot, lp);
        } catch (Throwable ignored) {
            drawOverlayRoot = null;
            liveDrawCanvas = null;
            drawModeActive = false;
        }
    }

    private LinearLayout buildDrawPaletteBar() {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#EE161614"));
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), Color.parseColor("#38FFFFFF"));
        bar.setBackground(bg);
        bar.setElevation(dp(8));

        int[] tools = {
            RecorderConfig.TOOL_PEN,
            RecorderConfig.TOOL_HIGHLIGHTER,
            RecorderConfig.TOOL_ARROW,
            RecorderConfig.TOOL_RECTANGLE,
            RecorderConfig.TOOL_LASER
        };
        int[] toolIcons = {
            ICON_TOOL_PEN,
            ICON_TOOL_HIGHLIGHT,
            ICON_TOOL_ARROW,
            ICON_TOOL_BOX,
            ICON_TOOL_LASER
        };

        List<IconGlyphView> toolViews = new ArrayList<>();
        for (int i = 0; i < tools.length; i++) {
            final int toolId = tools[i];
            IconGlyphView tv = makeToolbarIcon(
                toolIcons[i],
                (!blurBoxMode && activeTool == toolId) ? Color.parseColor("#FF521B") : Color.parseColor("#F4F2EC"),
                false
            );
            tv.setOnClickListener(v -> {
                blurBoxMode = false;
                activeTool = toolId;
                if (liveDrawCanvas != null) liveDrawCanvas.setBlurBoxMode(false);
                for (int j = 0; j < toolViews.size(); j++) {
                    toolViews.get(j).setTintColor(
                        tools[j] == activeTool ? Color.parseColor("#FF521B") : Color.parseColor("#F4F2EC"));
                }
                updateDrawButtons();
            });
            toolViews.add(tv);
            bar.addView(tv);
        }

        int[] paletteColors = {0xFFFF521B, 0xFFE5A00D, 0xFF34C77B, 0xFFFFFFFF};
        List<View> colorDots = new ArrayList<>();
        for (int c : paletteColors) {
            View dot = new View(context);
            int sz = dp(20);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(sz, sz);
            dlp.setMargins(dp(4), 0, dp(4), 0);
            dot.setLayoutParams(dlp);
            updateColorDotDrawable(dot, c, c == activeColorArgb);
            dot.setOnClickListener(v -> {
                activeColorArgb = c;
                for (int j = 0; j < colorDots.size(); j++) {
                    updateColorDotDrawable(colorDots.get(j), paletteColors[j], paletteColors[j] == activeColorArgb);
                }
            });
            colorDots.add(dot);
            bar.addView(dot);
        }

        IconGlyphView undoBtn = makeToolbarIcon(ICON_UNDO, Color.parseColor("#F4F2EC"), false);
        undoBtn.setOnClickListener(v -> {
            NativeEngine eng = actions.getEngine();
            if (eng != null) eng.undoStroke();
            if (liveDrawCanvas != null) liveDrawCanvas.undoLast();
        });
        bar.addView(undoBtn);

        IconGlyphView clearBtn = makeToolbarIcon(ICON_CLEAR, Color.parseColor("#E5A00D"), false);
        clearBtn.setOnClickListener(v -> {
            NativeEngine eng = actions.getEngine();
            if (eng != null) {
                eng.clearStrokes();
                eng.clearBlurRects(false);
            }
            if (liveDrawCanvas != null) liveDrawCanvas.clearAll();
        });
        bar.addView(clearBtn);

        IconGlyphView doneBtn = makeToolbarIcon(ICON_DONE, Color.parseColor("#34C77B"), false);
        doneBtn.setOnClickListener(v -> closeDrawOverlay());
        bar.addView(doneBtn);

        return bar;
    }

    private void updateColorDotDrawable(View dot, int color, boolean selected) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(color);
        gd.setStroke(dp(selected ? 2.5f : 1f), selected ? Color.WHITE : Color.parseColor("#55FFFFFF"));
        dot.setBackground(gd);
    }

    private void closeDrawOverlay() {
        drawModeActive = false;
        if (drawOverlayRoot != null) {
            try {
                windowManager.removeView(drawOverlayRoot);
            } catch (Throwable ignored) {
            }
            drawOverlayRoot = null;
            liveDrawCanvas = null;
        }
        updateDrawButtons();
    }

    public void hide() {
        cancelTimers();
        stopPulseAnimation();
        closeDrawOverlay();
        if (pillContainer != null) {
            try {
                windowManager.removeView(pillContainer);
            } catch (Throwable ignored) {
            }
            pillContainer = null;
        }
        pillVisible = false;
        expanded = false;
    }

    private DisplayMetrics getRealMetrics() {
        DisplayMetrics dm = new DisplayMetrics();
        if (windowManager != null && windowManager.getDefaultDisplay() != null) {
            windowManager.getDefaultDisplay().getRealMetrics(dm);
        } else {
            dm = context.getResources().getDisplayMetrics();
        }
        return dm;
    }

    private int dp(float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    private static final class LocalStroke {
        int tool;
        int colorArgb;
        float widthPx;
        long createdMs;
        long fadeMs;
        final List<float[]> pts = new ArrayList<>();
    }

    private final class LiveDrawCanvasView extends View {
        private final List<LocalStroke> strokes = new ArrayList<>();
        private final List<RectF> blurBoxes = new ArrayList<>();
        private LocalStroke activeStroke;
        private boolean isBlurMode;
        private float blurDownX, blurDownY, blurCurX, blurCurY;
        private boolean draggingBlur = false;

        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint blurFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint blurBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tempPath = new Path();

        LiveDrawCanvasView(Context ctx) {
            super(ctx);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);

            blurFillPaint.setStyle(Paint.Style.FILL);
            blurFillPaint.setColor(Color.parseColor("#88181816"));

            blurBorderPaint.setStyle(Paint.Style.STROKE);
            blurBorderPaint.setColor(Color.parseColor("#E5A00D"));
            blurBorderPaint.setStrokeWidth(dp(2));
            blurBorderPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(5)}, 0f));
        }

        void setBlurBoxMode(boolean enabled) {
            this.isBlurMode = enabled;
            invalidate();
        }

        void undoLast() {
            if (!strokes.isEmpty()) {
                strokes.remove(strokes.size() - 1);
            } else if (!blurBoxes.isEmpty()) {
                blurBoxes.remove(blurBoxes.size() - 1);
            }
            invalidate();
        }

        void clearAll() {
            strokes.clear();
            blurBoxes.clear();
            activeStroke = null;
            draggingBlur = false;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            NativeEngine eng = actions.getEngine();
            RecorderConfig cfg = actions.getConfig();
            DisplayMetrics dm = getRealMetrics();
            float rw = Math.max(1f, dm.widthPixels);
            float rh = Math.max(1f, dm.heightPixels);
            float rawX = e.getRawX();
            float rawY = e.getRawY();
            float nx = Math.max(0f, Math.min(1f, rawX / rw));
            float ny = Math.max(0f, Math.min(1f, rawY / rh));

            if (isBlurMode) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        blurDownX = rawX;
                        blurDownY = rawY;
                        blurCurX = rawX;
                        blurCurY = rawY;
                        draggingBlur = true;
                        invalidate();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        blurCurX = rawX;
                        blurCurY = rawY;
                        invalidate();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        draggingBlur = false;
                        float l = Math.min(blurDownX, rawX);
                        float t = Math.min(blurDownY, rawY);
                        float r = Math.max(blurDownX, rawX);
                        float b = Math.max(blurDownY, rawY);
                        if (r - l > dp(8) && b - t > dp(8)) {
                            blurBoxes.add(new RectF(l, t, r, b));
                            if (eng != null) {
                                eng.addBlurRect(l / rw, t / rh, r / rw, b / rh, false);
                            }
                        }
                        invalidate();
                        return true;
                }
                return true;
            }

            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    activeStroke = new LocalStroke();
                    activeStroke.tool = activeTool;
                    activeStroke.colorArgb = activeColorArgb;
                    activeStroke.widthPx = cfg.drawStrokeWidthPx;
                    activeStroke.createdMs = System.currentTimeMillis();
                    activeStroke.fadeMs = (activeTool == RecorderConfig.TOOL_LASER)
                        ? Math.max(600L, Math.round(cfg.laserFadeSec * 1000f)) : 0L;
                    activeStroke.pts.add(new float[]{rawX, rawY});
                    strokes.add(activeStroke);
                    if (eng != null) {
                        eng.beginStroke(activeTool, activeColorArgb, cfg.drawStrokeWidthPx, cfg.laserFadeSec, nx, ny);
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (activeStroke != null) {
                        if (activeStroke.tool == RecorderConfig.TOOL_ARROW || activeStroke.tool == RecorderConfig.TOOL_RECTANGLE) {
                            if (activeStroke.pts.size() >= 2) {
                                activeStroke.pts.set(1, new float[]{rawX, rawY});
                            } else {
                                activeStroke.pts.add(new float[]{rawX, rawY});
                            }
                        } else {
                            activeStroke.pts.add(new float[]{rawX, rawY});
                        }
                        if (eng != null) {
                            eng.appendStrokePoint(nx, ny);
                        }
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (eng != null) {
                        eng.endStroke();
                    }
                    activeStroke = null;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long now = System.currentTimeMillis();
            boolean hasActiveLaser = false;

            for (RectF box : blurBoxes) {
                canvas.drawRoundRect(box, dp(8), dp(8), blurFillPaint);
                canvas.drawRoundRect(box, dp(8), dp(8), blurBorderPaint);
            }
            if (draggingBlur) {
                RectF liveBox = new RectF(
                    Math.min(blurDownX, blurCurX), Math.min(blurDownY, blurCurY),
                    Math.max(blurDownX, blurCurX), Math.max(blurDownY, blurCurY)
                );
                canvas.drawRoundRect(liveBox, dp(8), dp(8), blurFillPaint);
                canvas.drawRoundRect(liveBox, dp(8), dp(8), blurBorderPaint);
            }

            Iterator<LocalStroke> it = strokes.iterator();
            while (it.hasNext()) {
                LocalStroke s = it.next();
                float alphaMul = 1.0f;
                if (s.fadeMs > 0L) {
                    long age = now - s.createdMs;
                    if (age >= s.fadeMs) {
                        it.remove();
                        continue;
                    }
                    alphaMul = 1.0f - (age / (float) s.fadeMs);
                    hasActiveLaser = true;
                }
                if (s.pts.isEmpty()) continue;

                int baseAlpha = (s.tool == RecorderConfig.TOOL_HIGHLIGHTER) ? 110 : 255;
                int finalAlpha = Math.max(0, Math.min(255, Math.round(baseAlpha * alphaMul)));
                strokePaint.setColor((s.colorArgb & 0x00FFFFFF) | (finalAlpha << 24));
                float w = (s.tool == RecorderConfig.TOOL_HIGHLIGHTER) ? s.widthPx * 2.4f : s.widthPx;
                strokePaint.setStrokeWidth(w);

                if (s.tool == RecorderConfig.TOOL_RECTANGLE && s.pts.size() >= 2) {
                    float[] p0 = s.pts.get(0);
                    float[] p1 = s.pts.get(1);
                    canvas.drawRect(
                        Math.min(p0[0], p1[0]), Math.min(p0[1], p1[1]),
                        Math.max(p0[0], p1[0]), Math.max(p0[1], p1[1]),
                        strokePaint
                    );
                } else if (s.tool == RecorderConfig.TOOL_ARROW && s.pts.size() >= 2) {
                    float[] p0 = s.pts.get(0);
                    float[] p1 = s.pts.get(1);
                    canvas.drawLine(p0[0], p0[1], p1[0], p1[1], strokePaint);
                    double angle = Math.atan2(p1[1] - p0[1], p1[0] - p0[0]);
                    float headLen = Math.max(dp(14), w * 2.5f);
                    float x1 = (float) (p1[0] - headLen * Math.cos(angle - Math.PI / 6));
                    float y1 = (float) (p1[1] - headLen * Math.sin(angle - Math.PI / 6));
                    float x2 = (float) (p1[0] - headLen * Math.cos(angle + Math.PI / 6));
                    float y2 = (float) (p1[1] - headLen * Math.sin(angle + Math.PI / 6));
                    canvas.drawLine(p1[0], p1[1], x1, y1, strokePaint);
                    canvas.drawLine(p1[0], p1[1], x2, y2, strokePaint);
                } else if (s.pts.size() == 1) {
                    float[] p0 = s.pts.get(0);
                    canvas.drawPoint(p0[0], p0[1], strokePaint);
                } else {
                    tempPath.reset();
                    float[] first = s.pts.get(0);
                    tempPath.moveTo(first[0], first[1]);
                    for (int i = 1; i < s.pts.size(); i++) {
                        float[] p = s.pts.get(i);
                        tempPath.lineTo(p[0], p[1]);
                    }
                    canvas.drawPath(tempPath, strokePaint);
                }
            }

            if (hasActiveLaser) {
                postInvalidateOnAnimation();
            }
        }
    }

    private final class IconGlyphView extends View {
        private int iconType;
        private int tintColor;
        private float pulseAlpha = 1f;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        IconGlyphView(Context ctx, int iconType, int tintColor) {
            super(ctx);
            this.iconType = iconType;
            this.tintColor = tintColor;
            setClickable(true);
        }

        void setIconType(int type) {
            this.iconType = type;
            invalidate();
        }

        void setTintColor(int color) {
            this.tintColor = color;
            invalidate();
        }

        void setPulseAlpha(float alpha) {
            this.pulseAlpha = alpha;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (iconType != ICON_RECORD_DOT) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    animate().scaleX(0.86f).scaleY(0.86f).setDuration(75).start();
                } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    animate().scaleX(1f).scaleY(1f).setDuration(140)
                        .setInterpolator(new OvershootInterpolator(1.5f)).start();
                }
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.28f;

            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor(tintColor);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            switch (iconType) {
                case ICON_RECORD_DOT:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setAlpha(Math.round(130 * pulseAlpha));
                    canvas.drawCircle(cx, cy, r * 1.15f, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setAlpha(Math.round(255 * (0.65f + 0.35f * pulseAlpha)));
                    canvas.drawCircle(cx, cy, r * 0.62f, paint);
                    break;

                case ICON_DRAW:
                case ICON_TOOL_PEN:
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset();
                    path.moveTo(cx - r * 0.8f, cy + r * 0.8f);
                    path.lineTo(cx - r * 0.55f, cy + r * 0.1f);
                    path.lineTo(cx + r * 0.55f, cy - r * 0.9f);
                    path.lineTo(cx + r * 0.95f, cy - r * 0.5f);
                    path.lineTo(cx - r * 0.15f, cy + r * 0.6f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;

                case ICON_BLUR:
                    paint.setStyle(Paint.Style.FILL);
                    float step = r * 0.68f;
                    for (int gx = -1; gx <= 1; gx++) {
                        for (int gy = -1; gy <= 1; gy++) {
                            canvas.drawCircle(cx + gx * step, cy + gy * step, dp(1.7f), paint);
                        }
                    }
                    break;

                case ICON_ZOOM:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawCircle(cx - r * 0.15f, cy - r * 0.15f, r * 0.65f, paint);
                    canvas.drawLine(cx + r * 0.35f, cy + r * 0.35f, cx + r * 0.9f, cy + r * 0.9f, paint);
                    canvas.drawLine(cx - r * 0.42f, cy - r * 0.15f, cx + r * 0.12f, cy - r * 0.15f, paint);
                    canvas.drawLine(cx - r * 0.15f, cy - r * 0.42f, cx - r * 0.15f, cy + r * 0.12f, paint);
                    break;

                case ICON_BOOKMARK:
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset();
                    path.moveTo(cx - r * 0.55f, cy - r * 0.85f);
                    path.lineTo(cx + r * 0.55f, cy - r * 0.85f);
                    path.lineTo(cx + r * 0.55f, cy + r * 0.85f);
                    path.lineTo(cx, cy + r * 0.4f);
                    path.lineTo(cx - r * 0.55f, cy + r * 0.85f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;

                case ICON_PAUSE:
                    paint.setStyle(Paint.Style.FILL);
                    float bw = r * 0.34f;
                    canvas.drawRoundRect(cx - r * 0.62f, cy - r * 0.75f, cx - r * 0.62f + bw, cy + r * 0.75f, dp(1.5f), dp(1.5f), paint);
                    canvas.drawRoundRect(cx + r * 0.28f, cy - r * 0.75f, cx + r * 0.28f + bw, cy + r * 0.75f, dp(1.5f), dp(1.5f), paint);
                    break;

                case ICON_PLAY:
                    paint.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(cx - r * 0.45f, cy - r * 0.75f);
                    path.lineTo(cx + r * 0.75f, cy);
                    path.lineTo(cx - r * 0.45f, cy + r * 0.75f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;

                case ICON_HIDE:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawOval(cx - r * 0.9f, cy - r * 0.5f, cx + r * 0.9f, cy + r * 0.5f, paint);
                    canvas.drawLine(cx - r * 0.75f, cy - r * 0.75f, cx + r * 0.75f, cy + r * 0.75f, paint);
                    break;

                case ICON_STOP:
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawRoundRect(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f, dp(2), dp(2), paint);
                    break;

                case ICON_COLLAPSE:
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset();
                    path.moveTo(cx - r * 0.5f, cy - r * 0.5f);
                    path.lineTo(cx + r * 0.5f, cy + r * 0.5f);
                    path.moveTo(cx + r * 0.5f, cy - r * 0.5f);
                    path.lineTo(cx - r * 0.5f, cy + r * 0.5f);
                    canvas.drawPath(path, paint);
                    break;

                case ICON_TOOL_HIGHLIGHT:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(4.2f));
                    paint.setAlpha(170);
                    canvas.drawLine(cx - r * 0.75f, cy + r * 0.55f, cx + r * 0.75f, cy - r * 0.55f, paint);
                    break;

                case ICON_TOOL_ARROW:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(cx - r * 0.75f, cy + r * 0.75f, cx + r * 0.7f, cy - r * 0.7f, paint);
                    canvas.drawLine(cx + r * 0.7f, cy - r * 0.7f, cx + r * 0.1f, cy - r * 0.7f, paint);
                    canvas.drawLine(cx + r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy - r * 0.1f, paint);
                    break;

                case ICON_TOOL_BOX:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawRoundRect(cx - r * 0.75f, cy - r * 0.65f, cx + r * 0.75f, cy + r * 0.65f, dp(2), dp(2), paint);
                    break;

                case ICON_TOOL_LASER:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawCircle(cx, cy, r * 0.75f, paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy, r * 0.28f, paint);
                    break;

                case ICON_UNDO:
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset();
                    path.moveTo(cx - r * 0.7f, cy - r * 0.15f);
                    path.lineTo(cx + r * 0.25f, cy - r * 0.15f);
                    path.quadTo(cx + r * 0.8f, cy - r * 0.15f, cx + r * 0.8f, cy + r * 0.4f);
                    path.quadTo(cx + r * 0.8f, cy + r * 0.75f, cx + r * 0.2f, cy + r * 0.75f);
                    canvas.drawPath(path, paint);
                    canvas.drawLine(cx - r * 0.7f, cy - r * 0.15f, cx - r * 0.3f, cy - r * 0.55f, paint);
                    canvas.drawLine(cx - r * 0.7f, cy - r * 0.15f, cx - r * 0.3f, cy + r * 0.25f, paint);
                    break;

                case ICON_CLEAR:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(cx - r * 0.75f, cy - r * 0.55f, cx + r * 0.75f, cy - r * 0.55f, paint);
                    canvas.drawRect(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.8f, paint);
                    break;

                case ICON_DONE:
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset();
                    path.moveTo(cx - r * 0.75f, cy);
                    path.lineTo(cx - r * 0.15f, cy + r * 0.6f);
                    path.lineTo(cx + r * 0.8f, cy - r * 0.55f);
                    canvas.drawPath(path, paint);
                    break;
            }
        }
    }
}
