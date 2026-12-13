package com.tempwidget.data

/**
 * Data class representing weather information
 */
data class WeatherData(
    val currentTemperature: Double,  // Temperature in Fahrenheit (from API)
    val humidity: Double,            // Relative humidity percentage
    val dewPoint: Double,            // Dew point in Fahrenheit
    val rainChanceNext3h: Int = -1,  // % chance of rain in next 3 hours
    val locationName: String = "Unknown Location",
    val hours: List<HourForecast> = emptyList(),  // +2h, +4h, +8h (may be shorter if the API sent less)
    val days: List<DayForecast> = emptyList()     // tomorrow, day after (may be shorter)
)

/** One hour of the forecast. Temperatures are Fahrenheit; -1 / NaN mean missing. */
data class HourForecast(
    val time: Long,           // Unix seconds, start of the hour
    val temperatureF: Double,
    val precipPct: Int,
    val icon: String          // Pirate Weather icon name
)

/** One day of the forecast. Temperatures are Fahrenheit; -1 / NaN mean missing. */
data class DayForecast(
    val highF: Double,
    val lowF: Double,
    val precipPct: Int,
    val icon: String          // Pirate Weather icon name
)

/**
 * Data class representing geographical coordinates
 */
data class Location(
    val latitude: Double,
    val longitude: Double,
    val name: String = "Unknown"
)

/**
 * Result wrapper for API calls
 */
sealed class WeatherResult {
    data class Success(val data: WeatherData) : WeatherResult()
    data class Error(val message: String) : WeatherResult()
}

/**
 * Result wrapper for location services
 */
sealed class LocationResult {
    data class Success(val location: Location) : LocationResult()
    data class Error(val message: String) : LocationResult()
}
