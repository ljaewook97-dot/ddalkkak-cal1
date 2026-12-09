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
    /** 일출 시각 */
    fun sunrise(d: LocalDate, lat: Double, lon: Double): LocalTime? = sunTime(d, lat, lon, false)
    /** 일몰 시각 (한국 표준시). 해가 안 지는 곳이면 null */
    fun sunset(d: LocalDate, lat: Double, lon: Double): LocalTime? = sunTime(d, lat, lon, true)

    private fun sunTime(d: LocalDate, lat: Double, lon: Double, set: Boolean): LocalTime? {
        val g = 2 * PI / 365 * (d.dayOfYear - 1)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val dec = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val la = Math.toRadians(lat)
        val c = cos(Math.toRadians(90.833)) / (cos(la) * cos(dec)) - tan(la) * tan(dec)
        if (c < -1 || c > 1) return null
        val ha = Math.toDegrees(acos(c))
        val m = (720 - 4 * (lon + (if (set) -ha else ha)) - eq + 540).roundToInt()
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
        p < 0.03 || p >= 0.97 -> "신월"
        p < 0.22 -> "초승달"
        p < 0.28 -> "반달"
        p < 0.47 -> "차는 달"
        p < 0.53 -> "보름달"
        p < 0.72 -> "기우는 달"
        p < 0.78 -> "반달"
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
            bm.setPixel(x, y, if (lit) 0xFFF5C542.toInt() else 0x88999999.toInt())
        }
        return bm
    }

    fun sunsetFor(ctx: Context, d: LocalDate): LocalTime? { val (lat, lon) = Weather.latLon(ctx); return sunset(d, lat, lon) }
    fun sunriseFor(ctx: Context, d: LocalDate): LocalTime? { val (lat, lon) = Weather.latLon(ctx); return sunrise(d, lat, lon) }

    /** 위젯 위쪽 하늘 배경: 낮(파랑) → 일몰 무렵(노을) → 밤(남색과 별). 아래로 갈수록 투명해진다 */
    fun skyBg(now: java.time.LocalDateTime, ss: LocalTime, light: Boolean, opacity: Int, sr: LocalTime? = null, moon: Double? = null, aspect: Float = 340f / 352f): Bitmap {
        // 위젯 실제 가로세로 비율로 그려야 해·달이 찌그러지지 않는다 (fitXY로 늘어나므로)
        val h = 352; val w = (h * aspect.coerceIn(0.5f, 2f)).roundToInt()
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bm)
        val t = now.toLocalTime()
        val m = java.time.Duration.between(ss, t).toMinutes()
        val (top, mid) = when {
            m < -90 -> 0xFF3B78B8.toInt() to 0xFF2A4F78.toInt()
            m < 25 -> 0xFFE0703C.toInt() to 0xFF7A3F86.toInt()
            else -> 0xFF0F2350.toInt() to 0xFF1A1F3A.toInt()
        }
        val a = ((if (light) 0.35f else 0.6f) * opacity.coerceIn(0, 100) / 100f * 255).toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h * 0.5f,
            intArrayOf(top, mid, mid and 0x00FFFFFF), floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP)
        p.alpha = a
        cv.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 22f, 22f, p)
        // 해가 떠 있는 동안: 일출(왼쪽) → 일몰(오른쪽) 사이 위치에 해를 그린다. 낮을수록 아래·주황
        if (sr != null && t.isAfter(sr) && t.isBefore(ss)) {
            val f = java.time.Duration.between(sr, t).toMinutes().toFloat() / java.time.Duration.between(sr, ss).toMinutes().coerceAtLeast(1)
            val x = 24f + f * (w - 48)
            val alt = sin(PI * f).toFloat()
            val y = 74f - alt * 56f
            val sp = Paint(Paint.ANTI_ALIAS_FLAG)
            val col = Color.rgb(255, (150 + 90 * alt).toInt().coerceAtMost(240), (70 + 110 * alt).toInt().coerceAtMost(180))
            sp.shader = android.graphics.RadialGradient(x, y, 26f, intArrayOf((col and 0xFFFFFF) or 0x66000000, col and 0xFFFFFF), null, android.graphics.Shader.TileMode.CLAMP)
            sp.alpha = (a * 1.4f).toInt().coerceAtMost(255)
            cv.drawCircle(x, y, 26f, sp)
            sp.shader = null; sp.color = col; sp.alpha = (a * 1.5f).toInt().coerceAtMost(255)
            cv.drawCircle(x, y, 9f, sp)
        }
        // 야근 밤: 위쪽 한켠(날짜와 스위치 사이)에 오늘의 달
        if (moon != null && m >= 0) {
            val mx = w * 0.47f; val my = 30f
            val gp = Paint(Paint.ANTI_ALIAS_FLAG)
            gp.shader = android.graphics.RadialGradient(mx, my, 34f, intArrayOf(0x40FFF1C4, 0x00FFF1C4), null, android.graphics.Shader.TileMode.CLAMP)
            gp.alpha = (a * 1.6f).toInt().coerceAtMost(255)
            cv.drawCircle(mx, my, 34f, gp)
            val mb = moonIcon(moon)
            val mp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); mp.alpha = (a * 1.6f).toInt().coerceAtMost(255)
            cv.drawBitmap(mb, null, android.graphics.RectF(mx - 15f, my - 15f, mx + 15f, my + 15f), mp)
            val op = Paint(Paint.ANTI_ALIAS_FLAG); op.style = Paint.Style.STROKE; op.strokeWidth = 1.2f; op.color = 0xFFFFF1C4.toInt(); op.alpha = (a * 0.8f).toInt().coerceAtMost(255)
            cv.drawCircle(mx, my, 13.3f, op)
        }
        if (m >= 25) {
            val s = Paint(Paint.ANTI_ALIAS_FLAG); s.color = Color.WHITE
            val r = java.util.Random(now.toLocalDate().toEpochDay())
            repeat(18) {
                val x = 20f + r.nextFloat() * (w - 40); val y = 8f + r.nextFloat() * h * 0.32f
                s.alpha = (a * (0.4f + r.nextFloat() * 0.6f) * (1f - y / (h * 0.4f))).toInt().coerceIn(0, 255)
                cv.drawCircle(x, y, 0.6f + r.nextFloat() * 0.9f, s)
            }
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
        return if (d >= 0) Info(sunIcon((d / 120f).coerceIn(0f, 1f)), "$st · " + (if (d >= 60) "밝은 퇴근" else "노을 퇴근"))
        else { val ph = moonPhase(today); Info(moonIcon(ph), "$st · " + moonName(ph)) }
    }
}
