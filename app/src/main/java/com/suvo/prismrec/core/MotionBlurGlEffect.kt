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
 * CapCut / RSMB-style Motion Blur for Media3 Transformer.
 *
 * Uses 2-level Coarse-to-Fine Block-Matching Optical Flow (SAD) + 12-Sample Sub-Frame
 * Warped Shutter Integration instead of single-scale gradient blur:
 *  - Pass 1 (1/8 res): 5x5 coarse block-match search (+/-28px full-res) with strong static-pixel lock.
 *  - Pass 2 (1/4 res): 3x3 fine refinement + confidence/occlusion gating (rejects noise & scene cuts).
 *  - Pass 3 (full res): 12-sample bidirectional sub-frame shutter integration along the exact motion
 *    vector. Static pixels have zero velocity and bypass blur completely (100% sharp, never mushy).
 *  - Pass 4 (full res): Capture raw unblurred current frame for next frame's block match.
 */
@OptIn(UnstableApi::class)
class MotionBlurGlEffect(
    private val strength: Float = 0.65f
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return BlockMatchMotionBlurProgram(useHdr, strength.coerceIn(0.10f, 1.0f))
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return strength <= 0.02f
    }
}

@OptIn(UnstableApi::class)
private class BlockMatchMotionBlurProgram(
    private val useHdr: Boolean,
    private val strength: Float
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val coarseProgram: GlProgram
    private val refineProgram: GlProgram
    private val shutterProgram: GlProgram
    private val copyProgram: GlProgram

    private var frameW = 0
    private var frameH = 0
    private var coarseW = 0
    private var coarseH = 0
    private var fineW = 0
    private var fineH = 0

    private var prevRawTexId = 0
    private var prevRawFboId = 0
    private var coarseFlowTexId = 0
    private var coarseFlowFboId = 0
    private var fineFlowTexId = 0
    private var fineFlowFboId = 0
    private var hasPrevRaw = false

    init {
        try {
            coarseProgram = GlProgram(VERTEX_SHADER, COARSE_BLOCK_MATCH_SHADER)
            refineProgram = GlProgram(VERTEX_SHADER, FINE_REFINE_FLOW_SHADER)
            shutterProgram = GlProgram(VERTEX_SHADER, SHUTTER_INTEGRATE_SHADER)
            copyProgram = GlProgram(VERTEX_SHADER, COPY_FRAGMENT_SHADER)

            val quad = GlUtil.getNormalizedCoordinateBounds()
            coarseProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            refineProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            shutterProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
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
            coarseW = max(48, frameW / 8)
            coarseH = max(48, frameH / 8)
            fineW = max(96, frameW / 4)
            fineH = max(96, frameH / 4)
            try {
                prevRawTexId = GlUtil.createTexture(frameW, frameH, useHdr)
                prevRawFboId = GlUtil.createFboForTexture(prevRawTexId)

                coarseFlowTexId = GlUtil.createTexture(coarseW, coarseH, false)
                coarseFlowFboId = GlUtil.createFboForTexture(coarseFlowTexId)

                fineFlowTexId = GlUtil.createTexture(fineW, fineH, false)
                fineFlowFboId = GlUtil.createFboForTexture(fineFlowTexId)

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
                GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
                copyProgram.use()
                copyProgram.setSamplerTexIdUniform("uTex", inputTexId, 0)
                copyProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } else {
                val fullTexelX = 1.0f / frameW.toFloat()
                val fullTexelY = 1.0f / frameH.toFloat()

                // Pass 1: 1/8-res 5x5 Coarse Block Matching (+/-28px full-res range)
                GlUtil.focusFramebufferUsingCurrentContext(coarseFlowFboId, coarseW, coarseH)
                coarseProgram.use()
                coarseProgram.setSamplerTexIdUniform("uCurrTex", inputTexId, 0)
                coarseProgram.setSamplerTexIdUniform("uPrevTex", prevRawTexId, 1)
                coarseProgram.setFloatsUniform("uFullTexel", floatArrayOf(fullTexelX, fullTexelY))
                coarseProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                // Pass 2: 1/4-res 3x3 Fine Block Refinement + Spatial Coherence
                GlUtil.focusFramebufferUsingCurrentContext(fineFlowFboId, fineW, fineH)
                refineProgram.use()
                refineProgram.setSamplerTexIdUniform("uCurrTex", inputTexId, 0)
                refineProgram.setSamplerTexIdUniform("uPrevTex", prevRawTexId, 1)
                refineProgram.setSamplerTexIdUniform("uCoarseFlow", coarseFlowTexId, 2)
                refineProgram.setFloatsUniform("uFullTexel", floatArrayOf(fullTexelX, fullTexelY))
                refineProgram.setFloatsUniform(
                    "uCoarseTexel",
                    floatArrayOf(1.0f / coarseW.toFloat(), 1.0f / coarseH.toFloat())
                )
                refineProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                // Pass 3: Full-res 12-Sample CapCut/RSMB Sub-Frame Shutter Integration
                GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
                shutterProgram.use()
                shutterProgram.setSamplerTexIdUniform("uCurrTex", inputTexId, 0)
                shutterProgram.setSamplerTexIdUniform("uPrevTex", prevRawTexId, 1)
                shutterProgram.setSamplerTexIdUniform("uFlowTex", fineFlowTexId, 2)
                shutterProgram.setFloatUniform("uStrength", strength)
                shutterProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            }

            // Pass 4: Store raw unblurred current frame for next frame's block match
            GlUtil.focusFramebufferUsingCurrentContext(prevRawFboId, frameW, frameH)
            copyProgram.use()
            copyProgram.setSamplerTexIdUniform("uTex", inputTexId, 0)
            copyProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            hasPrevRaw = true

            // Restore Media3's output FBO & viewport
            GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        releaseBuffers()
        try { coarseProgram.delete() } catch (_: Throwable) {}
        try { refineProgram.delete() } catch (_: Throwable) {}
        try { shutterProgram.delete() } catch (_: Throwable) {}
        try { copyProgram.delete() } catch (_: Throwable) {}
        super.release()
    }

    private fun releaseBuffers() {
        fun delFbo(id: Int) { if (id != 0) try { GlUtil.deleteFbo(id) } catch (_: Throwable) {} }
        fun delTex(id: Int) { if (id != 0) try { GlUtil.deleteTexture(id) } catch (_: Throwable) {} }
        delFbo(prevRawFboId); prevRawFboId = 0
        delTex(prevRawTexId); prevRawTexId = 0
        delFbo(coarseFlowFboId); coarseFlowFboId = 0
        delTex(coarseFlowTexId); coarseFlowTexId = 0
        delFbo(fineFlowFboId); fineFlowFboId = 0
        delTex(fineFlowTexId); fineFlowTexId = 0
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

        // Pass 1: 5x5 Coarse Block Matching (SAD) with strong static-pixel lock.
        // Encodes UV velocity in [-0.045, +0.045] into RGBA8 (r=vx, g=vy, b=confidence, a=1).
        private const val COARSE_BLOCK_MATCH_SHADER = """
            precision mediump float;
            uniform sampler2D uCurrTex;
            uniform sampler2D uPrevTex;
            uniform vec2 uFullTexel;
            varying vec2 vUv;

            float patchSad(vec2 uvCurr, vec2 uvPrev, vec2 pStep) {
                vec3 c0 = texture2D(uCurrTex, uvCurr).rgb;
                vec3 p0 = texture2D(uPrevTex, uvPrev).rgb;
                float s = dot(abs(c0 - p0), vec3(0.3333));

                vec2 ox = vec2(pStep.x, 0.0);
                vec2 oy = vec2(0.0, pStep.y);
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr + ox, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev + ox, 0.002, 0.998)).rgb), vec3(0.3333));
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr - ox, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev - ox, 0.002, 0.998)).rgb), vec3(0.3333));
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr + oy, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev + oy, 0.002, 0.998)).rgb), vec3(0.3333));
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr - oy, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev - oy, 0.002, 0.998)).rgb), vec3(0.3333));
                return s * 0.2;
            }

            void main() {
                vec2 patchStep = uFullTexel * 5.0;
                vec2 searchStep = uFullTexel * 12.0; // +/-24px full-res coarse grid

                // Evaluate zero-motion first: if pixel didn't change, lock strictly to (0,0)
                float zeroSad = patchSad(vUv, vUv, patchStep);
                if (zeroSad < 0.028) {
                    gl_FragColor = vec4(0.5, 0.5, 0.0, 1.0);
                    return;
                }

                vec2 bestOffset = vec2(0.0);
                float bestSad = zeroSad * 0.88; // Slight preference for zero motion to prevent flat-area drift

                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        vec2 off = vec2(float(dx), float(dy)) * searchStep;
                        vec2 prevUv = clamp(vUv - off, vec2(0.004), vec2(0.996));
                        // Slight penalty for extreme jumps to prefer coherent local motion
                        float distPen = 0.003 * float(dx * dx + dy * dy);
                        float sad = patchSad(vUv, prevUv, patchStep) + distPen;
                        if (sad < bestSad) {
                            bestSad = sad;
                            bestOffset = off;
                        }
                    }
                }

                // Confidence: high only if matching shifted patch significantly beats static comparison
                float improvement = zeroSad - bestSad;
                float conf = smoothstep(0.015, 0.09, improvement) * (1.0 - smoothstep(0.18, 0.36, bestSad));
                vec2 vel = bestOffset * conf;

                float maxVel = 0.045;
                vec2 enc = clamp(vel / maxVel * 0.5 + 0.5, 0.0, 1.0);
                gl_FragColor = vec4(enc, conf, 1.0);
            }
        """

        // Pass 2: 1/4-res Spatial Smoothing + 3x3 Fine Block Refinement (+/-4px full-res)
        private const val FINE_REFINE_FLOW_SHADER = """
            precision mediump float;
            uniform sampler2D uCurrTex;
            uniform sampler2D uPrevTex;
            uniform sampler2D uCoarseFlow;
            uniform vec2 uFullTexel;
            uniform vec2 uCoarseTexel;
            varying vec2 vUv;

            float patchSad(vec2 uvCurr, vec2 uvPrev, vec2 pStep) {
                vec3 c0 = texture2D(uCurrTex, uvCurr).rgb;
                vec3 p0 = texture2D(uPrevTex, uvPrev).rgb;
                float s = dot(abs(c0 - p0), vec3(0.3333));

                vec2 ox = vec2(pStep.x, 0.0);
                vec2 oy = vec2(0.0, pStep.y);
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr + ox, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev + ox, 0.002, 0.998)).rgb), vec3(0.3333));
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr - ox, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev - ox, 0.002, 0.998)).rgb), vec3(0.3333));
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr + oy, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev + oy, 0.002, 0.998)).rgb), vec3(0.3333));
                s += dot(abs(texture2D(uCurrTex, clamp(uvCurr - oy, 0.002, 0.998)).rgb -
                             texture2D(uPrevTex, clamp(uvPrev - oy, 0.002, 0.998)).rgb), vec3(0.3333));
                return s * 0.2;
            }

            void main() {
                float maxVel = 0.045;
                // Spatially smooth coarse motion field (3x3 weighted) to remove isolated mismatches
                vec2 baseVel = vec2(0.0);
                float baseConf = 0.0;
                float wSum = 0.0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        float w = (dx == 0 && dy == 0) ? 4.0 : 1.0;
                        vec4 s = texture2D(uCoarseFlow, clamp(vUv + vec2(float(dx), float(dy)) * uCoarseTexel, 0.002, 0.998));
                        baseVel += ((s.rg * 2.0 - 1.0) * maxVel) * w;
                        baseConf += s.b * w;
                        wSum += w;
                    }
                }
                baseVel /= wSum;
                baseConf /= wSum;

                vec2 patchStep = uFullTexel * 2.5;
                float zeroSad = patchSad(vUv, vUv, patchStep);
                if (zeroSad < 0.024 && baseConf < 0.15) {
                    gl_FragColor = vec4(0.5, 0.5, 0.0, 1.0);
                    return;
                }

                // Fine 3x3 refinement around baseVel (+/-4px full-res)
                vec2 fineStep = uFullTexel * 4.0;
                vec2 bestVel = baseVel;
                float bestSad = patchSad(vUv, clamp(vUv - baseVel, vec2(0.002), vec2(0.998)), patchStep);

                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        vec2 cand = baseVel + vec2(float(dx), float(dy)) * fineStep;
                        float sad = patchSad(vUv, clamp(vUv - cand, vec2(0.002), vec2(0.998)), patchStep);
                        if (sad < bestSad) {
                            bestSad = sad;
                            bestVel = cand;
                        }
                    }
                }

                // Reject bad matches (occlusions / hard cuts) and preserve static areas
                float gain = zeroSad - bestSad;
                float conf = max(baseConf * 0.7, smoothstep(0.012, 0.075, gain)) * (1.0 - smoothstep(0.16, 0.32, bestSad));
                if (length(bestVel) < uFullTexel.x * 2.0) {
                    conf = 0.0;
                    bestVel = vec2(0.0);
                }

                vec2 enc = clamp((bestVel * conf) / maxVel * 0.5 + 0.5, 0.0, 1.0);
                gl_FragColor = vec4(enc, conf, 1.0);
            }
        """

        // Pass 3: 12-Sample CapCut / RSMB Bidirectional Sub-Frame Shutter Integration.
        // Averages warped sub-frames between prevFrame and currFrame along the exact motion trajectory.
        private const val SHUTTER_INTEGRATE_SHADER = """
            precision mediump float;
            uniform sampler2D uCurrTex;
            uniform sampler2D uPrevTex;
            uniform sampler2D uFlowTex;
            uniform float uStrength;
            varying vec2 vUv;

            void main() {
                vec4 curr = texture2D(uCurrTex, vUv);
                vec4 flow = texture2D(uFlowTex, vUv);
                float maxVel = 0.045;
                vec2 vel = (flow.rg * 2.0 - 1.0) * maxVel;
                float conf = flow.b;
                float speed = length(vel);

                // Strictly untouched static pixels -> 100% razor sharp, never mushy/blurry!
                if (conf < 0.06 || speed < 0.0014) {
                    gl_FragColor = curr;
                    return;
                }

                // Shutter angle scales smoothly with user strength (0.20..1.00)
                float shutter = 0.35 + uStrength * 0.90;
                vec2 vScaled = vel * shutter;
                float maxTrail = 0.052;
                float vLen = length(vScaled);
                if (vLen > maxTrail) {
                    vScaled *= (maxTrail / vLen);
                }

                // 12-sample bidirectional sub-frame integration (CapCut Blend + Blur physics)
                vec3 accum = vec3(0.0);
                float wTotal = 0.0;
                float blendAmt = 0.30 + uStrength * 0.45;

                for (int i = 0; i < 12; i++) {
                    // alpha spans 0.0 (curr frame) -> 1.0 (towards prev frame along motion path)
                    float alpha = float(i) / 11.0;
                    float centered = alpha - 0.5;

                    // Crisp-core shutter kernel (stronger near current moment, smooth feather on trail)
                    float w = 1.0 - 0.55 * abs(centered * 2.0);

                    vec2 uvCurr = clamp(vUv - vScaled * centered, vec2(0.001), vec2(0.999));
                    vec2 uvPrev = clamp(vUv + vScaled * (0.5 - centered), vec2(0.001), vec2(0.999));

                    vec3 cSample = texture2D(uCurrTex, uvCurr).rgb;
                    vec3 pSample = texture2D(uPrevTex, uvPrev).rgb;
                    vec3 subFrame = mix(cSample, pSample, alpha * blendAmt);

                    accum += subFrame * w;
                    wTotal += w;
                }

                vec3 blurred = accum / wTotal;
                float mixFactor = clamp(conf * (0.55 + 0.45 * uStrength), 0.0, 1.0);
                gl_FragColor = vec4(mix(curr.rgb, blurred, mixFactor), curr.a);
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
