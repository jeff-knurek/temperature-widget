package com.tempwidget.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.tempwidget.R
import com.tempwidget.api.PirateWeatherApi
import com.tempwidget.data.LocationResult
import com.tempwidget.data.WeatherData
import com.tempwidget.data.WeatherResult
import com.tempwidget.location.LocationManager
import com.tempwidget.utils.TemperatureUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** View ids of one +2h / +4h / +8h column. */
private class HourViews(val time: Int, val temp: Int, val icon: Int, val rain: Int)

/** View ids of the tomorrow / day after cells. */
private class DayViews(val temps: Int, val icon: Int, val rain: Int)

private val HOUR_VIEWS = listOf(
    HourViews(R.id.hour1_time, R.id.hour1_temp, R.id.hour1_icon, R.id.hour1_rain),
    HourViews(R.id.hour2_time, R.id.hour2_temp, R.id.hour2_icon, R.id.hour2_rain),
    HourViews(R.id.hour3_time, R.id.hour3_temp, R.id.hour3_icon, R.id.hour3_rain)
)

private val DAY_VIEWS = listOf(
    DayViews(R.id.day1_temps, R.id.day1_icon, R.id.day1_rain),
    DayViews(R.id.day2_temps, R.id.day2_icon, R.id.day2_rain)
)

/** Every text view and the dimen widget_layout.xml gives it, so both scale from one size. */
private val TEXT_SIZES: List<Pair<Int, Int>> = listOf(
    R.id.header_now to R.dimen.text_header,
    R.id.temp_current to R.dimen.text_temp_current,
    R.id.rain_chance to R.dimen.text_detail,
    R.id.humidity to R.dimen.text_detail,
    R.id.dew_point to R.dimen.text_detail,
    R.id.header_tomorrow to R.dimen.text_header,
    R.id.header_day_after to R.dimen.text_header,
    R.id.date to R.dimen.text_date,
    R.id.location_name to R.dimen.text_location,
    R.id.widget_time to R.dimen.text_updated
) + HOUR_VIEWS.flatMap {
    listOf(it.time to R.dimen.text_header, it.temp to R.dimen.text_temp_hour, it.rain to R.dimen.text_detail)
} + DAY_VIEWS.flatMap {
    listOf(it.temps to R.dimen.text_temp_day, it.rain to R.dimen.text_rain_day)
}

private val ICON_SIZES: List<Pair<Int, Int>> =
    HOUR_VIEWS.map { it.icon to R.dimen.icon_hour } + DAY_VIEWS.map { it.icon to R.dimen.icon_day }

private const val MIN_SCALE = 0.5f
private const val MAX_SCALE = 2.5f

/**
 * Shared logic to update all main widget instances with latest weather/location
 */
suspend fun updateAllMainWidgets(context: Context) = withContext(Dispatchers.IO) {
    val appWidgetManager = AppWidgetManager.getInstance(context)
    val widgetIds = appWidgetManager.getAppWidgetIds(
        ComponentName(context, TempWidgetProvider::class.java)
    )
    val locationManager = LocationManager(context)
    val weatherApi = PirateWeatherApi(context)

    widgetIds.forEach { appWidgetId ->
        val views = RemoteViews(context.packageName, R.layout.widget_layout)
        applyScale(context, views, layoutScale(context, appWidgetManager.getAppWidgetOptions(appWidgetId)))
        views.setTextViewText(R.id.date, SimpleDateFormat("EEE dd/MM", Locale.getDefault()).format(Date()))
        // Show loading state
        views.setTextViewText(R.id.location_name, context.getString(R.string.loading_location))
        appWidgetManager.updateAppWidget(appWidgetId, views)

        if (!locationManager.hasLocationPermission()) {
            views.setTextViewText(R.id.location_name, context.getString(R.string.permission_required))
            appWidgetManager.updateAppWidget(appWidgetId, views)
            return@forEach
        }
        when (val locationResult = locationManager.getCurrentLocation()) {
            is LocationResult.Success -> {
                val location = locationResult.location
                Log.d("WidgetUpdater", "Location name: " + location.name)
                views.setTextViewText(R.id.location_name, location.name)
                when (val weatherResult = weatherApi.getWeatherData(location.latitude, location.longitude)) {
                    is WeatherResult.Success -> {
                        Log.d("WidgetUpdater", "Weather success")
                        showWeather(views, weatherResult.data)
                    }
                    is WeatherResult.Error -> {
                        Log.d("WidgetUpdater", "Weather error: " + weatherResult.message)
                        views.setTextViewText(R.id.location_name, weatherResult.message)
                    }
                }
            }
            is LocationResult.Error -> {
                Log.d("WidgetUpdater", "Location error: " + locationResult.message)
                views.setTextViewText(R.id.location_name, locationResult.message)
            }
        }
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}

private fun showWeather(views: RemoteViews, data: WeatherData) {
    // Row 1: now
    views.setTextViewText(R.id.temp_current, celsius(data.currentTemperature))
    views.setTextViewText(R.id.rain_chance, "Rain (3h): ${percent(data.rainChanceNext3h)}")
    views.setTextViewText(R.id.humidity, "Humidity: ${data.humidity.roundToInt()}%")
    views.setTextViewText(R.id.dew_point, "Dew: ${celsius(data.dewPoint)}")
    if (data.locationName != "Unknown Location") {
        views.setTextViewText(R.id.location_name, data.locationName)
    }

    // Row 1: +2h, +4h, +8h; a slot the API sent no data for keeps its placeholders
    // (SimpleDateFormat works on every API level, unlike java.time)
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    HOUR_VIEWS.forEachIndexed { i, ids ->
        val hour = data.hours.getOrNull(i) ?: return@forEachIndexed
        if (hour.time > 0L) {
            views.setTextViewText(ids.time, timeFormat.format(Date(hour.time * 1000L)))
        }
        views.setTextViewText(ids.temp, celsius(hour.temperatureF))
        views.setTextViewText(ids.rain, "Rain: ${percent(hour.precipPct)}")
        setIcon(views, ids.icon, hour.icon)
    }

    // Row 2: tomorrow, day after
    DAY_VIEWS.forEachIndexed { i, ids ->
        val day = data.days.getOrNull(i) ?: return@forEachIndexed
        views.setTextViewText(ids.temps, "${degrees(day.highF)} / ${celsius(day.lowF)}")
        views.setTextViewText(ids.rain, "Rain: ${percent(day.precipPct)}")
        setIcon(views, ids.icon, day.icon)
    }

    // Row 3: the date is set before the update starts; this is when it finished
    views.setTextViewText(R.id.widget_time, "Updated: ${timeFormat.format(Date())}")
}

/**
 * How much to scale the layout's text and icons so its design size
 * (widget_design_width x widget_design_height) fits this widget.
 */
private fun layoutScale(context: Context, options: Bundle): Float {
    // Launchers report the portrait size as min width x max height, the landscape size as max width x min height
    val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val widthDp = options.getInt(
        if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
    )
    val heightDp = options.getInt(
        if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
    )
    if (widthDp <= 0 || heightDp <= 0) return 1f
    val res = context.resources
    val density = res.displayMetrics.density
    val designWidthDp = res.getDimension(R.dimen.widget_design_width) / density
    val designHeightDp = res.getDimension(R.dimen.widget_design_height) / density
    return minOf(widthDp / designWidthDp, heightDp / designHeightDp).coerceIn(MIN_SCALE, MAX_SCALE)
}

private fun applyScale(context: Context, views: RemoteViews, scale: Float) {
    val res = context.resources
    TEXT_SIZES.forEach { (id, dimen) ->
        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, res.getDimension(dimen) * scale)
    }
    // Icons are 70dp vectors with adjustViewBounds, so a max size shrinks them (it can't grow them past 70dp)
    ICON_SIZES.forEach { (id, dimen) ->
        val px = (res.getDimension(dimen) * scale).roundToInt()
        views.setInt(id, "setMaxWidth", px)
        views.setInt(id, "setMaxHeight", px)
    }
}

private fun setIcon(views: RemoteViews, viewId: Int, apiIcon: String) {
    val icon = resolveIconResource(apiIcon)
    if (icon != 0) {
        views.setImageViewResource(viewId, icon)
        views.setContentDescription(viewId, apiIcon.replace('-', ' '))
        views.setViewVisibility(viewId, View.VISIBLE)
    } else {
        // INVISIBLE, not GONE, so the columns stay aligned
        views.setViewVisibility(viewId, View.INVISIBLE)
    }
}

/** "-2°C", or "--°C" when missing. */
private fun celsius(fahrenheit: Double): String =
    if (fahrenheit.isNaN()) "--°C"
    else TemperatureUtils.formatTemperature(TemperatureUtils.fahrenheitToCelsius(fahrenheit), "C")

/** "-2°" without the unit, or "--°" when missing. */
private fun degrees(fahrenheit: Double): String =
    if (fahrenheit.isNaN()) "--°"
    else "${TemperatureUtils.fahrenheitToCelsius(fahrenheit).roundToInt()}°"

private fun percent(pct: Int): String = if (pct >= 0) "$pct%" else "--%"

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
