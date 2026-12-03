package kr.ddalkkak.cal

import android.icu.util.Calendar
import android.icu.util.TimeZone
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** 대한민국 공휴일 (오프라인 계산): 고정일 + 음력(설·추석·부처님오신날) + 대체공휴일 + 임시공휴일/선거일 */
object Holidays {
    private val cache = HashMap<Int, Map<LocalDate, String>>()

    /** 해당 날짜의 공휴일 이름 (없으면 null). 이름은 칸에 들어가도록 짧게 쓴다. */
    fun name(d: LocalDate): String? = year(d.year)[d]

    fun isHoliday(d: LocalDate) = name(d) != null

    @Synchronized
    fun year(y: Int): Map<LocalDate, String> = cache.getOrPut(y) { compute(y) }

    private val lunarCache = HashMap<LocalDate, String>()

    /** 칸에 작게 적을 음력 표시: 평일은 일(日), 초하루는 "m월" */
    fun lunarLabel(date: LocalDate): String = lunarCache.getOrPut(date) {
        val (_, m, d) = lunarOf(date)
        if (d == 1) "${m}월" else d.toString()
    }

    /** 음력 m월 day일(평달)을 양력으로. 윤달이 끼어도 월 번호가 틀어지지 않게 하루씩 훑으며 센다. */
    /** 양력 날짜의 음력 (음력 연도, 월, 일). 윤달이면 월은 같은 번호의 평달로 본다 */
    fun lunarOf(date: LocalDate): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"), android.icu.util.ULocale("ko_KR@calendar=dangi"))
        cal.timeInMillis = date.atTime(12, 0).atZone(ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli()
        val m = cal.get(Calendar.MONTH) + 1
        val ly = if (m >= 11 && date.monthValue <= 2) date.year - 1 else date.year
        return Triple(ly, m, cal.get(Calendar.DAY_OF_MONTH))
    }

    /** 음력 ly년 m월 day일을 양력으로. 그 달에 30일이 없으면 29일로 */
    fun solarOfLunar(ly: Int, m: Int, day: Int): LocalDate =
        try { lunar(ly, m, day) } catch (e: IllegalStateException) { lunar(ly, m, day - 1) }

    private fun lunar(y: Int, m: Int, day: Int): LocalDate {
        val zone = ZoneId.of("Asia/Seoul")
        // 한국 음력(단기력): 중국 음력은 시간대가 달라 합삭이 자정 근처면 하루 어긋난다 (예: 2023 석가탄신일)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"), android.icu.util.ULocale("ko_KR@calendar=dangi"))
        var d = LocalDate.of(y, 1, 1)
        var n = 0
        var started = false
        for (i in 0 until 420) {
            cal.timeInMillis = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val dom = cal.get(Calendar.DAY_OF_MONTH)
            val leap = cal.get(Calendar.IS_LEAP_MONTH) == 1
            if (dom == 1) {
                if (!started) {
                    if (cal.get(Calendar.MONTH) == 0 && !leap) { started = true; n = 1 }
                } else if (!leap) n++
            }
            if (started && n == m && !leap && dom == day) return d
            d = d.plusDays(1)
        }
        throw IllegalStateException("lunar $y-$m-$day not found")
    }

    private val temp = mapOf(
        LocalDate.of(2022, 3, 9) to "대선일",
        LocalDate.of(2022, 6, 1) to "지방선거",
        LocalDate.of(2023, 10, 2) to "임시휴일",
        LocalDate.of(2024, 4, 10) to "총선일",
        LocalDate.of(2024, 10, 1) to "국군의날",
        LocalDate.of(2025, 1, 27) to "임시휴일",
        LocalDate.of(2025, 6, 3) to "대선일",
        LocalDate.of(2026, 6, 3) to "지방선거",
        LocalDate.of(2028, 4, 12) to "총선일",
        LocalDate.of(2030, 6, 5) to "지방선거"
    )

    private fun compute(y: Int): Map<LocalDate, String> {
        // 같은 날 여러 공휴일이 겹칠 수 있어 리스트로 모은다
        val base = HashMap<LocalDate, MutableList<String>>()
        fun put(d: LocalDate, n: String) { base.getOrPut(d) { ArrayList() }.add(n) }

        put(LocalDate.of(y, 1, 1), "신정")
        put(LocalDate.of(y, 3, 1), "삼일절")
        put(LocalDate.of(y, 5, 5), "어린이날")
        put(LocalDate.of(y, 6, 6), "현충일")
        put(LocalDate.of(y, 8, 15), "광복절")
        put(LocalDate.of(y, 10, 3), "개천절")
        put(LocalDate.of(y, 10, 9), "한글날")
        put(LocalDate.of(y, 12, 25), "성탄절")
        if (y >= 2026) {
            put(LocalDate.of(y, 5, 1), "노동절")
            put(LocalDate.of(y, 7, 17), "제헌절")
        }
        try {
            put(lunar(y, 4, 8), "석가탄신일")
        } catch (e: Exception) { }

        // 설·추석 연휴(3일)
        val groups = ArrayList<List<LocalDate>>()
        try {
            val seol = lunar(y, 1, 1)
            val chu = lunar(y, 8, 15)
            val g1 = listOf(seol.minusDays(1), seol, seol.plusDays(1))
            val g2 = listOf(chu.minusDays(1), chu, chu.plusDays(1))
            g1.forEachIndexed { i, d -> put(d, if (i == 1) "설날" else "설연휴") }
            g2.forEachIndexed { i, d -> put(d, if (i == 1) "추석" else "추석연휴") }
            groups.add(g1); groups.add(g2)
        } catch (e: Exception) { }

        temp.forEach { (d, n) -> if (d.year == y) put(d, n) }

        val result = HashMap<LocalDate, String>()
        base.forEach { (d, l) -> result[d] = l.joinToString("·") }

        fun taken(d: LocalDate) = d.dayOfWeek == DayOfWeek.SUNDAY || base.containsKey(d) || result.containsKey(d)
        fun nextFree(from: LocalDate): LocalDate {
            var d = from.plusDays(1)
            while (taken(d)) d = d.plusDays(1)
            return d
        }

        // 대체공휴일: 주말/다른 공휴일과 겹치는 경우 다음 첫 평일
        val singles = ArrayList<Pair<LocalDate, String>>()
        fun single(m: Int, d: Int, n: String, minYear: Int) {
            if (y >= minYear) singles.add(LocalDate.of(y, m, d) to n)
        }
        single(3, 1, "삼일절", 2021)
        single(5, 5, "어린이날", 2014)
        single(8, 15, "광복절", 2021)
        single(10, 3, "개천절", 2021)
        single(10, 9, "한글날", 2021)
        single(12, 25, "성탄절", 2023)
        single(5, 1, "노동절", 2026)
        single(7, 17, "제헌절", 2026)
        try { if (y >= 2023) singles.add(lunar(y, 4, 8) to "석가탄신일") } catch (e: Exception) { }
        singles.sortBy { it.first }

        val done = HashSet<LocalDate>()
        for ((d, _) in singles) {
            if (!done.add(d)) continue
            val weekend = d.dayOfWeek == DayOfWeek.SUNDAY || (d.dayOfWeek == DayOfWeek.SATURDAY && y >= 2021)
            val overlap = (base[d]?.size ?: 0) > 1
            // 어린이날은 2021년 이전엔 토요일 제외
            if (weekend || overlap) result[nextFree(d)] = "대체휴일"
        }
        for (g in groups) {
            val hit = g.any { it.dayOfWeek == DayOfWeek.SUNDAY || (base[it]?.size ?: 0) > 1 }
            if (hit) {
                val last = g.maxOrNull()!!
                result[nextFree(last)] = "대체휴일"
            }
        }
        return result
    }
}
