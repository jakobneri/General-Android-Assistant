package com.n3ri.assistant.briefing

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

data class Place(val name: String, val latitude: Double, val longitude: Double)

/** Open-Meteo: free for private use and without an account. It gets only the place that the owner typed. */
object Weather {
    private val http = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()

    /** The place with the best match, or null. */
    fun find(name: String): Place? = place(
        get(
            "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
                .addQueryParameter("name", name).addQueryParameter("count", "1").addQueryParameter("language", "de").build(),
        ),
    )

    fun today(place: Place): String = spoken(
        place.name,
        get(
            "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
                .addQueryParameter("latitude", place.latitude.toString()).addQueryParameter("longitude", place.longitude.toString())
                .addQueryParameter("current", "temperature_2m,weather_code")
                .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
                .addQueryParameter("timezone", "auto").addQueryParameter("forecast_days", "1").build(),
        ),
    )

    private fun get(url: HttpUrl): JSONObject = http.newCall(Request.Builder().url(url).build()).execute().use {
        try {
            JSONObject(it.body.string())
        } catch (_: JSONException) {
            throw IOException("HTTP ${it.code}")
        }
    }

    internal fun place(answer: JSONObject): Place? = answer.optJSONArray("results")?.optJSONObject(0)?.let {
        // Two digits are about one kilometer.
        fun rounded(name: String) = (it.getDouble(name) * 100).roundToInt() / 100.0
        Place(it.getString("name"), rounded("latitude"), rounded("longitude"))
    }

    internal fun spoken(place: String, answer: JSONObject): String {
        val now = answer.getJSONObject("current")
        val day = answer.getJSONObject("daily")
        val low = day.getJSONArray("temperature_2m_min").getDouble(0)
        val high = day.getJSONArray("temperature_2m_max").getDouble(0)
        val rain = day.getJSONArray("precipitation_probability_max").optInt(0, 0)
        return "In $place sind es gerade ${degrees(now.getDouble("temperature_2m"))} Grad. Heute ${sky(day.getJSONArray("weather_code").optInt(0, -1))}" +
            "zwischen ${degrees(low)} und ${degrees(high)} Grad" +
            (if (rain >= MIN_RAIN) ", Niederschlag mit $rain Prozent Wahrscheinlichkeit." else ".")
    }

    private fun degrees(value: Double) = value.roundToInt().let { if (it < 0) "minus ${-it}" else "$it" }

    /** Codes of the World Meteorological Organization. */
    private fun sky(code: Int) = when (code) {
        0, 1 -> "sonnig, "
        2 -> "teils bewölkt, "
        3 -> "bedeckt, "
        45, 48 -> "neblig, "
        in 51..57 -> "Nieselregen, "
        in 61..67 -> "Regen, "
        in 71..77 -> "Schnee, "
        in 80..82 -> "Regenschauer, "
        85, 86 -> "Schneeschauer, "
        in 95..99 -> "Gewitter, "
        else -> ""
    }

    private const val MIN_RAIN = 20
}
