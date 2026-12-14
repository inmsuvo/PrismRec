package com.suvo.prismrec.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public final class TelemetryLogger {
    private final JSONArray events = new JSONArray();
    private long startMs = 0L;

    public synchronized void start() {
        startMs = System.currentTimeMillis();
    }

    public synchronized void logEvent(String type, float nx, float ny, String note) {
        if (startMs == 0L) return;
        try {
            JSONObject obj = new JSONObject();
            obj.put("tMs", System.currentTimeMillis() - startMs);
            obj.put("type", type);
            obj.put("x", Math.round(nx * 10000.0f) / 10000.0f);
            obj.put("y", Math.round(ny * 10000.0f) / 10000.0f);
            if (note != null && !note.isEmpty()) {
                obj.put("note", note);
            }
            events.put(obj);
        } catch (Exception ignored) {
        }
    }

    public synchronized void writeToFile(File sidecarFile, int width, int height, int fps) {
        if (sidecarFile == null) return;
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("width", width);
            root.put("height", height);
            root.put("fps", fps);
            root.put("events", events);
            try (FileOutputStream fos = new FileOutputStream(sidecarFile)) {
                fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }
}
