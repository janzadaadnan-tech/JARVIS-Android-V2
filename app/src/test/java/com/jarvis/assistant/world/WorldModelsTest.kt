package com.jarvis.assistant.world

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * These tests use small fixtures that follow each provider's documented field names.
 * They prove the parsers and filters work on that shape. They do NOT prove that the live
 * services currently answer in this shape; that needs a device or an allowed network check.
 */
class WorldModelsTest {

    private val now = 1798538400000L // 2026-12-29 10:00 UTC

    private val usgsFixture = """
        {
          "type": "FeatureCollection",
          "metadata": { "generated": 1798538100000, "title": "USGS All Earthquakes, Past Day" },
          "features": [
            { "id": "us1", "type": "Feature",
              "properties": { "mag": 5.2, "place": "45 km NE of Quetta, Pakistan", "time": ${now - 2 * 3600_000L}, "url": "https://earthquake.usgs.gov/earthquakes/eventpage/us1", "tsunami": 0 },
              "geometry": { "type": "Point", "coordinates": [67.0, 30.5, 12.4] } },
            { "id": "us2", "type": "Feature",
              "properties": { "mag": 3.1, "place": "Somewhere in Chile", "time": ${now - 30 * 60_000L}, "url": "http://insecure.example/x", "tsunami": 1 },
              "geometry": { "type": "Point", "coordinates": [-70.2, -33.1, 20.0] } },
            { "id": "bad1", "properties": { "place": "no magnitude" }, "geometry": { "coordinates": [1.0, 2.0, 3.0] } },
            { "id": "bad2", "properties": { "mag": 4.0, "time": ${now}, "place": "lat out of range" },
              "geometry": { "coordinates": [10.0, 95.0, 1.0] } }
          ]
        }
    """.trimIndent()

    @Test fun usgsParserReadsValidEventsAndSkipsMalformedOnes() {
        val feed = UsgsEarthquakeParser.parse(usgsFixture)
        assertEquals(2, feed.quakes.size)
        assertEquals(1798538100000L, feed.generatedMillis)
        val first = feed.quakes.first { it.id == "us1" }
        assertEquals(5.2, first.magnitude, 0.0001)
        assertEquals(30.5, first.latitude, 0.0001)
        assertEquals(67.0, first.longitude, 0.0001)
        assertEquals(12.4, first.depthKm, 0.0001)
        assertFalse(first.tsunami)
    }

    @Test fun insecureEventLinksAreDropped() {
        val feed = UsgsEarthquakeParser.parse(usgsFixture)
        assertNull(feed.quakes.first { it.id == "us2" }.url)
        assertNotNull(feed.quakes.first { it.id == "us1" }.url)
        assertTrue(feed.quakes.first { it.id == "us2" }.tsunami)
    }

    @Test fun filterAppliesMagnitudeWindowAndRegion() {
        val feed = UsgsEarthquakeParser.parse(usgsFixture)
        val pakistanQuake = QuakeFilter.apply(feed.quakes, 2.5, QuakeWindow.DAY, QuakeRegion.SOUTH_ASIA, now)
        assertEquals(listOf("us1"), pakistanQuake.map { it.id })

        // Magnitude 3.1 quake is in Chile, outside South Asia, so it is excluded by region.
        val chile = QuakeFilter.apply(feed.quakes, 2.5, QuakeWindow.DAY, QuakeRegion.AMERICAS, now)
        assertEquals(listOf("us2"), chile.map { it.id })

        // Only 2 hours old: outside the past-hour window.
        assertTrue(QuakeFilter.apply(feed.quakes, 2.5, QuakeWindow.HOUR, QuakeRegion.WORLD, now).none { it.id == "us1" })

        // Raising the magnitude threshold removes the 3.1 quake.
        assertTrue(QuakeFilter.apply(feed.quakes, 4.5, QuakeWindow.DAY, QuakeRegion.WORLD, now).none { it.id == "us2" })
    }

    private val forecastFixture = """
        {
          "timezone": "Asia/Karachi",
          "current": { "time": "2026-12-29T10:00", "temperature_2m": 18.4, "wind_speed_10m": 11.0, "weather_code": 95 },
          "daily": {
            "time": ["2026-12-29", "2026-12-30"],
            "weather_code": [95, 1],
            "temperature_2m_max": [24.0, 26.5],
            "temperature_2m_min": [12.0, null],
            "precipitation_probability_max": [70, null]
          }
        }
    """.trimIndent()

    @Test fun openMeteoForecastParsesCurrentAndDailyWithMissingValues() {
        val fc = OpenMeteoParser.parseForecast(forecastFixture)
        assertEquals("Asia/Karachi", fc.timezone)
        assertEquals(95, fc.current!!.code)
        assertEquals(18.4, fc.current!!.temperatureC!!, 0.0001)
        assertEquals(2, fc.daily.size)
        assertEquals(70, fc.daily[0].precipChancePct)
        assertNull(fc.daily[1].minC)
        assertNull(fc.daily[1].precipChancePct)
    }

    @Test fun weatherCodesLabelAndSevereFlagAreForecastOnly() {
        assertEquals("Thunderstorm", WeatherCodes.label(95))
        assertTrue(WeatherCodes.isSevereForecast(95))
        assertTrue(WeatherCodes.isSevereForecast(96))
        assertFalse(WeatherCodes.isSevereForecast(1))
        assertTrue(WeatherCodes.label(777).contains("Unknown"))
    }

    @Test fun rateParserReadsSuccessAndRejectsOtherResults() {
        val ok = """
            {"result":"success","provider":"https://www.exchangerate-api.com","base_code":"USD",
             "time_last_update_utc":"Mon, 29 Dec 2026 00:00:01 +0000",
             "rates":{"USD":1,"PKR":280.5,"SAR":3.75,"EUR":0.92,"GBP":0.79,"BAD":0}}
        """.trimIndent()
        val snap = RateParser.parse(ok)!!
        assertEquals("USD", snap.base)
        assertEquals(280.5, snap.rates["PKR"]!!, 0.0001)
        assertFalse(snap.rates.containsKey("BAD"))
        assertEquals(listOf("USD", "PKR", "EUR", "GBP", "SAR"), PULSE_CURRENCIES)
        assertNull(RateParser.parse("""{"result":"error","error-type":"quota-reached"}"""))
    }

    private val rssFixture = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0"><channel><title>BBC</title>
          <item><title>Oil prices rise as OPEC considers output cut</title>
            <link>https://www.bbc.co.uk/news/business-1</link>
            <pubDate>Tue, 29 Dec 2026 10:00:00 GMT</pubDate></item>
          <item><title>No secure link here</title><link>http://insecure.example/a</link>
            <pubDate>Tue, 29 Dec 2026 09:00:00 GMT</pubDate></item>
          <item><title>Trade talks continue</title><link>https://www.bbc.co.uk/news/world-2</link></item>
        </channel></rss>
    """.trimIndent()

    @Test fun rssParserKeepsSecureItemsAndReadsPublicationDate() {
        val items = RssParser.parse(rssFixture, "BBC News - Business")
        assertEquals(2, items.size)
        assertEquals(now, items[0].publishedMillis)
        assertNull(items[1].publishedMillis)
        assertEquals("BBC News - Business", items[0].source)
    }

    @Test fun newsFreshnessNeverCallsOldNewsBreaking() {
        assertEquals("Published 3 h ago", Freshness.label(now - 3 * 3_600_000L, now))
        val old = Freshness.label(now - 3 * 24 * 3_600_000L, now)
        assertTrue(old.startsWith("Older news"))
        assertTrue(old.contains("not breaking"))
        assertTrue(Freshness.isStale(now - 3 * 24 * 3_600_000L, now))
        assertFalse(Freshness.isStale(null, now))
    }

    @Test fun economyFilterMatchesTopicsOnly() {
        assertTrue(NewsFilter.isEconomyOrGeopolitics("Oil prices rise as OPEC considers output cut"))
        assertTrue(NewsFilter.isEconomyOrGeopolitics("New tariff talks between two countries"))
        assertFalse(NewsFilter.isEconomyOrGeopolitics("Cricket final result"))
    }

    @Test fun tripValidationRejectsBadInputAndAcceptsGoodInput() {
        val ok = TripInputValidator.validate("Karachi", "Lahore", "2027-01-15", "3")
        assertTrue(ok is TripInputResult.Valid)
        assertEquals(3, (ok as TripInputResult.Valid).days)

        assertTrue(TripInputValidator.validate("", "Lahore", "2027-01-15", "3") is TripInputResult.Invalid)
        assertTrue(TripInputValidator.validate("Karachi", " ", "2027-01-15", "3") is TripInputResult.Invalid)
        assertTrue(TripInputValidator.validate("Karachi", "Lahore", "15/01/2027", "3") is TripInputResult.Invalid)
        assertTrue(TripInputValidator.validate("Karachi", "Lahore", "2027-02-30", "3") is TripInputResult.Invalid)
        assertTrue(TripInputValidator.validate("Karachi", "Lahore", "2027-01-15", "0") is TripInputResult.Invalid)
        assertTrue(TripInputValidator.validate("Karachi", "Lahore", "2027-01-15", "15") is TripInputResult.Invalid)
        assertTrue(TripInputValidator.validate("Karachi", "Lahore", "2027-01-15", "two") is TripInputResult.Invalid)
    }

    @Test fun itineraryPromptForbidsInventedPricesAndGuaranteedVisas() {
        val prompt = WorldPrompts.itineraryPrompt("Karachi", "Istanbul", "2027-01-15", 4, "relaxed")
        assertTrue(prompt.contains("ESTIMATE"))
        assertTrue(prompt.contains("Do not guarantee visa approval"))
        assertTrue(prompt.contains("do not invent flight schedules"))
    }

    @Test fun directionsLinkEncodesPlacesAndUsesGoogleMapsDirections() {
        val link = DirectionsLink.build("Karachi Airport", "Lahore Fort")
        assertTrue(link.startsWith("https://www.google.com/maps/dir/?api=1"))
        assertTrue(link.contains("origin=Karachi+Airport"))
        assertTrue(link.contains("destination=Lahore+Fort"))
    }
}
