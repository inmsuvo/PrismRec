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

/**
 * GPU temporal shutter motion blur for Media3 Transformer & ExoPlayer.
 * Preserves razor-sharp static UI text while smoothly blending fast-moving
 * scrolls, swipes, zooms, and cursor glides via motion-gated frame accumulation.
 */
@OptIn(UnstableApi::class)
class MotionBlurGlEffect(
    private val strength: Float = 0.50f
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return MotionBlurShaderProgram(useHdr, strength.coerceIn(0.10f, 0.85f))
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return strength <= 0.02f
    }
}

@OptIn(UnstableApi::class)
private class MotionBlurShaderProgram(
    private val useHdr: Boolean,
    private val strength: Float
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val blendProgram: GlProgram
    private val copyProgram: GlProgram

    private var frameW = 0
    private var frameH = 0
    private var historyTexId = 0
    private var historyFboId = 0
    private var scratchTexId = 0
    private var scratchFboId = 0
    private var hasHistory = false

    init {
        try {
            blendProgram = GlProgram(VERTEX_SHADER, MOTION_BLUR_FRAGMENT_SHADER)
            copyProgram = GlProgram(VERTEX_SHADER, COPY_FRAGMENT_SHADER)

            val quad = GlUtil.getNormalizedCoordinateBounds()
            blendProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            copyProgram.setBufferAttribute("aFramePosition", quad, GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        if (inputWidth != frameW || inputHeight != frameH || historyTexId == 0) {
            releasePingPong()
            frameW = inputWidth.coerceAtLeast(1)
            frameH = inputHeight.coerceAtLeast(1)
            try {
                historyTexId = GlUtil.createTexture(frameW, frameH, useHdr)
                historyFboId = GlUtil.createFboForTexture(historyTexId)
                scratchTexId = GlUtil.createTexture(frameW, frameH, useHdr)
                scratchFboId = GlUtil.createFboForTexture(scratchTexId)
                hasHistory = false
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

            // Pass 1: Render motion-blurred result into scratchFboId (reads inputTexId + historyTexId)
            GlUtil.focusFramebufferUsingCurrentContext(scratchFboId, frameW, frameH)
            blendProgram.use()
            blendProgram.setSamplerTexIdUniform("uCurrTex", inputTexId, 0)
            blendProgram.setSamplerTexIdUniform("uPrevTex", historyTexId, 1)
            blendProgram.setFloatUniform("uStrength", strength)
            blendProgram.setFloatUniform("uHasHistory", if (hasHistory) 1.0f else 0.0f)
            blendProgram.setFloatsUniform("uTexelSize", floatArrayOf(1.0f / frameW.toFloat(), 1.0f / frameH.toFloat()))
            blendProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            // Pass 2: Copy scratchTexId -> Media3's output FBO (savedFbo[0])
            GlUtil.focusFramebufferUsingCurrentContext(savedFbo[0], frameW, frameH)
            copyProgram.use()
            copyProgram.setSamplerTexIdUniform("uTex", scratchTexId, 0)
            copyProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            // Pass 3: Swap history <-> scratch so historyTexId now holds the blended frame for next frame
            val tmpTex = historyTexId
            historyTexId = scratchTexId
            scratchTexId = tmpTex

            val tmpFbo = historyFboId
            historyFboId = scratchFboId
            scratchFboId = tmpFbo

            hasHistory = true
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        releasePingPong()
        try {
            blendProgram.delete()
        } catch (_: Throwable) {
        }
        try {
            copyProgram.delete()
        } catch (_: Throwable) {
        }
        super.release()
    }

    private fun releasePingPong() {
        if (historyFboId != 0) {
            try { GlUtil.deleteFbo(historyFboId) } catch (_: Throwable) {}
            historyFboId = 0
        }
        if (historyTexId != 0) {
            try { GlUtil.deleteTexture(historyTexId) } catch (_: Throwable) {}
            historyTexId = 0
        }
        if (scratchFboId != 0) {
            try { GlUtil.deleteFbo(scratchFboId) } catch (_: Throwable) {}
            scratchFboId = 0
        }
        if (scratchTexId != 0) {
            try { GlUtil.deleteTexture(scratchTexId) } catch (_: Throwable) {}
            scratchTexId = 0
        }
        hasHistory = false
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

        private const val MOTION_BLUR_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uCurrTex;
            uniform sampler2D uPrevTex;
            uniform float uStrength;
            uniform float uHasHistory;
            uniform vec2 uTexelSize;
            varying vec2 vUv;

            void main() {
                vec4 curr = texture2D(uCurrTex, vUv);
                if (uHasHistory < 0.5) {
                    gl_FragColor = curr;
                    return;
                }
                vec4 prev = texture2D(uPrevTex, vUv);
                float diff = length(curr.rgb - prev.rgb);

                // Keep stationary text/UI crisp; engage temporal shutter trail where pixels move
                float motionMask = smoothstep(0.032, 0.24, diff);

                // Subtle 4-tap micro-softening ONLY on moving edges for natural 180-degree shutter feel
                vec3 neigh = (
                    texture2D(uCurrTex, vUv + vec2(uTexelSize.x * 1.5, 0.0)).rgb +
                    texture2D(uCurrTex, vUv - vec2(uTexelSize.x * 1.5, 0.0)).rgb +
                    texture2D(uCurrTex, vUv + vec2(0.0, uTexelSize.y * 1.5)).rgb +
                    texture2D(uCurrTex, vUv - vec2(0.0, uTexelSize.y * 1.5)).rgb
                ) * 0.25;
                vec3 softCurr = mix(curr.rgb, neigh, motionMask * uStrength * 0.28);

                float trail = clamp(uStrength * (0.18 + 0.78 * motionMask), 0.0, 0.80);
                vec3 outRgb = mix(softCurr, prev.rgb, trail);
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
