#pragma once

namespace prismrec {

struct ZoomSettings {
    bool autoZoomEnabled = true;
    float targetScale = 1.65f;
    float smoothSpeed = 6.5f;
    float idleResetSec = 1.8f;
    bool followCursor = true;
};

struct ZoomViewport {
    float zoom = 1.0f;
    float centerX = 0.5f;
    float centerY = 0.5f;
};

class ZoomCamera {
public:
    ZoomCamera();

    void reset();
    void updateSettings(const ZoomSettings& settings);
    void notifyInteraction(float normX, float normY);
    void cancelAutoZoom();
    void setManualZoom(bool enabled, float normX, float normY);
    void toggleManualZoom(float normX, float normY);
    void step(float dtSec, float cursorX, float cursorY, bool cursorVisible);

    const ZoomViewport& viewport() const { return viewport_; }
    bool isManualLocked() const { return manualLocked_; }

private:
    ZoomSettings settings_{};
    ZoomViewport viewport_{};

    float desiredZoom_ = 1.0f;
    float desiredCenterX_ = 0.5f;
    float desiredCenterY_ = 0.5f;
    float idleTimerSec_ = 0.0f;
    bool manualLocked_ = false;
};

}
