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
    val kind: String,
    val type: String = "",         // 노션 "분류" 속성: work / personal / 빈 값
    val dday: Boolean = false,     // 노션 "D-day" 체크
    val items: List<String> = emptyList()   // 노션 글자 속성 "1." ~ "5."
) {
    val startDay: LocalDate get() = LocalDate.parse(start.substring(0, 10))
    val endDay: LocalDate get() = if (end.length >= 10) LocalDate.parse(end.substring(0, 10)) else startDay
    val time: String get() = if (start.length >= 16) start.substring(11, 16) else ""

    fun covers(d: LocalDate): Boolean = !d.isBefore(startDay) && !d.isAfter(endDay)

    fun toJson(): JSONObject =
        JSONObject().put("id", id).put("t", title).put("s", start).put("e", end).put("d", done).put("k", kind).put("y", type).put("dd", dday).put("it", org.json.JSONArray(items))

    companion object {
        fun fromJson(o: JSONObject): Ev =
            Ev(o.getString("id"), o.getString("t"), o.getString("s"), o.optString("e", ""), o.optBoolean("d"), o.optString("k", ""), o.optString("y", ""), o.optBoolean("dd", false), o.optJSONArray("it")?.let { a -> (0 until a.length()).map { a.optString(it, "") } } ?: emptyList())
    }
}

object C {
    var BG = Color.parseColor("#0b1120")
    var CARD = Color.parseColor("#161f33")
    var CARD_OTHER = Color.parseColor("#0f1627")
    var SEL = Color.parseColor("#26324d")
    var LINE = Color.parseColor("#1b2640")
    var TEXT = Color.parseColor("#e8edf5")
    var SUB = Color.parseColor("#8b97ad")
    var ACCENT = Color.parseColor("#5eb0ff")
    var RED = Color.parseColor("#ff7b7b")
    var BLUE = Color.parseColor("#7fb2ff")
    var TODAY = Color.parseColor("#5eb0ff")
    var ON_TODAY = Color.parseColor("#0b1120")   // 오늘 동그라미 안의 숫자색
    var LIGHT = false
    var CHIP_MINIMAL = false                       // true: 배경 없이 좌측 띠 + 글자만
    var CHIP_SOLID = false                         // true: 꽉 찬 색 칩, false: 은은한 배경 + 좌측 띠
    var CHIP_TEXT = Color.parseColor("#e8edf5")
    val kindOver = HashMap<String, Int>()          // 사용자가 직접 고른 그룹 색
    var palette = intArrayOf(
        Color.parseColor("#8fdc6a"), Color.parseColor("#ffb454"), Color.parseColor("#ff7eb6"),
        Color.parseColor("#f87171"), Color.parseColor("#4cc3ff"), Color.parseColor("#b794f6"),
        Color.parseColor("#5eead4"), Color.parseColor("#facc15"), Color.parseColor("#fb923c"),
        Color.parseColor("#a3e635"), Color.parseColor("#38bdf8"), Color.parseColor("#e879f9")
    )
}

class ThemeDef(
    val key: String, val label: String,
    val bg: String, val card: String, val sel: String, val line: String,
    val text: String, val sub: String, val accent: String, val red: String, val blue: String,
    val today: String, val onToday: String, val solid: Boolean, val chipText: String,
    val palette: List<String>, val light: Boolean = false
)

object Themes {
    val ALL = listOf(
        ThemeDef(
            "notion", "노션 다크", "#191919", "#252525", "#2f2f2f", "#2a2a2a",
            "#ededed", "#8d8d8d", "#5b9cf6", "#f27b7b", "#6aa6f8",
            "#eb5757", "#ffffff", false, "#ededed",
            listOf("#4dab9a", "#e2a44a", "#e07aa7", "#e06c6c", "#529cca", "#9a6dd7", "#6fbf73", "#d9b44a", "#d9730d", "#8cb85c", "#4aa8d8", "#c26bd1")
        ),
        ThemeDef(
            "google", "구글 라이트", "#ffffff", "#f1f3f4", "#e8f0fe", "#e6e8eb",
            "#202124", "#70757a", "#1a73e8", "#d93025", "#1a73e8",
            "#1a73e8", "#ffffff", true, "#ffffff",
            listOf("#33b679", "#f09300", "#e67c73", "#d50000", "#039be5", "#8e24aa", "#0b8043", "#f6bf26", "#f4511e", "#7cb342", "#3f51b5", "#616161"), true
        ),
        ThemeDef(
            "ios", "소프트 블랙", "#000000", "#1c1c1e", "#2c2c2e", "#1c1c1e",
            "#ffffff", "#8e8e93", "#0a84ff", "#ff453a", "#0a84ff",
            "#ff453a", "#ffffff", true, "#ffffff",
            listOf("#30d158", "#ff9f0a", "#ff375f", "#ff453a", "#64d2ff", "#bf5af2", "#5e5ce6", "#ffd60a", "#ac8e68", "#32ade6", "#66d4cf", "#a2845e")
        ),
        ThemeDef(
            "vivid", "선명 다크", "#14161b", "#1e2128", "#2a2e38", "#232731",
            "#f1f3f7", "#9aa3b2", "#4da3ff", "#ff6b6b", "#5aa9ff",
            "#ff5a5f", "#ffffff", true, "#0b0d12",
            listOf("#34d399", "#fbbf24", "#f472b6", "#f87171", "#38bdf8", "#a78bfa", "#2dd4bf", "#facc15", "#fb923c", "#a3e635", "#60a5fa", "#e879f9")
        ),
        ThemeDef(
            "forest", "숲속 다크", "#121a16", "#1a2520", "#25352d", "#22302a",
            "#e6efe9", "#8fa399", "#5fd08a", "#ef7b72", "#6bb5e8",
            "#5fd08a", "#0d1511", true, "#0d1511",
            listOf("#34d399", "#fbbf24", "#f472b6", "#f87171", "#38bdf8", "#a78bfa", "#2dd4bf", "#facc15", "#fb923c", "#a3e635", "#60a5fa", "#e879f9")
        ),
        ThemeDef(
            "midnight", "미드나잇 보라", "#12101f", "#1b1830", "#292546", "#231f3a",
            "#ece9f7", "#9a94b8", "#a58bff", "#ff7a9a", "#7aa7ff",
            "#a58bff", "#12101f", true, "#12101f",
            listOf("#34d399", "#fbbf24", "#f472b6", "#f87171", "#38bdf8", "#a78bfa", "#2dd4bf", "#facc15", "#fb923c", "#a3e635", "#60a5fa", "#e879f9")
        ),
        ThemeDef(
            "paper", "종이 (따뜻한 라이트)", "#faf6ef", "#f1ebe0", "#e8dfd0", "#e5dccb",
            "#2d2a26", "#8a8173", "#c2703d", "#c8443b", "#3d7ab8",
            "#c2703d", "#ffffff", true, "#ffffff",
            listOf("#33b679", "#f09300", "#e67c73", "#d50000", "#039be5", "#8e24aa", "#0b8043", "#f6bf26", "#f4511e", "#7cb342", "#3f51b5", "#616161"), true
        ),
        ThemeDef(
            "sakura", "벚꽃 라이트", "#fff7f9", "#fdeaf0", "#f9dbe5", "#f4d5e0",
            "#3a2530", "#94727f", "#e0587f", "#d6334f", "#5b7fd1",
            "#e0587f", "#ffffff", true, "#ffffff",
            listOf("#33b679", "#f09300", "#e67c73", "#d50000", "#039be5", "#8e24aa", "#0b8043", "#f6bf26", "#f4511e", "#7cb342", "#3f51b5", "#616161"), true
        ),
        ThemeDef(
            "ocean", "바다 라이트", "#f4f9fc", "#e6f1f8", "#d6e8f3", "#d3e4ef",
            "#12293a", "#5f7d92", "#0b8fd6", "#d9434e", "#2a6fd0",
            "#0b8fd6", "#ffffff", true, "#ffffff",
            listOf("#33b679", "#f09300", "#e67c73", "#d50000", "#039be5", "#8e24aa", "#0b8043", "#f6bf26", "#f4511e", "#7cb342", "#3f51b5", "#616161"), true
        )
    )

    /** 고르는 목록: 테마들 + 시스템 설정(밝게/어둡게)을 따라가는 자동 */
    val PICK: List<Pair<String, String>> get() = ALL.map { it.key to it.label } + ("auto" to "시스템 따라가기 (밝게/어둡게 자동)")

    private fun night(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    fun byKey(k: String): ThemeDef = ALL.firstOrNull { it.key == k } ?: ALL[0]

    fun apply(t: ThemeDef) {
        fun c(s: String) = Color.parseColor(s)
        C.BG = c(t.bg); C.CARD = c(t.card); C.CARD_OTHER = c(t.bg); C.SEL = c(t.sel); C.LINE = c(t.line)
        C.TEXT = c(t.text); C.SUB = c(t.sub); C.ACCENT = c(t.accent); C.RED = c(t.red); C.BLUE = c(t.blue)
        C.TODAY = c(t.today); C.ON_TODAY = c(t.onToday); C.CHIP_SOLID = t.solid; C.CHIP_TEXT = c(t.chipText); C.LIGHT = t.light
        C.palette = IntArray(t.palette.size) { c(t.palette[it]) }
    }

    /** 라벨 색 묶음: 테마 기본 외에 고를 수 있는 팔레트 */
    val PALETTES: List<Triple<String, String, List<String>>> = listOf(
        Triple("theme", "테마 기본", emptyList()),
        Triple("notion", "노션 스타일", ALL[0].palette),
        Triple("google", "구글 스타일", ALL[1].palette),
        Triple("ios", "애플 스타일", ALL[2].palette),
        Triple("vivid", "선명한 색", ALL[3].palette),
        Triple("pastel", "파스텔", listOf("#a8d8b9", "#ffd6a5", "#ffadc8", "#ff9f9f", "#9bd1ff", "#cdb4f6", "#9ee6d8", "#fff0a3", "#ffc09f", "#c9e69b", "#a5c8ff", "#f1b6f5"))
    )
    /** 분류(personal/work)별 칩 모양 (solid, minimal). 따로 고르지 않았으면 전체 라벨 스타일을 따른다 */
    fun styleFor(ctx: Context, type: String): Pair<Boolean, Boolean> = when (Store.typeStyle(ctx, type)) {
        "soft" -> false to false
        "solid" -> true to false
        "minimal" -> false to true
        else -> C.CHIP_SOLID to C.CHIP_MINIMAL
    }

    val CHIP_STYLES = listOf("theme" to "테마 기본", "soft" to "은은한 배경 + 띠 (노션)", "solid" to "꽉 찬 색 (구글)", "minimal" to "띠 + 글자만 (깔끔)")
    val ACCENTS = listOf("theme" to "테마 기본", "#4da3ff" to "파랑", "#14b8a6" to "청록", "#34c58a" to "초록", "#f08a24" to "주황", "#ec5a8c" to "분홍", "#9a6bff" to "보라", "#e5484d" to "빨강")

    fun luminance(color: Int): Float = (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f

    fun apply(ctx: Context) {
        val k = Store.theme(ctx)
        apply(if (k == "auto") byKey(if (night(ctx)) "notion" else "google") else byKey(k))
        // 사용자가 고른 라벨 스타일 · 라벨 색 · 포인트 색
        when (Store.chipStyle(ctx)) {
            "soft" -> { C.CHIP_SOLID = false; C.CHIP_MINIMAL = false }
            "solid" -> { C.CHIP_SOLID = true; C.CHIP_MINIMAL = false }
            "minimal" -> { C.CHIP_SOLID = false; C.CHIP_MINIMAL = true }
            else -> C.CHIP_MINIMAL = false
        }
        PALETTES.firstOrNull { it.first == Store.labelPalette(ctx) }?.third?.takeIf { it.isNotEmpty() }?.let { pal ->
            C.palette = IntArray(pal.size) { Color.parseColor(pal[it]) }
        }
        val ac = Store.accentPick(ctx)
        if (ac.startsWith("#")) {
            val col = Color.parseColor(ac)
            C.ACCENT = col; C.TODAY = col
            C.ON_TODAY = if (luminance(col) > 0.6f) Color.parseColor("#10151f") else Color.WHITE
        }
        Store.loadKindColors(ctx)
    }
}

fun defaultKinds(): List<String> = emptyList()

fun kindColor(kind: String): Int {
    if (kind.isEmpty()) return Color.parseColor("#94a3b8")
    C.kindOver[kind]?.let { return it }
    return C.palette[Math.floorMod(kind.hashCode(), C.palette.size)]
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

    fun fontScale(c: Context): Float = p(c).getFloat("fontscale", 1f)
    fun setFontScale(c: Context, v: Float) { p(c).edit().putFloat("fontscale", v).apply() }
    fun theme(c: Context): String = p(c).getString("theme", "notion") ?: "notion"
    fun setTheme(c: Context, k: String) { p(c).edit().putString("theme", k).apply() }

    /** 그룹(구분)의 큰 분류: "work"(업무, 기본) 또는 "personal"(개인). 이 폰에 저장된다 */
    fun groupType(c: Context, kind: String): String = if (kind.isEmpty()) "work" else (p(c).getString("gt_$kind", "work") ?: "work")
    fun setGroupType(c: Context, kind: String, t: String) { p(c).edit().putString("gt_$kind", t).apply() }
    fun typeOk(c: Context): Boolean = p(c).getBoolean("typeok", false)
    fun setTypeOk(c: Context, v: Boolean) { p(c).edit().putBoolean("typeok", v).apply() }

    /** 그룹 색: 직접 고른 색 (없으면 이름으로 자동) */
    fun loadKindColors(c: Context) {
        C.kindOver.clear()
        for ((k, v) in p(c).all) if (k.startsWith("kc_") && v is Int) C.kindOver[k.substring(3)] = v
    }
    fun setKindColor(c: Context, kind: String, color: Int?) {
        val e = p(c).edit()
        if (color == null) e.remove("kc_$kind") else e.putInt("kc_$kind", color)
        e.apply()
        loadKindColors(c)
    }

    /** 위젯별 표시 필터 (type: "", work, personal / kind: 그룹 이름) */
    fun widgetType(c: Context, id: Int): String = p(c).getString("wt_$id", "") ?: ""
    fun widgetKind(c: Context, id: Int): String = p(c).getString("wk_$id", "") ?: ""
    fun setWidgetFilter(c: Context, id: Int, type: String, kind: String) {
        p(c).edit().putString("wt_$id", type).putString("wk_$id", kind).apply()
    }

    /** D-day 로 표시한 앞으로의 일정(노션에서 받아 둔 목록) */
    fun ddays(c: Context): List<Ev> {
        val s = p(c).getString("ddays", null) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { Ev.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) { emptyList() }
    }
    fun saveDdays(c: Context, l: List<Ev>) {
        val a = JSONArray(); l.forEach { a.put(it.toJson()) }
        p(c).edit().putString("ddays", a.toString()).apply()
    }
    fun widgetLunar(c: Context, id: Int): Boolean = p(c).getBoolean("wl_$id", true)
    fun setWidgetLunar(c: Context, id: Int, v: Boolean) { p(c).edit().putBoolean("wl_$id", v).apply() }
    fun lunarOn(c: Context): Boolean = p(c).getBoolean("lunar", true)
    fun setLunarOn(c: Context, v: Boolean) { p(c).edit().putBoolean("lunar", v).apply() }
    fun ddayErr(c: Context): String = p(c).getString("dderr", "") ?: ""
    fun setDdayErr(c: Context, s: String) { p(c).edit().putString("dderr", s).apply() }
    fun hideDone(c: Context): Boolean = p(c).getBoolean("hidedone", false)
    fun setHideDone(c: Context, v: Boolean) { p(c).edit().putBoolean("hidedone", v).apply() }
    fun ddayOk(c: Context): Boolean = p(c).getBoolean("ddayok", false)
    fun setDdayOk(c: Context, v: Boolean) { p(c).edit().putBoolean("ddayok", v).apply() }

    fun appType(c: Context): String = p(c).getString("ftype", "") ?: ""
    fun setAppType(c: Context, t: String) { p(c).edit().putString("ftype", t).apply() }

    /** 앱에서 보고 있는 그룹(구분). 빈 문자열이면 전체 */
    fun appFilter(c: Context): String = p(c).getString("filter", "") ?: ""
    fun setAppFilter(c: Context, k: String) { p(c).edit().putString("filter", k).apply() }

    /** 날짜별로 사용자가 직접 정한 일정 순서(일정 id 목록). 이 폰에만 저장된다 */
    fun order(c: Context, date: LocalDate): List<String> {
        val s = p(c).getString("ord_$date", null) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { a.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun setOrder(c: Context, date: LocalDate, ids: List<String>) {
        val a = JSONArray()
        ids.forEach { a.put(it) }
        val ed = p(c).edit().putString("ord_$date", a.toString())
        // 석 달 넘은 순서 정보는 정리
        val old = LocalDate.now().minusDays(90)
        for (k in p(c).all.keys) {
            if (k.startsWith("ord_") && try { LocalDate.parse(k.substring(4)).isBefore(old) } catch (e: Exception) { false }) ed.remove(k)
        }
        ed.apply()
    }

    /** 토큰은 안드로이드 키스토어 키로 암호화해 저장한다. 예전에 평문으로 저장된 값은 읽을 때 암호화로 바꾼다 */
    fun token(c: Context): String {
        val raw = p(c).getString("token", "") ?: ""
        if (raw.isEmpty()) return ""
        if (raw.startsWith(TokenVault.PREFIX)) return TokenVault.dec(raw)
        val e = TokenVault.enc(raw)
        if (e.startsWith(TokenVault.PREFIX)) p(c).edit().putString("token", e).apply()
        return raw
    }
    fun rawDb(c: Context): String = p(c).getString("db", "") ?: ""
    fun db(c: Context): String = rawDb(c)

    fun save(c: Context, token: String, dbText: String) {
        val m = Regex("[0-9a-fA-F]{32}").find(dbText.replace("-", ""))
        val db = m?.value?.lowercase() ?: ""
        p(c).edit().putString("token", TokenVault.enc(token.trim())).putString("db", db).remove("typeok").remove("ddayok").apply()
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

    fun widgetText(c: Context, id: Int): String = p(c).getString("wtx_$id", "auto") ?: "auto"
    fun setWidgetText(c: Context, id: Int, v: String) { p(c).edit().putString("wtx_$id", v).apply() }
    /** 개인/업무 일정 각각의 라벨 스타일: theme(위 스타일과 동일) / soft / solid / minimal */
    fun typeStyle(c: Context, type: String): String = p(c).getString("tstyle_$type", "theme") ?: "theme"
    fun setTypeStyle(c: Context, type: String, v: String) { p(c).edit().putString("tstyle_$type", v).apply() }
    /** 검색 화면의 프로젝트 바로가기 (사용자가 직접 추가) */
    fun projects(c: Context): List<String> = (p(c).getString("projects", "") ?: "").split("\n").filter { it.isNotBlank() }
    fun setProjects(c: Context, v: List<String>) { p(c).edit().putString("projects", v.joinToString("\n")).apply() }
    fun dragHintShown(c: Context): Boolean = p(c).getBoolean("hint_drag", false)
    fun setDragHintShown(c: Context) { p(c).edit().putBoolean("hint_drag", true).apply() }
    /** 퇴근 카운트다운 위젯: 오늘 야근(21시까지)으로 바꾼 날짜 */
    fun overtimeDate(c: Context): String = p(c).getString("ot_date", "") ?: ""
    fun setOvertimeDate(c: Context, v: String) { p(c).edit().putString("ot_date", v).apply() }
    /** 날씨 캐시 "기온|코드|최저|최고|강수확률" 과 받은 시각, 위치("위도,경도") */
    fun weather(c: Context): String = p(c).getString("wx", "") ?: ""
    fun weatherAt(c: Context): Long = p(c).getLong("wx_at", 0L)
    fun setWeather(c: Context, v: String, at: Long = System.currentTimeMillis()) { p(c).edit().putString("wx", v).putLong("wx_at", at).apply() }
    fun loc(c: Context): String = p(c).getString("loc", "") ?: ""
    fun setLoc(c: Context, v: String) { p(c).edit().putString("loc", v).apply() }
    fun notifAsked(c: Context): Boolean = p(c).getBoolean("notif_asked", false)
    fun setNotifAsked(c: Context) { p(c).edit().putBoolean("notif_asked", true).apply() }
    fun locAsked(c: Context): Boolean = p(c).getBoolean("loc_asked", false)
    fun setLocAsked(c: Context) { p(c).edit().putBoolean("loc_asked", true).apply() }

    /** 업무 모드: 켜져 있는 동안 화면이 꺼지지 않게 한다(퇴근 시각에 자동으로 끔) */
    fun workMode(c: Context): Boolean = p(c).getBoolean("work_mode", false)
    fun setWorkMode(c: Context, v: Boolean) {
        val e = p(c).edit().putBoolean("work_mode", v)
        if (v && !workMode(c)) e.putLong("work_since", System.currentTimeMillis())
        e.apply()
    }
    /** 업무모드를 켠 시각 */
    fun workSince(c: Context): Long = p(c).getLong("work_since", 0L)
    fun coverWeekOffset(c: Context): Int = p(c).getInt("cw_off", 0)
    fun setCoverWeekOffset(c: Context, v: Int) { p(c).edit().putInt("cw_off", v).apply() }
    fun chipStyle(c: Context): String = p(c).getString("chipstyle", "theme") ?: "theme"
    fun setChipStyle(c: Context, v: String) { p(c).edit().putString("chipstyle", v).apply() }
    fun labelPalette(c: Context): String = p(c).getString("labelpal", "theme") ?: "theme"
    fun setLabelPalette(c: Context, v: String) { p(c).edit().putString("labelpal", v).apply() }
    fun accentPick(c: Context): String = p(c).getString("accentpick", "theme") ?: "theme"
    fun setAccentPick(c: Context, v: String) { p(c).edit().putString("accentpick", v).apply() }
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

/**
 * 같은 날짜 안의 정렬 기준:
 * 1) 완료하지 않은 일정 먼저(완료한 일정은 맨 아래)
 * 2) 직접 정한 순서(위로/아래로 옮긴 것)
 * 3) 시간 없는 일정(종일) → 시간 빠른 순
 * 4) 그룹 이름순 → 제목순
 */
fun sortDay(ctx: Context, date: LocalDate, list: List<Ev>): List<Ev> {
    val manual = Store.order(ctx, date)
    return list.sortedWith(
        compareBy<Ev>(
            { it.done },
            { val i = manual.indexOf(it.id); if (i < 0) Int.MAX_VALUE else i },
            { if (evType(ctx, it) == "personal") 0 else 1 },   // 기본: 개인 → 업무 (직접 순서를 바꾸면 그게 우선)
            { it.time },
            { it.kind },
            { it.title }
        )
    )
}


/** 일정의 분류: 노션 "분류" 값이 있으면 그것, 없으면 그룹의 분류(기본 업무) */
fun evType(ctx: Context, ev: Ev): String = ev.type.ifEmpty { Store.groupType(ctx, ev.kind) }

/** 그룹 또는 분류로 일정을 거른다 (둘 다 비면 전체) */
fun filterEvents(ctx: Context, list0: List<Ev>, type: String, kind: String): List<Ev> {
    val list = if (Store.hideDone(ctx)) list0.filter { !it.done } else list0
    return when {
        kind.isNotEmpty() -> list.filter { it.kind == kind }
        type.isNotEmpty() -> list.filter { evType(ctx, it) == type }
        else -> list
    }
}


/** 남은 날수 표시: D-3 / D-DAY / D+2 */
fun ddayLabel(d: LocalDate, today: LocalDate = LocalDate.now()): String {
    val n = java.time.temporal.ChronoUnit.DAYS.between(today, d)
    return when { n == 0L -> "D-DAY"; n > 0 -> "D-$n"; else -> "D+${-n}" }
}


/** 노션 토큰을 폰의 키스토어(AES-GCM)로 암호화·복호화한다. 키는 기기 밖으로 나가지 않는다 */
object TokenVault {
    const val PREFIX = "enc:"
    private const val ALIAS = "ddalkkak_token_key"

    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val g = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).build()
        )
        return g.generateKey()
    }

    /** 암호화에 실패하면 평문을 그대로 돌려준다(앱이 못 쓰게 되는 것보다 낫다) */
    fun enc(plain: String): String = try {
        if (plain.isEmpty()) plain else {
            val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
            PREFIX + android.util.Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), android.util.Base64.NO_WRAP)
        }
    } catch (e: Exception) { plain }

    fun dec(s: String): String = try {
        if (!s.startsWith(PREFIX)) s else {
            val b = android.util.Base64.decode(s.removePrefix(PREFIX), android.util.Base64.NO_WRAP)
            val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            c.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, b.copyOfRange(0, 12)))
            String(c.doFinal(b.copyOfRange(12, b.size)), Charsets.UTF_8)
        }
    } catch (e: Exception) { "" }
}
