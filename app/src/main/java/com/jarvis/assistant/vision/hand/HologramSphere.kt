package com.jarvis.assistant.vision.hand

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D wireframe hologram sphere. Latitude rings, meridians and orbit rings are computed once on the
 * unit sphere. Each frame only rotates and projects those points and rebuilds a few reused paths,
 * so the draw loop allocates almost nothing and makes a handful of draw calls instead of thousands.
 * Front-facing segments are drawn bright, back-facing segments dim.
 */
class HologramSphere {
    private val ringCount = 8
    private val ringSteps = 96
    private val meridianCount = 12
    private val meridianSteps = 72
    private val orbitCount = 3
    private val orbitSteps = 96

    private val ringPoints = ringCount * (ringSteps + 1)
    private val total = ringPoints + meridianCount * (meridianSteps + 1)

    private val ux = FloatArray(total)
    private val uy = FloatArray(total)
    private val uz = FloatArray(total)
    private val sx = FloatArray(total)
    private val sy = FloatArray(total)
    private val sz = FloatArray(total)

    private val orbitCos = FloatArray(orbitSteps + 1)
    private val orbitSin = FloatArray(orbitSteps + 1)

    private val frontPath = Path()
    private val backPath = Path()
    private val orbitPath = Path()

    private val lineFront = Stroke(width = 1.7f, cap = StrokeCap.Round)
    private val lineBack = Stroke(width = 1.1f, cap = StrokeCap.Round)
    private val orbitStroke = Stroke(width = 2f, cap = StrokeCap.Round)

    private val pi = PI.toFloat()

    init {
        for (r in 0 until ringCount) {
            val lat = -pi / 2f + (r + 1) * pi / (ringCount + 1)
            val cl = cos(lat)
            val yy = sin(lat)
            for (s in 0..ringSteps) {
                val lon = s.toFloat() / ringSteps * 2f * pi
                val i = r * (ringSteps + 1) + s
                ux[i] = cl * sin(lon)
                uy[i] = yy
                uz[i] = cl * cos(lon)
            }
        }
        for (m in 0 until meridianCount) {
            val lon = m.toFloat() / meridianCount * 2f * pi
            for (s in 0..meridianSteps) {
                val lat = -pi / 2f + s.toFloat() / meridianSteps * pi
                val i = ringPoints + m * (meridianSteps + 1) + s
                val cl = cos(lat)
                ux[i] = cl * sin(lon)
                uy[i] = sin(lat)
                uz[i] = cl * cos(lon)
            }
        }
        for (s in 0..orbitSteps) {
            val t = s.toFloat() / orbitSteps * 2f * pi
            orbitCos[s] = cos(t)
            orbitSin[s] = sin(t)
        }
    }

    fun draw(scope: DrawScope, center: Offset, radius: Float, yawDeg: Float, pitchDeg: Float) {
        val yaw = Math.toRadians(yawDeg.toDouble()).toFloat()
        val pitch = Math.toRadians(pitchDeg.toDouble()).toFloat()
        val cy = cos(yaw)
        val syaw = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        for (i in 0 until total) {
            val x0 = ux[i]
            val y0 = uy[i]
            val z0 = uz[i]
            val x1 = x0 * cy + z0 * syaw
            val z1 = -x0 * syaw + z0 * cy
            val y1 = y0 * cp - z1 * sp
            val z2 = y0 * sp + z1 * cp
            val perspective = 2.8f / (2.8f - z2 * 0.42f)
            sx[i] = center.x + x1 * radius * perspective
            sy[i] = center.y - y1 * radius * perspective
            sz[i] = z2
        }

        scope.drawCircle(Color(0x2200BFFF), radius * 1.45f, center, blendMode = BlendMode.Plus)
        scope.drawCircle(Color(0x3300E5FF), radius * 1.17f, center, blendMode = BlendMode.Plus)

        for (r in 0 until ringCount) {
            frontPath.reset()
            backPath.reset()
            addPolyline(r * (ringSteps + 1), ringSteps)
            scope.drawPath(frontPath, Color(0.12f, 0.9f, 1f, 0.88f), style = lineFront, blendMode = BlendMode.Plus)
            scope.drawPath(backPath, Color(0.12f, 0.9f, 1f, 0.16f), style = lineBack, blendMode = BlendMode.Plus)
        }
        for (m in 0 until meridianCount) {
            frontPath.reset()
            backPath.reset()
            addPolyline(ringPoints + m * (meridianSteps + 1), meridianSteps)
            scope.drawPath(frontPath, Color(0.2f, 0.7f, 1f, 0.84f), style = lineFront, blendMode = BlendMode.Plus)
            scope.drawPath(backPath, Color(0.2f, 0.7f, 1f, 0.14f), style = lineBack, blendMode = BlendMode.Plus)
        }
        for (o in 0 until orbitCount) {
            orbitPath.reset()
            val tilt = yaw * 0.28f + o * pi / 3f
            val ry = radius * (0.2f + o * 0.045f)
            val sinTilt = sin(tilt)
            for (s in 0..orbitSteps) {
                val x = center.x + orbitCos[s] * radius * 1.35f
                val y = center.y + orbitSin[s] * ry + sinTilt * 3f
                if (s == 0) orbitPath.moveTo(x, y) else orbitPath.lineTo(x, y)
            }
            scope.drawPath(orbitPath, Color(0x7733DFFF), style = orbitStroke, blendMode = BlendMode.Plus)
            scope.drawCircle(
                Color(0xFFBDFBFF), 4f,
                Offset(center.x + cos(tilt) * radius * 1.35f, center.y + sin(tilt) * radius * 0.3f),
                blendMode = BlendMode.Plus
            )
        }
        scope.drawCircle(Color(0x2200DFFF), radius * 0.68f, center, blendMode = BlendMode.Plus)
    }

    /** Splits one projected polyline into a front path and a back path, so depth shows as brightness. */
    private fun addPolyline(start: Int, steps: Int) {
        var frontOpen = false
        var backOpen = false
        for (k in 0 until steps) {
            val a = start + k
            val b = a + 1
            val aFront = sz[a] >= 0f
            val bFront = sz[b] >= 0f
            if (aFront && bFront) {
                if (!frontOpen) { frontPath.moveTo(sx[a], sy[a]); frontOpen = true }
                frontPath.lineTo(sx[b], sy[b])
                backOpen = false
            } else if (!aFront && !bFront) {
                if (!backOpen) { backPath.moveTo(sx[a], sy[a]); backOpen = true }
                backPath.lineTo(sx[b], sy[b])
                frontOpen = false
            } else {
                frontOpen = false
                backOpen = false
            }
        }
    }
}
