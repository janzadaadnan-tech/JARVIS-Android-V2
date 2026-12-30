package com.jarvis.assistant.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.voice.LipSyncTracker
import com.jarvis.assistant.voice.MouthTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The approved face decoded once, plus the small patches that the rig warps. About 3.8 MB in memory. */
class FaceAssets(val base: Bitmap, val mouth: Bitmap, val eyeLeft: Bitmap, val eyeRight: Bitmap) {
    companion object {
        fun load(context: Context): FaceAssets? {
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val base = BitmapFactory.decodeResource(context.resources, R.drawable.jarvis_cinematic_face, options)
                ?: return null
            if (base.width != FaceRig.SRC_W || base.height != FaceRig.SRC_H) return null
            fun cut(p: FaceRig.Patch) = Bitmap.createBitmap(base, p.x0, p.y0, p.w, p.h)
            return FaceAssets(base, cut(FaceRig.MOUTH), cut(FaceRig.EYE_LEFT), cut(FaceRig.EYE_RIGHT))
        }
    }
}

private sealed interface FaceLoad {
    data object Loading : FaceLoad
    data object Failed : FaceLoad
    class Ready(val assets: FaceAssets) : FaceLoad
}

/** ~30 fps is plenty for facial motion and keeps battery use down. */
private const val FRAME_INTERVAL_S = 1f / 30f

/**
 * The animated face. While the bitmaps decode (a few tens of ms) nothing is drawn, so there is no
 * pose jump. If decoding fails the plain static image is shown instead.
 *
 * - [animated] false (animations off or low-power): one still frame, no frame loop at all.
 * - The frame loop only runs while the screen is STARTED, so nothing runs in the background.
 * - The mouth follows [lipSync] (real playback position); it is closed whenever nothing is playing.
 */
@Composable
fun RiggedFace(
    faceState: FaceVisualState,
    audioLevel: Float,
    animated: Boolean,
    lipSync: LipSyncTracker?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val load by produceState<FaceLoad>(initialValue = FaceLoad.Loading, context) {
        value = withContext(Dispatchers.Default) {
            FaceAssets.load(context.applicationContext)?.let { FaceLoad.Ready(it) } ?: FaceLoad.Failed
        }
    }
    val currentState by rememberUpdatedState(faceState)
    val currentMic by rememberUpdatedState(audioLevel)
    val animator = remember { FaceAnimator() }
    var pose by remember { mutableStateOf(FacePose(lift = FaceAnimator.LIFT_IDLE)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(animated, lifecycleOwner, lipSync) {
        if (!animated) {
            animator.reset()
            pose = animator.pose
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                var last = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val dt = (now - last) / 1_000_000_000f
                    if (dt < FRAME_INTERVAL_S) continue
                    last = now
                    val mouth = lipSync?.sample() ?: MouthTarget.CLOSED
                    pose = animator.update(dt, currentState, mouth, currentMic)
                }
            } finally {
                animator.reset()
                pose = animator.pose
            }
        }
    }

    val a = when (val l = load) {
        FaceLoad.Loading -> return
        FaceLoad.Failed -> {
            Image(
                painter = painterResource(id = R.drawable.jarvis_cinematic_face),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
            return
        }
        is FaceLoad.Ready -> l.assets
    }

    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }
    val mouthVerts = remember { FloatArray(FaceRig.MOUTH.vertexFloats) }
    val eyeLeftVerts = remember { FloatArray(FaceRig.EYE_LEFT.vertexFloats) }
    val eyeRightVerts = remember { FloatArray(FaceRig.EYE_RIGHT.vertexFloats) }

    Canvas(modifier = modifier) {
        val p = pose // read in the draw phase only: a new pose redraws, it does not recompose
        FaceRig.fillMouth(p, mouthVerts)
        FaceRig.fillEye(left = true, pose = p, out = eyeLeftVerts)
        FaceRig.fillEye(left = false, pose = p, out = eyeRightVerts)
        val scale = size.height / FaceRig.SRC_H
        val cropLeft = (FaceRig.SRC_W - FaceRig.SRC_H * CINEMATIC_FACE_ASPECT) / 2f
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.scale(scale, scale)
            nc.translate(-cropLeft, 0f)
            nc.drawBitmap(a.base, 0f, 0f, paint)
            nc.drawBitmapMesh(a.eyeLeft, FaceRig.EYE_LEFT.cols, FaceRig.EYE_LEFT.rows, eyeLeftVerts, 0, null, 0, paint)
            nc.drawBitmapMesh(a.eyeRight, FaceRig.EYE_RIGHT.cols, FaceRig.EYE_RIGHT.rows, eyeRightVerts, 0, null, 0, paint)
            nc.drawBitmapMesh(a.mouth, FaceRig.MOUTH.cols, FaceRig.MOUTH.rows, mouthVerts, 0, null, 0, paint)
            nc.restore()
        }
    }
}
