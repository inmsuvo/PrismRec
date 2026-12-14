#pragma once

#include <array>
#include <cstdint>

namespace prismrec {

struct TrailPoint {
    float x = 0.5f;
    float y = 0.5f;
    float age = 1.0f;
};

struct RippleEvent {
    float x = 0.5f;
    float y = 0.5f;
    float progress = 1.0f;
    bool active = false;
};

struct CursorSettings {
    bool enabled = true;
    int style = 0;
    float sizePx = 44.0f;
    float springSpeed = 16.0f;
    bool clickRipple = true;
    bool swipeTrail = true;
    bool shadowEnabled = true;
    uint32_t accentColorArgb = 0xFFFF521B;
};

struct CursorState {
    float x = 0.5f;
    float y = 0.5f;
    float scale = 1.0f;
    float tiltRad = 0.0f;
    float alpha = 1.0f;
    bool pressed = false;
    bool visible = false;
};

class CursorPhysics {
public:
    static constexpr int kMaxTrail = 24;
    static constexpr int kMaxRipples = 4;

    CursorPhysics();

    void reset();
    void updateSettings(const CursorSettings& settings);
    void setSuppressed(bool suppressed);
    void onTouchDown(float normX, float normY);
    void onTouchMove(float normX, float normY);
    void onTouchUp(float normX, float normY);
    void onElementFocus(float normX, float normY);
    void onPointerHover(float normX, float normY);
    void step(float dtSec);

    const CursorState& state() const { return state_; }
    const CursorSettings& settings() const { return settings_; }
    const std::array<TrailPoint, kMaxTrail>& trail() const { return trail_; }
    int trailCount() const { return trailCount_; }
    const std::array<RippleEvent, kMaxRipples>& ripples() const { return ripples_; }

private:
    void spawnRipple(float x, float y);
    void pushTrail(float x, float y);

    CursorSettings settings_{};
    CursorState state_{};

    float targetX_ = 0.5f;
    float targetY_ = 0.5f;
    float velX_ = 0.0f;
    float velY_ = 0.0f;
    float scaleVel_ = 0.0f;
    float trailAccum_ = 0.0f;
    bool suppressed_ = false;
    bool pendingClick_ = false;
    float pendingClickX_ = 0.5f;
    float pendingClickY_ = 0.5f;

    std::array<TrailPoint, kMaxTrail> trail_{};
    int trailCount_ = 0;
    std::array<RippleEvent, kMaxRipples> ripples_{};
    int nextRipple_ = 0;
};

}
