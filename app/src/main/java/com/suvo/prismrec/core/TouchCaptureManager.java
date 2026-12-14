package com.suvo.prismrec.core;

import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

public final class TouchCaptureManager {

    public interface Callback {
        void onTouchDown(float normX, float normY);
        void onTouchMove(float normX, float normY);
        void onTouchUp(float normX, float normY);
        void onElementFocus(float normX, float normY);
        void onPasswordFieldBounds(float left, float top, float right, float bottom);
        void onPasswordFieldCleared();
        void onMultiTouchChanged(boolean multiTouchActive);
        void onTypingContextChanged(boolean imeVisible, float imeTopNorm, boolean textAction);
    }

    private static final Pattern HEX_VAL = Pattern.compile("\\s([0-9a-fA-F]{8})\\s*$");
    private static final Pattern MAX_ABS = Pattern.compile("max\\s+(\\d+)");

    private final Callback callback;
    private volatile boolean running = false;
    private Thread shizukuThread;
    private Process shizukuProcess;
    private boolean usingShizuku = false;

    public TouchCaptureManager(Callback callback) {
        this.callback = callback;
    }

    public static boolean isShizukuReady() {
        try {
            return Shizuku.pingBinder()
                && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean isUsingShizuku() {
        return usingShizuku;
    }

    public void start(int mode, boolean autoBlurPasswords) {
        stop();
        running = true;

        boolean tryShizuku = (mode == RecorderConfig.TOUCH_MODE_AUTO || mode == RecorderConfig.TOUCH_MODE_SHIZUKU)
            && isShizukuReady();

        if (tryShizuku) {
            usingShizuku = true;
            startShizukuInputReader();
        } else {
            usingShizuku = false;
        }

        PrismAccessibilityService.setListener(new PrismAccessibilityService.Listener() {
            @Override
            public void onElementTap(float normX, float normY) {
                if (!usingShizuku) {
                    callback.onElementFocus(normX, normY);
                }
            }

            @Override
            public void onPasswordFieldBounds(float left, float top, float right, float bottom) {
                if (autoBlurPasswords) {
                    callback.onPasswordFieldBounds(left, top, right, bottom);
                }
            }

            @Override
            public void onPasswordFieldCleared() {
                if (autoBlurPasswords) {
                    callback.onPasswordFieldCleared();
                }
            }

            @Override
            public void onTypingContextChanged(boolean imeVisible, float imeTopNorm, boolean textAction) {
                callback.onTypingContextChanged(imeVisible, imeTopNorm, textAction);
            }
        });
    }

    public void stop() {
        running = false;
        PrismAccessibilityService.setListener(null);
        if (shizukuProcess != null) {
            try {
                shizukuProcess.destroy();
            } catch (Throwable ignored) {
            }
            shizukuProcess = null;
        }
        if (shizukuThread != null) {
            shizukuThread.interrupt();
            shizukuThread = null;
        }
    }

    private Process execShizuku(String[] cmd) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, cmd, null, null);
    }

    private void startShizukuInputReader() {
        shizukuThread = new Thread(() -> {
            int maxX = 1080;
            int maxY = 2400;
            try {
                Process probe = execShizuku(new String[]{"sh", "-c", "getevent -p"});
                try (BufferedReader br = new BufferedReader(new InputStreamReader(probe.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.contains("0035")) {
                            Matcher m = MAX_ABS.matcher(line);
                            if (m.find()) {
                                int v = Integer.parseInt(m.group(1));
                                if (v > 100) maxX = v;
                            }
                        } else if (line.contains("0036")) {
                            Matcher m = MAX_ABS.matcher(line);
                            if (m.find()) {
                                int v = Integer.parseInt(m.group(1));
                                if (v > 100) maxY = v;
                            }
                        }
                    }
                }
                probe.destroy();

                shizukuProcess = execShizuku(new String[]{"sh", "-c", "getevent -lt"});
                try (BufferedReader br = new BufferedReader(new InputStreamReader(shizukuProcess.getInputStream()))) {
                    String line;
                    float curX = 0.5f;
                    float curY = 0.5f;
                    boolean touchActive = false;
                    boolean dirtyPos = false;
                    boolean justDown = false;
                    boolean justUp = false;

                    int currentSlot = 0;
                    boolean[] slotActive = new boolean[10];
                    int activeFingers = 0;
                    boolean multiTouchSuppressed = false;

                    while (running && (line = br.readLine()) != null) {
                        if (line.contains("ABS_MT_SLOT")) {
                            int v = parseHexTail(line);
                            if (v >= 0 && v < slotActive.length) {
                                currentSlot = v;
                            }
                        } else if (line.contains("ABS_MT_POSITION_X")) {
                            if (currentSlot == 0 && !multiTouchSuppressed) {
                                int v = parseHexTail(line);
                                if (v >= 0) {
                                    curX = Math.max(0.0f, Math.min(1.0f, v / (float) maxX));
                                    dirtyPos = true;
                                }
                            }
                        } else if (line.contains("ABS_MT_POSITION_Y")) {
                            if (currentSlot == 0 && !multiTouchSuppressed) {
                                int v = parseHexTail(line);
                                if (v >= 0) {
                                    curY = Math.max(0.0f, Math.min(1.0f, v / (float) maxY));
                                    dirtyPos = true;
                                }
                            }
                        } else if (line.contains("ABS_MT_TRACKING_ID")) {
                            if (line.contains("ffffffff")) {
                                if (slotActive[currentSlot]) {
                                    slotActive[currentSlot] = false;
                                    activeFingers = Math.max(0, activeFingers - 1);
                                }
                                if (activeFingers == 0) {
                                    if (multiTouchSuppressed) {
                                        multiTouchSuppressed = false;
                                        callback.onMultiTouchChanged(false);
                                        touchActive = false;
                                        justDown = false;
                                        justUp = false;
                                        dirtyPos = false;
                                    } else if (touchActive) {
                                        touchActive = false;
                                        justUp = true;
                                    }
                                }
                            } else {
                                if (!slotActive[currentSlot]) {
                                    slotActive[currentSlot] = true;
                                    activeFingers++;
                                }
                                if (activeFingers >= 2) {
                                    if (!multiTouchSuppressed) {
                                        multiTouchSuppressed = true;
                                        callback.onMultiTouchChanged(true);
                                    }
                                    touchActive = false;
                                    justDown = false;
                                    justUp = false;
                                    dirtyPos = false;
                                } else if (!multiTouchSuppressed && !touchActive) {
                                    touchActive = true;
                                    justDown = true;
                                }
                            }
                        } else if (line.contains("BTN_TOUCH")) {
                            if (line.contains("DOWN")) {
                                if (!multiTouchSuppressed && !touchActive) {
                                    touchActive = true;
                                    justDown = true;
                                }
                            } else if (line.contains("UP")) {
                                Arrays.fill(slotActive, false);
                                activeFingers = 0;
                                if (multiTouchSuppressed) {
                                    multiTouchSuppressed = false;
                                    callback.onMultiTouchChanged(false);
                                    touchActive = false;
                                    justDown = false;
                                    justUp = false;
                                    dirtyPos = false;
                                } else if (touchActive) {
                                    touchActive = false;
                                    justUp = true;
                                }
                            }
                        } else if (line.contains("SYN_REPORT")) {
                            if (multiTouchSuppressed) {
                                justDown = false;
                                justUp = false;
                                dirtyPos = false;
                            } else if (justDown) {
                                callback.onTouchDown(curX, curY);
                                justDown = false;
                                dirtyPos = false;
                            } else if (justUp) {
                                callback.onTouchUp(curX, curY);
                                justUp = false;
                                dirtyPos = false;
                            } else if (touchActive && dirtyPos) {
                                callback.onTouchMove(curX, curY);
                                dirtyPos = false;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
                usingShizuku = false;
            }
        }, "PrismRec-ShizukuInput");
        shizukuThread.start();
    }

    private static int parseHexTail(String line) {
        Matcher m = HEX_VAL.matcher(line);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1), 16);
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        return -1;
    }
}
