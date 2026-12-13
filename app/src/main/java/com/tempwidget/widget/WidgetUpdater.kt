package com.tempwidget.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.tempwidget.R
import com.tempwidget.api.PirateWeatherApi
import com.tempwidget.data.LocationResult
import com.tempwidget.data.WeatherResult
import com.tempwidget.location.LocationManager
import com.tempwidget.utils.TemperatureUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import kotlin.math.roundToInt
import android.util.TypedValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared logic to update all main widget instances with latest weather/location
 */
suspend fun updateAllMainWidgets(context: Context) = withContext(Dispatchers.IO) {
    val appWidgetManager = AppWidgetManager.getInstance(context)
    val widgetIds = appWidgetManager.getAppWidgetIds(
        ComponentName(context, com.tempwidget.widget.TempWidgetProvider::class.java)
    )
    val locationManager = LocationManager(context)
    val weatherApi = PirateWeatherApi(context)

    widgetIds.forEach { appWidgetId ->
        val views = RemoteViews(context.packageName, R.layout.widget_layout)
        val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        // Calculate scaling factor based on width (minWidth is in dp)
        val scale = (minWidth / 200f).coerceIn(1f, 2.5f)
        // Temp text size: scale between 48sp and 130sp
        val tempTextSizeF = (48f + (130f - 48f) * ((scale - 1f) / (2.5f - 1f))).coerceIn(48f, 130f)
        val tempTextSizeC = (36f + (105f - 36f) * ((scale - 1f) / (2.5f - 1f))).coerceIn(36f, 110f)
        // Other text fields: default and max sizes
        val humidityDefault = 14f
        val dewPointDefault = 14f
        val rainChanceDefault = 14f
        val tomorrowDefault = 14f
        val locationDefault = 16f
        val widgetTimeDefault = 12f
        // Max sizes
        val humidityMax = humidityDefault * 2.5f
        val dewPointMax = dewPointDefault * 2.5f
        val rainChanceMax = rainChanceDefault * 2.5f
        val tomorrowMax = tomorrowDefault * 2.5f
        val locationMax = locationDefault * 2.5f
        val widgetTimeMax = widgetTimeDefault * 2.5f
        // Scaled sizes
        val humiditySize = (humidityDefault + (humidityMax - humidityDefault) * ((scale - 1f) / (2.5f - 1f))).coerceIn(humidityDefault, humidityMax)
        val dewPointSize = (dewPointDefault + (dewPointMax - dewPointDefault) * ((scale - 1f) / (2.5f - 1f))).coerceIn(dewPointDefault, dewPointMax)
        val rainChanceSize = (rainChanceDefault + (rainChanceMax - rainChanceDefault) * ((scale - 1f) / (2.5f - 1f))).coerceIn(rainChanceDefault, rainChanceMax)
        val tomorrowSize = (tomorrowDefault + (tomorrowMax - tomorrowDefault) * ((scale - 1f) / (2.5f - 1f))).coerceIn(tomorrowDefault, tomorrowMax)
        val locationSize = (locationDefault + (locationMax - locationDefault) * ((scale - 1f) / (2.5f - 1f))).coerceIn(locationDefault, locationMax)
        val widgetTimeSize = (widgetTimeDefault + (widgetTimeMax - widgetTimeDefault) * ((scale - 1f) / (2.5f - 1f))).coerceIn(widgetTimeDefault, widgetTimeMax)
        // Set text sizes
        views.setTextViewTextSize(R.id.temp_celsius, TypedValue.COMPLEX_UNIT_SP, tempTextSizeC)
        views.setTextViewTextSize(R.id.temp_fahrenheit, TypedValue.COMPLEX_UNIT_SP, tempTextSizeF)
        views.setTextViewTextSize(R.id.humidity, TypedValue.COMPLEX_UNIT_SP, humiditySize)
        views.setTextViewTextSize(R.id.dew_point, TypedValue.COMPLEX_UNIT_SP, dewPointSize)
        views.setTextViewTextSize(R.id.rain_chance, TypedValue.COMPLEX_UNIT_SP, rainChanceSize)
        views.setTextViewTextSize(R.id.location_name, TypedValue.COMPLEX_UNIT_SP, locationSize)
        views.setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_SP, widgetTimeSize)
        // Apply size to the two-day content rows
        views.setTextViewTextSize(R.id.tomorrow_content, TypedValue.COMPLEX_UNIT_SP, tomorrowSize)
        views.setTextViewTextSize(R.id.day_after_content, TypedValue.COMPLEX_UNIT_SP, tomorrowSize)
        // Show loading state
        views.setTextViewText(R.id.location_name, context.getString(R.string.loading_location))
        appWidgetManager.updateAppWidget(appWidgetId, views)

        if (!locationManager.hasLocationPermission()) {
            views.setTextViewText(R.id.temp_celsius, "No")
            views.setTextViewText(R.id.temp_fahrenheit, "Permission")
            views.setTextViewText(R.id.location_name, context.getString(R.string.permission_required))
            appWidgetManager.updateAppWidget(appWidgetId, views)
            return@forEach
        }
        Log.d("WidgetUpdater", "Updating location: " + locationManager.hasLocationPermission())
        when (val locationResult = locationManager.getCurrentLocation()) {
            is LocationResult.Success -> {
                val location = locationResult.location
                Log.d("WidgetUpdater", "Location name: " + location.name.toString())
                views.setTextViewText(R.id.location_name, location.name)
                when (val weatherResult = weatherApi.getWeatherData(location.latitude, location.longitude)) {
                    is WeatherResult.Success -> {
                        Log.d("WidgetUpdater", "Weather success")
                        val weatherData = weatherResult.data
                        val tempF = weatherData.currentTemperature
                        val tempC = TemperatureUtils.fahrenheitToCelsius(tempF)
                        Log.d("WidgetUpdater", "Temperature C: " + tempC.toString())
                        views.setTextViewText(
                            R.id.temp_celsius,
                            TemperatureUtils.formatTemperature(tempC, "C")
                        )
                        views.setTextViewText(
                            R.id.temp_fahrenheit,
                            TemperatureUtils.formatTemperature(tempF, "F")
                        )
                        if (weatherData.locationName != "Unknown Location") {
                            views.setTextViewText(R.id.location_name, weatherData.locationName)
                        }
                        // Set humidity and dew point
                        views.setTextViewText(
                            R.id.humidity,
                            "Humidity: ${weatherData.humidity.roundToInt()}%"
                        )
                        views.setTextViewText(
                            R.id.dew_point,
                            "Dew: ${TemperatureUtils.formatTemperature(weatherData.dewPoint, "F")}"
                        )
                        // Set rain chance next 3h
                        views.setTextViewText(
                            R.id.rain_chance,
                            "Rain (3h): ${if (weatherData.rainChanceNext3h >= 0) weatherData.rainChanceNext3h else "--"}%"
                        )
                        // Set next two days content (skip today)
                        val day1Text = formatDailyContent(
                            weatherData.day1HighF,
                            weatherData.day1LowF,
                            weatherData.day1PrecipPct
                        )
                        val day2Text = formatDailyContent(
                            weatherData.day2HighF,
                            weatherData.day2LowF,
                            weatherData.day2PrecipPct
                        )
                        views.setTextViewText(R.id.tomorrow_content, day1Text)
                        views.setTextViewText(R.id.day_after_content, day2Text)
                        // Set icons if available
                        val icon1 = resolveIconResource(weatherData.day1Icon)
                        if (icon1 != 0) {
                            views.setImageViewResource(R.id.icon_tomorrow, icon1)
                            views.setViewVisibility(R.id.icon_tomorrow, android.view.View.VISIBLE)
                        } else {
                            views.setViewVisibility(R.id.icon_tomorrow, android.view.View.GONE)
                        }
                        val icon2 = resolveIconResource(weatherData.day2Icon)
                        if (icon2 != 0) {
                            views.setImageViewResource(R.id.icon_day_after, icon2)
                            views.setViewVisibility(R.id.icon_day_after, android.view.View.VISIBLE)
                        } else {
                            views.setViewVisibility(R.id.icon_day_after, android.view.View.GONE)
                        }
                        // Set local time in bottom right (SimpleDateFormat works on every API level, unlike java.time)
                        val localTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                        views.setTextViewText(R.id.widget_time, "Updated: $localTime")
                    }
                    is WeatherResult.Error -> {
                        Log.d("WidgetUpdater", "Weather error: " + weatherResult.message)
                        views.setTextViewText(R.id.temp_celsius, "Weather")
                        views.setTextViewText(R.id.temp_fahrenheit, "Error")
                        views.setTextViewText(R.id.location_name, weatherResult.message)
                    }
                }
            }
            is LocationResult.Error -> {
                Log.d("WidgetUpdater", "Location error: " + locationResult.message)
                views.setTextViewText(R.id.temp_celsius, "Location")
                views.setTextViewText(R.id.temp_fahrenheit, "Error")
                views.setTextViewText(R.id.location_name, locationResult.message)
            }
        }
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}

private fun formatDailyContent(highF: Double, lowF: Double, precipPct: Int): String {
    val hi = if (!highF.isNaN()) "${highF.roundToInt()}" else "--"
    val lo = if (!lowF.isNaN()) "${lowF.roundToInt()}" else "--"
    val precip = if (precipPct >= 0) "$precipPct%" else "--%"
    return "$hi/$lo°F\nRain: $precip"
}

/** Maps a Pirate Weather icon name to its drawable, or 0 if there is none. */
private fun resolveIconResource(apiIcon: String): Int = when (apiIcon) {
    "clear-day" -> R.drawable.ic_clear_day
    "clear-night" -> R.drawable.ic_clear_night
    "cloudy" -> R.drawable.ic_cloudy
    "fog" -> R.drawable.ic_fog
    "hail" -> R.drawable.ic_hail
    "partly-cloudy-day" -> R.drawable.ic_partly_cloudy_day
    "partly-cloudy-night" -> R.drawable.ic_partly_cloudy_night
    "rain" -> R.drawable.ic_rain
    "sleet" -> R.drawable.ic_sleet
    "snow" -> R.drawable.ic_snow
    "thunderstorm" -> R.drawable.ic_thunderstorm
    "tornado" -> R.drawable.ic_tornado
    "wind" -> R.drawable.ic_wind
    else -> 0
}
