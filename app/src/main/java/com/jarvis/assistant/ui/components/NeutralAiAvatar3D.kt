package com.jarvis.assistant.ui.components

import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural, real-time OpenGL ES 2.0 holographic AI head.
 *
 * All geometry is generated in code at runtime: no portrait bitmap, downloaded model,
 * CDN, external asset, or native 3D dependency is required.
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
    val renderer = remember { HolographicHeadRenderer() }
    AndroidView(
        modifier = modifier.clickable(onClick = onClick),
        factory = {
            GLSurfaceView(context).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                holder.setFormat(PixelFormat.TRANSLUCENT)
                setPreserveEGLContextOnPause(true)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                setZOrderOnTop(false)
            }
        },
        update = { renderer.setState(isListening, isThinking, isSpeaking, audioLevel) }
    )
}

private class HolographicHeadRenderer : GLSurfaceView.Renderer {
    @Volatile private var listening = false
    @Volatile private var thinking = false
    @Volatile private var speaking = false
    @Volatile private var audio = 0f

    private var program = 0
    private var projection = FloatArray(16)
    private var view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private val startedAt = System.nanoTime()

    private val sphere = makeSphere(34, 24)
    private val sphereCount = 34 * 24 * 6
    private val faceMesh = makeFaceMesh(72, 56)
    private val faceVertexCount = 72 * 56 * 6
    private val orbit = makeCircle(112)
    private val orbitCount = 112
    private val particles = makeParticles(96)
    private val particleCount = 96

    fun setState(isListening: Boolean, isThinking: Boolean, isSpeaking: Boolean, audioLevel: Float) {
        listening = isListening
        thinking = isThinking
        speaking = isSpeaking
        audio = audioLevel.coerceIn(0f, 1f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vertex = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            uniform float uPointSize;
            varying vec3 vNormal;
            varying vec3 vPosition;
            void main() {
                vec4 world = uModel * vec4(aPosition, 1.0);
                vPosition = world.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                gl_Position = uMvp * vec4(aPosition, 1.0);
                gl_PointSize = uPointSize;
            }
        """.trimIndent()
        val fragment = """
            precision mediump float;
            uniform vec4 uColor;
            uniform float uGlow;
            varying vec3 vNormal;
            varying vec3 vPosition;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 light = normalize(vec3(-0.35, 0.55, 1.0));
                float diffuse = 0.34 + 0.66 * max(dot(n, light), 0.0);
                float rim = pow(1.0 - max(dot(n, vec3(0.0, 0.0, 1.0)), 0.0), 2.0);
                float scan = 0.92 + 0.08 * sin(vPosition.y * 95.0);
                vec3 lit = uColor.rgb * (diffuse * scan + rim * uGlow);
                gl_FragColor = vec4(lit, uColor.a);
            }
        """.trimIndent()
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertex)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vs)
            GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        Matrix.perspectiveM(projection, 0, 34f, width.toFloat() / height.coerceAtLeast(1), 0.1f, 30f)
        Matrix.setLookAtM(view, 0, 0f, 0.05f, 5.6f, 0f, -0.05f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return
        GLES20.glUseProgram(program)

        val t = (System.nanoTime() - startedAt) / 1_000_000_000f
        val pulse = when {
            listening -> 0.30f + 0.14f * (0.5f + 0.5f * sin(t * 5.0f))
            thinking -> 0.70f
            speaking -> 0.50f + audio * 0.30f
            else -> 0.22f + 0.06f * sin(t * 1.6f)
        }
        val cyan = when {
            listening -> floatArrayOf(0.12f, 1.0f, 0.72f, 0.96f)
            thinking -> floatArrayOf(1.0f, 0.62f, 0.12f, 0.96f)
            else -> floatArrayOf(0.08f, 0.78f, 1.0f, 0.96f)
        }
        val ice = when {
            listening -> floatArrayOf(0.52f, 1.0f, 0.84f, 0.94f)
            thinking -> floatArrayOf(1.0f, 0.82f, 0.42f, 0.94f)
            else -> floatArrayOf(0.30f, 0.88f, 1.0f, 0.92f)
        }
        val deep = floatArrayOf(0.015f, 0.20f, 0.34f, 0.95f)
        val bob = sin(t * 1.15f) * 0.035f
        val yaw = sin(t * if (listening) 0.85f else 0.32f) * if (thinking) 0.13f else 0.045f
        val pitch = if (thinking) 0.09f * sin(t * 2.2f) else 0.018f * sin(t)

        // Soft, layered holographic aura behind the head.
        drawSphere(0f, 0.08f, -0.52f, 1.32f, 1.55f, 0.12f, deep, 0.8f)
        drawSphere(0f, 0.08f, -0.44f, 1.08f, 1.34f, 0.10f, cyan, 0.18f)

        // Floating head assembly: slight state-reactive yaw, pitch and breathing.
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 0f, bob, 0f)
        Matrix.rotateM(model, 0, yaw * 57.2958f, 0f, 1f, 0f)
        Matrix.rotateM(model, 0, pitch * 57.2958f, 1f, 0f, 0f)
        drawHead(model, t, pulse, cyan, ice)

        // Three orbital rings, with separate axes and counter-rotation.
        drawOrbit(0f, 0.08f, -0.02f, 1.42f, 0.015f, 0f, t * 19f, cyan, pulse)
        drawOrbit(0f, 0.08f, 0.03f, 1.28f, 0.012f, 68f, -t * 27f, ice, pulse)
        drawOrbit(0f, 0.08f, 0.06f, 1.52f, 0.010f, 112f, t * if (thinking) 72f else 11f, cyan, pulse * 0.8f)

        // Glowing circular pedestal beneath the floating head.
        drawOrbit(0f, -1.48f, 0f, 0.92f, 0.020f, 0f, t * 24f, cyan, pulse)
        drawOrbit(0f, -1.53f, 0f, 0.72f, 0.014f, 0f, -t * 35f, ice, pulse)
        drawSphere(0f, -1.60f, 0f, 0.78f, 0.055f, 0.45f, deep, 0.8f)

        // Deterministic floating particles orbiting the hologram.
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 0f, 0.0f, -0.05f)
        Matrix.rotateM(model, 0, t * if (thinking) 22f else 8f, 0f, 1f, 0f)
        drawGeometry(particles, particleCount, GLES20.GL_POINTS, model, cyan, pulse, 4.0f)
    }

    private fun drawHead(parent: FloatArray, t: Float, glow: Float, cyan: FloatArray, ice: FloatArray) {
        val steel = floatArrayOf(0.08f, 0.34f, 0.49f, 0.72f)
        val shadow = floatArrayOf(0.008f, 0.045f, 0.085f, 0.88f)
        val mouth = if (speaking) 0.045f + audio * 0.18f + 0.035f * (0.5f + 0.5f * sin(t * 11f)) else 0.018f
        // Natural periodic blink: a short close/open envelope, with a longer
        // pause between blinks so the hologram never looks mechanically frozen.
        val blinkPhase = (t % 4.7f)
        val blink = when {
            blinkPhase < 0.10f -> blinkPhase / 0.10f
            blinkPhase < 0.20f -> (0.20f - blinkPhase) / 0.10f
            else -> 0f
        }.coerceIn(0f, 1f)
        val eyeOpen = 1f - blink * 0.94f
        val jawMotion = if (speaking) mouth * 0.72f else 0.004f * sin(t * 1.4f)
        drawGeometry(faceMesh, faceVertexCount, GLES20.GL_TRIANGLES, parent, steel, glow, 1f)

        fun part(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: FloatArray, shine: Float = 0.55f) {
            val local = FloatArray(16)
            Matrix.setIdentityM(local, 0)
            Matrix.translateM(local, 0, x, y, z)
            Matrix.multiplyMM(model, 0, parent, 0, local, 0)
            Matrix.scaleM(model, 0, sx, sy, sz)
            drawGeometry(sphere, sphereCount, GLES20.GL_TRIANGLES, model, color, shine, 1f)
        }

        // Facial landmarks layered over a continuous cranium-to-jaw mesh.
        part(-0.31f, 0.20f, 0.475f, 0.205f, 0.105f * (0.35f + 0.65f * eyeOpen), 0.075f, shadow, 0.3f)
        part(0.31f, 0.20f, 0.475f, 0.205f, 0.105f * (0.35f + 0.65f * eyeOpen), 0.075f, shadow, 0.3f)
        part(-0.31f, 0.20f, 0.535f, 0.112f, 0.035f * eyeOpen, 0.030f, ice, glow)
        part(0.31f, 0.20f, 0.535f, 0.112f, 0.035f * eyeOpen, 0.030f, ice, glow)
        part(-0.31f, 0.34f, 0.48f, 0.23f, 0.052f, 0.065f, steel)
        part(0.31f, 0.34f, 0.48f, 0.23f, 0.052f, 0.065f, steel)
        part(0f, 0.00f, 0.535f, 0.105f, 0.28f, 0.12f, steel)
        part(0f, -0.19f, 0.585f, 0.14f, 0.075f, 0.095f, ice, 0.38f)
        part(-0.48f, -0.12f, 0.31f, 0.13f, 0.20f, 0.08f, cyan, 0.25f)
        part(0.48f, -0.12f, 0.31f, 0.13f, 0.20f, 0.08f, cyan, 0.25f)
        part(0f, -0.45f, 0.49f, 0.19f, mouth, 0.035f, shadow, 0.2f)
        part(0f, -0.51f - mouth * 0.32f, 0.515f, 0.17f, 0.025f + (if (speaking) audio * 0.025f else 0f), 0.03f, cyan, glow)
        // The lower facial plate follows the speech envelope to suggest jaw motion.
        part(0f, -0.62f - jawMotion, 0.47f, 0.22f, 0.105f + jawMotion, 0.075f, steel, 0.62f)
        part(0f, -0.88f, -0.02f, 0.34f, 0.27f, 0.34f, steel, 0.65f)
        part(0f, -1.12f, -0.08f, 0.75f, 0.22f, 0.35f, shadow, 0.4f)
    }

    private fun drawSphere(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: FloatArray, glow: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, sx, sy, sz)
        drawGeometry(sphere, sphereCount, GLES20.GL_TRIANGLES, model, color, glow, 1f)
    }

    private fun drawOrbit(x: Float, y: Float, z: Float, radius: Float, width: Float,
                          tilt: Float, rotation: Float, color: FloatArray, glow: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.rotateM(model, 0, tilt, 1f, 0f, 0f)
        Matrix.rotateM(model, 0, rotation, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, radius, radius, radius)
        drawGeometry(orbit, orbitCount, GLES20.GL_LINE_LOOP, model, color, glow, 1f)
    }

    private fun drawGeometry(buffer: FloatBuffer, count: Int, mode: Int, transform: FloatArray,
                             color: FloatArray, glow: Float, pointSize: Float) {
        Matrix.multiplyMM(mvp, 0, viewProjection, 0, transform, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uMvp"), 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uModel"), 1, false, transform, 0)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(program, "uColor"), color[0], color[1], color[2], color[3])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uGlow"), glow)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPointSize"), pointSize)

        val position = GLES20.glGetAttribLocation(program, "aPosition")
        val normal = GLES20.glGetAttribLocation(program, "aNormal")
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 6 * 4, buffer)
        buffer.position(3)
        GLES20.glEnableVertexAttribArray(normal)
        GLES20.glVertexAttribPointer(normal, 3, GLES20.GL_FLOAT, false, 6 * 4, buffer)
        buffer.position(0)
        GLES20.glDrawArrays(mode, 0, count)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(normal)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
        return shader
    }

    companion object {
        private fun buffer(values: List<Float>): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                .apply { values.forEach { put(it) }; position(0) }

        private fun makeFaceMesh(rings: Int, segments: Int): FloatBuffer {
            val vertices = ArrayList<Float>(rings * segments * 36)
            fun profile(y: Float): Pair<Float, Float> {
                val width = when {
                    y > 0.35f -> 0.70f - (y - 0.35f) * 0.10f
                    y > -0.30f -> 0.70f + (y + 0.30f) * 0.035f
                    else -> 0.72f - ((-0.30f - y) / 0.80f).coerceIn(0f, 1f) * 0.42f
                }
                val depth = 0.48f * kotlin.math.sqrt((1f - y * y * 0.72f).coerceAtLeast(0.12f))
                return width.coerceAtLeast(0.06f) to depth
            }
            fun vertex(y: Float, angle: Float): FloatArray {
                val (rx, rz) = profile(y)
                val sn = sin(angle); val cs = cos(angle)
                val nx = sn * 0.72f; val ny = y * 0.68f; val nz = cs
                val len = kotlin.math.sqrt(nx*nx + ny*ny + nz*nz).coerceAtLeast(0.001f)
                return floatArrayOf(rx*sn, y, rz*cs, nx/len, ny/len, nz/len)
            }
            for (r in 0 until rings) {
                val y0 = -1.08f + 2.16f * r / rings
                val y1 = -1.08f + 2.16f * (r + 1) / rings
                for (s in 0 until segments) {
                    val a0 = (2f * PI.toFloat() * s) / segments
                    val a1 = (2f * PI.toFloat() * (s + 1)) / segments
                    val v00 = vertex(y0, a0); val v01 = vertex(y0, a1)
                    val v10 = vertex(y1, a0); val v11 = vertex(y1, a1)
                    vertices.addAll(v00.toList()); vertices.addAll(v10.toList()); vertices.addAll(v01.toList())
                    vertices.addAll(v01.toList()); vertices.addAll(v10.toList()); vertices.addAll(v11.toList())
                }
            }
            return ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder())
                .asFloatBuffer().apply { put(vertices.toFloatArray()); position(0) }
        }

        private fun makeSphere(stacks: Int, slices: Int): FloatBuffer {
            val out = ArrayList<Float>(stacks * slices * 36)
            fun vertex(phi: Float, theta: Float): FloatArray {
                val x = cos(phi) * sin(theta)
                val y = sin(phi)
                val z = cos(phi) * cos(theta)
                return floatArrayOf(x, y, z, x, y, z)
            }
            for (i in 0 until stacks) {
                val p0 = -PI.toFloat() / 2f + PI.toFloat() * i / stacks
                val p1 = -PI.toFloat() / 2f + PI.toFloat() * (i + 1) / stacks
                for (j in 0 until slices) {
                    val t0 = 2f * PI.toFloat() * j / slices
                    val t1 = 2f * PI.toFloat() * (j + 1) / slices
                    val a = vertex(p0, t0); val b = vertex(p1, t0)
                    val c = vertex(p1, t1); val d = vertex(p0, t1)
                    for (v in arrayOf(a, b, c, a, c, d)) for (f in v) out.add(f)
                }
            }
            return buffer(out)
        }

        private fun makeCircle(segments: Int): FloatBuffer {
            val out = ArrayList<Float>(segments * 6)
            repeat(segments) { i ->
                val a = 2f * PI.toFloat() * i / segments
                val x = cos(a); val y = sin(a)
                out.add(x); out.add(y); out.add(0f)
                out.add(0f); out.add(0f); out.add(1f)
            }
            return buffer(out)
        }

        private fun makeParticles(count: Int): FloatBuffer {
            val out = ArrayList<Float>(count * 6)
            repeat(count) { i ->
                val a = i * 2.3999632f
                val y = ((i % 17) / 8.5f - 1f) * 1.55f
                val radius = 1.05f + (i % 7) * 0.075f
                val x = cos(a) * radius
                val z = sin(a) * radius - 0.18f
                out.add(x); out.add(y); out.add(z)
                out.add(0f); out.add(0f); out.add(1f)
            }
            return buffer(out)
        }
    }
}
