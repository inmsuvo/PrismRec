#include "gl_compositor.h"

#include <GLES2/gl2ext.h>
#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <cstring>

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "PrismRecGL", __VA_ARGS__)

namespace prismrec {

namespace {

constexpr const char* kScreenVert = R"(#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vOutUv;
void main() {
    vOutUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

constexpr const char* kScreenFrag = R"(#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;

in vec2 vOutUv;
out vec4 fragColor;

uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform vec2 uResolution;
uniform float uZoom;
uniform vec2 uZoomCenter;

uniform int uCanvasEnabled;
uniform float uCanvasPadding;
uniform float uCornerRadius;
uniform vec3 uBgTop;
uniform vec3 uBgBottom;

uniform int uBlurCount;
uniform vec4 uBlurRects[8];

uniform int uPillEraseEnabled;
uniform vec4 uPillEraseEllipse;
uniform float uPillEraseAlpha;

float sdRoundBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

vec4 sampleScreen(vec2 screenUv) {
    vec2 st = vec2(screenUv.x, 1.0 - screenUv.y);
    vec4 transformed = uTexMatrix * vec4(st, 0.0, 1.0);
    return texture(uTex, transformed.xy);
}

vec4 sampleBlurred(vec2 screenUv) {
    vec2 cell = vec2(0.014, 0.014 * (uResolution.x / max(1.0, uResolution.y)));
    vec2 q = floor(screenUv / cell) * cell + cell * 0.5;
    vec4 acc = vec4(0.0);
    for (int ix = -1; ix <= 1; ++ix) {
        for (int iy = -1; iy <= 1; ++iy) {
            vec2 off = vec2(float(ix), float(iy)) * cell * 0.65;
            acc += sampleScreen(clamp(q + off, vec2(0.0), vec2(1.0)));
        }
    }
    return acc / 9.0;
}

void main() {
    vec2 screenUv = vOutUv;
    float frameMask = 1.0;
    vec3 bg = mix(uBgTop, uBgBottom, clamp(vOutUv.y * 0.85 + vOutUv.x * 0.25, 0.0, 1.0));

    if (uCanvasEnabled == 1) {
        float pad = clamp(uCanvasPadding, 0.01, 0.16);
        vec2 innerUv = (vOutUv - vec2(pad)) / (1.0 - 2.0 * pad);
        float aspect = uResolution.x / max(1.0, uResolution.y);
        vec2 p = (vOutUv - 0.5) * vec2(aspect, 1.0);
        vec2 halfBox = vec2(0.5 - pad) * vec2(aspect, 1.0);
        float rad = uCornerRadius * min(aspect, 1.0);

        float d = sdRoundBox(p, halfBox, rad);
        float shadowD = sdRoundBox(p - vec2(0.0, 0.012), halfBox, rad);
        float shadow = exp(-max(shadowD, 0.0) * 28.0) * 0.45;
        bg = mix(bg, vec3(0.02, 0.025, 0.04), shadow);

        float aa = 1.5 / max(1.0, min(uResolution.x, uResolution.y));
        frameMask = 1.0 - smoothstep(-aa, aa, d);
        screenUv = clamp(innerUv, vec2(0.0), vec2(1.0));
    }

    vec2 zoomedUv = (screenUv - vec2(0.5)) / max(1.0, uZoom) + uZoomCenter;
    zoomedUv = clamp(zoomedUv, vec2(0.0), vec2(1.0));

    bool inBlur = false;
    for (int i = 0; i < 8; ++i) {
        if (i >= uBlurCount) break;
        vec4 r = uBlurRects[i];
        if (zoomedUv.x >= r.x && zoomedUv.x <= r.z && zoomedUv.y >= r.y && zoomedUv.y <= r.w) {
            inBlur = true;
            break;
        }
    }

    vec4 content = inBlur ? sampleBlurred(zoomedUv) : sampleScreen(zoomedUv);
    if (uPillEraseEnabled == 1 && !inBlur && uPillEraseAlpha > 0.05 && uPillEraseAlpha < 0.85) {
        vec2 dp = (zoomedUv - uPillEraseEllipse.xy) / max(vec2(0.0001), uPillEraseEllipse.zw);
        float d2 = dot(dp, dp);
        if (d2 <= 1.04) {
            float edge = smoothstep(1.04, 0.92, d2);
            float effA = uPillEraseAlpha * edge;
            vec3 pillRgb = vec3(1.0, 0.3216, 0.1059);
            content.rgb = clamp((content.rgb - pillRgb * effA) / max(0.05, 1.0 - effA), 0.0, 1.0);
        }
    }
    vec3 finalRgb = mix(bg, content.rgb, frameMask);
    fragColor = vec4(finalRgb, 1.0);
}
)";

constexpr const char* kScreenVertEs2 = R"(
attribute vec2 aPos;
attribute vec2 aUv;
varying vec2 vOutUv;
void main() {
    vOutUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

constexpr const char* kScreenFragEs2 = R"(
#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 vOutUv;
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform float uZoom;
uniform vec2 uZoomCenter;
void main() {
    vec2 zoomedUv = clamp((vOutUv - vec2(0.5)) / max(1.0, uZoom) + uZoomCenter, vec2(0.0), vec2(1.0));
    vec2 st = vec2(zoomedUv.x, 1.0 - zoomedUv.y);
    vec4 transformed = uTexMatrix * vec4(st, 0.0, 1.0);
    gl_FragColor = texture2D(uTex, transformed.xy);
}
)";

constexpr const char* kSolidVert = R"(#version 300 es
layout(location = 0) in vec2 aPos;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

constexpr const char* kSolidFrag = R"(#version 300 es
precision mediump float;
uniform vec4 uColor;
out vec4 fragColor;
void main() {
    fragColor = uColor;
}
)";

constexpr const char* kCursorVert = R"(#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

constexpr const char* kCursorFrag = R"(#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform vec2 uResolution;
uniform vec2 uCursorPos;
uniform float uCursorSize;
uniform float uCursorScale;
uniform float uCursorTilt;
uniform int uCursorStyle;
uniform int uShadowEnabled;
uniform vec3 uAccent;
uniform int uRippleCount;
uniform vec3 uRipples[4];
uniform int uTrailCount;
uniform vec3 uTrail[24];
uniform sampler2D uCursorTex;
uniform int uHasCursorTex;
uniform float uCursorAlpha;
uniform int uHideCursorBody;
uniform int uCursorShape;

float sdSegment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(0.00001, dot(ba, ba)), 0.0, 1.0);
    return length(pa - ba * h);
}

float sdTriangle(vec2 p, vec2 p0, vec2 p1, vec2 p2) {
    vec2 e0 = p1 - p0, e1 = p2 - p1, e2 = p0 - p2;
    vec2 v0 = p - p0, v1 = p - p1, v2 = p - p2;
    vec2 pq0 = v0 - e0 * clamp(dot(v0, e0) / dot(e0, e0), 0.0, 1.0);
    vec2 pq1 = v1 - e1 * clamp(dot(v1, e1) / dot(e1, e1), 0.0, 1.0);
    vec2 pq2 = v2 - e2 * clamp(dot(v2, e2) / dot(e2, e2), 0.0, 1.0);
    float s = sign(e0.x * e2.y - e0.y * e2.x);
    vec2 d = min(min(vec2(dot(pq0, pq0), s * (v0.x * e0.y - v0.y * e0.x)),
                     vec2(dot(pq1, pq1), s * (v1.x * e1.y - v1.y * e1.x))),
                     vec2(dot(pq2, pq2), s * (v2.x * e2.y - v2.y * e2.x)));
    return -sqrt(d.x) * sign(d.y);
}

float sdArrow(vec2 p) {
    float head = sdTriangle(p, vec2(0.0, 0.0), vec2(0.0, 0.86), vec2(0.62, 0.58));
    float notch = sdTriangle(p, vec2(0.24, 0.62), vec2(0.0, 0.86), vec2(0.62, 0.58));
    float body = max(head, -notch);
    float tail = sdSegment(p, vec2(0.24, 0.58), vec2(0.44, 0.96)) - 0.065;
    return min(body, tail);
}

void main() {
    vec2 px = vUv * uResolution;
    vec4 outCol = vec4(0.0);

    for (int i = 0; i < 24; ++i) {
        if (i >= uTrailCount) break;
        vec2 tp = uTrail[i].xy * uResolution;
        float age = uTrail[i].z;
        float rad = max(2.2, uCursorSize * 0.16 * (1.0 - age));
        float d = length(px - tp) - rad;
        float a = (1.0 - smoothstep(-1.2, 1.2, d)) * (1.0 - age) * 0.24;
        vec3 trailCol = (uCursorStyle == 0) ? vec3(0.95, 0.96, 0.98) : uAccent;
        outCol.rgb = mix(outCol.rgb, trailCol, a);
        outCol.a = max(outCol.a, a);
    }

    for (int i = 0; i < 4; ++i) {
        if (i >= uRippleCount) break;
        vec2 rp = uRipples[i].xy * uResolution;
        float prog = clamp(uRipples[i].z, 0.0, 1.0);
        float ease = 1.0 - pow(1.0 - prog, 3.0);
        float fade = (1.0 - prog) * (1.0 - prog);
        vec2 dxy = px - rp;
        float dist = length(dxy);

        float glowR = mix(uCursorSize * 0.16, uCursorSize * 0.68, ease);
        float glow = exp(-(dist * dist) / max(1.0, glowR * glowR * 0.42)) * fade * 0.40;

        float ringR = mix(uCursorSize * 0.14, uCursorSize * 0.90, ease);
        float ringW = mix(3.0, 0.8, prog);
        float ringMask = (1.0 - smoothstep(-1.0, 1.4, abs(dist - ringR) - ringW)) * fade * 0.78;

        float sparkStart = mix(uCursorSize * 0.18, uCursorSize * 0.66, ease);
        float sparkLen = mix(uCursorSize * 0.20, uCursorSize * 0.07, prog);
        vec2 ad = abs(dxy);
        float diagProj = (ad.x + ad.y) * 0.70710678;
        float diagPerp = abs(ad.x - ad.y) * 0.70710678;
        float along = diagProj - clamp(diagProj, sparkStart, sparkStart + sparkLen);
        float sparkDist = length(vec2(along, diagPerp)) - mix(1.7, 0.7, prog);
        float sparkMask = (1.0 - smoothstep(-0.8, 1.0, sparkDist)) * fade * 0.68;

        vec3 baseTint = (uCursorStyle == 0) ? vec3(0.94, 0.96, 1.0) : uAccent;
        vec3 glowCol = mix(baseTint, vec3(1.0, 1.0, 1.0), 0.45);
        vec3 crispCol = mix(baseTint, vec3(1.0, 1.0, 1.0), 0.72);
        float burstA = clamp(glow * 0.75 + ringMask * 0.85 + sparkMask * 0.85, 0.0, 1.0);
        vec3 burstRgb = mix(glowCol, crispCol, clamp(ringMask + sparkMask, 0.0, 1.0));
        outCol.rgb = mix(outCol.rgb, burstRgb, burstA);
        outCol.a = max(outCol.a, burstA);
    }

    if (uHideCursorBody == 0) {
    vec2 cPos = uCursorPos * uResolution;
    float sz = max(20.0, uCursorSize * uCursorScale);
    vec2 rel = (px - cPos) / sz;

    float cs = cos(uCursorTilt);
    float sn = sin(uCursorTilt);
    mat2 rot = mat2(cs, -sn, sn, cs);
    vec2 p = rot * rel;

    if (uCursorStyle == 0 && uHasCursorTex == 1) {
        vec2 sampleP = (uCursorShape == 1) ? rel : p;
        vec2 hotspot = vec2(4.037 / 26.0, 4.037 / 26.0);
        float texScale = 1.00;
        if (uCursorShape == 1) {
            hotspot = vec2(0.5, 0.5);
            texScale = 0.92;
        } else if (uCursorShape == 2) {
            hotspot = vec2(10.5 / 26.0, 3.5 / 26.0);
            texScale = 0.98;
        }
        vec2 texUv = (sampleP / texScale) + hotspot;
        if (texUv.x >= 0.0 && texUv.x <= 1.0 && texUv.y >= 0.0 && texUv.y <= 1.0) {
            vec4 texCol = texture(uCursorTex, texUv);
            float ta = clamp(texCol.a, 0.0, 1.0);
            vec3 texRgb = (ta > 0.004) ? clamp(texCol.rgb / ta, 0.0, 1.0) : vec3(0.0);
            outCol.rgb = mix(outCol.rgb, texRgb, ta);
            outCol.a = max(outCol.a, ta);
        }
    } else if (uCursorStyle == 0 || uCursorStyle == 1) {
        if (uCursorStyle == 1) {
            p *= 1.05;
        }
        if (uShadowEnabled == 1) {
            float ds = sdArrow(p - vec2(0.06, 0.08));
            float sh = (1.0 - smoothstep(-0.02, 0.14, ds)) * 0.42;
            outCol = vec4(mix(outCol.rgb, vec3(0.0), sh), max(outCol.a, sh));
        }
        float d = sdArrow(p);
        float borderW = 0.055;
        float outerMask = 1.0 - smoothstep(-0.015, 0.015, d - borderW);
        float innerMask = 1.0 - smoothstep(-0.015, 0.015, d);
        vec3 fillCol = (uCursorStyle == 1) ? uAccent : vec3(1.0);
        vec3 borderCol = vec3(0.05, 0.06, 0.09);
        vec3 cursorRgb = mix(borderCol, fillCol, innerMask);
        outCol.rgb = mix(outCol.rgb, cursorRgb, outerMask);
        outCol.a = max(outCol.a, outerMask);
    } else if (uCursorStyle == 2) {
        float dist = length(rel);
        float ring = abs(dist - 0.36) - 0.055;
        float dotD = dist - 0.11;
        float ringA = 1.0 - smoothstep(-0.02, 0.02, ring);
        float dotA = 1.0 - smoothstep(-0.02, 0.02, dotD);
        float fillA = (1.0 - smoothstep(-0.02, 0.02, dist - 0.36)) * 0.22;
        float totalA = max(max(ringA, dotA), fillA);
        vec3 col = mix(uAccent, vec3(1.0), dotA);
        outCol.rgb = mix(outCol.rgb, col, totalA);
        outCol.a = max(outCol.a, totalA);
    } else {
        float dist = length(rel);
        if (uShadowEnabled == 1) {
            float ds = length(rel - vec2(0.04, 0.06)) - 0.28;
            float sh = (1.0 - smoothstep(-0.02, 0.12, ds)) * 0.38;
            outCol = vec4(mix(outCol.rgb, vec3(0.0), sh), max(outCol.a, sh));
        }
        float outerM = 1.0 - smoothstep(-0.02, 0.02, dist - 0.30);
        float innerM = 1.0 - smoothstep(-0.02, 0.02, dist - 0.24);
        vec3 col = mix(vec3(0.06, 0.07, 0.1), vec3(1.0), innerM);
        outCol.rgb = mix(outCol.rgb, col, outerM);
        outCol.a = max(outCol.a, outerM);
    }
    }

    outCol.a *= clamp(uCursorAlpha, 0.0, 1.0);
    fragColor = outCol;
}
)";

void argbToRgba(uint32_t argb, float& r, float& g, float& b, float& a) {
    a = ((argb >> 24) & 0xFF) / 255.0f;
    r = ((argb >> 16) & 0xFF) / 255.0f;
    g = ((argb >> 8) & 0xFF) / 255.0f;
    b = (argb & 0xFF) / 255.0f;
}

void themeColors(int themeIndex, float top[3], float bot[3]) {
    switch (themeIndex) {
        case 1:
            top[0] = 0.09f; top[1] = 0.14f; top[2] = 0.16f;
            bot[0] = 0.04f; bot[1] = 0.21f; bot[2] = 0.24f;
            break;
        case 2:
            top[0] = 0.24f; top[1] = 0.10f; top[2] = 0.08f;
            bot[0] = 0.11f; bot[1] = 0.07f; bot[2] = 0.07f;
            break;
        case 3:
            top[0] = 0.16f; top[1] = 0.16f; top[2] = 0.15f;
            bot[0] = 0.08f; bot[1] = 0.08f; bot[2] = 0.07f;
            break;
        default:
            top[0] = 0.12f; top[1] = 0.11f; top[2] = 0.10f;
            bot[0] = 0.06f; bot[1] = 0.06f; bot[2] = 0.05f;
            break;
    }
}

}

GlCompositor::GlCompositor() = default;

GlCompositor::~GlCompositor() {
    release();
}

int GlCompositor::init(ANativeWindow* window, int width, int height) {
    release();
    width_ = width;
    height_ = height;
    window_ = window;

    if (!initEgl(window)) {
        release();
        return -2;
    }
    if (!initShaders()) {
        release();
        return -6;
    }

    glGenTextures(1, &oesTexId_);
    glBindTexture(GL_TEXTURE_EXTERNAL_OES, oesTexId_);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glBindTexture(GL_TEXTURE_EXTERNAL_OES, 0);

    static const float kQuad[] = {
        -1.0f, -1.0f, 0.0f, 1.0f,
         1.0f, -1.0f, 1.0f, 1.0f,
        -1.0f,  1.0f, 0.0f, 0.0f,
         1.0f,  1.0f, 1.0f, 0.0f
    };
    glGenBuffers(1, &quadVbo_);
    glBindBuffer(GL_ARRAY_BUFFER, quadVbo_);
    glBufferData(GL_ARRAY_BUFFER, sizeof(kQuad), kQuad, GL_STATIC_DRAW);

    glGenBuffers(1, &dynamicVbo_);
    glBindBuffer(GL_ARRAY_BUFFER, 0);

    glViewport(0, 0, width_, height_);
    return static_cast<int>(oesTexId_);
}

bool GlCompositor::initEgl(ANativeWindow* window) {
    eglDisplay_ = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (eglDisplay_ == EGL_NO_DISPLAY) {
        LOGE("eglGetDisplay failed");
        return false;
    }
    if (!eglInitialize(eglDisplay_, nullptr, nullptr)) {
        LOGE("eglInitialize failed");
        return false;
    }

    const EGLint cfgAttribsPrimary[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_RED_SIZE, 8,
        EGL_GREEN_SIZE, 8,
        EGL_BLUE_SIZE, 8,
        EGL_ALPHA_SIZE, 8,
        EGL_RECORDABLE_ANDROID, 1,
        EGL_NONE
    };
    const EGLint cfgAttribsFallback1[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_RED_SIZE, 8,
        EGL_GREEN_SIZE, 8,
        EGL_BLUE_SIZE, 8,
        EGL_RECORDABLE_ANDROID, 1,
        EGL_NONE
    };
    const EGLint cfgAttribsFallback2[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_RED_SIZE, 8,
        EGL_GREEN_SIZE, 8,
        EGL_BLUE_SIZE, 8,
        EGL_NONE
    };

    EGLConfig config = nullptr;
    EGLint numConfigs = 0;
    if (!eglChooseConfig(eglDisplay_, cfgAttribsPrimary, &config, 1, &numConfigs) || numConfigs < 1) {
        if (!eglChooseConfig(eglDisplay_, cfgAttribsFallback1, &config, 1, &numConfigs) || numConfigs < 1) {
            if (!eglChooseConfig(eglDisplay_, cfgAttribsFallback2, &config, 1, &numConfigs) || numConfigs < 1) {
                LOGE("eglChooseConfig failed on all fallbacks");
                return false;
            }
        }
    }

    const EGLint ctxAttribs[] = {
        EGL_CONTEXT_CLIENT_VERSION, 3,
        EGL_NONE
    };
    eglContext_ = eglCreateContext(eglDisplay_, config, EGL_NO_CONTEXT, ctxAttribs);
    if (eglContext_ == EGL_NO_CONTEXT) {
        LOGE("eglCreateContext failed");
        return false;
    }

    eglSurface_ = eglCreateWindowSurface(eglDisplay_, config, window, nullptr);
    if (eglSurface_ == EGL_NO_SURFACE) {
        LOGE("eglCreateWindowSurface failed");
        return false;
    }

    if (!eglMakeCurrent(eglDisplay_, eglSurface_, eglSurface_, eglContext_)) {
        LOGE("eglMakeCurrent failed");
        return false;
    }

    eglPresentationTimeFn_ = reinterpret_cast<PFNEGLPRESENTATIONTIMEANDROIDPROC>(
        eglGetProcAddress("eglPresentationTimeANDROID"));
    return true;
}

GLuint GlCompositor::compileShader(GLenum type, const char* src) {
    GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &src, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char logBuf[512];
        glGetShaderInfoLog(s, sizeof(logBuf), nullptr, logBuf);
        LOGE("Shader compile error: %s", logBuf);
        glDeleteShader(s);
        return 0;
    }
    return s;
}

GLuint GlCompositor::linkProgram(const char* vertSrc, const char* fragSrc) {
    GLuint vs = compileShader(GL_VERTEX_SHADER, vertSrc);
    GLuint fs = compileShader(GL_FRAGMENT_SHADER, fragSrc);
    if (!vs || !fs) {
        if (vs) glDeleteShader(vs);
        if (fs) glDeleteShader(fs);
        return 0;
    }
    GLuint prog = glCreateProgram();
    glAttachShader(prog, vs);
    glAttachShader(prog, fs);
    glLinkProgram(prog);
    glDeleteShader(vs);
    glDeleteShader(fs);
    GLint ok = 0;
    glGetProgramiv(prog, GL_LINK_STATUS, &ok);
    if (!ok) {
        char logBuf[512];
        glGetProgramInfoLog(prog, sizeof(logBuf), nullptr, logBuf);
        LOGE("Program link error: %s", logBuf);
        glDeleteProgram(prog);
        return 0;
    }
    return prog;
}

bool GlCompositor::initShaders() {
    screenProg_ = linkProgram(kScreenVert, kScreenFrag);
    if (!screenProg_) {
        screenProg_ = linkProgram(kScreenVertEs2, kScreenFragEs2);
    }
    solidProg_ = linkProgram(kSolidVert, kSolidFrag);
    cursorProg_ = linkProgram(kCursorVert, kCursorFrag);
    return screenProg_ != 0 && solidProg_ != 0 && cursorProg_ != 0;
}

void GlCompositor::release() {
    if (eglDisplay_ != EGL_NO_DISPLAY) {
        eglMakeCurrent(eglDisplay_, eglSurface_, eglSurface_, eglContext_);
        if (oesTexId_) { glDeleteTextures(1, &oesTexId_); oesTexId_ = 0; }
        for (int i = 0; i < 3; ++i) {
            if (cursorTexIds_[i]) { glDeleteTextures(1, &cursorTexIds_[i]); cursorTexIds_[i] = 0; }
        }
        if (quadVbo_) { glDeleteBuffers(1, &quadVbo_); quadVbo_ = 0; }
        if (dynamicVbo_) { glDeleteBuffers(1, &dynamicVbo_); dynamicVbo_ = 0; }
        if (screenProg_) { glDeleteProgram(screenProg_); screenProg_ = 0; }
        if (solidProg_) { glDeleteProgram(solidProg_); solidProg_ = 0; }
        if (cursorProg_) { glDeleteProgram(cursorProg_); cursorProg_ = 0; }
        eglMakeCurrent(eglDisplay_, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (eglSurface_ != EGL_NO_SURFACE) {
            eglDestroySurface(eglDisplay_, eglSurface_);
            eglSurface_ = EGL_NO_SURFACE;
        }
        if (eglContext_ != EGL_NO_CONTEXT) {
            eglDestroyContext(eglDisplay_, eglContext_);
            eglContext_ = EGL_NO_CONTEXT;
        }
        eglTerminate(eglDisplay_);
        eglDisplay_ = EGL_NO_DISPLAY;
    }
    if (window_) {
        ANativeWindow_release(window_);
        window_ = nullptr;
    }
}

void GlCompositor::updateCursorSettings(const CursorSettings& s) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.updateSettings(s);
}

void GlCompositor::updateZoomSettings(const ZoomSettings& s) {
    std::lock_guard<std::mutex> lock(mutex_);
    zoom_.updateSettings(s);
}

void GlCompositor::updateCanvasSettings(const CanvasSettings& s) {
    std::lock_guard<std::mutex> lock(mutex_);
    canvas_ = s;
}

void GlCompositor::setPillEraseMask(bool enabled, float cx, float cy, float rx, float ry, float alpha) {
    std::lock_guard<std::mutex> lock(mutex_);
    pillEraseEnabled_ = enabled;
    pillCx_ = cx;
    pillCy_ = cy;
    pillRx_ = rx;
    pillRy_ = ry;
    pillAlpha_ = alpha;
}

void GlCompositor::setHardwareMouseActive(bool active) {
    std::lock_guard<std::mutex> lock(mutex_);
    hardwareMouseActive_ = active;
}

void GlCompositor::onPointerHover(float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.onPointerHover(nx, ny);
}

void GlCompositor::setCursorSuppressed(bool suppressed) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.setSuppressed(suppressed);
    if (suppressed) {
        zoom_.cancelAutoZoom();
    }
}

void GlCompositor::setCursorBitmap(int shapeSlot, const uint8_t* rgba, int width, int height) {
    if (!rgba || width <= 0 || height <= 0 || shapeSlot < 0 || shapeSlot >= 3) return;
    std::lock_guard<std::mutex> lock(mutex_);
    size_t bytes = static_cast<size_t>(width) * static_cast<size_t>(height) * 4u;
    pendingCursorRgba_[shapeSlot].assign(rgba, rgba + bytes);
    pendingCursorW_[shapeSlot] = width;
    pendingCursorH_[shapeSlot] = height;
    cursorTexDirty_[shapeSlot] = true;
}

void GlCompositor::setCursorShape(int shape) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursorShape_ = (shape >= 0 && shape < 3) ? shape : 0;
}

void GlCompositor::onTouchDown(float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.onTouchDown(nx, ny);
    touchDownX_ = nx;
    touchDownY_ = ny;
    isDraggingGesture_ = false;
}

void GlCompositor::onTouchMove(float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.onTouchMove(nx, ny);
    float dx = nx - touchDownX_;
    float dy = ny - touchDownY_;
    if (!isDraggingGesture_ && (dx * dx + dy * dy) > (0.032f * 0.032f)) {
        isDraggingGesture_ = true;
        zoom_.cancelAutoZoom();
    }
}

void GlCompositor::onTouchUp(float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.onTouchUp(nx, ny);
    if (!isDraggingGesture_) {
        zoom_.notifyInteraction(nx, ny);
    }
    isDraggingGesture_ = false;
}

void GlCompositor::onElementFocus(float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    cursor_.onElementFocus(nx, ny);
    zoom_.notifyInteraction(nx, ny);
}

void GlCompositor::toggleManualZoom() {
    std::lock_guard<std::mutex> lock(mutex_);
    const auto& cs = cursor_.state();
    zoom_.toggleManualZoom(cs.visible ? cs.x : 0.5f, cs.visible ? cs.y : 0.5f);
}

void GlCompositor::beginStroke(int tool, uint32_t colorArgb, float widthPx, float laserFadeSec, float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    DrawStroke st;
    st.tool = tool;
    st.colorArgb = colorArgb;
    st.widthPx = widthPx;
    st.ageSec = 0.0f;
    st.maxAgeSec = (tool == 4) ? std::max(0.6f, laserFadeSec) : 0.0f;
    st.points.push_back(StrokePoint{nx, ny});
    strokes_.push_back(std::move(st));
}

void GlCompositor::appendStrokePoint(float nx, float ny) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (strokes_.empty()) return;
    auto& pts = strokes_.back().points;
    if (!pts.empty()) {
        float dx = nx - pts.back().x;
        float dy = ny - pts.back().y;
        if (dx * dx + dy * dy < 0.000015f) return;
    }
    if (strokes_.back().tool == 2 || strokes_.back().tool == 3) {
        if (pts.size() >= 2) {
            pts[1] = StrokePoint{nx, ny};
        } else {
            pts.push_back(StrokePoint{nx, ny});
        }
    } else {
        pts.push_back(StrokePoint{nx, ny});
    }
}

void GlCompositor::endStroke() {}

void GlCompositor::undoStroke() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!strokes_.empty()) {
        strokes_.pop_back();
    }
}

void GlCompositor::clearStrokes() {
    std::lock_guard<std::mutex> lock(mutex_);
    strokes_.clear();
}

void GlCompositor::addBlurRect(float left, float top, float right, float bottom, bool autoPassword) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (blurRects_.size() >= 8) {
        blurRects_.erase(blurRects_.begin());
    }
    blurRects_.push_back(BlurRect{
        std::min(left, right),
        std::min(top, bottom),
        std::max(left, right),
        std::max(top, bottom),
        autoPassword
    });
}

void GlCompositor::clearBlurRects(bool onlyAutoPassword) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!onlyAutoPassword) {
        blurRects_.clear();
    } else {
        blurRects_.erase(
            std::remove_if(blurRects_.begin(), blurRects_.end(),
                           [](const BlurRect& b) { return b.autoPassword; }),
            blurRects_.end());
    }
}

void GlCompositor::mapScreenToOutput(float sx, float sy, const ZoomViewport& vp,
                                     const CanvasSettings& canvas, float& outX, float& outY) const {
    float zx = (sx - vp.centerX) * vp.zoom + 0.5f;
    float zy = (sy - vp.centerY) * vp.zoom + 0.5f;
    if (canvas.enabled) {
        float pad = std::max(0.01f, std::min(0.16f, canvas.padding));
        outX = pad + zx * (1.0f - 2.0f * pad);
        outY = pad + zy * (1.0f - 2.0f * pad);
    } else {
        outX = zx;
        outY = zy;
    }
}

void GlCompositor::renderFrame(const float* texMatrix16, int64_t presentationTimeNs, float dtSec) {
    if (eglDisplay_ == EGL_NO_DISPLAY) return;

    ZoomViewport vp;
    CanvasSettings canvasCopy;
    std::vector<BlurRect> blursCopy;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        cursor_.step(dtSec);
        const auto& cs = cursor_.state();
        zoom_.step(dtSec, cs.x, cs.y, cs.visible);
        vp = zoom_.viewport();
        canvasCopy = canvas_;
        blursCopy = blurRects_;
    }

    glViewport(0, 0, width_, height_);
    glDisable(GL_BLEND);
    drawScreenPass(texMatrix16, vp, canvasCopy, blursCopy);

    glEnable(GL_BLEND);
    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
    drawAnnotationsPass(vp, canvasCopy, dtSec);
    drawCursorPass(vp, canvasCopy);
    glDisable(GL_BLEND);

    if (eglPresentationTimeFn_) {
        eglPresentationTimeFn_(eglDisplay_, eglSurface_, presentationTimeNs);
    }
    eglSwapBuffers(eglDisplay_, eglSurface_);
}

void GlCompositor::drawScreenPass(const float* texMatrix16, const ZoomViewport& vp,
                                  const CanvasSettings& canvas, const std::vector<BlurRect>& blurs) {
    glUseProgram(screenProg_);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_EXTERNAL_OES, oesTexId_);
    glUniform1i(glGetUniformLocation(screenProg_, "uTex"), 0);
    glUniformMatrix4fv(glGetUniformLocation(screenProg_, "uTexMatrix"), 1, GL_FALSE, texMatrix16);
    glUniform2f(glGetUniformLocation(screenProg_, "uResolution"), static_cast<float>(width_), static_cast<float>(height_));
    glUniform1f(glGetUniformLocation(screenProg_, "uZoom"), vp.zoom);
    glUniform2f(glGetUniformLocation(screenProg_, "uZoomCenter"), vp.centerX, vp.centerY);

    glUniform1i(glGetUniformLocation(screenProg_, "uCanvasEnabled"), canvas.enabled ? 1 : 0);
    glUniform1f(glGetUniformLocation(screenProg_, "uCanvasPadding"), canvas.padding);
    glUniform1f(glGetUniformLocation(screenProg_, "uCornerRadius"), canvas.cornerRadius);
    float topC[3], botC[3];
    themeColors(canvas.themeIndex, topC, botC);
    glUniform3fv(glGetUniformLocation(screenProg_, "uBgTop"), 1, topC);
    glUniform3fv(glGetUniformLocation(screenProg_, "uBgBottom"), 1, botC);

    bool eraseOn = false;
    float pcx = 0.5f, pcy = 0.5f, prx = 0.04f, pry = 0.02f, pa = 0.42f;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        eraseOn = pillEraseEnabled_;
        pcx = pillCx_; pcy = pillCy_; prx = pillRx_; pry = pillRy_; pa = pillAlpha_;
    }
    glUniform1i(glGetUniformLocation(screenProg_, "uPillEraseEnabled"), eraseOn ? 1 : 0);
    glUniform4f(glGetUniformLocation(screenProg_, "uPillEraseEllipse"), pcx, pcy, prx, pry);
    glUniform1f(glGetUniformLocation(screenProg_, "uPillEraseAlpha"), pa);

    int bCount = std::min(8, static_cast<int>(blurs.size()));
    glUniform1i(glGetUniformLocation(screenProg_, "uBlurCount"), bCount);
    if (bCount > 0) {
        float rects[32] = {0};
        for (int i = 0; i < bCount; ++i) {
            rects[i * 4 + 0] = blurs[i].left;
            rects[i * 4 + 1] = blurs[i].top;
            rects[i * 4 + 2] = blurs[i].right;
            rects[i * 4 + 3] = blurs[i].bottom;
        }
        glUniform4fv(glGetUniformLocation(screenProg_, "uBlurRects"), bCount, rects);
    }

    glBindBuffer(GL_ARRAY_BUFFER, quadVbo_);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), reinterpret_cast<void*>(0));
    glEnableVertexAttribArray(1);
    glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), reinterpret_cast<void*>(2 * sizeof(float)));
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    glDisableVertexAttribArray(0);
    glDisableVertexAttribArray(1);
    glBindBuffer(GL_ARRAY_BUFFER, 0);
}

void GlCompositor::drawRibbon(const std::vector<StrokePoint>& pts, float halfWidthNdcX, float halfWidthNdcY,
                              float r, float g, float b, float a, const ZoomViewport& vp,
                              const CanvasSettings& canvas) {
    if (pts.size() < 2) return;
    std::vector<float> verts;
    verts.reserve(pts.size() * 4);

    for (size_t i = 0; i < pts.size(); ++i) {
        float ox, oy;
        mapScreenToOutput(pts[i].x, pts[i].y, vp, canvas, ox, oy);
        float cx = ox * 2.0f - 1.0f;
        float cy = 1.0f - oy * 2.0f;

        size_t prevIdx = (i == 0) ? 0 : i - 1;
        size_t nextIdx = (i + 1 < pts.size()) ? i + 1 : i;
        float px0, py0, px1, py1;
        mapScreenToOutput(pts[prevIdx].x, pts[prevIdx].y, vp, canvas, px0, py0);
        mapScreenToOutput(pts[nextIdx].x, pts[nextIdx].y, vp, canvas, px1, py1);

        float dx = (px1 - px0) * static_cast<float>(width_);
        float dy = -(py1 - py0) * static_cast<float>(height_);
        float len = std::hypot(dx, dy);
        float nx = (len > 0.0001f) ? (-dy / len) : 0.0f;
        float ny = (len > 0.0001f) ? (dx / len) : 1.0f;

        verts.push_back(cx + nx * halfWidthNdcX);
        verts.push_back(cy + ny * halfWidthNdcY);
        verts.push_back(cx - nx * halfWidthNdcX);
        verts.push_back(cy - ny * halfWidthNdcY);
    }

    glUseProgram(solidProg_);
    glUniform4f(glGetUniformLocation(solidProg_, "uColor"), r, g, b, a);
    glBindBuffer(GL_ARRAY_BUFFER, dynamicVbo_);
    glBufferData(GL_ARRAY_BUFFER, static_cast<GLsizeiptr>(verts.size() * sizeof(float)), verts.data(), GL_STREAM_DRAW);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 2 * sizeof(float), nullptr);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, static_cast<GLsizei>(verts.size() / 2));
    glDisableVertexAttribArray(0);
    glBindBuffer(GL_ARRAY_BUFFER, 0);
}

void GlCompositor::drawAnnotationsPass(const ZoomViewport& vp, const CanvasSettings& canvas, float dtSec) {
    std::vector<DrawStroke> activeStrokes;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        for (auto it = strokes_.begin(); it != strokes_.end();) {
            if (it->maxAgeSec > 0.0f) {
                it->ageSec += dtSec;
                if (it->ageSec >= it->maxAgeSec) {
                    it = strokes_.erase(it);
                    continue;
                }
            }
            ++it;
        }
        activeStrokes = strokes_;
    }

    if (activeStrokes.empty()) return;

    for (const auto& s : activeStrokes) {
        if (s.points.size() < 2) continue;
        float r, g, b, a;
        argbToRgba(s.colorArgb, r, g, b, a);
        if (s.tool == 1) {
            a *= 0.42f;
        } else if (s.maxAgeSec > 0.0f) {
            a *= std::max(0.0f, 1.0f - (s.ageSec / s.maxAgeSec));
        }

        float wPx = s.widthPx * ((s.tool == 1) ? 2.4f : 1.0f);
        float hwX = wPx / std::max(1.0f, static_cast<float>(width_));
        float hwY = wPx / std::max(1.0f, static_cast<float>(height_));

        if (s.tool == 3 && s.points.size() >= 2) {
            float x0 = s.points.front().x, y0 = s.points.front().y;
            float x1 = s.points.back().x, y1 = s.points.back().y;
            std::vector<StrokePoint> box = {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}, {x0, y0}};
            drawRibbon(box, hwX, hwY, r, g, b, a, vp, canvas);
        } else if (s.tool == 2 && s.points.size() >= 2) {
            StrokePoint p0 = s.points.front();
            StrokePoint p1 = s.points.back();
            drawRibbon({p0, p1}, hwX, hwY, r, g, b, a, vp, canvas);
            float dx = p1.x - p0.x;
            float dy = p1.y - p0.y;
            float len = std::hypot(dx, dy);
            if (len > 0.01f) {
                float ux = dx / len, uy = dy / len;
                float headLen = std::min(0.045f, len * 0.35f);
                StrokePoint leftWing{p1.x - (ux * 0.8f - uy * 0.55f) * headLen,
                                     p1.y - (uy * 0.8f + ux * 0.55f) * headLen};
                StrokePoint rightWing{p1.x - (ux * 0.8f + uy * 0.55f) * headLen,
                                      p1.y - (uy * 0.8f - ux * 0.55f) * headLen};
                drawRibbon({leftWing, p1, rightWing}, hwX, hwY, r, g, b, a, vp, canvas);
            }
        } else {
            drawRibbon(s.points, hwX, hwY, r, g, b, a, vp, canvas);
        }
    }
}

void GlCompositor::drawCursorPass(const ZoomViewport& vp, const CanvasSettings& canvas) {
    CursorState cs;
    CursorSettings cfg;
    std::array<TrailPoint, CursorPhysics::kMaxTrail> trailCopy;
    int tCount = 0;
    std::array<RippleEvent, CursorPhysics::kMaxRipples> ripplesCopy;
    bool hwMouse = false;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        cs = cursor_.state();
        cfg = cursor_.settings();
        trailCopy = cursor_.trail();
        tCount = cursor_.trailCount();
        ripplesCopy = cursor_.ripples();
        hwMouse = hardwareMouseActive_;
    }

    if (!cfg.enabled || !cs.visible || cs.alpha <= 0.005f) return;
    if (hwMouse) {
        tCount = 0;
    }

    int activeShape = 0;
    for (int slot = 0; slot < 3; ++slot) {
        std::vector<uint8_t> uploadBuf;
        int upW = 0, upH = 0;
        {
            std::lock_guard<std::mutex> lock(mutex_);
            activeShape = cursorShape_;
            if (cursorTexDirty_[slot] && !pendingCursorRgba_[slot].empty()
                && pendingCursorW_[slot] > 0 && pendingCursorH_[slot] > 0) {
                uploadBuf = pendingCursorRgba_[slot];
                upW = pendingCursorW_[slot];
                upH = pendingCursorH_[slot];
                cursorTexDirty_[slot] = false;
            }
        }
        if (!uploadBuf.empty()) {
            if (!cursorTexIds_[slot]) {
                glGenTextures(1, &cursorTexIds_[slot]);
            }
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, cursorTexIds_[slot]);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, upW, upH, 0, GL_RGBA, GL_UNSIGNED_BYTE, uploadBuf.data());
            glBindTexture(GL_TEXTURE_2D, 0);
        }
    }

    float cx, cy;
    mapScreenToOutput(cs.x, cs.y, vp, canvas, cx, cy);

    float ar, ag, ab, aa;
    argbToRgba(cfg.accentColorArgb, ar, ag, ab, aa);

    float rippleBuf[12] = {0};
    int rCount = 0;
    for (const auto& rp : ripplesCopy) {
        if (!rp.active) continue;
        float rx, ry;
        mapScreenToOutput(rp.x, rp.y, vp, canvas, rx, ry);
        rippleBuf[rCount * 3 + 0] = rx;
        rippleBuf[rCount * 3 + 1] = ry;
        rippleBuf[rCount * 3 + 2] = rp.progress;
        ++rCount;
    }

    float trailBuf[72] = {0};
    for (int i = 0; i < tCount; ++i) {
        float tx, ty;
        mapScreenToOutput(trailCopy[i].x, trailCopy[i].y, vp, canvas, tx, ty);
        trailBuf[i * 3 + 0] = tx;
        trailBuf[i * 3 + 1] = ty;
        trailBuf[i * 3 + 2] = trailCopy[i].age;
    }

    glUseProgram(cursorProg_);
    glUniform2f(glGetUniformLocation(cursorProg_, "uResolution"), static_cast<float>(width_), static_cast<float>(height_));
    glUniform2f(glGetUniformLocation(cursorProg_, "uCursorPos"), cx, cy);
    glUniform1f(glGetUniformLocation(cursorProg_, "uCursorSize"), cfg.sizePx);
    glUniform1f(glGetUniformLocation(cursorProg_, "uCursorScale"), cs.scale);
    glUniform1f(glGetUniformLocation(cursorProg_, "uCursorTilt"), cs.tiltRad);
    glUniform1i(glGetUniformLocation(cursorProg_, "uCursorStyle"), cfg.style);
    glUniform1i(glGetUniformLocation(cursorProg_, "uShadowEnabled"), cfg.shadowEnabled ? 1 : 0);
    glUniform3f(glGetUniformLocation(cursorProg_, "uAccent"), ar, ag, ab);
    glUniform1i(glGetUniformLocation(cursorProg_, "uRippleCount"), rCount);
    if (rCount > 0) {
        glUniform3fv(glGetUniformLocation(cursorProg_, "uRipples"), rCount, rippleBuf);
    }
    glUniform1i(glGetUniformLocation(cursorProg_, "uTrailCount"), tCount);
    if (tCount > 0) {
        glUniform3fv(glGetUniformLocation(cursorProg_, "uTrail"), tCount, trailBuf);
    }
    if (hwMouse && rCount == 0) return;
    glUniform1f(glGetUniformLocation(cursorProg_, "uCursorAlpha"), cs.alpha);
    glUniform1i(glGetUniformLocation(cursorProg_, "uHideCursorBody"), hwMouse ? 1 : 0);
    GLuint chosenTex = cursorTexIds_[activeShape] != 0 ? cursorTexIds_[activeShape] : cursorTexIds_[0];
    int effectiveShape = (cursorTexIds_[activeShape] != 0) ? activeShape : 0;
    glUniform1i(glGetUniformLocation(cursorProg_, "uCursorShape"), effectiveShape);
    if (chosenTex != 0) {
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, chosenTex);
        glUniform1i(glGetUniformLocation(cursorProg_, "uCursorTex"), 1);
        glUniform1i(glGetUniformLocation(cursorProg_, "uHasCursorTex"), 1);
    } else {
        glUniform1i(glGetUniformLocation(cursorProg_, "uHasCursorTex"), 0);
    }

    glBindBuffer(GL_ARRAY_BUFFER, quadVbo_);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), reinterpret_cast<void*>(0));
    glEnableVertexAttribArray(1);
    glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), reinterpret_cast<void*>(2 * sizeof(float)));
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    glDisableVertexAttribArray(0);
    glDisableVertexAttribArray(1);
    glBindBuffer(GL_ARRAY_BUFFER, 0);
}

float GlCompositor::currentZoom() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return zoom_.viewport().zoom;
}

float GlCompositor::currentCursorX() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return cursor_.state().x;
}

float GlCompositor::currentCursorY() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return cursor_.state().y;
}

}
