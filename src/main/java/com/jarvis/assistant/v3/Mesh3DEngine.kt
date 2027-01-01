package com.jarvis.assistant.v3

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceOled
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class CadPartType(val label: String) {
    BOX("Solid Block"),
    ENCLOSURE("Electronics Enclosure"),
    BRACKET("L-Bracket Mount"),
    CYLINDER("Hollow Pipe / Cylinder"),
    GEAR_RING("Gear Ring Approx")
}

enum class ExportMeshFormat(val ext: String, val mime: String, val label: String) {
    STL_BINARY("stl", "application/octet-stream", "Binary STL"),
    STL_ASCII("stl", "text/plain", "ASCII STL"),
    THREE_MF("3mf", "application/vnd.ms-package.3dmanufacturing-3dmodel+xml", "3MF Archive")
}

/**
 * Pure JVM parametric 3D mesh generator, manifold checker, and real STL/3MF exporter.
 * All dimensions are in millimeters so exported files open directly in PrusaSlicer/Cura/Fusion 360.
 */
object Mesh3DEngine {

    fun generatePart(
        type: CadPartType,
        widthMm: Float,
        depthMm: Float,
        heightMm: Float,
        wallMm: Float = 2.5f,
        name: String = type.label
    ): Mesh3D {
        val w = widthMm.coerceIn(5f, 500f)
        val d = depthMm.coerceIn(5f, 500f)
        val h = heightMm.coerceIn(5f, 500f)
        val wall = wallMm.coerceIn(0.8f, minOf(w, d, h) * 0.35f)
        val tris = when (type) {
            CadPartType.BOX -> boxTriangles(0f, 0f, 0f, w, d, h)
            CadPartType.ENCLOSURE -> buildList {
                // Solid base plate + 4 outer walls (manifold shell blocks)
                addAll(boxTriangles(0f, 0f, 0f, w, d, wall))
                addAll(boxTriangles(0f, 0f, wall, w, wall, h - wall))
                addAll(boxTriangles(0f, d - wall, wall, w, wall, h - wall))
                addAll(boxTriangles(0f, wall, wall, wall, d - 2f * wall, h - wall))
                addAll(boxTriangles(w - wall, wall, wall, wall, d - 2f * wall, h - wall))
            }
            CadPartType.BRACKET -> buildList {
                // Horizontal flange + vertical flange
                addAll(boxTriangles(0f, 0f, 0f, w, d, wall))
                addAll(boxTriangles(0f, 0f, wall, w, wall, h - wall))
                // Triangular gusset ribs approximated as stepped blocks for printable rigidity
                val ribW = wall
                addAll(boxTriangles(0f, wall, wall, ribW, (d - wall) * 0.45f, (h - wall) * 0.45f))
                addAll(boxTriangles(w - ribW, wall, wall, ribW, (d - wall) * 0.45f, (h - wall) * 0.45f))
            }
            CadPartType.CYLINDER -> cylinderTriangles(w * 0.5f, (w * 0.5f - wall).coerceAtLeast(1f), h, segments = 24)
            CadPartType.GEAR_RING -> gearRingTriangles(w * 0.5f, (w * 0.38f).coerceAtLeast(3f), h, teeth = 12)
        }
        val watertight = checkManifoldHint(tris)
        val printNotes = buildString {
            append("Dimensions: ${fmt(w)}×${fmt(d)}×${fmt(h)} mm • ")
            append("Wall: ${fmt(wall)} mm • ")
            append("Triangles: ${tris.size}. ")
            append(if (wall < 1.2f) "Warning: wall under 1.2 mm may be fragile for FDM printing." else "Recommended: 0.2 mm layer height, 20% infill (PLA/PETG).")
        }
        return Mesh3D(
            name = name.trim().ifBlank { type.label },
            triangles = tris,
            widthMm = w,
            depthMm = d,
            heightMm = h,
            estimatedWallMm = wall,
            isWatertight = watertight,
            sourceLabel = "Parametric CAD (${type.label})",
            printNotes = printNotes
        )
    }

    private fun boxTriangles(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float): List<Triangle3D> {
        val x2 = x + dx
        val y2 = y + dy
        val z2 = z + dz
        val v000 = Vec3f(x, y, z)
        val v100 = Vec3f(x2, y, z)
        val v110 = Vec3f(x2, y2, z)
        val v010 = Vec3f(x, y2, z)
        val v001 = Vec3f(x, y, z2)
        val v101 = Vec3f(x2, y, z2)
        val v111 = Vec3f(x2, y2, z2)
        val v011 = Vec3f(x, y2, z2)
        return listOf(
            // Bottom (-Z)
            Triangle3D(v000, v010, v110), Triangle3D(v000, v110, v100),
            // Top (+Z)
            Triangle3D(v001, v101, v111), Triangle3D(v001, v111, v011),
            // Front (-Y)
            Triangle3D(v000, v100, v101), Triangle3D(v000, v101, v001),
            // Back (+Y)
            Triangle3D(v010, v011, v111), Triangle3D(v010, v111, v110),
            // Left (-X)
            Triangle3D(v000, v001, v011), Triangle3D(v000, v011, v010),
            // Right (+X)
            Triangle3D(v100, v110, v111), Triangle3D(v100, v111, v101)
        )
    }

    private fun cylinderTriangles(outerR: Float, innerR: Float, height: Float, segments: Int): List<Triangle3D> {
        val tris = mutableListOf<Triangle3D>()
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val ob0 = Vec3f(cos(a0) * outerR, sin(a0) * outerR, 0f)
            val ob1 = Vec3f(cos(a1) * outerR, sin(a1) * outerR, 0f)
            val ot0 = Vec3f(cos(a0) * outerR, sin(a0) * outerR, height)
            val ot1 = Vec3f(cos(a1) * outerR, sin(a1) * outerR, height)
            val ib0 = Vec3f(cos(a0) * innerR, sin(a0) * innerR, 0f)
            val ib1 = Vec3f(cos(a1) * innerR, sin(a1) * innerR, 0f)
            val it0 = Vec3f(cos(a0) * innerR, sin(a0) * innerR, height)
            val it1 = Vec3f(cos(a1) * innerR, sin(a1) * innerR, height)
            // Outer wall
            tris += Triangle3D(ob0, ob1, ot1)
            tris += Triangle3D(ob0, ot1, ot0)
            // Inner wall
            tris += Triangle3D(ib0, it1, ib1)
            tris += Triangle3D(ib0, it0, it1)
            // Top ring
            tris += Triangle3D(ot0, ot1, it1)
            tris += Triangle3D(ot0, it1, it0)
            // Bottom ring
            tris += Triangle3D(ob0, ib1, ob1)
            tris += Triangle3D(ob0, ib0, ib1)
        }
        return tris
    }

    private fun gearRingTriangles(outerR: Float, innerR: Float, height: Float, teeth: Int): List<Triangle3D> {
        val tris = mutableListOf<Triangle3D>()
        val rootR = (outerR * 0.85f).coerceAtLeast(innerR + 1.5f)
        val segments = teeth * 2
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val r = if (i % 2 == 0) outerR else rootR
            val rNext = if ((i + 1) % 2 == 0) outerR else rootR
            val a0 = i * step
            val a1 = (i + 1) * step
            val ob0 = Vec3f(cos(a0) * r, sin(a0) * r, 0f)
            val ob1 = Vec3f(cos(a1) * rNext, sin(a1) * rNext, 0f)
            val ot0 = Vec3f(cos(a0) * r, sin(a0) * r, height)
            val ot1 = Vec3f(cos(a1) * rNext, sin(a1) * rNext, height)
            val ib0 = Vec3f(cos(a0) * innerR, sin(a0) * innerR, 0f)
            val ib1 = Vec3f(cos(a1) * innerR, sin(a1) * innerR, 0f)
            val it0 = Vec3f(cos(a0) * innerR, sin(a0) * innerR, height)
            val it1 = Vec3f(cos(a1) * innerR, sin(a1) * innerR, height)
            tris += Triangle3D(ob0, ob1, ot1)
            tris += Triangle3D(ob0, ot1, ot0)
            tris += Triangle3D(ib0, it1, ib1)
            tris += Triangle3D(ib0, it0, it1)
            tris += Triangle3D(ot0, ot1, it1)
            tris += Triangle3D(ot0, it1, it0)
            tris += Triangle3D(ob0, ib1, ob1)
            tris += Triangle3D(ob0, ib0, ib1)
        }
        return tris
    }

    /**
     * Checks whether each undirected edge appears an even number of times (closed manifold heuristic).
     */
    fun checkManifoldHint(triangles: List<Triangle3D>): Boolean {
        if (triangles.isEmpty()) return false
        val edgeCounts = HashMap<String, Int>(triangles.size * 2)
        fun key(p1: Vec3f, p2: Vec3f): String {
            val a = "${(p1.x * 100).roundToInt()},${(p1.y * 100).roundToInt()},${(p1.z * 100).roundToInt()}"
            val b = "${(p2.x * 100).roundToInt()},${(p2.y * 100).roundToInt()},${(p2.z * 100).roundToInt()}"
            return if (a <= b) "$a|$b" else "$b|$a"
        }
        for (t in triangles) {
            listOf(key(t.a, t.b), key(t.b, t.c), key(t.c, t.a)).forEach { k ->
                edgeCounts[k] = (edgeCounts[k] ?: 0) + 1
            }
        }
        return edgeCounts.values.all { it >= 2 && it % 2 == 0 }
    }

    private fun normalOf(t: Triangle3D): Vec3f {
        val ux = t.b.x - t.a.x
        val uy = t.b.y - t.a.y
        val uz = t.b.z - t.a.z
        val vx = t.c.x - t.a.x
        val vy = t.c.y - t.a.y
        val vz = t.c.z - t.a.z
        val nx = uy * vz - uz * vy
        val ny = uz * vx - ux * vz
        val nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 1e-6f } ?: 1f
        return Vec3f(nx / len, ny / len, nz / len)
    }

    fun toBinaryStl(mesh: Mesh3D): ByteArray {
        val buf = ByteBuffer.allocate(84 + mesh.triangles.size * 50).order(ByteOrder.LITTLE_ENDIAN)
        val header = "JARVIS-V3 STL ${mesh.name}".toByteArray(Charsets.US_ASCII)
        val padded = ByteArray(80)
        header.copyInto(padded, 0, 0, minOf(header.size, 80))
        buf.put(padded)
        buf.putInt(mesh.triangles.size)
        for (t in mesh.triangles) {
            val n = normalOf(t)
            buf.putFloat(n.x); buf.putFloat(n.y); buf.putFloat(n.z)
            buf.putFloat(t.a.x); buf.putFloat(t.a.y); buf.putFloat(t.a.z)
            buf.putFloat(t.b.x); buf.putFloat(t.b.y); buf.putFloat(t.b.z)
            buf.putFloat(t.c.x); buf.putFloat(t.c.y); buf.putFloat(t.c.z)
            buf.putShort(0)
        }
        return buf.array()
    }

    fun toAsciiStl(mesh: Mesh3D): ByteArray {
        val safeName = mesh.name.replace(Regex("[^A-Za-z0-9_]"), "_").ifBlank { "jarvis_part" }
        val sb = StringBuilder()
        sb.append("solid ").append(safeName).append('\n')
        for (t in mesh.triangles) {
            val n = normalOf(t)
            sb.append(String.format(Locale.US, "  facet normal %.5f %.5f %.5f\n", n.x, n.y, n.z))
            sb.append("    outer loop\n")
            listOf(t.a, t.b, t.c).forEach { v ->
                sb.append(String.format(Locale.US, "      vertex %.4f %.4f %.4f\n", v.x, v.y, v.z))
            }
            sb.append("    endloop\n  endfacet\n")
        }
        sb.append("endsolid ").append(safeName).append('\n')
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun toThreeMfBytes(mesh: Mesh3D): ByteArray {
        val vertices = LinkedHashMap<String, Int>()
        val vertexList = mutableListOf<Vec3f>()
        val triIndices = mutableListOf<Triple<Int, Int, Int>>()

        fun idx(v: Vec3f): Int {
            val k = String.format(Locale.US, "%.3f,%.3f,%.3f", v.x, v.y, v.z)
            return vertices.getOrPut(k) {
                val id = vertexList.size
                vertexList += v
                id
            }
        }
        mesh.triangles.forEach { t ->
            triIndices += Triple(idx(t.a), idx(t.b), idx(t.c))
        }

        val modelXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("""<model unit="millimeter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">""")
            append("<resources><object id=\"1\" type=\"model\"><mesh><vertices>")
            vertexList.forEach { v ->
                append(String.format(Locale.US, "<vertex x=\"%.3f\" y=\"%.3f\" z=\"%.3f\"/>", v.x, v.y, v.z))
            }
            append("</vertices><triangles>")
            triIndices.forEach { (v1, v2, v3) ->
                append("<triangle v1=\"$v1\" v2=\"$v2\" v3=\"$v3\"/>")
            }
            append("</triangles></mesh></object></resources>")
            append("<build><item objectid=\"1\"/></build></model>")
        }

        val contentTypes = """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/></Types>"""
        val rels = """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/></Relationships>"""

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(contentTypes.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(rels.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("3D/3dmodel.model"))
            zos.write(modelXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    fun exportAndShare(context: Context, mesh: Mesh3D, format: ExportMeshFormat): Result<File> = runCatching {
        val dir = File(context.cacheDir, "v3_exports").apply { mkdirs() }
        val safeName = mesh.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "jarvis_model" }
        val file = File(dir, "${safeName}.${format.ext}")
        val bytes = when (format) {
            ExportMeshFormat.STL_BINARY -> toBinaryStl(mesh)
            ExportMeshFormat.STL_ASCII -> toAsciiStl(mesh)
            ExportMeshFormat.THREE_MF -> toThreeMfBytes(mesh)
        }
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Export ${format.label}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        file
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)
}

/**
 * Interactive drag-to-orbit 3D wireframe + shaded preview canvas for any [Mesh3D].
 */
@Composable
fun Mesh3DPreviewCanvas(
    mesh: Mesh3D,
    modifier: Modifier = Modifier,
    accentColor: Color = JarvisCyan
) {
    var yaw by remember { mutableFloatStateOf(0.65f) }
    var pitch by remember { mutableFloatStateOf(0.45f) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(JarvisSurfaceOled)
            .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    yaw += dragAmount.x * 0.01f
                    pitch = (pitch + dragAmount.y * 0.01f).coerceIn(-1.4f, 1.4f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tris = mesh.triangles
            if (tris.isEmpty()) return@Canvas
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            tris.forEach { t ->
                listOf(t.a, t.b, t.c).forEach { v ->
                    minX = minOf(minX, v.x); maxX = maxOf(maxX, v.x)
                    minY = minOf(minY, v.y); maxY = maxOf(maxY, v.y)
                    minZ = minOf(minZ, v.z); maxZ = maxOf(maxZ, v.z)
                }
            }
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val cz = (minZ + maxZ) * 0.5f
            val span = max(max(maxX - minX, maxY - minY), maxZ - minZ).coerceAtLeast(1f)
            val scale = minOf(size.width, size.height) * 0.56f / span
            val cosY = cos(yaw); val sinY = sin(yaw)
            val cosP = cos(pitch); val sinP = sin(pitch)

            data class Projected(val x: Float, val y: Float, val z: Float)
            fun project(v: Vec3f): Projected {
                val px = v.x - cx
                val py = v.y - cy
                val pz = v.z - cz
                val rx = px * cosY - py * sinY
                val ry = px * sinY + py * cosY
                val rz = pz * cosP - ry * sinP
                val depth = ry * cosP + pz * sinP
                val persp = 1f / (1f + depth / (span * 3.5f)).coerceAtLeast(0.3f)
                return Projected(
                    x = size.width * 0.5f + rx * scale * persp,
                    y = size.height * 0.5f - rz * scale * persp,
                    z = depth
                )
            }

            // Subtle floor crosshairs
            drawLine(
                color = JarvisSurfaceBorder,
                start = Offset(0f, size.height * 0.5f),
                end = Offset(size.width, size.height * 0.5f),
                strokeWidth = 1f
            )
            drawLine(
                color = JarvisSurfaceBorder,
                start = Offset(size.width * 0.5f, 0f),
                end = Offset(size.width * 0.5f, size.height),
                strokeWidth = 1f
            )

            // Back-to-front painter's algorithm (capped draw count for smooth 60fps on phones)
            val sampled = if (tris.size > 400) tris.filterIndexed { i, _ -> i % (tris.size / 350).coerceAtLeast(1) == 0 } else tris
            val projectedTris = sampled.map { t ->
                val p1 = project(t.a); val p2 = project(t.b); val p3 = project(t.c)
                Triple(p1, p2, p3) to (p1.z + p2.z + p3.z) / 3f
            }.sortedByDescending { it.second }

            projectedTris.forEach { (tri, avgZ) ->
                val path = Path().apply {
                    moveTo(tri.first.x, tri.first.y)
                    lineTo(tri.second.x, tri.second.y)
                    lineTo(tri.third.x, tri.third.y)
                    close()
                }
                val shade = (0.14f + (1f - ((avgZ / span) + 0.5f)).coerceIn(0f, 1f) * 0.22f)
                drawPath(path, color = JarvisElectricBlue.copy(alpha = shade))
                drawPath(path, color = accentColor.copy(alpha = 0.65f), style = Stroke(width = 1.2f))
            }
        }
    }
}
