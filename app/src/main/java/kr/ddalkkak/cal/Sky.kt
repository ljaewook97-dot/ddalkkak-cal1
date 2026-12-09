package kr.ddalkkak.cal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.*

/** 일몰 시각(계산식, 인터넷 불필요)과 달 모양. 퇴근 때 해가 있으면 지는 해, 야근이면 오늘의 달 */
object Sky {
    /** 일몰 시각 (한국 표준시). 해가 안 지는 곳이면 null */
    fun sunset(d: LocalDate, lat: Double, lon: Double): LocalTime? {
        val g = 2 * PI / 365 * (d.dayOfYear - 1)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val dec = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val la = Math.toRadians(lat)
        val c = cos(Math.toRadians(90.833)) / (cos(la) * cos(dec)) - tan(la) * tan(dec)
        if (c < -1 || c > 1) return null
        val ha = Math.toDegrees(acos(c))
        val m = (720 - 4 * (lon - ha) - eq + 540).roundToInt()
        return LocalTime.of(((m / 60) % 24 + 24) % 24, ((m % 60) + 60) % 60)
    }

    /** 달의 위상 0~1 (0 삭, 0.25 상현, 0.5 보름, 0.75 하현) */
    fun moonPhase(d: LocalDate, hour: Int = 19): Double {
        val ms = d.atTime(hour, 0).toEpochSecond(java.time.ZoneOffset.ofHours(9)) * 1000.0
        val jd = ms / 86400000.0 + 2440587.5
        val a = (jd - 2451550.26) / 29.530588853
        return a - floor(a)
    }

    fun moonName(p: Double): String = when {
        p < 0.03 || p >= 0.97 -> "삭(안 보임)"
        p < 0.22 -> "초승달"
        p < 0.28 -> "반달(상현)"
        p < 0.47 -> "차오르는 달"
        p < 0.53 -> "보름달"
        p < 0.72 -> "기우는 달"
        p < 0.78 -> "반달(하현)"
        else -> "그믐달"
    }

    /** h: 0 = 해가 지평선에 걸침, 1 = 높이 떠 있음 */
    fun sunIcon(h: Float): Bitmap {
        val bm = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bm)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val hy = 48f
        val hh = h.coerceIn(0f, 1f)
        val cy = hy - hh * 22f
        val col = Color.rgb(255, (110 + 110 * hh).toInt(), (60 - 30 * hh).toInt().coerceAtLeast(20))
        cv.save(); cv.clipRect(0f, 0f, 64f, hy)
        p.color = col; cv.drawCircle(32f, cy, 12f, p)
        if (hh > 0.45f) {
            p.strokeWidth = 3f; p.strokeCap = Paint.Cap.ROUND
            for (k in 0 until 8) {
                val a = k * PI / 4
                cv.drawLine((32 + cos(a) * 17).toFloat(), (cy + sin(a) * 17).toFloat(), (32 + cos(a) * 22).toFloat(), (cy + sin(a) * 22).toFloat(), p)
            }
        }
        cv.restore()
        p.color = 0xFF8B97AD.toInt(); p.strokeWidth = 3f; p.strokeCap = Paint.Cap.ROUND
        cv.drawLine(6f, hy + 3f, 58f, hy + 3f, p)
        return bm
    }

    fun moonIcon(phase: Double): Bitmap {
        val n = 64
        val bm = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val r = 26.0; val c = 31.5
        val k = cos(2 * PI * phase)
        val waxing = phase < 0.5
        for (y in 0 until n) for (x in 0 until n) {
            val dx = (x - c) / r; val dy = (y - c) / r
            val rr = dx * dx + dy * dy
            if (rr > 1.0) continue
            val w = sqrt(1 - dy * dy)
            val lit = if (waxing) dx > k * w else dx < -k * w
            bm.setPixel(x, y, if (lit) 0xFFF5C542.toInt() else 0x55888888)
        }
        return bm
    }

    class Info(val icon: Bitmap, val text: String)

    /** 퇴근(end) 때 해가 있으면 지는 해, 없으면 오늘의 달 */
    fun info(ctx: Context, today: LocalDate, end: LocalTime): Info? {
        val (lat, lon) = Weather.latLon(ctx)
        val ss = sunset(today, lat, lon) ?: return null
        val st = "일몰 %02d:%02d".format(ss.hour, ss.minute)
        val d = java.time.Duration.between(end, ss).toMinutes()
        return if (d >= 0) Info(sunIcon((d / 120f).coerceIn(0f, 1f)), "$st · " + (if (d >= 60) "밝게 퇴근" else "노을 퇴근"))
        else { val ph = moonPhase(today); Info(moonIcon(ph), "$st · " + moonName(ph)) }
    }
}
