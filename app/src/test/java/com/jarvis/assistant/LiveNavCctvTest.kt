package com.jarvis.assistant

import com.jarvis.assistant.futuristic.GlobalGeocodingClient
import com.jarvis.assistant.futuristic.cctv.CameraFeed
import com.jarvis.assistant.futuristic.cctv.CameraParsers
import com.jarvis.assistant.futuristic.cctv.CameraType
import com.jarvis.assistant.futuristic.cctv.FeedKind
import com.jarvis.assistant.futuristic.nav.GeoPoint
import com.jarvis.assistant.futuristic.nav.RoutePlanner
import com.jarvis.assistant.futuristic.nav.TravelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveNavCctvTest {

    @Test
    fun routeAnswerIsOneDirectionLineAndOneMapsLink() {
        val json = """
            {"code":"Ok","routes":[{"distance":1600,"duration":1080,
              "geometry":{"coordinates":[[73.0558,33.5984],[73.06,33.60]]},
              "legs":[{"steps":[
                {"distance":400,"maneuver":{"type":"depart"}},
                {"distance":1200,"maneuver":{"type":"turn","modifier":"right"}},
                {"distance":0,"maneuver":{"type":"arrive"}}]}]}]}
        """.trimIndent()
        val route = RoutePlanner.parse(json).single()
        assertEquals(
            "Seedha 400 m, phir right muro, 1.2 km seedha — Total 1.6 km, 18 min paidal.",
            RoutePlanner.summaryLine(route, TravelMode.FOOT)
        )
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&origin=33.598400,73.055800&destination=33.600000,73.060000&travelmode=walking",
            RoutePlanner.googleMapsLink(TravelMode.FOOT, GeoPoint(33.5984, 73.0558), GeoPoint(33.60, 73.06))
        )
    }

    @Test
    fun spokenDestinationDropsFillerWords() {
        assertEquals("Quaidabad", RoutePlanner.cleanDestination("mujhe Quaidabad jana hai"))
        assertEquals("Babar Market", RoutePlanner.cleanDestination("Babar Market ka rasta batao"))
        assertEquals("Saddar", RoutePlanner.cleanDestination("Saddar"))
    }

    @Test
    fun plainHttpIsOnlyPlayedFromTheHomeNetwork() {
        assertEquals(FeedKind.MJPEG, CameraParsers.kindForUrl("http://192.168.1.20/video"))
        assertEquals(FeedKind.NONE, CameraParsers.kindForUrl("http://8.8.8.8/video"))
        assertEquals(FeedKind.RTSP, CameraParsers.kindForUrl("rtsp://192.168.1.20:554/stream1"))
        assertEquals(FeedKind.HLS, CameraParsers.kindForUrl("https://example.com/live.m3u8?token=1"))
        assertEquals(FeedKind.YOUTUBE, CameraParsers.kindForUrl("https://youtu.be/dQw4w9WgXcQ"))
    }

    @Test
    fun mappedCameraWithoutPublishedFeedIsNeverShownAsLive() {
        val raw = """{"elements":[{"type":"node","id":7,"lat":33.6,"lon":73.05,"tags":{"man_made":"surveillance"}}]}"""
        val camera = CameraParsers.parseOverpass(raw).single()
        assertEquals(FeedKind.NONE, camera.kind)
        assertEquals("No public feed available", camera.listStatus())
    }

    @Test
    fun savedPrivateCameraRoundTrips() {
        val camera = CameraFeed(
            id = "mine-1", name = "Gate", type = CameraType.PRIVATE, lat = 33.6, lon = 73.05,
            kind = FeedKind.RTSP, url = "rtsp://192.168.1.20/stream1", source = "Mera camera",
            username = "admin", password = "secret"
        )
        assertEquals(camera, CameraParsers.decodePrivate(CameraParsers.encodePrivate(listOf(camera))).single())
    }

    @Test
    fun searchZoomMatchesTheKindOfPlace() {
        assertEquals(5.0, GlobalGeocodingClient.zoomForPlaceType("country"), 0.0)
        assertEquals(12.0, GlobalGeocodingClient.zoomForPlaceType("city"), 0.0)
        assertTrue(GlobalGeocodingClient.zoomForPlaceType("marketplace") >= 16.0)
    }
}
