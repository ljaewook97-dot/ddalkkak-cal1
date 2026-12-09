package kr.ddalkkak.cal

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 날씨(Open-Meteo, 키 필요 없음). 위치는 앱에서 허락받은 대략적 위치, 없으면 고양시청 근처 */
object Weather {
    private const val DEF_LAT = 37.6584
    private const val DEF_LON = 126.8320
    private val http = OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()

    fun latLon(ctx: Context): Pair<Double, Double> {
        val ll = Store.loc(ctx).split(",")
        return (ll.getOrNull(0)?.toDoubleOrNull() ?: DEF_LAT) to (ll.getOrNull(1)?.toDoubleOrNull() ?: DEF_LON)
    }

    /** 앱이 열려 있을 때 마지막으로 알려진 대략적 위치를 저장 (권한이 있을 때만) */
    fun saveLocation(ctx: Context) {
        try {
            if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
            val l = listOf(android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time } ?: return
            Store.setLoc(ctx, "%.3f,%.3f".format(l.latitude, l.longitude))
        } catch (e: Exception) { }
    }

    /** 30분이 지났으면 새로 받는다 (네트워크: 반드시 백그라운드 스레드에서) */
    fun refreshIfStale(ctx: Context, force: Boolean = false) {
        if (!force && System.currentTimeMillis() - Store.weatherAt(ctx) < 30 * 60 * 1000) return
        try {
            val ll = Store.loc(ctx).split(",")
            val lat = ll.getOrNull(0)?.toDoubleOrNull() ?: DEF_LAT
            val lon = ll.getOrNull(1)?.toDoubleOrNull() ?: DEF_LON
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=Asia%2FSeoul&forecast_days=1"
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return
                val j = JSONObject(r.body?.string() ?: return)
                val cur = j.getJSONObject("current")
                val d = j.getJSONObject("daily")
                val t = Math.round(cur.getDouble("temperature_2m")).toInt()
                val code = cur.getInt("weather_code")
                val mn = Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)).toInt()
                val mx = Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)).toInt()
                val pop = d.getJSONArray("precipitation_probability_max").optInt(0, 0)
                Store.setWeather(ctx, "$t|$code|$mn|$mx|$pop")
            }
        } catch (e: Exception) { }
    }

    fun icon(code: Int): String = when (code) {
        0 -> "☀️"; 1, 2 -> "🌤"; 3 -> "☁️"; 45, 48 -> "🌫"
        51, 53, 55, 56, 57 -> "🌦"; 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧"
        71, 73, 75, 77, 85, 86 -> "🌨"; 95, 96, 99 -> "⛈"; else -> "🌡"
    }

    /** 위젯용 나눠진 값: 날씨코드, "3° (-2/6)", 강수확률 — 오래됐으면 null */
    fun parts(ctx: Context): Triple<Int, String, String>? {
        val v = Store.weather(ctx).split("|")
        if (v.size < 5 || System.currentTimeMillis() - Store.weatherAt(ctx) > 3 * 60 * 60 * 1000) return null
        val code = v[1].toIntOrNull() ?: return null
        return Triple(code, "${v[0]}° (${v[2]}/${v[3]})", "${v[4]}%")
    }

    /** 위젯에 쓸 한 줄: (예) "🌤 3° (-2/6) ☔20%" — 받은 지 3시간이 넘으면 비운다 */
    fun line(ctx: Context): String {
        val v = Store.weather(ctx).split("|")
        if (v.size < 5 || System.currentTimeMillis() - Store.weatherAt(ctx) > 3 * 60 * 60 * 1000) return ""
        val code = v[1].toIntOrNull() ?: return ""
        return "${icon(code)} ${v[0]}° (${v[2]}/${v[3]}) ☔${v[4]}%"
    }
}
