package top.iptv18.streams.core.player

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
 * Deinterlacing on the graphics chip, like VLC's automatic deinterlacing: interlaced video (two half-pictures taken
 * at different moments, woven line by line) shows "comb" lines on movement. This keeps one field's lines and, only
 * where combing shows (the line differs from both neighbours in the same direction), replaces the other field's
 * lines with the average of their neighbours. Still parts of the picture keep their full detail.
 *
 * [enabled] switches it per stream without restarting the player (off = the frame is copied unchanged).
 */
@OptIn(UnstableApi::class)
internal class DeinterlaceEffect : GlEffect {
    @Volatile
    var enabled: Boolean = false

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = DeinterlaceShaderProgram(this, useHdr)
}

@OptIn(UnstableApi::class)
private class DeinterlaceShaderProgram(private val effect: DeinterlaceEffect, useHdr: Boolean) :
    BaseGlShaderProgram(/* useHighPrecisionColorComponents= */ useHdr, /* texturePoolCapacity= */ 1) {

    private val program: GlProgram = try {
        GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
            setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }
    private var height = 1

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        height = inputHeight.coerceAtLeast(1)
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
            program.setFloatUniform("uHeight", height.toFloat())
            program.setFloatUniform("uEnabled", if (effect.enabled) 1f else 0f)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private companion object {
        const val VERTEX_SHADER = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

        // Rows of one field (odd rows) are rebuilt where the picture combs; the other field is kept as it is.
        const val FRAGMENT_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTexSampler;
uniform float uHeight;
uniform float uEnabled;
varying vec2 vTexSamplingCoord;
void main() {
  vec4 c = texture2D(uTexSampler, vTexSamplingCoord);
  float row = floor(vTexSamplingCoord.y * uHeight);
  if (uEnabled < 0.5 || mod(row, 2.0) < 0.5 || row < 1.0 || row > uHeight - 2.0) {
    gl_FragColor = c;
    return;
  }
  float step = 1.0 / uHeight;
  vec4 a = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, step));
  vec4 b = texture2D(uTexSampler, vTexSamplingCoord - vec2(0.0, step));
  vec3 luma = vec3(0.299, 0.587, 0.114);
  float yc = dot(c.rgb, luma);
  float ya = dot(a.rgb, luma);
  float yb = dot(b.rgb, luma);
  // Positive when this line is brighter (or darker) than both neighbours: the comb pattern of moving interlaced video.
  float comb = (yc - ya) * (yc - yb);
  float t = smoothstep(0.0012, 0.006, comb);
  gl_FragColor = mix(c, (a + b) * 0.5, t);
}
"""
    }
}
