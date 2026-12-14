#include <jni.h>
#include <android/native_window_jni.h>

#include "gl_compositor.h"

using namespace prismrec;

namespace {
GlCompositor* fromHandle(jlong handle) {
    return reinterpret_cast<GlCompositor*>(handle);
}
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeCreate(JNIEnv*, jclass) {
    auto* engine = new GlCompositor();
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT jint JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeInitSurface(
    JNIEnv* env, jclass, jlong handle, jobject surface, jint width, jint height) {
    auto* engine = fromHandle(handle);
    if (!engine || !surface) return -1;
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) return -1;
    return engine->init(window, width, height);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    if (engine) {
        engine->release();
        delete engine;
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeUpdateCursorSettings(
    JNIEnv*, jclass, jlong handle, jboolean enabled, jint style, jfloat sizePx,
    jfloat springSpeed, jboolean clickRipple, jboolean swipeTrail,
    jboolean shadowEnabled, jint accentArgb) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    CursorSettings s;
    s.enabled = enabled == JNI_TRUE;
    s.style = style;
    s.sizePx = sizePx;
    s.springSpeed = springSpeed;
    s.clickRipple = clickRipple == JNI_TRUE;
    s.swipeTrail = swipeTrail == JNI_TRUE;
    s.shadowEnabled = shadowEnabled == JNI_TRUE;
    s.accentColorArgb = static_cast<uint32_t>(accentArgb);
    engine->updateCursorSettings(s);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeUpdateZoomSettings(
    JNIEnv*, jclass, jlong handle, jboolean enabled, jfloat targetScale,
    jfloat smoothSpeed, jfloat idleResetSec, jboolean followCursor) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    ZoomSettings s;
    s.autoZoomEnabled = enabled == JNI_TRUE;
    s.targetScale = targetScale;
    s.smoothSpeed = smoothSpeed;
    s.idleResetSec = idleResetSec;
    s.followCursor = followCursor == JNI_TRUE;
    engine->updateZoomSettings(s);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeUpdateCanvasSettings(
    JNIEnv*, jclass, jlong handle, jboolean enabled, jfloat padding,
    jfloat cornerRadius, jint themeIndex) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    CanvasSettings s;
    s.enabled = enabled == JNI_TRUE;
    s.padding = padding;
    s.cornerRadius = cornerRadius;
    s.themeIndex = themeIndex;
    engine->updateCanvasSettings(s);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeSetPillEraseMask(
    JNIEnv*, jclass, jlong handle, jboolean enabled, jfloat cx, jfloat cy,
    jfloat rx, jfloat ry, jfloat alpha) {
    if (auto* engine = fromHandle(handle)) {
        engine->setPillEraseMask(enabled == JNI_TRUE, cx, cy, rx, ry, alpha);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeSetCursorSuppressed(
    JNIEnv*, jclass, jlong handle, jboolean suppressed) {
    if (auto* engine = fromHandle(handle)) {
        engine->setCursorSuppressed(suppressed == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeSetHardwareMouseActive(
    JNIEnv*, jclass, jlong handle, jboolean active) {
    if (auto* engine = fromHandle(handle)) {
        engine->setHardwareMouseActive(active == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeOnPointerHover(
    JNIEnv*, jclass, jlong handle, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) {
        engine->onPointerHover(nx, ny);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeSetCursorBitmap(
    JNIEnv* env, jclass, jlong handle, jint shapeSlot, jbyteArray rgba, jint width, jint height) {
    auto* engine = fromHandle(handle);
    if (!engine || !rgba || width <= 0 || height <= 0) return;
    jsize len = env->GetArrayLength(rgba);
    if (len < width * height * 4) return;
    jbyte* ptr = env->GetByteArrayElements(rgba, nullptr);
    if (!ptr) return;
    engine->setCursorBitmap(shapeSlot, reinterpret_cast<const uint8_t*>(ptr), width, height);
    env->ReleaseByteArrayElements(rgba, ptr, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeSetCursorShape(
    JNIEnv*, jclass, jlong handle, jint shape) {
    if (auto* engine = fromHandle(handle)) {
        engine->setCursorShape(shape);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeOnTouchDown(
    JNIEnv*, jclass, jlong handle, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) engine->onTouchDown(nx, ny);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeOnTouchMove(
    JNIEnv*, jclass, jlong handle, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) engine->onTouchMove(nx, ny);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeOnTouchUp(
    JNIEnv*, jclass, jlong handle, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) engine->onTouchUp(nx, ny);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeOnElementFocus(
    JNIEnv*, jclass, jlong handle, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) engine->onElementFocus(nx, ny);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeToggleManualZoom(
    JNIEnv*, jclass, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->toggleManualZoom();
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeBeginStroke(
    JNIEnv*, jclass, jlong handle, jint tool, jint colorArgb,
    jfloat widthPx, jfloat laserFadeSec, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) {
        engine->beginStroke(tool, static_cast<uint32_t>(colorArgb), widthPx, laserFadeSec, nx, ny);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeAppendStrokePoint(
    JNIEnv*, jclass, jlong handle, jfloat nx, jfloat ny) {
    if (auto* engine = fromHandle(handle)) engine->appendStrokePoint(nx, ny);
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeEndStroke(
    JNIEnv*, jclass, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->endStroke();
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeUndoStroke(
    JNIEnv*, jclass, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->undoStroke();
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeClearStrokes(
    JNIEnv*, jclass, jlong handle) {
    if (auto* engine = fromHandle(handle)) engine->clearStrokes();
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeAddBlurRect(
    JNIEnv*, jclass, jlong handle, jfloat left, jfloat top,
    jfloat right, jfloat bottom, jboolean autoPassword) {
    if (auto* engine = fromHandle(handle)) {
        engine->addBlurRect(left, top, right, bottom, autoPassword == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeClearBlurRects(
    JNIEnv*, jclass, jlong handle, jboolean onlyAutoPassword) {
    if (auto* engine = fromHandle(handle)) {
        engine->clearBlurRects(onlyAutoPassword == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeRenderFrame(
    JNIEnv* env, jclass, jlong handle, jfloatArray texMatrix,
    jlong presentationTimeNs, jfloat dtSec) {
    auto* engine = fromHandle(handle);
    if (!engine || !texMatrix) return;
    jfloat mat[16];
    env->GetFloatArrayRegion(texMatrix, 0, 16, mat);
    engine->renderFrame(mat, static_cast<int64_t>(presentationTimeNs), dtSec);
}

JNIEXPORT jfloat JNICALL
Java_com_suvo_prismrec_core_NativeEngine_nativeGetCurrentZoom(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    return engine ? engine->currentZoom() : 1.0f;
}

}
