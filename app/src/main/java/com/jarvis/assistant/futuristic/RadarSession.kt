package com.jarvis.assistant.futuristic

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jarvis.assistant.futuristic.GlobalGeocodingClient.Companion.toOfflineRadarPlace
import com.jarvis.assistant.futuristic.nav.GeoPoint
import com.jarvis.assistant.futuristic.nav.PlannedRoute
import com.jarvis.assistant.futuristic.nav.TravelMode

/** What the RADAR, NAV and CCTV tabs share, so switching tabs keeps the same point and route. */
object RadarSession {
    var selectedPlace by mutableStateOf(WorldCityCatalog.locations.first().toOfflineRadarPlace())
    var mapLayer by mutableStateOf(RadarMapLayer.TACTICAL_DARK)
    var is3d by mutableStateOf(false)
    var zoom by mutableDoubleStateOf(4.2)

    var travelMode by mutableStateOf(TravelMode.FOOT)
    var destination by mutableStateOf<RadarPlace?>(null)
    var manualOrigin by mutableStateOf<GeoPoint?>(null)
    var route by mutableStateOf<PlannedRoute?>(null)
}
