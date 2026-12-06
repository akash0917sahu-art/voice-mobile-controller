package com.voicemobile.controller.executor

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.JarvisResponses
import com.voicemobile.controller.domain.model.LanguageStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * Fetches live weather from Open-Meteo after verifying real internet connectivity.
 */
class WeatherService(context: Context) {

    private val appContext = context.applicationContext

    fun isInternetAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult {
        if (!isInternetAvailable()) {
            val msg = JarvisResponses.noInternet(lang)
            return ActionResult(
                success = false,
                message = msg,
                spokenFeedback = msg,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val coords = if (!cityQuery.isNullOrBlank()) {
                    geocodeCity(cityQuery)
                } else {
                    detectApproxLocationByIp()
                } ?: return@withContext ActionResult(
                    success = false,
                    message = when (lang) {
                        LanguageStyle.HINDI -> "स्थान या शहर का मौसम डेटा नहीं मिल सका।"
                        LanguageStyle.HINGLISH -> "Location या city का weather data नहीं मिल पाया।"
                        LanguageStyle.ENGLISH -> "Could not resolve location for weather lookup."
                    },
                    spokenFeedback = when (lang) {
                        LanguageStyle.HINDI -> "माफ़ कीजिए सर, मौसम की जानकारी नहीं मिल सकी।"
                        LanguageStyle.HINGLISH -> "Sorry सर, weather की जानकारी नहीं मिल सकी।"
                        LanguageStyle.ENGLISH -> "Sorry sir, I couldn't look up that location's weather."
                    },
                    detectedLanguage = lang,
                    verifiedCompletion = false
                )

                val forecastUrl =
                    "https://api.open-meteo.com/v1/forecast?latitude=${coords.lat}&longitude=${coords.lon}" +
                        "&current=temperature_2m,relative_humidity_2m,weather_code"
                val json = JSONObject(httpGet(forecastUrl))
                val current = json.getJSONObject("current")
                val tempC = current.getDouble("temperature_2m").roundToInt()
                val humidity = current.optInt("relative_humidity_2m", -1)
                val weatherCode = current.optInt("weather_code", 0)

                val conditionEn = describeWeatherCodeEnglish(weatherCode)
                val conditionHi = describeWeatherCodeHindi(weatherCode)
                val place = coords.displayName

                val spoken = when (lang) {
                    LanguageStyle.HINDI ->
                        if (humidity >= 0) {
                            "जी सर, $place में अभी मौसम $conditionHi है, तापमान $tempC डिग्री सेल्सियस और नमी $humidity प्रतिशत है।"
                        } else {
                            "जी सर, $place में अभी मौसम $conditionHi है और तापमान $tempC डिग्री सेल्सियस है।"
                        }
                    LanguageStyle.HINGLISH ->
                        if (humidity >= 0) {
                            "जी सर, $place में अभी $conditionHi है, temperature $tempC डिग्री सेल्सियस और humidity $humidity प्रतिशत है।"
                        } else {
                            "जी सर, $place में अभी $conditionHi है और temperature $tempC डिग्री सेल्सियस है।"
                        }
                    LanguageStyle.ENGLISH ->
                        if (humidity >= 0) {
                            "Right now in $place, it's $conditionEn at $tempC degrees Celsius with $humidity percent humidity."
                        } else {
                            "Right now in $place, it's $conditionEn at $tempC degrees Celsius."
                        }
                }

                ActionResult(
                    success = true,
                    message = "$place: $tempC°C, $conditionEn" + if (humidity >= 0) " ($humidity% humidity)" else "",
                    spokenFeedback = spoken,
                    detectedLanguage = lang,
                    verifiedCompletion = true
                )
            } catch (e: Exception) {
                val errMsg = when (lang) {
                    LanguageStyle.HINDI -> "मौसम सेवा से जुड़ने में समस्या आई: ${e.message ?: "त्रुटि"}"
                    LanguageStyle.HINGLISH -> "Weather fetch नहीं हो पाया: ${e.message ?: "network error"}"
                    LanguageStyle.ENGLISH -> "Failed to fetch weather: ${e.message ?: "network error"}"
                }
                ActionResult(
                    success = false,
                    message = errMsg,
                    spokenFeedback = errMsg,
                    detectedLanguage = lang,
                    verifiedCompletion = false
                )
            }
        }
    }

    private data class GeoPoint(
        val displayName: String,
        val lat: Double,
        val lon: Double
    )

    private fun geocodeCity(city: String): GeoPoint? {
        val encoded = URLEncoder.encode(city.trim(), "UTF-8")
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
        val json = JSONObject(httpGet(url))
        val results = json.optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        return GeoPoint(
            displayName = first.optString("name", city),
            lat = first.getDouble("latitude"),
            lon = first.getDouble("longitude")
        )
    }

    private fun detectApproxLocationByIp(): GeoPoint? {
        return try {
            val json = JSONObject(httpGet("https://ipwho.is/"))
            if (!json.optBoolean("success", false)) return null
            val city = json.optString("city", "your area").ifBlank { "your area" }
            val lat = json.getDouble("latitude")
            val lon = json.getDouble("longitude")
            GeoPoint(displayName = city, lat = lat, lon = lon)
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    private fun describeWeatherCodeEnglish(code: Int): String = when (code) {
        0 -> "clear sky"
        1, 2 -> "partly cloudy"
        3 -> "overcast"
        45, 48 -> "foggy"
        51, 53, 55 -> "light drizzle"
        61, 63, 65 -> "rainy"
        71, 73, 75 -> "snowy"
        80, 81, 82 -> "rain showers"
        95, 96, 99 -> "thunderstorm"
        else -> "moderate conditions"
    }

    private fun describeWeatherCodeHindi(code: Int): String = when (code) {
        0 -> "साफ़ आसमान"
        1, 2 -> "हल्के बादल"
        3 -> "घने बादल"
        45, 48 -> "कोहरा"
        51, 53, 55 -> "हल्की बूंदाबांदी"
        61, 63, 65 -> "बारिश"
        71, 73, 75 -> "बर्फबारी"
        80, 81, 82 -> "तेज़ बारिश"
        95, 96, 99 -> "आंधी और बिजली"
        else -> "सामान्य"
    }
}
