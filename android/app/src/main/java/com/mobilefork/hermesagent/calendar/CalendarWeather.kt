package com.mobilefork.hermesagent.calendar

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONObject

data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double, val note: String = "")

/** One day of the forecast, in whole degrees. [now] is there for today only. */
data class DayWeather(val code: Int, val high: Int, val low: Int, val now: Int? = null)

/** The place the person chose, and its forecast from Open-Meteo, which needs no account. */
object CalendarWeather {
    private const val PREFERENCES = "weather_settings_prefs"
    private const val FRESH_MS = 30 * 60_000L

    @Volatile private var kept: Triple<WeatherPlace, Long, Map<LocalDate, DayWeather>>? = null

    fun isShown(context: Context): Boolean = preferences(context).getBoolean("shown", true)

    fun setShown(context: Context, shown: Boolean) = preferences(context).edit().putBoolean("shown", shown).apply()

    fun followsPhone(context: Context): Boolean = preferences(context).getBoolean("is_auto_gps", false)

    fun place(context: Context): WeatherPlace = preferences(context).let {
        WeatherPlace(it.getString("location_name", null) ?: "Timișoara", it.getFloat("city_lat", 45.7537f).toDouble(), it.getFloat("city_lon", 21.2257f).toDouble())
    }

    fun choose(context: Context, place: WeatherPlace, followPhone: Boolean = false) = preferences(context).edit()
        .putBoolean("is_auto_gps", followPhone)
        .putString("location_name", place.name)
        .putFloat("city_lat", place.latitude.toFloat())
        .putFloat("city_lon", place.longitude.toFloat())
        .apply()

    fun mayUseLocation(context: Context): Boolean = LOCATION_PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    /** Where the phone last knew it was; null without permission or when it does not know. Blocks: not for the main thread. */
    @SuppressLint("MissingPermission")
    fun phonePlace(context: Context): WeatherPlace? {
        if (!mayUseLocation(context)) return null
        return runCatching {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val last = manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time } ?: return null
            @Suppress("DEPRECATION")
            val address = runCatching { Geocoder(context, Locale.getDefault()).getFromLocation(last.latitude, last.longitude, 1)?.firstOrNull() }.getOrNull()
            WeatherPlace(address?.locality ?: address?.subAdminArea ?: address?.adminArea ?: "Here", last.latitude, last.longitude)
        }.getOrNull()
    }

    /** The coming days' weather, or nothing when it cannot be known. Blocks: not for the main thread. */
    fun forecast(context: Context): Map<LocalDate, DayWeather> {
        if (!isShown(context)) return emptyMap()
        if (followsPhone(context)) phonePlace(context)?.let { choose(context, it, followPhone = true) }
        val place = place(context)
        kept?.let { (at, time, days) -> if (at == place && System.currentTimeMillis() - time < FRESH_MS) return days }
        val url = "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f".format(Locale.US, place.latitude, place.longitude) +
            "&current=temperature_2m&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=16"
        val days = get(context, url)?.let { runCatching { read(it) }.getOrNull() } ?: return emptyMap()
        kept = Triple(place, System.currentTimeMillis(), days)
        return days
    }

    /** Puts a forecast in place of the one from the network, for pictures and tests. */
    internal fun keepForTest(days: Map<LocalDate, DayWeather>) {
        kept = Triple(WeatherPlace("Timișoara", 45.7537f.toDouble(), 21.2257f.toDouble()), System.currentTimeMillis(), days)
    }

    fun search(context: Context, name: String): List<WeatherPlace> {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(name.trim(), "UTF-8")}&count=8&language=${Locale.getDefault().language}&format=json"
        val found = get(context, url)?.let { runCatching { JSONObject(it).optJSONArray("results") }.getOrNull() } ?: return emptyList()
        return (0 until found.length()).map { found.getJSONObject(it) }.map {
            WeatherPlace(
                name = it.getString("name"),
                latitude = it.getDouble("latitude"),
                longitude = it.getDouble("longitude"),
                note = listOf(it.optString("admin1"), it.optString("country")).filter { part -> part.isNotBlank() }.joinToString(", "),
            )
        }
    }

    internal fun read(answer: String): Map<LocalDate, DayWeather> {
        val json = JSONObject(answer)
        val daily = json.getJSONObject("daily")
        val days = daily.getJSONArray("time")
        val now = json.optJSONObject("current")?.optDouble("temperature_2m")?.takeIf { !it.isNaN() }?.roundToInt()
        return (0 until days.length()).mapNotNull { i ->
            fun number(name: String) = daily.getJSONArray(name).optDouble(i).takeIf { !it.isNaN() }?.roundToInt()
            val day = DayWeather(number("weather_code") ?: return@mapNotNull null, number("temperature_2m_max") ?: return@mapNotNull null, number("temperature_2m_min") ?: return@mapNotNull null, now.takeIf { i == 0 })
            LocalDate.parse(days.getString(i)) to day
        }.toMap()
    }

    /** What the weather code of the forecast means. */
    fun words(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57, 66, 67 -> "Freezing rain"
        61, 63, 65 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> ""
    }

    private fun get(context: Context, url: String): String? {
        // In airplane mode of the app nothing leaves the phone.
        if (HermesNetworkPolicy.isExternalNetworkBlocked(context, url)) return null
        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 6_000; readTimeout = 6_000 }
            try {
                if (connection.responseCode == 200) connection.inputStream.bufferedReader().use { it.readText() } else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
