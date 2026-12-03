package kr.ddalkkak.cal

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

/** 노션 일정 한 건 */
data class Ev(
    val id: String,
    val title: String,
    val start: String,
    val end: String,
    val done: Boolean,
    val kind: String
) {
    val startDay: LocalDate get() = LocalDate.parse(start.substring(0, 10))
    val endDay: LocalDate get() = if (end.length >= 10) LocalDate.parse(end.substring(0, 10)) else startDay
    val time: String get() = if (start.length >= 16) start.substring(11, 16) else ""

    fun covers(d: LocalDate): Boolean = !d.isBefore(startDay) && !d.isAfter(endDay)

    fun toJson(): JSONObject =
        JSONObject().put("id", id).put("t", title).put("s", start).put("e", end).put("d", done).put("k", kind)

    companion object {
        fun fromJson(o: JSONObject): Ev =
            Ev(o.getString("id"), o.getString("t"), o.getString("s"), o.optString("e", ""), o.optBoolean("d"), o.optString("k", ""))
    }
}

object C {
    val BG = Color.parseColor("#0b1120")
    val CARD = Color.parseColor("#161f33")
    val CARD_OTHER = Color.parseColor("#0f1627")
    val SEL = Color.parseColor("#26324d")
    val LINE = Color.parseColor("#1b2640")
    val TEXT = Color.parseColor("#e8edf5")
    val SUB = Color.parseColor("#8b97ad")
    val ACCENT = Color.parseColor("#5eb0ff")
    val RED = Color.parseColor("#ff7b7b")
    val BLUE = Color.parseColor("#7fb2ff")
    val TODAY = Color.parseColor("#5eb0ff")
}

private val PALETTE = intArrayOf(
    Color.parseColor("#8fdc6a"), Color.parseColor("#ffb454"), Color.parseColor("#ff7eb6"),
    Color.parseColor("#f87171"), Color.parseColor("#4cc3ff"), Color.parseColor("#b794f6"),
    Color.parseColor("#5eead4"), Color.parseColor("#facc15"), Color.parseColor("#fb923c"),
    Color.parseColor("#a3e635"), Color.parseColor("#38bdf8"), Color.parseColor("#e879f9")
)

fun defaultKinds(): List<String> = emptyList()

fun kindColor(kind: String): Int {
    if (kind.isEmpty()) return Color.parseColor("#94a3b8")
    return PALETTE[Math.floorMod(kind.hashCode(), PALETTE.size)]
}

/** 달력 격자의 첫 칸(일요일 시작) */
fun gridStart(ym: YearMonth): LocalDate {
    val first = ym.atDay(1)
    return first.minusDays((first.dayOfWeek.value % 7).toLong())
}

fun gridRows(ym: YearMonth): Int {
    val offset = ym.atDay(1).dayOfWeek.value % 7
    return (offset + ym.lengthOfMonth() + 6) / 7
}

object Store {
    private fun p(c: Context) = c.getSharedPreferences("cal", Context.MODE_PRIVATE)

    fun token(c: Context): String = p(c).getString("token", "") ?: ""
    fun rawDb(c: Context): String = p(c).getString("db", "") ?: ""
    fun db(c: Context): String = rawDb(c)

    fun save(c: Context, token: String, dbText: String) {
        val m = Regex("[0-9a-fA-F]{32}").find(dbText.replace("-", ""))
        val db = m?.value?.lowercase() ?: ""
        p(c).edit().putString("token", token.trim()).putString("db", db).apply()
    }

    fun saveCache(c: Context, ym: YearMonth, list: List<Ev>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        p(c).edit().putString("cache_$ym", a.toString()).apply()
    }

    fun loadCache(c: Context, ym: YearMonth): List<Ev> {
        val s = p(c).getString("cache_$ym", null) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { Ev.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun widgetYm(c: Context): YearMonth = try {
        YearMonth.parse(p(c).getString("wym", "") ?: "")
    } catch (e: Exception) {
        YearMonth.now()
    }

    fun setWidgetYm(c: Context, ym: YearMonth) {
        p(c).edit().putString("wym", ym.toString()).apply()
    }

    fun widgetOpacity(c: Context, id: Int): Int = p(c).getInt("wo_$id", 85)
    fun setWidgetOpacity(c: Context, id: Int, v: Int) {
        p(c).edit().putInt("wo_$id", v.coerceIn(0, 100)).apply()
    }
    fun clearWidgetOpacity(c: Context, id: Int) {
        p(c).edit().remove("wo_$id").apply()
    }

    fun widgetErr(c: Context): Boolean = p(c).getBoolean("werr", false)
    fun setWidgetErr(c: Context, v: Boolean) {
        p(c).edit().putBoolean("werr", v).apply()
    }

    fun kinds(c: Context): List<String> {
        val s = p(c).getString("kinds", null) ?: return defaultKinds()
        return try {
            val a = JSONArray(s)
            val l = (0 until a.length()).map { a.getString(it) }
            if (l.isEmpty()) defaultKinds() else l
        } catch (e: Exception) {
            defaultKinds()
        }
    }

    fun saveKinds(c: Context, l: List<String>) {
        val a = JSONArray()
        l.forEach { a.put(it) }
        p(c).edit().putString("kinds", a.toString()).apply()
    }
}
