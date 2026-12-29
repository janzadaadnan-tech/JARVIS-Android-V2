package com.jarvis.assistant.ui.components

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time OpenGL ES 2.0 3D neutral AI head.
 * Geometry is generated as 3D triangle meshes at runtime; no face bitmap is used.
 */
@Composable
fun NeutralAiAvatar3D(
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember { NeutralFaceRenderer() }
    AndroidView(
        modifier = modifier.clickable(onClick = onClick),
        factory = {
            GLSurfaceView(context).apply {
                setEGLContextClientVersion(2)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                setZOrderOnTop(false)
            }
        },
        update = { view ->
            renderer.setState(isListening, isThinking, isSpeaking, audioLevel)
        }
    )
}

private class NeutralFaceRenderer : GLSurfaceView.Renderer {
    @Volatile private var listening = false
    @Volatile private var thinking = false
    @Volatile private var speaking = false
    @Volatile private var level = 0f
    private var program = 0
    private var projection = FloatArray(16)
    private var view = FloatArray(16)
    private var vp = FloatArray(16)
    private var start = System.nanoTime()
    private var headYaw = 0f
    private val sphere = makeSphere(36, 24)

    fun setState(listen: Boolean, think: Boolean, speak: Boolean, audio: Float) {
        listening = listen
        thinking = think
        speaking = speak
        level = audio.coerceIn(0f, 1f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.008f, 0.025f, 0.055f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        val vertex = """
            uniform mat4 uMvp;
            attribute vec3 aPosition;
            void main(){ gl_Position=uMvp*vec4(aPosition,1.0); }
        """.trimIndent()
        val fragment = """
            precision mediump float;
            uniform vec4 uColor;
            void main(){ gl_FragColor=uColor; }
        """.trimIndent()
        val vs = shader(GLES20.GL_VERTEX_SHADER, vertex)
        val fs = shader(GLES20.GL_FRAGMENT_SHADER, fragment)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vs); GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        Matrix.perspectiveM(projection, 0, 34f, width.toFloat() / height.coerceAtLeast(1), 0.1f, 30f)
        Matrix.setLookAtM(view, 0, 0f, 0f, 5.2f, 0f, 0f, 0f, 0f, 1f, 0f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val t = (System.nanoTime() - start) / 1_000_000_000f
        val mood = when { listening -> 0.15f; thinking -> 0.65f; speaking -> 0.9f; else -> 0.35f }
        val bob = sin(t * 1.15f) * 0.035f
        headYaw = sin(t * 0.62f) * 3.5f
        val blinkPhase = t % 4.7f
        val blink = if (blinkPhase in 0.05f..0.18f) 0.10f else 1f
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
        GLES20.glUseProgram(program)

        // Soft cyan holographic halo behind the actual 3D head.
        drawSphere(0f, 0f, -0.42f, 1.30f, 1.52f, 0.12f, 0.025f, 0.24f, 0.42f, 0.18f)
        // Neutral, gender-ambiguous metallic face and cranium.
        drawSphere(0f, bob, 0f, 0.83f, 1.12f, 0.56f, 0.25f, 0.52f, 0.64f, 1f)
        drawSphere(0f, 0.73f + bob, -0.02f, 0.72f, 0.53f, 0.52f, 0.10f, 0.27f, 0.38f, 1f)
        // Brow / eye region and softly glowing eyes.
        drawSphere(-0.34f, 0.20f + bob, 0.49f, 0.19f, 0.105f * blink, 0.075f, 0.015f, 0.07f, 0.12f, 1f)
        drawSphere(0.34f, 0.20f + bob, 0.49f, 0.19f, 0.105f * blink, 0.075f, 0.015f, 0.07f, 0.12f, 1f)
        val eyeGlow = if (listening) 1f else if (thinking) 0.7f else 0.48f
        drawSphere(-0.34f, 0.20f + bob, 0.555f, 0.105f, 0.035f * blink, 0.025f, 0.02f, 0.75f, 1f, eyeGlow)
        drawSphere(0.34f, 0.20f + bob, 0.555f, 0.105f, 0.035f * blink, 0.025f, 0.02f, 0.75f, 1f, eyeGlow)
        // Nose bridge and tip are separate 3D volumes.
        drawSphere(0f, -0.02f + bob, 0.53f, 0.105f, 0.28f, 0.13f, 0.12f, 0.32f, 0.43f, 1f)
        drawSphere(0f, -0.20f + bob, 0.59f, 0.13f, 0.09f, 0.11f, 0.16f, 0.42f, 0.55f, 1f)
        // Mouth cavity visibly opens with the existing speech state/audio level.
        val mouthOpen = if (speaking) (0.035f + level * 0.19f + absSin(t * 10f) * 0.055f) else 0.018f
        drawSphere(0f, -0.43f + bob, 0.565f, 0.205f, mouthOpen, 0.035f,
            0.006f, 0.025f, 0.045f, 1f)
        drawSphere(0f, -0.49f - mouthOpen * 0.52f + bob, 0.575f, 0.19f, 0.025f, 0.045f,
            0.18f, 0.58f, 0.72f, 1f)
        // Jaw volume moves down during speech to create visible articulation.
        drawSphere(0f, -0.70f - mouthOpen * 0.42f + bob, 0.12f, 0.54f, 0.29f, 0.43f,
            0.17f, 0.39f, 0.50f, 1f)
    }

    private fun drawSphere(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
                           r: Float, g: Float, b: Float, a: Float) {
        val model = FloatArray(16)
        val mvp = FloatArray(16)
        Matrix.setIdentityM(model, 0)
        Matrix.rotateM(model, 0, headYaw, 0f, 1f, 0f)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, sx, sy, sz)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        val matrixLoc = GLES20.glGetUniformLocation(program, "uMvp")
        val colorLoc = GLES20.glGetUniformLocation(program, "uColor")
        GLES20.glUniformMatrix4fv(matrixLoc, 1, false, mvp, 0)
        GLES20.glUniform4f(colorLoc, r, g, b, a)
        val pos = GLES20.glGetAttribLocation(program, "aPosition")
        sphere.position(0)
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 0, sphere)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, SPHERE_VERTEX_COUNT)
        GLES20.glDisableVertexAttribArray(pos)
    }

    private fun shader(type: Int, source: String): Int =
        GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, source); GLES20.glCompileShader(it)
        }

    private fun absSin(value: Float) = kotlin.math.abs(sin(value))

    companion object {
        private const val SPHERE_VERTEX_COUNT = 36 * 24 * 6
        private fun makeSphere(stacks: Int, slices: Int): FloatBuffer {
            val values = ArrayList<Float>(stacks * slices * 18)
            fun point(phi: Float, theta: Float): FloatArray =
                floatArrayOf((cos(phi) * sin(theta)), sin(phi), (cos(phi) * cos(theta)))
            for (i in 0 until stacks) {
                val p0 = -Math.PI.toFloat()/2f + Math.PI.toFloat()*i/stacks
                val p1 = -Math.PI.toFloat()/2f + Math.PI.toFloat()*(i+1)/stacks
                for (j in 0 until slices) {
                    val t0 = 2f*Math.PI.toFloat()*j/slices
                    val t1 = 2f*Math.PI.toFloat()*(j+1)/slices
                    val a=point(p0,t0); val b=point(p1,t0); val c=point(p1,t1); val d=point(p0,t1)
                    for (v in arrayOf(a,b,c,a,c,d)) for (n in v) values.add(n)
                }
            }
            return ByteBuffer.allocateDirect(values.size*4).order(ByteOrder.nativeOrder())
                .asFloatBuffer().apply { values.forEach { put(it) }; position(0) }
        }
    }
}
