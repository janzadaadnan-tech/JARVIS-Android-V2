package com.jarvis.assistant.vision.hand

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.cos

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.webkit.WebView
import android.view.View
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.atan2

/** AR Vision module: OBJECT SCAN (existing) or HAND VISION (this screen). */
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
            // Hand vision is composed only while selected, so its camera and audio are released when left.
            if (tab == 0) objectScan() else HandVisionScreen()
        }
    }
}

/**
 * Live front-camera view (PreviewView, GPU) with MediaPipe hand tracking on 640x480 frames.
 * The overlay is a single Canvas that redraws only its own draw phase, not the whole screen.
 */
@Composable
fun HandVisionScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    val synth = remember { GuitarSynth() }
    val session = remember { VisionSession(synth) }
    // Read on the analyzer thread: the face model runs only while X-ray mode is on.
    val faceWanted = remember { AtomicBoolean(false) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val xraySkull = remember(context) { runCatching { context.assets.open("xray_skull.png").use { BitmapFactory.decodeStream(it) } }.getOrNull() }
    val xrayHand = remember(context) { runCatching { context.assets.open("xray_hand.png").use { BitmapFactory.decodeStream(it) } }.getOrNull() }
    val globeWebView = remember(context) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            loadUrl("file:///android_asset/globe.html")
        }
    }
    DisposableEffect(globeWebView) {
        onDispose { runCatching { globeWebView.stopLoading(); globeWebView.destroy() } }
    }
    val nativePaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { textSize = 28f; typeface = Typeface.MONOSPACE } }

    // Only read inside the Canvas draw block, so these never trigger a recomposition.
    var frameWidth by remember { mutableFloatStateOf(0f) }
    var frameHeight by remember { mutableFloatStateOf(0f) }
    var revision by remember { mutableIntStateOf(0) }

    // Read in composition: only these change the button row.
    var mode by remember { mutableStateOf(session.mode) }
    var pack by remember { mutableStateOf(session.pack) }
    var error by remember { mutableStateOf<String?>(null) }
    var buttonsVisible by rememberSaveable { mutableStateOf(true) }

    // Audio is released when the app goes to the background and restarted on return.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> { Thread { synth.stop() }.start(); globeWebView.onPause() }
                Lifecycle.Event.ON_RESUME -> { Thread { synth.start() }.start(); globeWebView.onResume() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            Thread { synth.stop() }.start()
        }
    }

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
        val faceTracker = FaceTracker(
            context.applicationContext,
            onFaces = { faces, _ -> mainHandler.post { session.onFaces(faces); revision++ } },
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
                val upright = rotateUpright(proxy.toBitmap(), proxy.imageInfo.rotationDegrees)
                val now = SystemClock.uptimeMillis()
                frameCount++
                val width = upright.width.toFloat()
                val height = upright.height.toFloat()
                mainHandler.post {
                    frameWidth = width
                    frameHeight = height
                }
                if (now - windowStart >= 1000L) {
                    val fpsValue = frameCount
                    frameCount = 0
                    windowStart = now
                    mainHandler.post {
                        session.fps = fpsValue
                        revision++
                    }
                }
                tracker.detect(upright, now)
                if (faceWanted.get()) {
                    if (faceTracker.ensureStarted()) faceTracker.detect(upright, now)
                } else if (faceTracker.isActive) {
                    faceTracker.close()
                    mainHandler.post { session.onFaces(emptyList()); revision++ }
                }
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
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(640, 480))
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(worker, analyzer)
                bound.unbindAll()
                bound.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
            } catch (t: Throwable) {
                mainHandler.post { error = "Camera start nahi hua: ${t.message ?: t.javaClass.simpleName}" }
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { provider?.unbindAll() }
            worker.execute {
                tracker.close()
                faceTracker.close()
                synth.stop()
            }
            worker.shutdown()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasPermission) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Hand Vision ke liye camera permission chahiye.", color = Color(0xFFB0F4FF), fontSize = 14.sp)
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Camera permission do")
                }
            }
        } else {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                drawOverlay(session, frameWidth, frameHeight, nativePaint, xraySkull, xrayHand, revision)
            }
            if (mode == VisionMode.GLOBE) {
                AndroidView(
                    factory = { globeWebView },
                    modifier = Modifier.fillMaxSize(),
                    update = { view ->
                        val yaw = session.globeYaw
                        val pitch = session.globePitch
                        val zoom = session.globeZoom
                        val gesture = session.globeGesture.replace("\\", "").replace("\"", "")
                        view.evaluateJavascript(
                            "window.setGlobeState && window.setGlobeState($yaw,$pitch,$zoom,\"$gesture\")",
                            null
                        )
                    }
                )
            }
        }

        error?.let { message ->
            Text(
                message,
                color = Color(0xFFFF6B6B),
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp, start = 12.dp, end = 12.dp)
            )
        }

        if (buttonsVisible) {
            Column(
                Modifier.align(Alignment.BottomCenter).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VisionMode.entries.forEach { m ->
                        ChipButton(if (m == VisionMode.HOLOGRAM) "Holo" else m.label, selected = mode == m) {
                            mode = m
                            session.switchMode(m)
                            faceWanted.set(m == VisionMode.XRAY)
                            revision++
                        }
                    }
                }
                if (mode == VisionMode.AIR_GUITAR) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SoundPack.entries.forEach { p ->
                            ChipButton(p.label, selected = pack == p) {
                                pack = p
                                session.pack = p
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
                    ChipButton("Hide (H)", selected = false) { buttonsVisible = false }
                }
            }
        } else {
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                ChipButton("Show (H)", selected = false) { buttonsVisible = true }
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

private fun DrawScope.drawOverlay(
    session: VisionSession,
    frameW: Float,
    frameH: Float,
    nativePaint: AndroidPaint,
    xraySkull: Bitmap?,
    xrayHand: Bitmap?,
    @Suppress("UNUSED_PARAMETER") revisionRead: Int
) {
    if (frameW <= 0f || frameH <= 0f) return
    if (session.mode == VisionMode.GLOBE) return
    val mapper = FrameMapper(size.width, size.height, frameW, frameH, mirrored = true)
    fun at(p: HandPoint): Offset {
        val (x, y) = mapper.toView(p.x, p.y)
        return Offset(x, y)
    }

    if (session.mode == VisionMode.HOLOGRAM) {
        drawHologram3d(session, nativePaint)
        drawHud(session, nativePaint)
        return
    }

    if (session.mode == VisionMode.SMOKE) {
        drawSmoke(session.smokeTrailPoints()) { p -> at(p) }
    }

    if (session.mode == VisionMode.AIR_GUITAR) {
        for (slot in 0..1) {
            val points = session.trailOf(slot)
            if (points.size < 2) continue
            val path = Path()
            points.forEachIndexed { index, point ->
                val o = at(point)
                if (index == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            }
            drawPath(path, Color(0x5500E5FF), style = Stroke(width = 26f, cap = StrokeCap.Round))
            drawPath(path, Color(0xAA66F6FF), style = Stroke(width = 10f, cap = StrokeCap.Round))
            drawPath(path, Color.White, style = Stroke(width = 3f, cap = StrokeCap.Round))
        }
        drawStrings(session.activePinches()) { p -> at(p) }
    }

    if (session.mode == VisionMode.BOXES || session.mode == VisionMode.XRAY) {
        session.pinch.boxes().forEach { box ->
            val (ax, ay) = mapper.toView(box.left, box.top)
            val (bx, by) = mapper.toView(box.right, box.bottom)
            drawBracketBox(box, min(ax, bx), min(ay, by), max(ax, bx), max(ay, by), nativePaint)
        }
    }

    if (session.mode == VisionMode.XRAY) {
        session.faces.forEach { face ->
            if (xraySkull != null) drawAnatomicalSkull(face, xraySkull, at) else drawXrayMissing(nativePaint)
        }
        session.hands.forEach { hand ->
            if (xrayHand != null) drawAnatomicalHand(hand, xrayHand, at) else drawXrayMissing(nativePaint)
        }
        if (session.faces.isEmpty() && session.hands.isEmpty() && (xraySkull == null || xrayHand == null)) drawXrayMissing(nativePaint)
    } else {
        session.hands.forEach { hand -> drawSkeleton(hand, at) }
    }

    drawHud(session, nativePaint)
}

/** White corner brackets, a center crosshair, and a coordinate label. */
private fun DrawScope.drawBracketBox(
    box: PinchBox,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    nativePaint: AndroidPaint
) {
    val color = if (box.kept) Color.White else Color(0x99FFFFFF)
    val len = (min(right - left, bottom - top) * 0.22f).coerceIn(14f, 40f)
    val w = 4f
    drawLine(color, Offset(left, top), Offset(left + len, top), w)
    drawLine(color, Offset(left, top), Offset(left, top + len), w)
    drawLine(color, Offset(right, top), Offset(right - len, top), w)
    drawLine(color, Offset(right, top), Offset(right, top + len), w)
    drawLine(color, Offset(left, bottom), Offset(left + len, bottom), w)
    drawLine(color, Offset(left, bottom), Offset(left, bottom - len), w)
    drawLine(color, Offset(right, bottom), Offset(right - len, bottom), w)
    drawLine(color, Offset(right, bottom), Offset(right, bottom - len), w)
    val cx = (left + right) / 2f
    val cy = (top + bottom) / 2f
    drawLine(color, Offset(cx - 9f, cy), Offset(cx + 9f, cy), 2f)
    drawLine(color, Offset(cx, cy - 9f), Offset(cx, cy + 9f), 2f)
    nativePaint.color = android.graphics.Color.WHITE
    drawContext.canvas.nativeCanvas.drawText(
        "#%02d  x %.2f  y %.2f  w %.2f  h %.2f".format(box.id, box.left, box.top, box.width, box.height),
        left,
        top - 10f,
        nativePaint
    )
}

private fun DrawScope.drawSkeleton(hand: HandSample, at: (HandPoint) -> Offset) {
    HAND_BONES.forEach { (a, b) ->
        drawLine(Color(0xAA9FF7FF), at(hand.points[a]), at(hand.points[b]), strokeWidth = 2.5f)
    }
    hand.points.forEach { p -> drawCircle(Color(0xFF39FF14), radius = 5f, center = at(p)) }
}

/** X-ray look: glowing bone shafts with a white core, and hollow joints. */
private fun DrawScope.drawXray(hand: HandSample, at: (HandPoint) -> Offset) {
    HAND_BONES.forEach { (a, b) ->
        val start = at(hand.points[a])
        val end = at(hand.points[b])
        drawLine(Color(0x338A2BE2), start, end, strokeWidth = 30f, cap = StrokeCap.Round)
        drawLine(Color(0x5500E5FF), start, end, strokeWidth = 14f, cap = StrokeCap.Round)
        drawLine(Color(0xFFEFFFFF), start, end, strokeWidth = 3f, cap = StrokeCap.Round)
    }
    hand.points.forEach { p -> drawCircle(Color(0xFF7FFFD4), radius = 8f, center = at(p), style = Stroke(width = 2f)) }
}

private fun DrawScope.drawHologram(session: VisionSession, nativePaint: AndroidPaint) {
    val c = Offset(size.width * 0.5f, size.height * 0.46f)
    val radius = min(size.width, size.height) * 0.19f * session.hologramScale
    drawCircle(Color(0x2200BFFF), radius * 1.38f, c)
    drawCircle(Color(0x4400E5FF), radius * 1.12f, c)
    drawCircle(Color(0xFF00D9FF), radius, c, style = Stroke(3.5f))
    drawCircle(Color(0x8899F6FF), radius * 0.78f, c, style = Stroke(1.5f))
    val yaw = Math.toRadians(session.hologramYaw.toDouble()).toFloat()
    val pitch = Math.toRadians(session.hologramPitch.toDouble()).toFloat()
    for (i in 0..2) {
        val angle = yaw + i * (PI.toFloat() / 3f)
        val path = Path()
        for (step in 0..80) {
            val t = step / 80f * 2f * PI.toFloat()
            val x = c.x + radius * cos(t) * cos(angle)
            val y = c.y + radius * sin(t) * cos(pitch)
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Color(0xAA55EFFF), style = Stroke(2f))
    }
    drawCircle(Color.White, 4f, Offset(c.x - radius * 0.25f, c.y - radius * 0.2f))
    drawCircle(Color(0xFF00E5FF), 7f, c)
    val status = if (session.hologramGrabbed) "GRABBED / TRACKING" else "OPEN PALM / RELEASE"
    nativePaint.color = android.graphics.Color.CYAN
    nativePaint.textSize = 26f
    drawContext.canvas.nativeCanvas.drawText("HOLOGRAM CORE  •  $status", 22f, size.height * 0.16f, nativePaint)
    drawContext.canvas.nativeCanvas.drawText("ROT ${session.hologramYaw.toInt()}°  TILT ${session.hologramPitch.toInt()}°  ZOOM ${"%.2f".format(session.hologramScale)}x", 22f, size.height * 0.20f, nativePaint)
    drawRect(Color(0x9900182A), Offset(14f, size.height * 0.82f), androidx.compose.ui.geometry.Size(size.width - 28f, 62f))
    drawContext.canvas.nativeCanvas.drawText("PINCH: GRAB   •   TWO HANDS: ZOOM   •   OPEN PALM: RELEASE", 26f, size.height * 0.87f, nativePaint)
}

private fun DrawScope.drawHologram3d(session: VisionSession, nativePaint: AndroidPaint) {
    val center = Offset(size.width * 0.5f, size.height * 0.46f)
    val radius = min(size.width, size.height) * 0.22f * session.hologramScale
    val yaw = Math.toRadians(session.hologramYaw.toDouble()).toFloat()
    val pitch = Math.toRadians(session.hologramPitch.toDouble()).toFloat()
    fun project(lat: Float, lon: Float): Pair<Offset, Float> {
        val x0 = cos(lat) * sin(lon)
        val y0 = sin(lat)
        val z0 = cos(lat) * cos(lon)
        val x1 = x0 * cos(yaw) + z0 * sin(yaw)
        val z1 = -x0 * sin(yaw) + z0 * cos(yaw)
        val y1 = y0 * cos(pitch) - z1 * sin(pitch)
        val z2 = y0 * sin(pitch) + z1 * cos(pitch)
        val perspective = 2.8f / (2.8f - z2 * 0.42f)
        return Pair(Offset(center.x + x1 * radius * perspective, center.y - y1 * radius * perspective), z2)
    }
    drawCircle(Color(0x2200BFFF), radius * 1.45f, center, blendMode = BlendMode.Plus)
    drawCircle(Color(0x3300E5FF), radius * 1.17f, center, blendMode = BlendMode.Plus)
    for (ring in 1..8) {
        val latitude = -PI.toFloat() / 2f + ring * PI.toFloat() / 9f
        var previous: Pair<Offset, Float>? = null
        for (step in 0..96) {
            val point = project(latitude, step / 96f * 2f * PI.toFloat())
            previous?.let { prev ->
                val alpha = if (point.second >= 0f && prev.second >= 0f) 0.88f else 0.16f
                drawLine(Color(0.12f, 0.9f, 1f, alpha), prev.first, point.first, 1.7f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
            }
            previous = point
        }
    }
    for (meridian in 0 until 12) {
        val longitude = meridian / 12f * 2f * PI.toFloat()
        var previous: Pair<Offset, Float>? = null
        for (step in 0..72) {
            val latitude = -PI.toFloat() / 2f + step / 72f * PI.toFloat()
            val point = project(latitude, longitude)
            previous?.let { prev ->
                val alpha = if (point.second >= 0f && prev.second >= 0f) 0.84f else 0.14f
                drawLine(Color(0.2f, 0.7f, 1f, alpha), prev.first, point.first, 1.5f, blendMode = BlendMode.Plus)
            }
            previous = point
        }
    }
    for (ring in 0..2) {
        val orbit = Path()
        val tilt = yaw * 0.28f + ring * PI.toFloat() / 3f
        for (step in 0..96) {
            val t = step / 96f * 2f * PI.toFloat()
            val x = center.x + cos(t) * radius * 1.35f
            val y = center.y + sin(t) * radius * (0.2f + ring * 0.045f) + sin(tilt) * 3f
            if (step == 0) orbit.moveTo(x, y) else orbit.lineTo(x, y)
        }
        drawPath(orbit, Color(0x7733DFFF), style = Stroke(2f), blendMode = BlendMode.Plus)
        drawCircle(Color(0xFFBDFBFF), 4f, Offset(center.x + cos(tilt) * radius * 1.35f, center.y + sin(tilt) * radius * 0.3f), blendMode = BlendMode.Plus)
    }
    drawCircle(Color(0x2200DFFF), radius * 0.68f, center, blendMode = BlendMode.Plus)
    nativePaint.color = android.graphics.Color.CYAN
    nativePaint.textSize = 22f
    drawContext.canvas.nativeCanvas.drawText("SYSTEM LOCKED // HOLOGRAM CORE", 18f, 34f, nativePaint)
    drawContext.canvas.nativeCanvas.drawText("YAW " + session.hologramYaw.toInt() + " PITCH " + session.hologramPitch.toInt() + " ZOOM " + session.hologramScale, 18f, 62f, nativePaint)
    drawContext.canvas.nativeCanvas.drawText("HANDS " + session.hands.size + " POINTS " + session.hands.sumOf { it.points.size } + " FPS " + session.fps, 18f, 90f, nativePaint)
    drawContext.canvas.nativeCanvas.drawText(if (session.hologramGrabbed) "GESTURE: PINCH / GRABBED" else "GESTURE: RELEASE / AUTO", 18f, 118f, nativePaint)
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
        var line = "fps ${session.fps} | ${session.mode.label}"
        if (session.mode == VisionMode.AIR_GUITAR) {
            line += if (session.soundReady) " | sound on" else " | sound off"
            if (session.lastNote.isNotEmpty()) line += " | ${session.lastNote}"
        }
        add(line)
    }
    val lineHeight = 34f
    drawRect(Color(0xAA000000), topLeft = Offset(12f, 12f), size = androidx.compose.ui.geometry.Size(620f, lineHeight * lines.size + 16f))
    nativePaint.color = android.graphics.Color.rgb(180, 255, 200)
    lines.forEachIndexed { index, text ->
        drawContext.canvas.nativeCanvas.drawText(text, 24f, 42f + index * lineHeight, nativePaint)
    }
}

/** Soft particle trail: older puffs are bigger and fainter, the newest is small and bright. */
private fun DrawScope.drawSmoke(points: List<HandPoint>, at: (HandPoint) -> Offset) {
    val n = points.size
    points.forEachIndexed { index, point ->
        val t = (index + 1).toFloat() / n
        val center = at(point)
        val radius = 12f + 46f * (1f - t)
        drawCircle(Color(0f, 0.9f, 1f, 0.04f + 0.16f * t), radius = radius, center = center)
        drawCircle(Color(0.75f, 0.45f, 1f, 0.03f + 0.10f * t), radius = radius * 0.55f, center = center)
        drawCircle(Color.White.copy(alpha = 0.05f + 0.20f * t), radius = 4f + 4f * t, center = center)
    }
}

/** Glowing harp strings: one string joins two pinched hands and vibrates while it is held. */
private fun DrawScope.drawStrings(pinches: List<HandPoint>, at: (HandPoint) -> Offset) {
    pinches.forEach { p -> drawCircle(Color(0xFFB0F4FF), radius = 7f, center = at(p)) }
    if (pinches.size < 2) return
    val a = at(pinches[0])
    val b = at(pinches[1])
    val time = (System.nanoTime() / 1_000_000_000.0).toFloat()
    val path = Path()
    val steps = 32
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val x = a.x + (b.x - a.x) * t
        val y = a.y + (b.y - a.y) * t
        val wobble = 12f * sin(PI.toFloat() * t) * sin(time * 2f * PI.toFloat() * 6f)
        if (i == 0) path.moveTo(x, y + wobble) else path.lineTo(x, y + wobble)
    }
    drawPath(path, Color(0x6600E5FF), style = Stroke(width = 14f, cap = StrokeCap.Round))
    drawPath(path, Color(0xDDEFFFFF), style = Stroke(width = 3f, cap = StrokeCap.Round))
}

private fun DrawScope.drawAnatomicalSkull(face: List<HandPoint>, bitmap: Bitmap, at: (HandPoint) -> Offset) {
    if (face.size < 468) return
    val center = at(face[168])
    val left = at(face[33]); val right = at(face[263])
    val top = at(face[10]); val bottom = at(face[152])
    val width = kotlin.math.hypot((right.x-left.x).toDouble(), (right.y-left.y).toDouble()).toFloat() * 2.45f
    val height = kotlin.math.hypot((bottom.x-top.x).toDouble(), (bottom.y-top.y).toDouble()).toFloat() * 1.42f
    val angle = Math.toDegrees(atan2((right.y-left.y).toDouble(), (right.x-left.x).toDouble())).toFloat()
    val matrix = Matrix().apply {
        setTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
        postScale(width / bitmap.width, height / bitmap.height)
        postRotate(angle)
        postTranslate(center.x, center.y)
    }
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        alpha = 190
        colorFilter = LightingColorFilter(android.graphics.Color.rgb(80, 220, 255), android.graphics.Color.rgb(20, 30, 60))
        setShadowLayer(16f, 0f, 0f, android.graphics.Color.CYAN)
    }
    drawContext.canvas.nativeCanvas.drawBitmap(bitmap, matrix, paint)
}

private fun DrawScope.drawAnatomicalHand(hand: HandSample, bitmap: Bitmap, at: (HandPoint) -> Offset) {
    if (hand.points.size < 21) return
    val wrist = at(hand.points[0]); val middle = at(hand.points[9])
    val index = at(hand.points[5]); val pinky = at(hand.points[17])
    val center = Offset((wrist.x + middle.x) / 2f, (wrist.y + middle.y) / 2f)
    val width = kotlin.math.hypot((index.x-pinky.x).toDouble(), (index.y-pinky.y).toDouble()).toFloat() * 2f
    val height = kotlin.math.hypot((middle.x-wrist.x).toDouble(), (middle.y-wrist.y).toDouble()).toFloat() * 2.3f
    val angle = Math.toDegrees(atan2((middle.y-wrist.y).toDouble(), (middle.x-wrist.x).toDouble())).toFloat() - 90f
    val matrix = Matrix().apply {
        setTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
        postScale(width / bitmap.width, height / bitmap.height)
        postRotate(angle)
        postTranslate(center.x, center.y)
    }
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        alpha = 195
        colorFilter = LightingColorFilter(android.graphics.Color.rgb(90, 225, 255), android.graphics.Color.rgb(15, 35, 65))
        setShadowLayer(14f, 0f, 0f, android.graphics.Color.CYAN)
    }
    drawContext.canvas.nativeCanvas.drawBitmap(bitmap, matrix, paint)
}

private fun DrawScope.drawXrayMissing(paint: AndroidPaint) {
    paint.color = android.graphics.Color.RED
    paint.textSize = 28f
    drawContext.canvas.nativeCanvas.drawText("X-RAY ASSET MISSING", 22f, size.height * 0.22f, paint)
}

private val HAND_BONES: List<Pair<Int, Int>> = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    0 to 5, 5 to 6, 6 to 7, 7 to 8,
    5 to 9, 9 to 10, 10 to 11, 11 to 12,
    9 to 13, 13 to 14, 14 to 15, 15 to 16,
    13 to 17, 17 to 18, 18 to 19, 19 to 20,
    0 to 17
)

/** Rotates a camera frame upright. No mirroring here: the overlay mapper mirrors to match the preview. */
private fun rotateUpright(source: Bitmap, rotationDegrees: Int): Bitmap {
    if (rotationDegrees == 0) return source
    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}
