package com.suvo.prismrec.core;

import android.animation.Animator;
import android.annotation.SuppressLint;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.SurfaceControl;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.suvo.prismrec.R;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class FloatingOverlayController {

    public interface Actions {
        void onTogglePause();
        void onToggleZoom();
        boolean onToggleMicMute();
        boolean onToggleSysMute();
        void onBookmark();
        void onStop();
        void onPillVisibilityChanged(boolean visible);
        NativeEngine getEngine();
        RecorderConfig getConfig();
    }

    private final Context context;
    private final WindowManager windowManager;
    private final Actions actions;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FrameLayout pillContainer;
    private FrameLayout bubbleRoot;
    private ImageView bubbleIconView;
    private View pulseRingView;
    private LinearLayout expandedBar;
    private WindowManager.LayoutParams pillParams;

    private ImageView drawBtn;
    private ImageView micBtn;
    private ImageView sysBtn;
    private ImageView zoomBtn;
    private ImageView pauseBtn;

    private boolean pillVisible = false;
    private boolean expanded = false;
    private boolean anchoredRight = true;
    private boolean pausedState = false;
    private boolean zoomState = false;
    private boolean micMutedState = false;
    private boolean sysMutedState = false;
    private float idleOpacity = 0.50f;
    private int bubbleSizePx;

    private FrameLayout drawOverlayRoot;
    private LiveDrawCanvasView liveDrawCanvas;
    private boolean drawModeActive = false;
    private boolean surfaceSkipScreenshotApplied = false;
    private boolean blurBoxMode = false;
    private int activeTool = RecorderConfig.TOOL_PEN;
    private int activeColorArgb = 0xFFFF521B;
    private float activeStrokeWidth = 8.0f;

    private ValueAnimator pulseAnimator;

    private final Runnable autoCollapseRunnable = () -> {
        if (expanded && !drawModeActive) {
            setExpanded(false);
        }
    };

    private final Runnable autoDimRunnable = this::performAutoDim;

    private void performAutoDim() {
        if (!expanded && pillContainer != null) {
            RecorderConfig cfg = actions.getConfig();
            float targetAlpha = (cfg.pillVisibilityMode == RecorderConfig.PILL_MODE_GHOST_ERASE)
                ? 1.0f : idleOpacity;
            pillContainer.animate().alpha(targetAlpha).setDuration(300).start();
        }
    }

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
        if (!cfg.showFloatingControls || cfg.pillVisibilityMode == RecorderConfig.PILL_MODE_STEALTH) {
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
            updateGhostShaderMask();
            scheduleAutoDim();
            actions.onPillVisibilityChanged(true);
            return;
        }

        RecorderConfig cfg = actions.getConfig();
        activeTool = cfg.defaultDrawTool;
        activeColorArgb = cfg.drawColorArgb;
        activeStrokeWidth = cfg.drawStrokeWidthPx;
        idleOpacity = Math.max(0.25f, Math.min(0.95f, cfg.floatingPillOpacity));
        bubbleSizePx = dp(Math.max(40, Math.min(60, cfg.pillSizeDp)));

        pillContainer = new FrameLayout(context);
        pillContainer.setClipChildren(false);
        pillContainer.setClipToPadding(false);

        bubbleRoot = buildCollapsedBubble(cfg);
        pillContainer.addView(bubbleRoot, new FrameLayout.LayoutParams(bubbleSizePx, bubbleSizePx));

        expandedBar = buildExpandedToolbar(cfg);
        expandedBar.setVisibility(View.GONE);
        expandedBar.setAlpha(0f);
        expandedBar.setScaleX(0.84f);
        expandedBar.setScaleY(0.84f);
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
        anchoredRight = true;
        pillParams.x = dm.widthPixels - bubbleSizePx - dp(10);
        pillParams.y = Math.round(dm.heightPixels * 0.28f);

        attachBubbleDragAndTap(bubbleRoot);

        try {
            windowManager.addView(pillContainer, pillParams);
            pillVisible = true;
            startPulseAnimation();
            boolean hideInVideo = (cfg.pillVisibilityMode == RecorderConfig.PILL_MODE_GHOST_ERASE);
            if (hideInVideo) {
                applySkipScreenshotWhenReady(pillContainer, true);
            } else {
                surfaceSkipScreenshotApplied = false;
            }
            updateGhostShaderMask();
            scheduleAutoDim();
            actions.onPillVisibilityChanged(true);
        } catch (Throwable ignored) {
            pillContainer = null;
            pillVisible = false;
            actions.onPillVisibilityChanged(false);
        }
    }

    private FrameLayout buildCollapsedBubble(RecorderConfig cfg) {
        FrameLayout root = new FrameLayout(context);
        boolean ghostMode = false;

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#C8161614"));
        bg.setStroke(dp(1.5f), Color.parseColor("#4DFFFFFF"));
        root.setBackground(bg);
        root.setElevation(dp(6));

        if (!ghostMode && cfg.pillIconStyle == RecorderConfig.PILL_ICON_DOT) {
            pulseRingView = new View(context);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(dp(2), Color.parseColor("#88FF521B"));
            pulseRingView.setBackground(ring);
            int ringSz = Math.round(bubbleSizePx * 0.56f);
            FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(ringSz, ringSz, Gravity.CENTER);
            root.addView(pulseRingView, rlp);

            View dot = new View(context);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(Color.parseColor("#FF521B"));
            dot.setBackground(dotBg);
            int dotSz = Math.round(bubbleSizePx * 0.30f);
            root.addView(dot, new FrameLayout.LayoutParams(dotSz, dotSz, Gravity.CENTER));
        } else if (!ghostMode && cfg.pillIconStyle == RecorderConfig.PILL_ICON_CUSTOM
            && cfg.customPillIconPath != null && !cfg.customPillIconPath.isEmpty()
            && new File(cfg.customPillIconPath).exists()) {
            bubbleIconView = new ImageView(context);
            Bitmap bmp = loadCircularBitmap(cfg.customPillIconPath, bubbleSizePx);
            if (bmp != null) {
                bubbleIconView.setImageBitmap(bmp);
            } else {
                bubbleIconView.setImageResource(R.drawable.ic_notif_record);
            }
            bubbleIconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            int pad = dp(3);
            bubbleIconView.setPadding(pad, pad, pad, pad);
            root.addView(bubbleIconView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        } else if (!ghostMode && cfg.pillIconStyle == RecorderConfig.PILL_ICON_APP_LOGO) {
            bubbleIconView = new ImageView(context);
            bubbleIconView.setImageResource(R.drawable.ic_launcher_foreground);
            bubbleIconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            int pad = dp(4);
            bubbleIconView.setPadding(pad, pad, pad, pad);
            root.addView(bubbleIconView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        } else if (!ghostMode && cfg.pillIconStyle == RecorderConfig.PILL_ICON_RING) {
            View ring = new View(context);
            GradientDrawable rg = new GradientDrawable();
            rg.setShape(GradientDrawable.OVAL);
            rg.setColor(Color.TRANSPARENT);
            rg.setStroke(dp(2.5f), Color.parseColor("#FF521B"));
            ring.setBackground(rg);
            int sz = Math.round(bubbleSizePx * 0.44f);
            root.addView(ring, new FrameLayout.LayoutParams(sz, sz, Gravity.CENTER));
        }
        return root;
    }

    private LinearLayout buildExpandedToolbar(RecorderConfig cfg) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#9E141412"));
        bg.setCornerRadius(dp(26));
        bg.setStroke(dp(1), Color.parseColor("#4DFFFFFF"));
        bar.setBackground(bg);
        bar.setElevation(dp(8));

        if (cfg.liveDrawEnabled && cfg.pillShowDraw) {
            drawBtn = makeVectorIconBtn(R.drawable.ic_pill_draw, Color.parseColor("#F4F2EC"), false);
            drawBtn.setOnClickListener(v -> {
                setExpanded(false);
                openDrawOverlay();
            });
            bar.addView(drawBtn);
        }

        if (cfg.pillShowMicMute) {
            micBtn = makeVectorIconBtn(R.drawable.ic_pill_mic_on, Color.parseColor("#F4F2EC"), false);
            micBtn.setOnClickListener(v -> {
                micMutedState = actions.onToggleMicMute();
                micBtn.setImageResource(micMutedState ? R.drawable.ic_pill_mic_off : R.drawable.ic_pill_mic_on);
                micBtn.setColorFilter(micMutedState ? Color.parseColor("#FF521B") : Color.parseColor("#F4F2EC"));
                scheduleAutoCollapse();
            });
            bar.addView(micBtn);
        }

        if (cfg.pillShowSysMute) {
            sysBtn = makeVectorIconBtn(R.drawable.ic_pill_sys_on, Color.parseColor("#F4F2EC"), false);
            sysBtn.setOnClickListener(v -> {
                sysMutedState = actions.onToggleSysMute();
                sysBtn.setImageResource(sysMutedState ? R.drawable.ic_pill_sys_off : R.drawable.ic_pill_sys_on);
                sysBtn.setColorFilter(sysMutedState ? Color.parseColor("#FF521B") : Color.parseColor("#F4F2EC"));
                scheduleAutoCollapse();
            });
            bar.addView(sysBtn);
        }

        if (cfg.pillShowZoom) {
            zoomBtn = makeVectorIconBtn(R.drawable.ic_pill_zoom, Color.parseColor("#F4F2EC"), false);
            zoomBtn.setOnClickListener(v -> {
                zoomState = !zoomState;
                zoomBtn.setColorFilter(zoomState ? Color.parseColor("#E5A00D") : Color.parseColor("#F4F2EC"));
                actions.onToggleZoom();
                scheduleAutoCollapse();
            });
            bar.addView(zoomBtn);
        }

        if (cfg.pillShowBookmark) {
            ImageView markBtn = makeVectorIconBtn(R.drawable.ic_pill_bookmark, Color.parseColor("#F4F2EC"), false);
            markBtn.setOnClickListener(v -> {
                actions.onBookmark();
                markBtn.setColorFilter(Color.parseColor("#34C77B"));
                mainHandler.postDelayed(() -> markBtn.setColorFilter(Color.parseColor("#F4F2EC")), 450);
                scheduleAutoCollapse();
            });
            bar.addView(markBtn);
        }

        if (cfg.pillShowPause) {
            pauseBtn = makeVectorIconBtn(R.drawable.ic_pill_pause, Color.parseColor("#F4F2EC"), false);
            pauseBtn.setOnClickListener(v -> {
                actions.onTogglePause();
                scheduleAutoCollapse();
            });
            bar.addView(pauseBtn);
        }

        ImageView stopBtn = makeVectorIconBtn(R.drawable.ic_pill_stop, Color.WHITE, true);
        stopBtn.setOnClickListener(v -> actions.onStop());
        bar.addView(stopBtn);

        ImageView closeBtn = makeVectorIconBtn(R.drawable.ic_pill_close, Color.parseColor("#A3A096"), false);
        closeBtn.setOnClickListener(v -> setExpanded(false));
        bar.addView(closeBtn);

        return bar;
    }

    private ImageView makeVectorIconBtn(int resId, int tintColor, boolean filledAccent) {
        ImageView iv = new ImageView(context);
        int size = dp(36);
        int pad = dp(8);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMargins(dp(2), 0, dp(2), 0);
        iv.setLayoutParams(lp);
        iv.setPadding(pad, pad, pad, pad);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageResource(resId);
        iv.setColorFilter(tintColor);
        if (filledAccent) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.parseColor("#FF521B"));
            iv.setBackground(circle);
        }
        iv.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.84f).scaleY(0.84f).setDuration(75).start();
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(150)
                    .setInterpolator(new OvershootInterpolator(1.7f)).start();
            }
            return false;
        });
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
                            pillContainer.animate().alpha(1f).setDuration(100).start();
                        }
                        v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(85).start();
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
                            int maxX = Math.max(0, dm.widthPixels - bubbleSizePx);
                            int maxY = Math.max(0, dm.heightPixels - bubbleSizePx);
                            pillParams.x = Math.max(0, Math.min(maxX, startX + Math.round(dx)));
                            pillParams.y = Math.max(dp(28), Math.min(maxY - dp(28), startY + Math.round(dy)));
                            try {
                                windowManager.updateViewLayout(pillContainer, pillParams);
                            } catch (Throwable ignored) {
                            }
                            updateGhostShaderMask();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(180)
                            .setInterpolator(new OvershootInterpolator(1.8f)).start();
                        if (!dragged) {
                            setExpanded(true);
                        } else {
                            DisplayMetrics dm = getRealMetrics();
                            anchoredRight = (pillParams.x + bubbleSizePx / 2) >= (dm.widthPixels / 2);
                            snapBubbleToAnchoredEdge();
                            scheduleAutoDim();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void snapBubbleToAnchoredEdge() {
        if (pillContainer == null || pillParams == null) return;
        DisplayMetrics dm = getRealMetrics();
        int targetX = anchoredRight
            ? Math.max(dp(10), dm.widthPixels - bubbleSizePx - dp(10))
            : dp(10);
        int fromX = pillParams.x;
        ValueAnimator anim = ValueAnimator.ofInt(fromX, targetX);
        anim.setDuration(280);
        anim.setInterpolator(new OvershootInterpolator(1.25f));
        anim.addUpdateListener(a -> {
            if (pillContainer == null || pillParams == null) return;
            pillParams.x = (Integer) a.getAnimatedValue();
            try {
                windowManager.updateViewLayout(pillContainer, pillParams);
            } catch (Throwable ignored) {
            }
            updateGhostShaderMask();
        });
        anim.start();
    }

    private void setExpanded(boolean expand) {
        if (pillContainer == null || expanded == expand) return;
        expanded = expand;
        cancelTimers();

        if (expand) {
            disableGhostShaderMask();
            pillContainer.animate().alpha(1f).setDuration(120).start();
            bubbleRoot.animate().alpha(0f).scaleX(0.55f).scaleY(0.55f).setDuration(120)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (expanded && bubbleRoot != null) {
                            bubbleRoot.setVisibility(View.GONE);
                        }
                    }
                }).start();

            DisplayMetrics dm = getRealMetrics();
            expandedBar.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels - dp(16), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST)
            );
            int barW = expandedBar.getMeasuredWidth();
            int targetX = anchoredRight
                ? Math.max(dp(8), dm.widthPixels - barW - dp(10))
                : dp(10);
            pillParams.x = targetX;
            try {
                windowManager.updateViewLayout(pillContainer, pillParams);
            } catch (Throwable ignored) {
            }

            expandedBar.setVisibility(View.VISIBLE);
            expandedBar.setPivotX(anchoredRight ? barW : 0f);
            expandedBar.setPivotY(expandedBar.getMeasuredHeight() * 0.5f);
            expandedBar.setAlpha(0f);
            expandedBar.setScaleX(0.72f);
            expandedBar.setScaleY(0.84f);
            expandedBar.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(new OvershootInterpolator(1.3f))
                .setListener(null)
                .start();

            scheduleAutoCollapse();
        } else {
            expandedBar.animate()
                .alpha(0f)
                .scaleX(0.75f)
                .scaleY(0.84f)
                .setDuration(160)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!expanded && expandedBar != null) {
                            expandedBar.setVisibility(View.GONE);
                            DisplayMetrics dm = getRealMetrics();
                            pillParams.x = anchoredRight
                                ? Math.max(dp(10), dm.widthPixels - bubbleSizePx - dp(10))
                                : dp(10);
                            try {
                                windowManager.updateViewLayout(pillContainer, pillParams);
                            } catch (Throwable ignored) {
                            }
                            bubbleRoot.setVisibility(View.VISIBLE);
                            bubbleRoot.setAlpha(0f);
                            bubbleRoot.setScaleX(0.65f);
                            bubbleRoot.setScaleY(0.65f);
                            bubbleRoot.animate()
                                .alpha(1f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(220)
                                .setInterpolator(new OvershootInterpolator(1.4f))
                                .setListener(null)
                                .start();
                            updateGhostShaderMask();
                            scheduleAutoDim();
                        }
                    }
                }).start();
        }
    }

    private void updateGhostShaderMask() {
        NativeEngine eng = actions.getEngine();
        if (eng != null) {
            eng.setPillEraseMask(false, 0.5f, 0.5f, 0.01f, 0.01f, 0.0f);
        }
    }

    private void applySkipScreenshotWhenReady(View rootView, boolean skip) {
        if (rootView == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        Runnable applyTask = () -> {
            boolean ok = trySetSkipScreenshot(rootView, skip);
            if (ok) {
                surfaceSkipScreenshotApplied = skip;
            }
        };
        rootView.post(applyTask);
        rootView.postDelayed(applyTask, 120L);
        rootView.postDelayed(applyTask, 350L);
    }

    @SuppressLint({"BlockedPrivateApi", "PrivateApi", "DiscouragedPrivateApi"})
    private static boolean trySetSkipScreenshot(View view, boolean skip) {
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        try {
            View root = view.getRootView();
            if (root == null) return false;
            ViewParent parent = root.getParent();
            if (parent == null) return false;
            SurfaceControl sc = null;
            try {
                Method getSc = parent.getClass().getDeclaredMethod("getSurfaceControl");
                getSc.setAccessible(true);
                Object obj = getSc.invoke(parent);
                if (obj instanceof SurfaceControl) {
                    sc = (SurfaceControl) obj;
                }
            } catch (Throwable ignored) {
            }
            if (sc == null) {
                try {
                    Field f = parent.getClass().getDeclaredField("mSurfaceControl");
                    f.setAccessible(true);
                    Object obj = f.get(parent);
                    if (obj instanceof SurfaceControl) {
                        sc = (SurfaceControl) obj;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (sc == null || !sc.isValid()) return false;
            SurfaceControl.Transaction tx = new SurfaceControl.Transaction();
            try {
                Method setSkip = SurfaceControl.Transaction.class.getDeclaredMethod(
                    "setSkipScreenshot", SurfaceControl.class, boolean.class);
                setSkip.setAccessible(true);
                setSkip.invoke(tx, sc, skip);
                tx.apply();
                return true;
            } finally {
                tx.close();
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void disableGhostShaderMask() {
        NativeEngine eng = actions.getEngine();
        if (eng != null) {
            eng.setPillEraseMask(false, 0.5f, 0.5f, 0.01f, 0.01f, 0.42f);
        }
    }

    public void hidePillForCleanRecording() {
        setExpanded(false);
        disableGhostShaderMask();
        if (pillContainer != null) {
            pillContainer.setVisibility(View.GONE);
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

    private void startPulseAnimation() {
        stopPulseAnimation();
        if (pulseRingView == null) return;
        pulseAnimator = ValueAnimator.ofFloat(0.85f, 1.25f);
        pulseAnimator.setDuration(800);
        pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
        pulseAnimator.addUpdateListener(a -> {
            float sc = (Float) a.getAnimatedValue();
            if (pulseRingView != null) {
                pulseRingView.setScaleX(sc);
                pulseRingView.setScaleY(sc);
                pulseRingView.setAlpha(pausedState ? 0.25f : (1.35f - sc));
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
                pauseBtn.setImageResource(isPaused ? R.drawable.ic_pill_play : R.drawable.ic_pill_pause);
                pauseBtn.setColorFilter(isPaused ? Color.parseColor("#E5A00D") : Color.parseColor("#F4F2EC"));
            }
        });
    }

    private void openDrawOverlay() {
        if (drawOverlayRoot != null) return;
        drawModeActive = true;
        blurBoxMode = false;
        if (pillContainer != null) {
            pillContainer.setVisibility(View.GONE);
        }

        RecorderConfig cfg = actions.getConfig();
        activeColorArgb = cfg.drawColorArgb;
        activeStrokeWidth = cfg.drawStrokeWidthPx;

        drawOverlayRoot = new FrameLayout(context);
        drawOverlayRoot.setBackgroundColor(Color.TRANSPARENT);

        liveDrawCanvas = new LiveDrawCanvasView(context);
        drawOverlayRoot.addView(liveDrawCanvas, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout dock = buildTwoRowDrawDock();
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        dockLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        dockLp.topMargin = dp(40);
        drawOverlayRoot.addView(dock, dockLp);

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
            if (cfg.pillVisibilityMode == RecorderConfig.PILL_MODE_GHOST_ERASE) {
                applySkipScreenshotWhenReady(drawOverlayRoot, true);
            }
        } catch (Throwable ignored) {
            drawOverlayRoot = null;
            liveDrawCanvas = null;
            drawModeActive = false;
        }
    }

    private final class DraggableDockLayout extends LinearLayout {
        private final int touchSlop;
        private float downRawX, downRawY;
        private float startTx, startTy;
        private boolean dragging;

        DraggableDockLayout(Context ctx) {
            super(ctx);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startTx = getTranslationX();
                    startTy = getTranslationY();
                    dragging = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (Math.hypot(dx, dy) > touchSlop) {
                        dragging = true;
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    return false;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startTx = getTranslationX();
                    startTy = getTranslationY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                        dragging = true;
                    }
                    if (dragging) {
                        DisplayMetrics dm = getRealMetrics();
                        float halfMaxX = Math.max(0f, (dm.widthPixels - getWidth()) * 0.5f - dp(6));
                        float maxY = Math.max(0f, dm.heightPixels - getHeight() - dp(56));
                        float nextTx = Math.max(-halfMaxX, Math.min(halfMaxX, startTx + dx));
                        float nextTy = Math.max(-dp(28), Math.min(maxY, startTy + dy));
                        setTranslationX(nextTx);
                        setTranslationY(nextTy);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }

    private LinearLayout buildTwoRowDrawDock() {
        LinearLayout dock = new DraggableDockLayout(context);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        dock.setPadding(dp(10), dp(8), dp(10), dp(8));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#9E141412"));
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), Color.parseColor("#4DFFFFFF"));
        dock.setBackground(bg);
        dock.setElevation(dp(8));

        FrameLayout dragGripRow = new FrameLayout(context);
        LinearLayout.LayoutParams gripRowLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(18));
        gripRowLp.bottomMargin = dp(4);
        dragGripRow.setLayoutParams(gripRowLp);

        View gripBar = new View(context);
        GradientDrawable gripBg = new GradientDrawable();
        gripBg.setColor(Color.parseColor("#88FFFFFF"));
        gripBg.setCornerRadius(dp(3));
        gripBar.setBackground(gripBg);
        dragGripRow.addView(gripBar, new FrameLayout.LayoutParams(dp(40), dp(4), Gravity.CENTER));
        dock.addView(dragGripRow);

        attachDrawDockDrag(dragGripRow, dock);

        LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        int[] tools = {
            RecorderConfig.TOOL_PEN,
            RecorderConfig.TOOL_HIGHLIGHTER,
            RecorderConfig.TOOL_ARROW,
            RecorderConfig.TOOL_RECTANGLE,
            RecorderConfig.TOOL_LASER
        };
        int[] toolRes = {
            R.drawable.ic_pill_draw,
            R.drawable.ic_pill_highlighter,
            R.drawable.ic_pill_arrow,
            R.drawable.ic_pill_rect,
            R.drawable.ic_pill_laser
        };

        List<ImageView> toolViews = new ArrayList<>();
        ImageView[] blurBtnHolder = new ImageView[1];

        for (int i = 0; i < tools.length; i++) {
            final int toolId = tools[i];
            ImageView tv = makeVectorIconBtn(
                toolRes[i],
                (!blurBoxMode && activeTool == toolId) ? Color.parseColor("#FF521B") : Color.parseColor("#F4F2EC"),
                false
            );
            tv.setOnClickListener(v -> {
                blurBoxMode = false;
                activeTool = toolId;
                for (int j = 0; j < toolViews.size(); j++) {
                    toolViews.get(j).setColorFilter(
                        tools[j] == activeTool ? Color.parseColor("#FF521B") : Color.parseColor("#F4F2EC"));
                }
                if (blurBtnHolder[0] != null) {
                    blurBtnHolder[0].setColorFilter(Color.parseColor("#F4F2EC"));
                }
            });
            toolViews.add(tv);
            row1.addView(tv);
        }

        ImageView blurTool = makeVectorIconBtn(R.drawable.ic_pill_blur, Color.parseColor("#F4F2EC"), false);
        blurBtnHolder[0] = blurTool;
        blurTool.setOnClickListener(v -> {
            blurBoxMode = true;
            for (ImageView tv : toolViews) {
                tv.setColorFilter(Color.parseColor("#F4F2EC"));
            }
            blurTool.setColorFilter(Color.parseColor("#E5A00D"));
        });
        row1.addView(blurTool);



        LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(6);
        row2.setLayoutParams(r2lp);

        int[] paletteColors = {0xFFFF521B, 0xFFE5A00D, 0xFF34C77B, 0xFF38BDF8, 0xFFFFFFFF};
        List<View> colorDots = new ArrayList<>();
        for (int c : paletteColors) {
            View dot = new View(context);
            int sz = dp(22);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(sz, sz);
            dlp.setMargins(dp(5), 0, dp(5), 0);
            dot.setLayoutParams(dlp);
            updateColorDotDrawable(dot, c, c == activeColorArgb);
            dot.setOnClickListener(v -> {
                activeColorArgb = c;
                for (int j = 0; j < colorDots.size(); j++) {
                    updateColorDotDrawable(colorDots.get(j), paletteColors[j], paletteColors[j] == activeColorArgb);
                }
            });
            colorDots.add(dot);
            row2.addView(dot);
        }

        ImageView undoBtn = makeVectorIconBtn(R.drawable.ic_pill_undo, Color.parseColor("#F4F2EC"), false);
        undoBtn.setOnClickListener(v -> {
            if (liveDrawCanvas != null) liveDrawCanvas.undoLast();
        });
        row2.addView(undoBtn);

        ImageView clearBtn = makeVectorIconBtn(R.drawable.ic_pill_clear, Color.parseColor("#E5A00D"), false);
        clearBtn.setOnClickListener(v -> {
            NativeEngine eng = actions.getEngine();
            if (eng != null) {
                eng.clearBlurRects(false);
            }
            if (liveDrawCanvas != null) liveDrawCanvas.clearAll();
        });
        row2.addView(clearBtn);

        LinearLayout doneRow = new LinearLayout(context);
        doneRow.setOrientation(LinearLayout.HORIZONTAL);
        doneRow.setGravity(Gravity.CENTER);
        doneRow.setPadding(dp(18), dp(7), dp(18), dp(7));
        GradientDrawable donePillBg = new GradientDrawable();
        donePillBg.setColor(Color.parseColor("#34C77B"));
        donePillBg.setCornerRadius(dp(18));
        doneRow.setBackground(donePillBg);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(8);
        doneRow.setLayoutParams(dLp);

        ImageView doneIcon = new ImageView(context);
        doneIcon.setImageResource(R.drawable.ic_pill_done);
        doneIcon.setColorFilter(Color.parseColor("#111110"));
        LinearLayout.LayoutParams diLp = new LinearLayout.LayoutParams(dp(16), dp(16));
        diLp.rightMargin = dp(6);
        doneIcon.setLayoutParams(diLp);
        doneRow.addView(doneIcon);

        TextView doneTxt = new TextView(context);
        doneTxt.setText("Done Drawing");
        doneTxt.setTextColor(Color.parseColor("#111110"));
        doneTxt.setTextSize(12.5f);
        doneTxt.setTypeface(Typeface.DEFAULT_BOLD);
        doneRow.addView(doneTxt);
        doneRow.setOnClickListener(v -> closeDrawOverlay());

        dock.addView(row1);
        dock.addView(row2);
        dock.addView(doneRow);
        return dock;
    }

    private void attachDrawDockDrag(View handle, View dock) {
        final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX, downRawY;
            private float startTx, startTy;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startTx = dock.getTranslationX();
                        startTy = dock.getTranslationY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downRawX;
                        float dy = e.getRawY() - downRawY;
                        if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                            dragging = true;
                        }
                        if (dragging) {
                            DisplayMetrics dm = getRealMetrics();
                            float halfMaxX = Math.max(0f, (dm.widthPixels - dock.getWidth()) * 0.5f - dp(6));
                            float maxY = Math.max(0f, dm.heightPixels - dock.getHeight() - dp(56));
                            float nextTx = Math.max(-halfMaxX, Math.min(halfMaxX, startTx + dx));
                            float nextTy = Math.max(-dp(28), Math.min(maxY, startTy + dy));
                            dock.setTranslationX(nextTx);
                            dock.setTranslationY(nextTy);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });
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
        if (pillContainer != null && pillVisible) {
            pillContainer.setVisibility(View.VISIBLE);
            updateGhostShaderMask();
            scheduleAutoDim();
        }
    }

    public void hide() {
        cancelTimers();
        stopPulseAnimation();
        disableGhostShaderMask();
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

    private static Bitmap loadCircularBitmap(String path, int sizePx) {
        try {
            Bitmap src = BitmapFactory.decodeFile(path);
            if (src == null) return null;
            int min = Math.min(src.getWidth(), src.getHeight());
            Bitmap cropped = Bitmap.createBitmap(
                src, (src.getWidth() - min) / 2, (src.getHeight() - min) / 2, min, min);
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true);
            Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            float r = sizePx * 0.5f;
            c.drawCircle(r, r, r, p);
            if (scaled != src) scaled.recycle();
            if (cropped != src) cropped.recycle();
            src.recycle();
            return out;
        } catch (Throwable t) {
            return null;
        }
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
        private LocalStroke activeStroke;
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
            blurFillPaint.setColor(Color.parseColor("#55181816"));

            blurBorderPaint.setStyle(Paint.Style.STROKE);
            blurBorderPaint.setColor(Color.parseColor("#E5A00D"));
            blurBorderPaint.setStrokeWidth(dp(2));
            blurBorderPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(5)}, 0f));
        }

        void undoLast() {
            if (!strokes.isEmpty()) {
                strokes.remove(strokes.size() - 1);
                invalidate();
            }
        }

        void clearAll() {
            strokes.clear();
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

            if (blurBoxMode) {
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
                        if (r - l > dp(8) && b - t > dp(8) && eng != null) {
                            eng.addBlurRect(l / rw, t / rh, r / rw, b / rh, false);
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
                    activeStroke.widthPx = activeStrokeWidth;
                    activeStroke.createdMs = System.currentTimeMillis();
                    activeStroke.fadeMs = (activeTool == RecorderConfig.TOOL_LASER)
                        ? Math.max(600L, Math.round(cfg.laserFadeSec * 1000f)) : 0L;
                    activeStroke.pts.add(new float[]{rawX, rawY});
                    strokes.add(activeStroke);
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
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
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
}
