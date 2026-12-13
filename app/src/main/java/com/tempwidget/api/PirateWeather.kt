package com.tempwidget.api

import android.content.Context
import com.tempwidget.R
import com.tempwidget.data.DayForecast
import com.tempwidget.data.HourForecast
import com.tempwidget.data.WeatherData
import com.tempwidget.data.WeatherResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import android.util.Log
import com.tempwidget.BuildConfig
import kotlin.math.roundToInt

/**
 * Pirate-Weather weather API implementation
 * https://pirateweather.net/en/latest/API/
 */
class PirateWeatherApi(private val context: Context) : WeatherApi {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    override suspend fun getWeatherData(latitude: Double, longitude: Double): WeatherResult {
        return withContext(Dispatchers.IO) {
            try {
                val baseUrl = context.getString(R.string.weather_api_base_url)
                val params = context.getString(R.string.weather_api_params)
                val apiKey = BuildConfig.PIRATE_WEATHER_API_KEY

                val url = "$baseUrl/$apiKey/$latitude,$longitude?$params"
                Log.d("PirateWeatherApi", "Getting weather data for URL: $url")

                val request = Request.Builder()
                    .url(url)
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val responseBody = response.body?.string()
                    Log.d("PirateWeatherApi", "Weather service returned success: $responseBody")
                    if (responseBody != null) {
                        parseWeatherResponse(responseBody)
                    } else {
                        WeatherResult.Error("Empty response from weather service")
                    }
                } else {
                    Log.d("PirateWeatherApi", "Weather service returned error: ${response.code}")
                    WeatherResult.Error("Weather service returned error: ${response.code}")
                }
            } catch (e: Exception) {
                Log.d("PirateWeatherApi", "Network error: ${e.message}")
                WeatherResult.Error("Network error: ${e.message}")
            }
        }
    }

    private fun parseWeatherResponse(jsonString: String): WeatherResult {
        return try {
            val jsonObject = JSONObject(jsonString)
            val current = jsonObject.getJSONObject("currently")
            val temperature = current.getDouble("temperature")
            val humidity = current.getDouble("humidity") * 100
            val dewPoint = current.getDouble("dewPoint")

            // Hourly data starts at the current hour, so index n is n hours from now
            val hourly = jsonObject.getJSONObject("hourly").getJSONArray("data")
            var maxRainChanceNext3Hours = 0.0
            for (i in 0 until hourly.length().coerceAtMost(3)) {
                val precipProbability = hourly.getJSONObject(i).optDouble("precipProbability", 0.0)
                maxRainChanceNext3Hours = maxOf(maxRainChanceNext3Hours, precipProbability)
            }
            val hours = HOUR_OFFSETS.mapNotNull { offset ->
                hourly.optJSONObject(offset)?.let { hour ->
                    HourForecast(
                        time = hour.optLong("time", 0L),
                        temperatureF = hour.optDouble("temperature", Double.NaN),
                        precipPct = hour.precipPct(),
                        icon = hour.optString("icon", "")
                    )
                }
            }

            // Daily data: skip today (index 0), take the next two days
            val dailyArray = jsonObject.optJSONObject("daily")?.optJSONArray("data")
            val days = listOf(1, 2).mapNotNull { index ->
                dailyArray?.optJSONObject(index)?.let { day ->
                    DayForecast(
                        highF = day.optDouble("temperatureHigh", Double.NaN),
                        lowF = day.optDouble("temperatureLow", Double.NaN),
                        precipPct = day.precipPct(),
                        icon = day.optString("icon", "")
                    )
                }
            }

            val weatherData = WeatherData(
                currentTemperature = temperature,
                humidity = humidity,
                dewPoint = dewPoint,
                rainChanceNext3h = (maxRainChanceNext3Hours * 100).roundToInt(),
                hours = hours,
                days = days
            )
            WeatherResult.Success(weatherData)
        } catch (e: Exception) {
            WeatherResult.Error("Failed to parse weather data: ${e.message}")
        }
    }

    override fun getServiceName(): String = "Pirate-Weather"

    private fun JSONObject.precipPct(): Int {
        val p = optDouble("precipProbability", Double.NaN)
        return if (p.isNaN()) -1 else (p * 100).roundToInt()
    }

    companion object {
        /** Hours from now shown in the widget's top row, after the current conditions. */
        val HOUR_OFFSETS = listOf(2, 4, 8)
    }
}
