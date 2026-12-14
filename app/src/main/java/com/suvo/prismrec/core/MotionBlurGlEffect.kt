package com.suvo.prismrec.core

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlin.math.max

/**
 * CapCut / Alight Motion-style Optical-Flow Directional Motion Blur for Media3.
 *
 * Pipeline per frame:
 *  1. Quarter-res Lucas-Kanade 2x2 structure-tensor optical flow (raw curr vs raw prev).
 *  2. Quarter-res velocity tile-max dilation + smoothing (feathered streaks beyond moving edges).
 *  3. Full-res 15-tap symmetric directional shutter blur along each pixel's 2D motion vector
 *     + velocity-aligned temporal shutter blend, keeping stationary UI & text razor-sharp.
 *  4. Raw frame capture into prevRawFbo for next frame's optical flow.
 */
@OptIn(UnstableApi::class)
class MotionBlurGlEffect(
    private val strength: Float = 0.65f
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return OpticalFlowMotionBlurProgram(useHdr, strength.coerceIn(0.10f, 1.0f))
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return strength <= 0.02f
    }
}

@OptIn(UnstableApi::class)
private class OpticalFlowMotionBlurProgram(
    private val useHdr: Boolean,
    private val strength: Float
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val flowProgram: GlProgram
    private val dilateProgram: GlProgram
    private val blurProgram: GlProgram
    private val copyProgram: GlProgram

    private var frameW = 0
    private var frameH = 0
    private var flowW = 0
    private var flowH = 0

    private var prevRawTexId = 0
    private var prevRawFboId = 0
    private var flowTexId = 0
    private var flowFboId = 0
    private var smoothFlowTexId = 0
    private var smoothFlowFboId = 0
    private var hasPrevRaw = false

    init {
        try {
            flowProgram = GlProgram(VERTEX_SHADER, FLOW_FRAGMENT_SHADER)
            dilateProgram = GlProgram(VERTEX_SHADER, DILATE_FLOW_FRAGMENT_SHADER)
            blurProgram = GlProgram(VERTEX_SHADER, DIRECTIONAL_BLUR_FRAGMENT_SHADER)
            copyProgram = GlProgram(VERTEX_SHADER, COPY_FRAGMENT_SHADER)

            val quad = GlUtil.getNormalizedCoordinateBounds()
            flowProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            dilateProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            blurProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            copyProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        if (inputWidth != frameW || inputHeight != frameH || prevRawTexId == 0) {
            releaseBuffers()
            frameW = inputWidth.coerceAtLeast(1)
            frameH = inputHeight.coerceAtLeast(1)
            flowW = max(64, frameW / 4)
            flowH = max(64, frameH / 4)
            try {
                prevRawTexId = GlUtil.createTexture(frameW, frameH, useHdr)
                prevRawFboId = GlUtil.createFboForTexture(prevRawTexId)

                flowTexId = GlUtil.createTexture(flowW, flowH, false)
                flowFboId = GlUtil.createFboForTexture(flowTexId)

                smoothFlowTexId = GlUtil.createTexture(flowW, flowH, false)
                smoothFlowFboId = GlUtil.createFboForTexture(smoothFlowTexId)

                hasPrevRaw = false
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
        return Size(frameW, frameH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val savedFbo = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, savedFbo, 0)

            if (!hasPrevRaw) {
                // First frame: pass through directly and store raw frame
                GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
                copyProgram.use()
                copyProgram.setSamplerTexIdUniform("uTex", inputTexId, 0)
                copyProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } else {
                // Pass 1: Quarter-res Lucas-Kanade 2D Optical Flow
                GlUtil.focusFramebufferUsingCurrentContext(flowFboId, flowW, flowH)
                flowProgram.use()
                flowProgram.setSamplerTexIdUniform("uCurrTex", inputTexId, 0)
                flowProgram.setSamplerTexIdUniform("uPrevTex", prevRawTexId, 1)
                flowProgram.setFloatsUniform(
                    "uStep",
                    floatArrayOf(2.0f / flowW.toFloat(), 2.0f / flowH.toFloat())
                )
                flowProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                // Pass 2: Quarter-res Velocity Tile-Max Dilation + Smoothing
                GlUtil.focusFramebufferUsingCurrentContext(smoothFlowFboId, flowW, flowH)
                dilateProgram.use()
                dilateProgram.setSamplerTexIdUniform("uFlowTex", flowTexId, 0)
                dilateProgram.setFloatsUniform(
                    "uTexel",
                    floatArrayOf(1.5f / flowW.toFloat(), 1.5f / flowH.toFloat())
                )
                dilateProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                // Pass 3: Full-res 15-Tap Directional Shutter Blur into Media3 output FBO
                GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
                blurProgram.use()
                blurProgram.setSamplerTexIdUniform("uCurrTex", inputTexId, 0)
                blurProgram.setSamplerTexIdUniform("uPrevTex", prevRawTexId, 1)
                blurProgram.setSamplerTexIdUniform("uFlowTex", smoothFlowTexId, 2)
                blurProgram.setFloatUniform("uStrength", strength)
                blurProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            }

            // Pass 4: Store unblurred raw current frame into prevRawFboId for next frame
            GlUtil.focusFramebufferUsingCurrentContext(prevRawFboId, frameW, frameH)
            copyProgram.use()
            copyProgram.setSamplerTexIdUniform("uTex", inputTexId, 0)
            copyProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            hasPrevRaw = true

            // Restore Media3 output FBO & viewport
            GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        releaseBuffers()
        try { flowProgram.delete() } catch (_: Throwable) {}
        try { dilateProgram.delete() } catch (_: Throwable) {}
        try { blurProgram.delete() } catch (_: Throwable) {}
        try { copyProgram.delete() } catch (_: Throwable) {}
        super.release()
    }

    private fun releaseBuffers() {
        fun delFbo(id: Int) { if (id != 0) try { GlUtil.deleteFbo(id) } catch (_: Throwable) {} }
        fun delTex(id: Int) { if (id != 0) try { GlUtil.deleteTexture(id) } catch (_: Throwable) {} }
        delFbo(prevRawFboId); prevRawFboId = 0
        delTex(prevRawTexId); prevRawTexId = 0
        delFbo(flowFboId); flowFboId = 0
        delTex(flowTexId); flowTexId = 0
        delFbo(smoothFlowFboId); smoothFlowFboId = 0
        delTex(smoothFlowTexId); smoothFlowTexId = 0
        hasPrevRaw = false
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vUv;
            void main() {
                gl_Position = aFramePosition;
                vUv = aFramePosition.xy * 0.5 + 0.5;
            }
        """

        // Pass 1: Regularized Lucas-Kanade 2x2 Optical Flow encoded in RGBA8
        private const val FLOW_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uCurrTex;
            uniform sampler2D uPrevTex;
            uniform vec2 uStep;
            varying vec2 vUv;

            float luma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                float sxx = 0.0;
                float syy = 0.0;
                float sxy = 0.0;
                float sxt = 0.0;
                float syt = 0.0;
                vec2 ox = vec2(uStep.x, 0.0);
                vec2 oy = vec2(0.0, uStep.y);

                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        vec2 p = clamp(vUv + vec2(float(dx), float(dy)) * uStep, vec2(0.002), vec2(0.998));
                        float c0 = luma(texture2D(uCurrTex, p).rgb);
                        float p0 = luma(texture2D(uPrevTex, p).rgb);
                        float it = c0 - p0;

                        float cx1 = luma(texture2D(uCurrTex, clamp(p + ox, vec2(0.002), vec2(0.998))).rgb);
                        float cx0 = luma(texture2D(uCurrTex, clamp(p - ox, vec2(0.002), vec2(0.998))).rgb);
                        float px1 = luma(texture2D(uPrevTex, clamp(p + ox, vec2(0.002), vec2(0.998))).rgb);
                        float px0 = luma(texture2D(uPrevTex, clamp(p - ox, vec2(0.002), vec2(0.998))).rgb);
                        float ix = 0.25 * ((cx1 - cx0) + (px1 - px0));

                        float cy1 = luma(texture2D(uCurrTex, clamp(p + oy, vec2(0.002), vec2(0.998))).rgb);
                        float cy0 = luma(texture2D(uCurrTex, clamp(p - oy, vec2(0.002), vec2(0.998))).rgb);
                        float py1 = luma(texture2D(uPrevTex, clamp(p + oy, vec2(0.002), vec2(0.998))).rgb);
                        float py0 = luma(texture2D(uPrevTex, clamp(p - oy, vec2(0.002), vec2(0.998))).rgb);
                        float iy = 0.25 * ((cy1 - cy0) + (py1 - py0));

                        sxx += ix * ix;
                        syy += iy * iy;
                        sxy += ix * iy;
                        sxt += ix * it;
                        syt += iy * it;
                    }
                }

                float reg = 0.0022;
                float a = sxx + reg;
                float d = syy + reg;
                float det = a * d - sxy * sxy;
                vec2 flowSteps = vec2(0.0);
                if (det > 0.000001) {
                    flowSteps = vec2(-(d * sxt - sxy * syt), -(-sxy * sxt + a * syt)) / det;
                }
                // Convert step units to UV velocity
                vec2 velUv = flowSteps * uStep;
                float mag = length(velUv);
                float gate = smoothstep(0.0006, 0.0024, mag);
                velUv *= gate;

                float maxVel = 0.042;
                float clampedMag = min(length(velUv), maxVel);
                if (length(velUv) > maxVel) {
                    velUv = normalize(velUv) * maxVel;
                }
                vec2 enc = clamp(velUv / maxVel * 0.5 + 0.5, 0.0, 1.0);
                float conf = clamp(clampedMag / 0.014, 0.0, 1.0);
                gl_FragColor = vec4(enc, conf, 1.0);
            }
        """

        // Pass 2: Velocity Tile-Max Dilation + Spatial Smoothing (CapCut / Alight Motion edge feathering)
        private const val DILATE_FLOW_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uFlowTex;
            uniform vec2 uTexel;
            varying vec2 vUv;

            void main() {
                float maxVel = 0.042;
                vec2 avgVel = vec2(0.0);
                vec2 domVel = vec2(0.0);
                float domLen = 0.0;
                float avgConf = 0.0;

                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        vec2 uv = clamp(vUv + vec2(float(dx), float(dy)) * uTexel, vec2(0.002), vec2(0.998));
                        vec4 s = texture2D(uFlowTex, uv);
                        vec2 v = (s.rg * 2.0 - 1.0) * maxVel;
                        float l = length(v);
                        avgVel += v;
                        avgConf += s.b;
                        if (l > domLen) {
                            domLen = l;
                            domVel = v;
                        }
                    }
                }
                avgVel /= 9.0;
                avgConf /= 9.0;

                // Blend dominant velocity with local mean for clean silhouette streaks
                vec2 finalVel = mix(avgVel, domVel, 0.58);
                vec2 enc = clamp(finalVel / maxVel * 0.5 + 0.5, 0.0, 1.0);
                float conf = clamp(max(avgConf, domLen / 0.014), 0.0, 1.0);
                gl_FragColor = vec4(enc, conf, 1.0);
            }
        """

        // Pass 3: 15-Tap Symmetric Directional Shutter Blur + Velocity-Aligned Temporal Blend
        private const val DIRECTIONAL_BLUR_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uCurrTex;
            uniform sampler2D uPrevTex;
            uniform sampler2D uFlowTex;
            uniform float uStrength;
            varying vec2 vUv;

            void main() {
                vec4 curr = texture2D(uCurrTex, vUv);
                vec4 flowSample = texture2D(uFlowTex, vUv);
                float maxVel = 0.042;
                vec2 velUv = (flowSample.rg * 2.0 - 1.0) * maxVel;
                float velLen = length(velUv);

                if (velLen < 0.0005) {
                    gl_FragColor = curr;
                    return;
                }

                // Scale shutter streak length strongly like CapCut (0..100) / Alight Motion (Tune)
                float shutterScale = 0.70 + uStrength * 1.65;
                vec2 blurVec = velUv * shutterScale;
                float blurLen = length(blurVec);
                float maxBlur = 0.056;
                if (blurLen > maxBlur) {
                    blurVec = blurVec * (maxBlur / blurLen);
                }

                vec3 accum = vec3(0.0);
                float totalW = 0.0;
                for (int i = -7; i <= 7; i++) {
                    float t = float(i) / 7.0;
                    float w = 1.0 - 0.52 * abs(t);
                    vec2 suv = clamp(vUv + blurVec * t, vec2(0.001), vec2(0.999));
                    accum += texture2D(uCurrTex, suv).rgb * w;
                    totalW += w;
                }
                vec3 dirBlurred = accum / totalW;

                // Subtle velocity-aligned temporal shutter continuity with prev frame
                vec2 prevUv = clamp(vUv - blurVec * 0.32, vec2(0.001), vec2(0.999));
                vec3 prevAligned = texture2D(uPrevTex, prevUv).rgb;
                float temporalW = clamp(0.24 * uStrength * smoothstep(0.002, 0.012, velLen), 0.0, 0.28);
                vec3 outRgb = mix(dirBlurred, prevAligned, temporalW);

                gl_FragColor = vec4(outRgb, curr.a);
            }
        """

        private const val COPY_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            varying vec2 vUv;
            void main() {
                gl_FragColor = texture2D(uTex, vUv);
            }
        """
    }
}
