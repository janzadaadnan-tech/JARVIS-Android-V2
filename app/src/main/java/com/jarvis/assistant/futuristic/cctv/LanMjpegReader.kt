package com.jarvis.assistant.futuristic.cctv

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

class CameraAuthException : IOException("Private CCTV — Login/Credentials Required")

/**
 * Reads JPEG frames from a camera on the home network over plain HTTP. The app keeps cleartext
 * traffic disabled, so this deliberately accepts private LAN addresses only.
 */
object LanMjpegReader {

    private const val MAX_FRAME_BYTES = 4 * 1024 * 1024

    /** Blocks, calling [onFrame] for each JPEG until the stream ends or [keepGoing] returns false. */
    fun read(url: String, username: String, password: String, socket: Socket, keepGoing: () -> Boolean, onFrame: (ByteArray) -> Unit) {
        val uri = URI(url)
        val host = uri.host.orEmpty()
        require(CameraParsers.isPrivateLanHost(host)) { "Plain http is only allowed for home network cameras." }
        val port = if (uri.port > 0) uri.port else 80
        val path = (uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
        socket.use {
            it.connect(InetSocketAddress(host, port), 8_000)
            it.soTimeout = 15_000
            val auth = if (username.isNotBlank()) {
                "Authorization: Basic " + Base64.encodeToString("$username:$password".toByteArray(), Base64.NO_WRAP) + "\r\n"
            } else ""
            it.getOutputStream().write("GET $path HTTP/1.0\r\nHost: $host:$port\r\n$auth\r\n".toByteArray())
            val input = BufferedInputStream(it.getInputStream())
            val status = readLine(input)
            if (status.contains(" 401") || status.contains(" 403")) throw CameraAuthException()
            if (!status.contains(" 200")) throw IOException("Camera replied: $status")
            var frames = 0
            while (keepGoing()) {
                val frame = nextJpeg(input) ?: break
                frames++
                onFrame(frame)
            }
            if (frames == 0 && keepGoing()) throw IOException("No video frames received.")
        }
    }

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (line.length < 512) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) line.append(c.toChar())
        }
        return line.toString()
    }

    /** Next complete JPEG (FF D8 ... FF D9) in the stream, or null at the end. */
    fun nextJpeg(input: InputStream): ByteArray? {
        var previous = -1
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (previous == 0xFF && c == 0xD8) break
            previous = c
        }
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xD8)
        previous = -1
        while (out.size() < MAX_FRAME_BYTES) {
            val c = input.read()
            if (c < 0) return null
            out.write(c)
            if (previous == 0xFF && c == 0xD9) return out.toByteArray()
            previous = c
        }
        return null
    }
}
