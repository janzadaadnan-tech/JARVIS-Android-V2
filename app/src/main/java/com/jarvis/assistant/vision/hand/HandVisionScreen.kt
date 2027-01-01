package com.jarvis.assistant.vision.hand

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/** Two tabs inside the AR Vision module: the existing object scanner, and hand vision. */
@Composable
fun VisionTabScreen(objectScan: @Composable () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChipButton("OBJECT SCAN", selected = tab == 0) { tab = 0 }
            ChipButton("HAND VISION", selected = tab == 1) { tab = 1 }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // The hand tab is only composed while selected, so its camera and audio are released on leave.
            if (tab == 0) objectScan() else HandVisionScreen()
        }
    }
}

/**
 * Mirrored front-camera view with MediaPipe hand skeletons, pinch boxes and the air instrument.
 * Camera, tracker and synth start when this composes and stop when it leaves.
 */
@Composable
fun HandVisionScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    val synth = remember { GuitarSynth() }
    val session = remember { VisionSession(synth) }
    val nativePaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { textSize = 30f } }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var buttonsVisible by remember { mutableStateOf(true) }
    val rev = revision

    DisposableEffect(hasPermission) {
        if (!hasPermission) return@DisposableEffect onDispose { }

        val worker = Executors.newSingleThreadExecutor()
        val tracker = HandTracker(
            context.applicationContext,
            onHands = { hands, timestampMs ->
                mainHandler.post {
                    session.onFrame(hands, timestampMs)
                    revision++
                }
            },
            onError = { message -> mainHandler.post { error = message } }
        )
        worker.execute {
            tracker.start()
            synth.start()
        }

        var frameCount = 0
        var windowStart = SystemClock.uptimeMillis()
        val analyzer = ImageAnalysis.Analyzer { proxy ->
            try {
                val upright = uprightMirrored(proxy.toBitmap(), proxy.imageInfo.rotationDegrees)
                val now = SystemClock.uptimeMillis()
                frameCount++
                if (now - windowStart >= 1000L) {
                    val fpsValue = frameCount
                    frameCount = 0
                    windowStart = now
                    mainHandler.post {
                        session.fps = fpsValue
                        revision++
                    }
                }
                mainHandler.post { frame = upright.asImageBitmap() }
                tracker.detect(upright, now)
            } catch (t: Throwable) {
                mainHandler.post { error = "Camera frame error: ${t.message ?: t.javaClass.simpleName}" }
            } finally {
                proxy.close()
            }
        }

        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val bound = future.get()
                provider = bound
                val analysis = ImageAnalysis.Builder()
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(worker, analyzer)
                bound.unbindAll()
                bound.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (t: Throwable) {
                mainHandler.post { error = "Camera start nahi hua: ${t.message ?: t.javaClass.simpleName}" }
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { provider?.unbindAll() }
            worker.execute {
                tracker.close()
                synth.stop()
            }
            worker.shutdown()
            frame = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasPermission) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Hand Vision ke liye camera permission chahiye.",
                    color = Color(0xFFB0F4FF),
                    fontSize = 14.sp
                )
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Camera permission do")
                }
            }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawVisionScene(frame, session, nativePaint, rev)
            }
        }

        error?.let { message ->
            Text(
                message,
                color = Color(0xFFFF6B6B),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp, start = 12.dp, end = 12.dp)
            )
        }

        if (buttonsVisible) {
            Column(
                Modifier.align(Alignment.BottomCenter).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VisionMode.entries.forEach { mode ->
                        ChipButton(mode.label, selected = session.mode == mode) {
                            session.mode = mode
                            revision++
                        }
                    }
                }
                if (session.mode == VisionMode.AIR_GUITAR) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SoundPack.entries.forEach { pack ->
                            ChipButton(pack.label, selected = session.pack == pack) {
                                session.pack = pack
                                revision++
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipButton("Clear (C)", selected = false) {
                        session.clear()
                        revision++
                    }
                    ChipButton("Hide buttons (H)", selected = false) { buttonsVisible = false }
                }
            }
        } else {
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                ChipButton("Show buttons (H)", selected = false) { buttonsVisible = true }
            }
        }
    }
}

@Composable
private fun ChipButton(label: String, selected: Boolean, onClick: () -> Unit) {
    val background = if (selected) Color(0xFF00E5FF) else Color(0x66000000)
    val foreground = if (selected) Color.Black else Color(0xFFB0F4FF)
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(label, color = foreground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

private fun DrawScope.drawVisionScene(
    image: ImageBitmap?,
    session: VisionSession,
    nativePaint: AndroidPaint,
    @Suppress("UNUSED_PARAMETER") revision: Int
) {
    val w = size.width
    val h = size.height
    if (image != null) {
        drawImage(image, dstSize = IntSize(w.toInt(), h.toInt()))
    } else {
        drawRect(Color(0xFF05080C))
    }

    // Pinch boxes: red frame, faint red fill, white diagonal crosshair, and "#01 (x, y)" label.
    session.pinch.boxes().forEach { box ->
        val topLeft = Offset(box.left * w, box.top * h)
        val boxSize = Size(box.width * w, box.height * h)
        drawRect(Color(0x33FF2D2D), topLeft = topLeft, size = boxSize)
        drawRect(Color(0xFFFF2D2D), topLeft = topLeft, size = boxSize, style = Stroke(width = 4f))
        val bottomRight = Offset(topLeft.x + boxSize.width, topLeft.y + boxSize.height)
        drawLine(Color.White, topLeft, bottomRight, strokeWidth = 2f)
        drawLine(Color.White, Offset(bottomRight.x, topLeft.y), Offset(topLeft.x, bottomRight.y), strokeWidth = 2f)
        nativePaint.color = android.graphics.Color.WHITE
        drawContext.canvas.nativeCanvas.drawText(
            "#%02d (%.2f, %.2f)".format(box.id, box.left, box.top),
            topLeft.x,
            topLeft.y - 10f,
            nativePaint
        )
    }

    // Air instrument: glowing laser trail per hand.
    if (session.mode == VisionMode.AIR_GUITAR) {
        for (slot in 0..1) {
            val points = session.trailOf(slot)
            if (points.size < 2) continue
            val path = Path()
            points.forEachIndexed { index, point ->
                val o = Offset(point.x * w, point.y * h)
                if (index == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            }
            drawPath(path, Color(0x6600E5FF), style = Stroke(width = 24f, cap = StrokeCap.Round))
            drawPath(path, Color(0xAA66F6FF), style = Stroke(width = 10f, cap = StrokeCap.Round))
            drawPath(path, Color.White, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
        }
    }

    // Skeletons: red bones, green joints.
    session.hands.forEach { hand ->
        HAND_BONES.forEach { (a, b) ->
            drawLine(
                Color(0xFFFF2D2D),
                Offset(hand.points[a].x * w, hand.points[a].y * h),
                Offset(hand.points[b].x * w, hand.points[b].y * h),
                strokeWidth = 5f
            )
        }
        hand.points.forEach { p ->
            drawCircle(Color(0xFF39FF14), radius = 7f, center = Offset(p.x * w, p.y * h))
        }
    }

    drawHud(session, nativePaint)
}

private fun DrawScope.drawHud(session: VisionSession, nativePaint: AndroidPaint) {
    val first = session.hands.firstOrNull()
    val lines = buildList {
        add("hands ${session.hands.size} | points ${session.hands.sumOf { it.points.size }}")
        add(first?.let { "index tip (%.2f, %.2f)".format(it.indexTip.x, it.indexTip.y) } ?: "index tip: --")
        add(
            first?.let {
                val gap = it.pinchGap()
                (if (gap < HandSample.PINCH_GAP) "fingers touch" else "fingers apart") + ", gap %.2f".format(gap)
            } ?: "fingers: --"
        )
        var fpsLine = "fps ${session.fps}"
        if (session.mode == VisionMode.AIR_GUITAR) {
            fpsLine += if (session.soundReady) "  | sound ${session.pack.label}" else "  | sound off"
            if (session.lastNote.isNotEmpty()) fpsLine += "  | last note ${session.lastNote}"
        }
        add(fpsLine)
    }
    val lineHeight = 36f
    val boxHeight = lineHeight * lines.size + 16f
    drawRect(Color(0xAA000000), topLeft = Offset(12f, 12f), size = Size(560f, boxHeight))
    nativePaint.color = android.graphics.Color.rgb(180, 255, 200)
    lines.forEachIndexed { index, text ->
        drawContext.canvas.nativeCanvas.drawText(text, 24f, 44f + index * lineHeight, nativePaint)
    }
}

private val HAND_BONES: List<Pair<Int, Int>> = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    0 to 5, 5 to 6, 6 to 7, 7 to 8,
    5 to 9, 9 to 10, 10 to 11, 11 to 12,
    9 to 13, 13 to 14, 14 to 15, 15 to 16,
    13 to 17, 17 to 18, 18 to 19, 19 to 20,
    0 to 17
)

/** Rotates a camera frame upright and mirrors it, so the view matches a selfie and the landmarks line up. */
private fun uprightMirrored(source: Bitmap, rotationDegrees: Int): Bitmap {
    val matrix = Matrix()
    matrix.postRotate(rotationDegrees.toFloat())
    matrix.postScale(-1f, 1f)
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}
