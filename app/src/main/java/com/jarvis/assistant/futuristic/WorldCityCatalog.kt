package com.jarvis.assistant.futuristic

data class WorldLocation(
    val city: String,
    val country: String,
    val lat: Double,
    val lon: Double,
    val region: String
)

/**
 * Curated global intelligence hubs with real geographic coordinates for the 3D rotating Earth globe,
 * plus simplified continent outlines in (lat, lon) degrees for genuine 3D orthographic projection.
 */
object WorldCityCatalog {

    val locations: List<WorldLocation> = listOf(
        WorldLocation("Islamabad", "Pakistan", 33.6844, 73.0479, "South Asia"),
        WorldLocation("Lahore", "Pakistan", 31.5204, 74.3587, "South Asia"),
        WorldLocation("Karachi", "Pakistan", 24.8607, 67.0011, "South Asia"),
        WorldLocation("Peshawar", "Pakistan", 34.0151, 71.5249, "South Asia"),
        WorldLocation("Quetta", "Pakistan", 30.1798, 66.9750, "South Asia"),
        WorldLocation("New Delhi", "India", 28.6139, 77.2090, "South Asia"),
        WorldLocation("Mumbai", "India", 19.0760, 72.8777, "South Asia"),
        WorldLocation("Bengaluru", "India", 12.9716, 77.5946, "South Asia"),
        WorldLocation("Dubai", "UAE", 25.2048, 55.2708, "Middle East"),
        WorldLocation("Riyadh", "Saudi Arabia", 24.7136, 46.6753, "Middle East"),
        WorldLocation("Istanbul", "Turkey", 41.0082, 28.9784, "Europe / Asia"),
        WorldLocation("London", "United Kingdom", 51.5072, -0.1276, "Europe"),
        WorldLocation("Paris", "France", 48.8566, 2.3522, "Europe"),
        WorldLocation("Berlin", "Germany", 52.5200, 13.4050, "Europe"),
        WorldLocation("Rome", "Italy", 41.9028, 12.4964, "Europe"),
        WorldLocation("Madrid", "Spain", 40.4168, -3.7038, "Europe"),
        WorldLocation("Moscow", "Russia", 55.7558, 37.6173, "Europe"),
        WorldLocation("Cairo", "Egypt", 30.0444, 31.2357, "Africa"),
        WorldLocation("Lagos", "Nigeria", 6.5244, 3.3792, "Africa"),
        WorldLocation("Cape Town", "South Africa", -33.9249, 18.4241, "Africa"),
        WorldLocation("Beijing", "China", 39.9042, 116.4074, "East Asia"),
        WorldLocation("Tokyo", "Japan", 35.6762, 139.6503, "East Asia"),
        WorldLocation("Seoul", "South Korea", 37.5665, 126.9780, "East Asia"),
        WorldLocation("Singapore", "Singapore", 1.3521, 103.8198, "Southeast Asia"),
        WorldLocation("Kuala Lumpur", "Malaysia", 3.1390, 101.6869, "Southeast Asia"),
        WorldLocation("Sydney", "Australia", -33.8688, 151.2093, "Oceania"),
        WorldLocation("New York", "USA", 40.7128, -74.0060, "North America"),
        WorldLocation("San Francisco", "USA", 37.7749, -122.4194, "North America"),
        WorldLocation("Toronto", "Canada", 43.6532, -79.3832, "North America"),
        WorldLocation("São Paulo", "Brazil", -23.5505, -46.6333, "South America")
    )

    fun search(query: String): List<WorldLocation> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return locations
        return locations.filter {
            it.city.lowercase().contains(q) ||
                it.country.lowercase().contains(q) ||
                it.region.lowercase().contains(q)
        }
    }

    // Simplified real-world continent polygons: list of (lat, lon) points
    val continentPolygons: List<List<Pair<Double, Double>>> = listOf(
        // North America
        listOf(
            70.0 to -162.0, 71.0 to -130.0, 62.0 to -110.0, 60.0 to -80.0, 52.0 to -56.0,
            44.0 to -66.0, 35.0 to -75.0, 25.0 to -80.0, 29.0 to -95.0, 20.0 to -97.0,
            10.0 to -83.0, 8.0 to -78.0, 16.0 to -95.0, 23.0 to -107.0, 32.0 to -117.0,
            48.0 to -125.0, 60.0 to -145.0, 64.0 to -165.0
        ),
        // South America
        listOf(
            12.0 to -72.0, 8.0 to -60.0, 2.0 to -50.0, -5.0 to -35.0, -15.0 to -39.0,
            -23.0 to -43.0, -34.0 to -53.0, -45.0 to -66.0, -55.0 to -68.0, -46.0 to -75.0,
            -30.0 to -72.0, -15.0 to -76.0, -5.0 to -81.0, 5.0 to -77.0
        ),
        // Europe
        listOf(
            36.0 to -9.0, 44.0 to -9.0, 48.0 to -4.0, 53.0 to 5.0, 57.0 to 10.0,
            62.0 to 6.0, 70.0 to 25.0, 68.0 to 40.0, 58.0 to 50.0, 47.0 to 40.0,
            41.0 to 29.0, 38.0 to 24.0, 41.0 to 14.0, 44.0 to 8.0, 36.0 to -5.0
        ),
        // Africa
        listOf(
            35.0 to -6.0, 37.0 to 10.0, 31.0 to 32.0, 20.0 to 38.0, 12.0 to 44.0,
            10.0 to 51.0, -2.0 to 41.0, -15.0 to 40.0, -28.0 to 32.0, -34.0 to 25.0,
            -34.0 to 18.0, -20.0 to 13.0, -6.0 to 12.0, 5.0 to 9.0, 5.0 to -7.0,
            15.0 to -17.0, 28.0 to -13.0
        ),
        // Asia (incl. Middle East, South Asia, East Asia)
        listOf(
            41.0 to 29.0, 46.0 to 42.0, 58.0 to 52.0, 68.0 to 70.0, 73.0 to 110.0,
            70.0 to 150.0, 60.0 to 165.0, 52.0 to 142.0, 40.0 to 129.0, 34.0 to 121.0,
            23.0 to 118.0, 18.0 to 109.0, 10.0 to 105.0, 1.0 to 104.0, 12.0 to 99.0,
            22.0 to 90.0, 8.0 to 77.0, 22.0 to 69.0, 25.0 to 62.0, 26.0 to 55.0,
            14.0 to 44.0, 20.0 to 39.0, 31.0 to 34.0, 36.0 to 29.0
        ),
        // Japan (approx)
        listOf(
            31.0 to 130.0, 35.0 to 135.0, 40.0 to 141.0, 44.0 to 145.0, 42.0 to 140.0, 34.0 to 132.0
        ),
        // Australia
        listOf(
            -12.0 to 131.0, -14.0 to 143.0, -24.0 to 153.0, -37.0 to 150.0, -35.0 to 136.0,
            -32.0 to 115.0, -20.0 to 116.0
        ),
        // Greenland
        listOf(
            60.0 to -45.0, 66.0 to -38.0, 78.0 to -20.0, 82.0 to -45.0, 74.0 to -60.0, 62.0 to -52.0
        ),
        // UK (approx)
        listOf(
            50.0 to -5.0, 52.0 to 1.5, 58.0 to -3.0, 57.0 to -6.0, 52.0 to -5.0
        )
    )
}
