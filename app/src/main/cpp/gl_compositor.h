#pragma once

#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>
#include <android/native_window.h>

#include <cstdint>
#include <mutex>
#include <vector>

#include "cursor_physics.h"
#include "zoom_camera.h"

namespace prismrec {

struct CanvasSettings {
    bool enabled = false;
    float padding = 0.055f;
    float cornerRadius = 0.032f;
    int themeIndex = 0;
};

struct BlurRect {
    float left = 0.0f;
    float top = 0.0f;
    float right = 0.0f;
    float bottom = 0.0f;
    bool autoPassword = false;
};

struct StrokePoint {
    float x = 0.0f;
    float y = 0.0f;
};

struct DrawStroke {
    int tool = 0;
    uint32_t colorArgb = 0xFFFF3B5C;
    float widthPx = 8.0f;
    float ageSec = 0.0f;
    float maxAgeSec = 0.0f;
    std::vector<StrokePoint> points;
};

class GlCompositor {
public:
    GlCompositor();
    ~GlCompositor();

    int init(ANativeWindow* window, int width, int height);
    void release();

    void updateCursorSettings(const CursorSettings& s);
    void updateZoomSettings(const ZoomSettings& s);
    void updateCanvasSettings(const CanvasSettings& s);
    void setPillEraseMask(bool enabled, float cx, float cy, float rx, float ry, float alpha);
    void setCursorSuppressed(bool suppressed);
    void setCursorBitmap(int shapeSlot, const uint8_t* rgba, int width, int height);
    void setCursorShape(int shape);
    void setHardwareMouseActive(bool active);
    void onPointerHover(float nx, float ny);

    void onTouchDown(float nx, float ny);
    void onTouchMove(float nx, float ny);
    void onTouchUp(float nx, float ny);
    void onElementFocus(float nx, float ny);
    void toggleManualZoom();

    void beginStroke(int tool, uint32_t colorArgb, float widthPx, float laserFadeSec, float nx, float ny);
    void appendStrokePoint(float nx, float ny);
    void endStroke();
    void undoStroke();
    void clearStrokes();

    void addBlurRect(float left, float top, float right, float bottom, bool autoPassword);
    void clearBlurRects(bool onlyAutoPassword);

    void renderFrame(const float* texMatrix16, int64_t presentationTimeNs, float dtSec);

    GLuint oesTextureId() const { return oesTexId_; }
    float currentZoom() const;
    float currentCursorX() const;
    float currentCursorY() const;

private:
    bool initEgl(ANativeWindow* window);
    bool initShaders();
    GLuint compileShader(GLenum type, const char* src);
    GLuint linkProgram(const char* vertSrc, const char* fragSrc);

    void drawScreenPass(const float* texMatrix16, const ZoomViewport& vp,
                        const CanvasSettings& canvas, const std::vector<BlurRect>& blurs);
    void drawAnnotationsPass(const ZoomViewport& vp, const CanvasSettings& canvas, float dtSec);
    void drawCursorPass(const ZoomViewport& vp, const CanvasSettings& canvas);

    void mapScreenToOutput(float sx, float sy, const ZoomViewport& vp,
                           const CanvasSettings& canvas, float& outX, float& outY) const;
    void drawRibbon(const std::vector<StrokePoint>& pts, float halfWidthNdcX, float halfWidthNdcY,
                    float r, float g, float b, float a, const ZoomViewport& vp,
                    const CanvasSettings& canvas);

    ANativeWindow* window_ = nullptr;
    EGLDisplay eglDisplay_ = EGL_NO_DISPLAY;
    EGLContext eglContext_ = EGL_NO_CONTEXT;
    EGLSurface eglSurface_ = EGL_NO_SURFACE;
    PFNEGLPRESENTATIONTIMEANDROIDPROC eglPresentationTimeFn_ = nullptr;

    int width_ = 1080;
    int height_ = 1920;
    GLuint oesTexId_ = 0;
    GLuint cursorTexIds_[3] = {0, 0, 0};
    std::vector<uint8_t> pendingCursorRgba_[3];
    int pendingCursorW_[3] = {0, 0, 0};
    int pendingCursorH_[3] = {0, 0, 0};
    bool cursorTexDirty_[3] = {false, false, false};
    int cursorShape_ = 0;

    GLuint screenProg_ = 0;
    GLuint solidProg_ = 0;
    GLuint cursorProg_ = 0;
    GLuint quadVbo_ = 0;
    GLuint dynamicVbo_ = 0;

    mutable std::mutex mutex_;
    CursorPhysics cursor_;
    ZoomCamera zoom_;
    CanvasSettings canvas_{};
    std::vector<DrawStroke> strokes_;
    std::vector<BlurRect> blurRects_;
    float touchDownX_ = 0.5f;
    float touchDownY_ = 0.5f;
    bool isDraggingGesture_ = false;
    bool hardwareMouseActive_ = false;
    bool pillEraseEnabled_ = false;
    float pillCx_ = 0.5f;
    float pillCy_ = 0.5f;
    float pillRx_ = 0.04f;
    float pillRy_ = 0.02f;
    float pillAlpha_ = 0.42f;
};

}
