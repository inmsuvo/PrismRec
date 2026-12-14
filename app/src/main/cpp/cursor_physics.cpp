#include "cursor_physics.h"

#include <algorithm>
#include <cmath>

namespace prismrec {

namespace {
float clamp01(float v) {
    return std::max(0.0f, std::min(1.0f, v));
}
}

CursorPhysics::CursorPhysics() {
    reset();
}

void CursorPhysics::reset() {
    state_ = CursorState{};
    targetX_ = 0.5f;
    targetY_ = 0.5f;
    velX_ = 0.0f;
    velY_ = 0.0f;
    scaleVel_ = 0.0f;
    trailAccum_ = 0.0f;
    suppressed_ = false;
    pendingClick_ = false;
    trailCount_ = 0;
    nextRipple_ = 0;
    for (auto& r : ripples_) {
        r.active = false;
        r.progress = 1.0f;
    }
}

void CursorPhysics::updateSettings(const CursorSettings& settings) {
    settings_ = settings;
}

void CursorPhysics::setSuppressed(bool suppressed) {
    suppressed_ = suppressed;
    if (suppressed_) {
        pendingClick_ = false;
        state_.pressed = false;
    }
}

void CursorPhysics::onTouchDown(float normX, float normY) {
    if (suppressed_) return;
    float nx = clamp01(normX);
    float ny = clamp01(normY);
    if (!state_.visible) {
        state_.x = nx;
        state_.y = ny;
        state_.visible = true;
    }
    targetX_ = nx;
    targetY_ = ny;
    state_.pressed = true;
    if (settings_.clickRipple) {
        float dist = std::hypot(state_.x - nx, state_.y - ny);
        if (dist <= 0.025f) {
            spawnRipple(state_.x, state_.y);
            pendingClick_ = false;
        } else {
            pendingClick_ = true;
            pendingClickX_ = nx;
            pendingClickY_ = ny;
        }
    }
}

void CursorPhysics::onTouchMove(float normX, float normY) {
    if (suppressed_) return;
    float nx = clamp01(normX);
    float ny = clamp01(normY);
    if (!state_.visible) {
        state_.x = nx;
        state_.y = ny;
        state_.visible = true;
    }
    if (pendingClick_ && std::hypot(nx - pendingClickX_, ny - pendingClickY_) > 0.035f) {
        pendingClick_ = false;
    }
    targetX_ = nx;
    targetY_ = ny;
    state_.pressed = true;
}

void CursorPhysics::onTouchUp(float normX, float normY) {
    if (suppressed_) {
        state_.pressed = false;
        pendingClick_ = false;
        return;
    }
    targetX_ = clamp01(normX);
    targetY_ = clamp01(normY);
    state_.pressed = false;
}

void CursorPhysics::onPointerHover(float normX, float normY) {
    if (suppressed_) return;
    float nx = clamp01(normX);
    float ny = clamp01(normY);
    if (!state_.visible) {
        state_.x = nx;
        state_.y = ny;
        state_.visible = true;
    }
    targetX_ = nx;
    targetY_ = ny;
}

void CursorPhysics::onElementFocus(float normX, float normY) {
    if (suppressed_) return;
    float nx = clamp01(normX);
    float ny = clamp01(normY);
    if (!state_.visible) {
        state_.x = nx;
        state_.y = ny;
        state_.visible = true;
    }
    targetX_ = nx;
    targetY_ = ny;
    if (settings_.clickRipple) {
        pendingClick_ = true;
        pendingClickX_ = nx;
        pendingClickY_ = ny;
    }
}

void CursorPhysics::spawnRipple(float x, float y) {
    RippleEvent& r = ripples_[nextRipple_];
    r.x = x;
    r.y = y;
    r.progress = 0.0f;
    r.active = true;
    nextRipple_ = (nextRipple_ + 1) % kMaxRipples;
}

void CursorPhysics::pushTrail(float x, float y) {
    if (trailCount_ < kMaxTrail) {
        trail_[trailCount_++] = TrailPoint{x, y, 0.0f};
    } else {
        for (int i = 1; i < kMaxTrail; ++i) {
            trail_[i - 1] = trail_[i];
        }
        trail_[kMaxTrail - 1] = TrailPoint{x, y, 0.0f};
    }
}

void CursorPhysics::step(float dtSec) {
    if (!state_.visible) {
        return;
    }
    float dt = std::max(0.001f, std::min(dtSec, 0.05f));

    float targetAlpha = suppressed_ ? 0.0f : 1.0f;
    float fadeRate = suppressed_ ? 14.0f : 10.0f;
    state_.alpha += (targetAlpha - state_.alpha) * std::min(1.0f, dt * fadeRate);
    if (state_.alpha < 0.005f) state_.alpha = 0.0f;
    if (state_.alpha > 0.995f) state_.alpha = 1.0f;

    float omega = std::max(6.0f, std::min(settings_.springSpeed, 40.0f));
    if (state_.pressed) {
        omega *= 1.35f;
    }

    float f = 1.0f + 2.0f * dt * omega;
    float oo = omega * omega;
    float hoo = dt * oo;
    float hhoo = dt * hoo;
    float detInv = 1.0f / (f + hhoo);

    float detX = f * state_.x + dt * velX_ + hhoo * targetX_;
    float detVx = velX_ + hoo * (targetX_ - state_.x);
    state_.x = clamp01(detX * detInv);
    velX_ = detVx * detInv;

    float detY = f * state_.y + dt * velY_ + hhoo * targetY_;
    float detVy = velY_ + hoo * (targetY_ - state_.y);
    state_.y = clamp01(detY * detInv);
    velY_ = detVy * detInv;

    if (pendingClick_ && !suppressed_) {
        float dist = std::hypot(state_.x - pendingClickX_, state_.y - pendingClickY_);
        if (dist <= 0.022f) {
            spawnRipple(state_.x, state_.y);
            pendingClick_ = false;
        }
    }

    float targetTilt = std::max(-0.22f, std::min(0.22f, velX_ * 0.14f));
    state_.tiltRad += (targetTilt - state_.tiltRad) * std::min(1.0f, dt * 14.0f);

    float targetScale = state_.pressed ? 0.84f : 1.0f;
    float sOmega = 24.0f;
    float sf = 1.0f + 2.0f * dt * sOmega;
    float shoo = dt * sOmega * sOmega;
    float shhoo = dt * shoo;
    float sDetInv = 1.0f / (sf + shhoo);
    state_.scale = (sf * state_.scale + dt * scaleVel_ + shhoo * targetScale) * sDetInv;
    scaleVel_ = (scaleVel_ + shoo * (targetScale - state_.scale)) * sDetInv;

    float speed = std::hypot(velX_, velY_);
    if (settings_.swipeTrail && !suppressed_ && state_.alpha > 0.35f && speed > 0.14f) {
        trailAccum_ += dt;
        if (trailAccum_ >= 0.012f) {
            trailAccum_ = 0.0f;
            pushTrail(state_.x, state_.y);
        }
    }

    int writeIdx = 0;
    for (int i = 0; i < trailCount_; ++i) {
        trail_[i].age += dt * 3.4f;
        if (trail_[i].age < 1.0f) {
            trail_[writeIdx++] = trail_[i];
        }
    }
    trailCount_ = writeIdx;

    for (auto& r : ripples_) {
        if (!r.active) continue;
        r.progress += dt * 2.8f;
        if (r.progress >= 1.0f) {
            r.active = false;
            r.progress = 1.0f;
        }
    }
}

}
