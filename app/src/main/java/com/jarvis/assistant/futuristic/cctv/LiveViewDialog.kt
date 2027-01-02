package com.jarvis.assistant.futuristic.cctv

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import java.net.Socket
import java.util.Locale
import kotlin.concurrent.thread

private const val CONNECTING = "CONNECTING…"
private const val LOGIN_REQUIRED = "Private CCTV — Login/Credentials Required"

/** Live view window for one camera. The status only says LIVE once frames are actually playing. */
@Composable
fun LiveViewDialog(camera: CameraFeed, distanceKm: Double, onDismiss: () -> Unit) {
    var attempt by remember(camera.id) { mutableIntStateOf(0) }
    var fullscreen by remember { mutableStateOf(false) }
    var status by remember(camera.id, attempt) {
        mutableStateOf(if (camera.kind == FeedKind.NONE) camera.listStatus() else CONNECTING)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = Color(0xFF020914),
            modifier = (if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().padding(10.dp))
                .testTag("cctv_live_view")
        ) {
            Column(Modifier.padding(if (fullscreen) 4.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(camera.name, color = JarvisCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(
                    "${camera.type.label} • ${camera.source} • ID ${camera.id}",
                    color = JarvisTextSecondary, fontSize = 11.sp, maxLines = 1
                )
                Text(
                    String.format(Locale.US, "%.5f, %.5f • %.2f km", camera.lat, camera.lon, distanceKm),
                    color = JarvisTextSecondary, fontSize = 11.sp
                )
                Text(status, color = JarvisTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = (if (fullscreen) Modifier.weight(1f) else Modifier.height(240.dp))
                        .fillMaxWidth()
                        .background(Color.Black)
                ) {
                    key(camera.id, attempt) {
                        when (camera.kind) {
                            FeedKind.NONE -> Text(camera.listStatus(), color = JarvisTextSecondary, fontSize = 12.sp)
                            FeedKind.RTSP, FeedKind.HLS, FeedKind.VIDEO_CLIP -> VideoFeed(camera) { status = it }
                            FeedKind.MJPEG ->
                                if (camera.url.startsWith("http://")) LanFeed(camera) { status = it }
                                else WebFeed(camera) { status = it }
                            else -> WebFeed(camera) { status = it }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { attempt++ }) { Text("Refresh", color = JarvisCyan) }
                    OutlinedButton(onClick = { fullscreen = !fullscreen }) {
                        Text(if (fullscreen) "Chhota" else "Fullscreen", color = JarvisCyan)
                    }
                    OutlinedButton(onClick = onDismiss) { Text("Close", color = JarvisCyan) }
                }
            }
        }
    }
}

private fun basicAuth(camera: CameraFeed): Map<String, String> =
    if (camera.username.isBlank()) emptyMap()
    else mapOf(
        "Authorization" to "Basic " + android.util.Base64.encodeToString(
            "${camera.username}:${camera.password}".toByteArray(), android.util.Base64.NO_WRAP
        )
    )

private fun rtspUri(camera: CameraFeed): Uri {
    val uri = Uri.parse(camera.url)
    if (camera.username.isBlank() || uri.encodedAuthority?.contains('@') == true) return uri
    val userInfo = Uri.encode(camera.username) + ":" + Uri.encode(camera.password)
    return uri.buildUpon().encodedAuthority("$userInfo@${uri.encodedAuthority}").build()
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun VideoFeed(camera: CameraFeed, onStatus: (String) -> Unit) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            if (camera.kind == FeedKind.RTSP) {
                setMediaSource(
                    RtspMediaSource.Factory().setForceUseRtpTcp(true)
                        .createMediaSource(MediaItem.fromUri(rtspUri(camera)))
                )
            } else {
                val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(basicAuth(camera))
                setMediaSource(
                    DefaultMediaSourceFactory(context).setDataSourceFactory(http)
                        .createMediaSource(MediaItem.fromUri(camera.url))
                )
            }
            if (camera.kind == FeedKind.VIDEO_CLIP) repeatMode = Player.REPEAT_MODE_ONE
        }
    }
    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> onStatus(if (camera.kind == FeedKind.VIDEO_CLIP) "RECENT CLIP" else "LIVE")
                    Player.STATE_ENDED -> onStatus("OFFLINE — stream ended")
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val detail = generateSequence<Throwable>(error) { it.cause }.joinToString(" ") { it.message.orEmpty() }
                onStatus(
                    if ("401" in detail || "403" in detail || "Unauthorized" in detail) LOGIN_REQUIRED
                    else "OFFLINE — ${error.errorCodeName}"
                )
            }
        })
        player.prepare()
        player.playWhenReady = true
        onDispose { player.release() }
    }
    AndroidView(factory = { PlayerView(it).apply { this.player = player } }, modifier = Modifier.fillMaxSize())
}

@Composable
private fun LanFeed(camera: CameraFeed, onStatus: (String) -> Unit) {
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    DisposableEffect(camera.id) {
        var active = true
        val socket = Socket()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        thread(name = "jarvis-mjpeg") {
            try {
                LanMjpegReader.read(camera.url, camera.username, camera.password, socket, { active }) { bytes ->
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    if (bitmap != null) main.post { if (active) { frame = bitmap; onStatus("LIVE") } }
                }
                main.post { if (active) onStatus("OFFLINE — stream ended") }
            } catch (error: CameraAuthException) {
                main.post { if (active) onStatus(LOGIN_REQUIRED) }
            } catch (error: Exception) {
                main.post { if (active) onStatus("OFFLINE — ${error.message ?: "not reachable"}") }
            }
        }
        onDispose {
            active = false
            runCatching { socket.close() }
        }
    }
    frame?.let { Image(bitmap = it, contentDescription = camera.name, modifier = Modifier.fillMaxSize()) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebFeed(camera: CameraFeed, onStatus: (String) -> Unit) {
    var holder by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) { onDispose { holder?.let { it.stopLoading(); it.destroy() } } }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                holder = this
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = object : WebViewClient() {
                    private var failed = false

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.url.scheme != "https"

                    override fun onReceivedHttpAuthRequest(
                        view: WebView, handler: android.webkit.HttpAuthHandler, host: String, realm: String
                    ) {
                        if (camera.username.isNotBlank() && handler.useHttpAuthUsernamePassword() &&
                            host == Uri.parse(camera.url).host
                        ) {
                            handler.proceed(camera.username, camera.password)
                        } else {
                            failed = true
                            handler.cancel()
                            onStatus(LOGIN_REQUIRED)
                        }
                    }

                    override fun onReceivedError(
                        view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError
                    ) {
                        if (request.isForMainFrame) {
                            failed = true
                            onStatus("OFFLINE — ${error.description}")
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (failed) return
                        // A web page loading does not prove the camera inside it is live.
                        onStatus(if (camera.kind == FeedKind.IMAGE) "SNAPSHOT" else "PAGE LOADED — player dekhein")
                    }
                }
                val videoId = CameraParsers.youtubeVideoId(camera.url)
                if (videoId != null) {
                    val html = "<html><body style='margin:0;background:#000'><iframe width='100%' height='100%' " +
                        "src='https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1' frameborder='0' " +
                        "referrerpolicy='strict-origin-when-cross-origin' allow='autoplay; encrypted-media' " +
                        "allowfullscreen></iframe></body></html>"
                    loadDataWithBaseURL("https://com.jarvis.assistant/", html, "text/html", "utf-8", null)
                } else {
                    loadUrl(camera.url)
                }
            }
        }
    )
}
