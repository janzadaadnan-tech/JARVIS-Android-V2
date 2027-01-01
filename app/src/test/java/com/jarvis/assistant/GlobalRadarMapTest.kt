package com.jarvis.assistant

import com.jarvis.assistant.futuristic.GlobalGeocodingClient
import com.jarvis.assistant.futuristic.RadarMapLayer
import com.jarvis.assistant.futuristic.RadarMapStyles
import com.jarvis.assistant.futuristic.RadarPlace
import com.jarvis.assistant.futuristic.WorldCityCatalog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GlobalRadarMapTest {

    @Test
    fun allMapLayersUseLegitimateHttpsSourcesWithAttribution() {
        for (layer in RadarMapLayer.entries) {
            assertTrue("Attribution missing for $layer", layer.attribution.isNotBlank())
            val spec = RadarMapStyles.styleUrlFor(layer)
            if (RadarMapStyles.isRemoteStyleUrl(layer)) {
                assertTrue("Remote style URL must use HTTPS: $spec", spec.startsWith("https://"))
            } else {
                val json = JSONObject(spec)
                assertEquals(8, json.getInt("version"))
                val tileUrl = json.getJSONObject("sources")
                    .getJSONObject("jarvis-raster")
                    .getJSONArray("tiles")
                    .getString(0)
                assertTrue("Raster tile URL must use HTTPS: $tileUrl", tileUrl.startsWith("https://"))
                assertTrue(
                    "Attribution missing in style JSON for $layer",
                    json.getJSONObject("sources").getJSONObject("jarvis-raster").getString("attribution").isNotBlank()
                )
            }
        }
    }

    @Test
    fun parseOpenMeteoSearchResponseExtractsCoordsTimezoneElevationAndPopulation() {
        val raw = """
            {
              "results": [
                {
                  "name": "Karachi",
                  "latitude": 24.8608,
                  "longitude": 67.0104,
                  "elevation": 8.0,
                  "feature_code": "PPLA",
                  "country": "Pakistan",
                  "admin1": "Sindh",
                  "timezone": "Asia/Karachi",
                  "population": 14910352
                },
                {
                  "name": "New Delhi",
                  "latitude": 28.6358,
                  "longitude": 77.2245,
                  "elevation": 216.0,
                  "feature_code": "PPLC",
                  "country": "India",
                  "admin1": "Delhi",
                  "timezone": "Asia/Kolkata",
                  "population": 250000
                }
              ]
            }
        """.trimIndent()
        val results = GlobalGeocodingClient.parseOpenMeteoSearchResponse(raw)
        assertEquals(2, results.size)
        val khi = results[0]
        assertEquals("Karachi", khi.primaryName)
        assertEquals("Pakistan", khi.country)
        assertEquals("Asia/Karachi", khi.timezoneId)
        assertEquals(8.0, khi.elevationMeters!!, 0.01)
        assertEquals(14910352L, khi.population)
        assertTrue(khi.isLiveVerified)
        assertTrue(khi.formattedCoords().contains("N") && khi.formattedCoords().contains("E"))
    }

    @Test
    fun parsePhotonNearbyPoisSortsByDistanceAndFiltersFarResults() {
        val raw = """
            {
              "features": [
                {
                  "geometry": { "coordinates": [55.2744, 25.1972] },
                  "properties": { "name": "Burj Khalifa", "city": "Dubai", "country": "UAE", "osm_value": "attraction" }
                },
                {
                  "geometry": { "coordinates": [55.2796, 25.1985] },
                  "properties": { "name": "Dubai Mall", "city": "Dubai", "country": "UAE", "osm_value": "mall" }
                },
                {
                  "geometry": { "coordinates": [139.7671, 35.6812] },
                  "properties": { "name": "Tokyo Station", "city": "Tokyo", "country": "Japan", "osm_value": "station" }
                }
              ]
            }
        """.trimIndent()
        val pois = GlobalGeocodingClient.parsePhotonNearbyPois(raw, originLat = 25.2048, originLon = 55.2708)
        assertEquals(2, pois.size)
        assertEquals("Burj Khalifa", pois[0].name)
        assertTrue(pois[0].distanceKm <= pois[1].distanceKm)
        assertTrue(pois[0].distanceKm < 2.0)
    }

    @Test
    fun parseNominatimReverseResponseHandlesLandAndOcean() {
        val landJson = """
            {
              "name": "Big Ben",
              "lat": "51.5007",
              "lon": "-0.1246",
              "type": "attraction",
              "display_name": "Big Ben, Westminster, London, United Kingdom",
              "address": { "city": "London", "state": "Greater London", "country": "United Kingdom" }
            }
        """.trimIndent()
        val land = GlobalGeocodingClient.parseNominatimReverseResponse(landJson, 51.5, -0.12)
        assertEquals("Big Ben", land.primaryName)
        assertEquals("United Kingdom", land.country)
        assertTrue(land.isLiveVerified)

        val oceanJson = """{"error":"Unable to geocode"}"""
        val ocean = GlobalGeocodingClient.parseNominatimReverseResponse(oceanJson, 0.0, -30.0)
        assertTrue(ocean.primaryName.contains("Open Water", ignoreCase = true))
        assertTrue(ocean.isLiveVerified)
    }

    @Test
    fun parseOpenMeteoWeatherResponseHandlesCurrentMetricsAndWmoCodes() {
        val raw = """
            {
              "timezone": "Asia/Dubai",
              "timezone_abbreviation": "GST",
              "elevation": 5.0,
              "current": {
                "time": "2026-12-25T22:30",
                "temperature_2m": 24.3,
                "apparent_temperature": 25.0,
                "relative_humidity_2m": 58,
                "wind_speed_10m": 12.6,
                "weather_code": 2,
                "is_day": 0
              }
            }
        """.trimIndent()
        val metrics = GlobalGeocodingClient.parseOpenMeteoWeatherResponse(raw)
        assertEquals(24.3, metrics.temperatureC!!, 0.01)
        assertEquals(58, metrics.humidityPercent)
        assertEquals("Partly cloudy", metrics.conditionLabel)
        assertEquals("Asia/Dubai", metrics.timezoneId)
        assertEquals("GST", metrics.timezoneAbbrev)
        assertEquals(false, metrics.isDay)
        assertEquals(5.0, metrics.elevationMeters!!, 0.01)
    }

    @Test
    fun radarPlaceCoordinatesAndOfflineCatalogPreserved() {
        val nyc = RadarPlace(
            displayName = "New York, USA",
            primaryName = "New York",
            country = "USA",
            lat = 40.7128,
            lon = -74.0060
        )
        assertTrue(nyc.formattedCoords().contains("N") && nyc.formattedCoords().contains("W"))
        assertFalse(nyc.isLiveVerified)
        assertEquals(30, WorldCityCatalog.locations.size)
        assertNotNull(WorldCityCatalog.locations.firstOrNull { it.city == "London" })
        assertNotNull(WorldCityCatalog.locations.firstOrNull { it.city == "New Delhi" })
    }
}
