#include "zoom_camera.h"

#include <algorithm>
#include <cmath>

namespace prismrec {

namespace {
float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}
}

ZoomCamera::ZoomCamera() {
    reset();
}

void ZoomCamera::reset() {
    viewport_ = ZoomViewport{};
    desiredZoom_ = 1.0f;
    desiredCenterX_ = 0.5f;
    desiredCenterY_ = 0.5f;
    idleTimerSec_ = 0.0f;
    manualLocked_ = false;
}

void ZoomCamera::updateSettings(const ZoomSettings& settings) {
    settings_ = settings;
    if (!settings_.autoZoomEnabled && !manualLocked_) {
        desiredZoom_ = 1.0f;
        desiredCenterX_ = 0.5f;
        desiredCenterY_ = 0.5f;
    } else if (manualLocked_) {
        desiredZoom_ = clampf(settings_.targetScale, 1.2f, 3.0f);
    }
}

void ZoomCamera::notifyInteraction(float normX, float normY) {
    idleTimerSec_ = 0.0f;
    if (!settings_.autoZoomEnabled && !manualLocked_) {
        return;
    }
    desiredCenterX_ = clampf(normX, 0.0f, 1.0f);
    desiredCenterY_ = clampf(normY, 0.0f, 1.0f);
    desiredZoom_ = clampf(settings_.targetScale, 1.2f, 3.0f);
}

void ZoomCamera::cancelAutoZoom() {
    if (manualLocked_) {
        return;
    }
    desiredZoom_ = 1.0f;
    desiredCenterX_ = 0.5f;
    desiredCenterY_ = 0.5f;
    idleTimerSec_ = 0.0f;
}

void ZoomCamera::setManualZoom(bool enabled, float normX, float normY) {
    manualLocked_ = enabled;
    idleTimerSec_ = 0.0f;
    if (enabled) {
        desiredCenterX_ = clampf(normX, 0.0f, 1.0f);
        desiredCenterY_ = clampf(normY, 0.0f, 1.0f);
        desiredZoom_ = clampf(settings_.targetScale, 1.2f, 3.0f);
    } else {
        desiredZoom_ = 1.0f;
        desiredCenterX_ = 0.5f;
        desiredCenterY_ = 0.5f;
    }
}

void ZoomCamera::toggleManualZoom(float normX, float normY) {
    setManualZoom(!manualLocked_, normX, normY);
}

void ZoomCamera::step(float dtSec, float cursorX, float cursorY, bool cursorVisible) {
    float dt = clampf(dtSec, 0.001f, 0.25f);
    float resetSec = clampf(settings_.idleResetSec, 0.8f, 10.0f);

    if (!manualLocked_) {
        if (settings_.autoZoomEnabled && desiredZoom_ > 1.01f) {
            idleTimerSec_ += dt;
            if (idleTimerSec_ >= resetSec) {
                desiredZoom_ = 1.0f;
                desiredCenterX_ = 0.5f;
                desiredCenterY_ = 0.5f;
                idleTimerSec_ = 0.0f;
            } else if (settings_.followCursor && cursorVisible) {
                desiredCenterX_ = clampf(cursorX, 0.0f, 1.0f);
                desiredCenterY_ = clampf(cursorY, 0.0f, 1.0f);
            }
        } else if (!settings_.autoZoomEnabled) {
            desiredZoom_ = 1.0f;
            desiredCenterX_ = 0.5f;
            desiredCenterY_ = 0.5f;
            idleTimerSec_ = 0.0f;
        }
    } else if (settings_.followCursor && cursorVisible) {
        desiredCenterX_ = clampf(cursorX, 0.0f, 1.0f);
        desiredCenterY_ = clampf(cursorY, 0.0f, 1.0f);
    }

    float baseSpeed = clampf(settings_.smoothSpeed, 2.0f, 18.0f);
    float speed = (desiredZoom_ < viewport_.zoom) ? (baseSpeed * 0.9f) : baseSpeed;
    float alpha = 1.0f - std::exp(-speed * dt);

    viewport_.zoom += (desiredZoom_ - viewport_.zoom) * alpha;
    if (std::fabs(viewport_.zoom - 1.0f) < 0.004f && desiredZoom_ <= 1.001f) {
        viewport_.zoom = 1.0f;
        viewport_.centerX = 0.5f;
        viewport_.centerY = 0.5f;
        return;
    }

    float halfSpan = 0.5f / std::max(1.0f, viewport_.zoom);
    float clampedTargetX = clampf(desiredCenterX_, halfSpan, 1.0f - halfSpan);
    float clampedTargetY = clampf(desiredCenterY_, halfSpan, 1.0f - halfSpan);

    viewport_.centerX += (clampedTargetX - viewport_.centerX) * alpha;
    viewport_.centerY += (clampedTargetY - viewport_.centerY) * alpha;

    viewport_.centerX = clampf(viewport_.centerX, halfSpan, 1.0f - halfSpan);
    viewport_.centerY = clampf(viewport_.centerY, halfSpan, 1.0f - halfSpan);
}

}
