package com.suvo.prismrec.core;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.suvo.prismrec.R;
import com.suvo.prismrec.ui.MainActivity;

import java.io.File;

public final class RecordingService extends Service {

    public static final String ACTION_START = "com.suvo.prismrec.action.START";
    public static final String ACTION_STOP = "com.suvo.prismrec.action.STOP";
    public static final String ACTION_TOGGLE_PAUSE = "com.suvo.prismrec.action.TOGGLE_PAUSE";
    public static final String ACTION_TOGGLE_PILL = "com.suvo.prismrec.action.TOGGLE_PILL";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";

    private static final String CHANNEL_ID = "prismrec_recording_channel";
    private static final int NOTIF_ID = 1042;

    public interface StatusListener {
        void onStatusChanged(boolean recording, boolean paused, long elapsedMs, float zoom, String lastFile, String lastError);
    }

    private static volatile StatusListener statusListener;
    private static volatile boolean recordingActive = false;
    private static volatile boolean pausedActive = false;
    private static volatile long elapsedMsActive = 0L;
    private static volatile float zoomActive = 1.0f;
    private static volatile String lastSavedFile = "";
    private static volatile String lastErrorMsg = "";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ScreenRecorderEngine engine;
    private FloatingOverlayController overlay;
    private RecorderConfig activeConfig;
    private boolean pillCurrentlyVisible = false;
    private PowerManager.WakeLock wakeLock;

    public static void setStatusListener(StatusListener listener) {
        statusListener = listener;
        if (listener != null) {
            listener.onStatusChanged(recordingActive, pausedActive, elapsedMsActive, zoomActive, lastSavedFile, lastErrorMsg);
        }
    }

    public static void setLastDiagnostic(String msg) {
        lastErrorMsg = msg != null ? msg : "";
        StatusListener l = statusListener;
        if (l != null) {
            new Handler(Looper.getMainLooper()).post(() -> l.onStatusChanged(
                recordingActive, pausedActive, elapsedMsActive, zoomActive, lastSavedFile, lastErrorMsg));
        }
    }

    public static boolean isRecordingActive() {
        return recordingActive;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (intent == null) {
                reportError("Service received null intent");
                stopSelf();
                return START_NOT_STICKY;
            }
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) {
                stopRecording();
                return START_NOT_STICKY;
            }
            if (ACTION_TOGGLE_PAUSE.equals(action)) {
                if (engine != null) {
                    engine.togglePause();
                    boolean isP = engine.isPaused();
                    if (overlay != null) overlay.updatePausedState(isP);
                    updateNotification(isP, pillCurrentlyVisible);
                }
                return START_STICKY;
            }
            if (ACTION_TOGGLE_PILL.equals(action)) {
                if (overlay != null) {
                    mainHandler.post(() -> overlay.togglePillVisibility());
                }
                return START_STICKY;
            }
            if (ACTION_START.equals(action)) {
                int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
                Intent resultData = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    ? intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent.class)
                    : intent.getParcelableExtra(EXTRA_RESULT_DATA);
                if (resultCode != 0 && resultData != null) {
                    startRecording(resultCode, resultData);
                } else {
                    reportError("Permission token missing (code=" + resultCode + ", data=" + (resultData != null) + ")");
                    stopSelf();
                }
            }
        } catch (Throwable t) {
            reportError("onStartCommand error: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            stopSelf();
        }
        return START_STICKY;
    }

    private void reportError(String msg) {
        lastErrorMsg = msg;
        recordingActive = false;
        notifyListener();
        PrismQuickTileService.requestSync(this);
        mainHandler.post(() -> Toast.makeText(RecordingService.this, msg, Toast.LENGTH_LONG).show());
    }

    private void startRecording(int resultCode, Intent resultData) {
        try {
            lastErrorMsg = "Step 1: Calling startForeground";
            notifyListener();

            activeConfig = new ConfigStore(this).load();
            boolean hasAudioPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;

            pillCurrentlyVisible = activeConfig.showFloatingControls && activeConfig.pillVisibilityMode != RecorderConfig.PILL_MODE_STEALTH;
            Notification notif = buildNotification(false, pillCurrentlyVisible);
            int fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            if (hasAudioPerm && (activeConfig.recordMicAudio || activeConfig.recordInternalAudio)) {
                fgsType |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            }
            try {
                ServiceCompat.startForeground(this, NOTIF_ID, notif, fgsType);
            } catch (SecurityException se) {
                ServiceCompat.startForeground(this, NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
                hasAudioPerm = false;
            }

            acquireWakeLock();
            lastErrorMsg = "Step 2: Acquiring MediaProjection";
            notifyListener();

            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm == null) {
                reportError("MediaProjectionManager unavailable");
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                return;
            }
            MediaProjection projection = mpm.getMediaProjection(resultCode, resultData);
            if (projection == null) {
                reportError("getMediaProjection returned null");
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                return;
            }

            lastErrorMsg = "Step 3: Starting ScreenRecorderEngine";
            notifyListener();

            engine = new ScreenRecorderEngine(this, activeConfig, new ScreenRecorderEngine.Callback() {
                @Override
                public void onStage(String stage) {
                    lastErrorMsg = "Step: " + stage;
                    notifyListener();
                }

                @Override
                public void onStarted(String fileName) {
                    recordingActive = true;
                    pausedActive = false;
                    elapsedMsActive = 0L;
                    lastErrorMsg = "";
                    notifyListener();
                    PrismQuickTileService.requestSync(RecordingService.this);
                    mainHandler.post(() -> {
                        overlay = new FloatingOverlayController(RecordingService.this, new FloatingOverlayController.Actions() {
                            @Override
                            public void onTogglePause() {
                                if (engine != null) {
                                    engine.togglePause();
                                    boolean isP = engine.isPaused();
                                    if (overlay != null) overlay.updatePausedState(isP);
                                    updateNotification(isP, pillCurrentlyVisible);
                                }
                            }

                            @Override
                            public void onToggleZoom() {
                                if (engine != null) engine.toggleManualZoom();
                            }

                            @Override
                            public boolean onToggleMicMute() {
                                return engine != null && engine.toggleMicMute();
                            }

                            @Override
                            public boolean onToggleSysMute() {
                                return engine != null && engine.toggleSysAudioMute();
                            }

                            @Override
                            public void onBookmark() {
                                if (engine != null) engine.addBookmark();
                            }

                            @Override
                            public void onStop() {
                                stopRecording();
                            }

                            @Override
                            public void onPillVisibilityChanged(boolean visible) {
                                pillCurrentlyVisible = visible;
                                updateNotification(pausedActive, visible);
                            }

                            @Override
                            public NativeEngine getEngine() {
                                return engine != null ? engine.getNativeEngine() : null;
                            }

                            @Override
                            public RecorderConfig getConfig() {
                                return activeConfig;
                            }
                        });
                        overlay.show();
                    });
                }

                @Override
                public void onStopped(File outputFile, String error) {
                    recordingActive = false;
                    pausedActive = false;
                    zoomActive = 1.0f;
                    if (error != null && !error.isEmpty()) {
                        lastErrorMsg = error;
                    } else {
                        lastErrorMsg = "";
                        if (outputFile != null) {
                            lastSavedFile = outputFile.getName();
                        }
                    }
                    notifyListener();
                    PrismQuickTileService.requestSync(RecordingService.this);
                    mainHandler.post(() -> {
                        if (overlay != null) {
                            overlay.hide();
                            overlay = null;
                        }
                        if (error != null && !error.isEmpty()) {
                            Toast.makeText(RecordingService.this, "Capture error: " + error, Toast.LENGTH_LONG).show();
                            stopForeground(STOP_FOREGROUND_REMOVE);
                            stopSelf();
                            return;
                        }
                        if (outputFile != null && outputFile.exists() && activeConfig != null && activeConfig.postMotionBlurEnabled) {
                            lastErrorMsg = "Applying Motion Blur...";
                            notifyListener();
                            Toast.makeText(RecordingService.this, "Applying Motion Blur...", Toast.LENGTH_SHORT).show();
                            Media3EditorEngine.INSTANCE.applyMotionBlurPostProcess(
                                RecordingService.this,
                                outputFile,
                                activeConfig.postMotionBlurStrength,
                                new Media3EditorEngine.Callback() {
                                    @Override
                                    public void onProgress(float progress) {
                                        lastErrorMsg = "Motion Blur " + Math.round(progress * 100f) + "%";
                                        notifyListener();
                                    }

                                    @Override
                                    public void onComplete(File mbFile) {
                                        lastErrorMsg = "";
                                        lastSavedFile = mbFile.getName();
                                        notifyListener();
                                        Toast.makeText(RecordingService.this, "Motion Blur saved: " + mbFile.getName(), Toast.LENGTH_SHORT).show();
                                        stopForeground(STOP_FOREGROUND_REMOVE);
                                        stopSelf();
                                    }

                                    @Override
                                    public void onError(String reason) {
                                        lastErrorMsg = "";
                                        notifyListener();
                                        Toast.makeText(RecordingService.this, "Motion Blur skipped (raw saved): " + reason, Toast.LENGTH_LONG).show();
                                        stopForeground(STOP_FOREGROUND_REMOVE);
                                        stopSelf();
                                    }
                                }
                            );
                        } else {
                            stopForeground(STOP_FOREGROUND_REMOVE);
                            stopSelf();
                        }
                    });
                }

                @Override
                public void onTick(long elapsedMs, boolean paused, float currentZoom) {
                    elapsedMsActive = elapsedMs;
                    pausedActive = paused;
                    zoomActive = currentZoom;
                    notifyListener();
                }
            });

            engine.start(projection, hasAudioPerm);
        } catch (Throwable t) {
            String msg = t.getMessage();
            reportError("Start failed: " + t.getClass().getSimpleName() + (msg != null ? " - " + msg : ""));
            try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Throwable ignored) {}
            stopSelf();
        }
    }

    private void stopRecording() {
        if (engine != null) {
            engine.stop();
        } else {
            recordingActive = false;
            notifyListener();
            PrismQuickTileService.requestSync(this);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    private void notifyListener() {
        StatusListener l = statusListener;
        if (l != null) {
            mainHandler.post(() -> l.onStatusChanged(
                recordingActive, pausedActive, elapsedMsActive, zoomActive, lastSavedFile, lastErrorMsg));
        }
    }

    private void updateNotification(boolean isPaused, boolean pillShown) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification(isPaused, pillShown));
        }
    }

    private Notification buildNotification(boolean isPaused, boolean pillShown) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent stopIntent = new Intent(this, RecordingService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent pauseIntent = new Intent(this, RecordingService.class).setAction(ACTION_TOGGLE_PAUSE);
        PendingIntent pausePi = PendingIntent.getService(
            this, 2, pauseIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent pillIntent = new Intent(this, RecordingService.class).setAction(ACTION_TOGGLE_PILL);
        PendingIntent pillPi = PendingIntent.getService(
            this, 3, pillIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle("PrismRec Active")
            .setContentText(isPaused ? "Recording paused" : "Capturing 1080p hardware stream")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_notif_record, isPaused ? "Resume" : "Pause", pausePi)
            .addAction(R.drawable.ic_notif_record, pillShown ? "Hide Pill" : "Show Pill", pillPi)
            .addAction(R.drawable.ic_notif_stop, "Stop", stopPi)
            .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Screen Recording", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PrismRec:RecordingLock");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        if (overlay != null) {
            overlay.hide();
            overlay = null;
        }
        PrismQuickTileService.requestSync(this);
        super.onDestroy();
    }
}
