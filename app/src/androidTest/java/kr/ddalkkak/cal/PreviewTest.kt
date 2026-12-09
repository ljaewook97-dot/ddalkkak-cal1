package kr.ddalkkak.cal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.time.YearMonth

/** 폰 없이 화면을 확인하기 위한 미리보기: 위젯과 달력 화면을 PNG 로 저장한다. */
class PreviewTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun sample(ym: YearMonth): List<Ev> {
        fun day(d: Int) = ym.atDay(d.coerceAtMost(ym.lengthOfMonth())).toString()
        fun e(id: String, t: String, d: Int, k: String, done: Boolean = false, end: Int = 0) =
            Ev(id, t, day(d), if (end > 0) day(end) else "", done, k)
        return listOf(
            e("1", "(A) 도면 수정", 1, "프로젝트 A", true),
            e("2", "(B) 질의 회신", 2, "프로젝트 B", true),
            e("3", "결재 요청", 4, "업무"),
            e("4", "(C) 협의", 10, "프로젝트 C"),
            e("5", "(B) 참여자 협의", 10, "프로젝트 B"),
            e("6", "(C) 중간보고", 11, "프로젝트 C"),
            e("7", "(B) 착수", 11, "프로젝트 B"),
            e("8", "(B) 검토", 11, "프로젝트 B"),
            e("9", "(B) 지침 확인", 11, "프로젝트 B"),
            e("10", "(B) 교통 협의", 18, "프로젝트 B"),
            e("11", "연차", 24, "업무"),
            e("12", "검토사항", 28, "프로젝트 D"),
            e("13", "(E) 제안서", 28, "프로젝트 E"),
            e("14", "현장 답사 및 자료수집", 15, "프로젝트 F", false, 17),
            e("15", "(A) 중간보고서 제출", java.time.LocalDate.now().let { if (it.year == ym.year && it.monthValue == ym.monthValue) it.dayOfMonth else 3 }, "프로젝트 A"),
            e("16", "회의자료 인쇄", java.time.LocalDate.now().let { if (it.year == ym.year && it.monthValue == ym.monthValue) it.dayOfMonth else 3 }, "업무")
        )
    }

    private fun save(view: View, wDp: Int, hDp: Int, name: String, bright: Boolean = false) {
        val d = ctx.resources.displayMetrics.density
        val w = (wDp * d).toInt()
        val h = (hDp * d).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (bright) {
            val g = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.parseColor("#ffd27a"), Color.parseColor("#6ec6ff"), android.graphics.Shader.TileMode.CLAMP)
            c.drawPaint(android.graphics.Paint().apply { shader = g })
        } else c.drawColor(Color.parseColor("#222a35"))
        view.draw(c)
        File(ctx.filesDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun widget(wDp: Int, hDp: Int, name: String, opacity: Int = 85, bright: Boolean = false, cover: Boolean = false) {
        val ym = YearMonth.now()
        val rv = WidgetUpdater.buildViews(ctx, ym, sample(ym), false, wDp, hDp, 1, opacity, cover)
        val parent = FrameLayout(ctx)
        val v = rv.apply(ctx, parent)
        parent.addView(v, FrameLayout.LayoutParams(-1, -1))
        save(parent, wDp, hDp, name, bright)
    }

    @Test
    fun makePreviews() {
        var err: Throwable? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            try {
                renderAll()
            } catch (t: Throwable) {
                err = t
            }
        }
        val e = err
        if (e != null) throw e
    }

    private fun renderAll() {
        widget(340, 560, "widget_tall")
        widget(339, 352, "widget_cover", cover = true)
        widget(280, 460, "widget_narrow")
        widget(230, 420, "widget_xnarrow")
        widget(300, 300, "widget_small")
        Store.saveCache(ctx, YearMonth.now(), sample(YearMonth.now()))
        for ((nm, off) in listOf("widget_cover_week" to 0, "widget_cover_week_next" to 1)) {
            val rvW = CoverWeekWidget.build(ctx, off, 85, 339, 352)
            val pW = FrameLayout(ctx)
            val vW = rvW.apply(ctx, pW)
            val lstW = vW.findViewById<android.widget.ListView>(R.id.cw_list)
            val hW = lstW.parent as android.view.ViewGroup
            val iW = hW.indexOfChild(lstW); hW.removeView(lstW)
            val llW = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
            val wItems = CoverWeekWidget.weekItems(ctx, off, "", "")
            for (k in wItems.indices) llW.addView(CoverWeekWidget.listRow(ctx, wItems, k).apply(ctx, llW))
            hW.addView(llW, iW, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            pW.addView(vW, FrameLayout.LayoutParams(-1, -1))
            save(pW, 339, 352, nm)
        }
        for ((nm, hh) in listOf("widget_cover_work" to 14, "widget_cover_work_after" to 17, "widget_cover_work_lunch" to 12, "widget_cover_work_ot" to 19, "widget_cover_work_dusk" to 16, "widget_cover_work_soon" to 16, "widget_cover_work_morning" to 9)) {
            Store.setWeather(ctx, "3|2|-2|6|20")
            // 알림 아이콘 미리보기용: 가짜 아이콘 5개 (업무모드 켠 상태로 그린다)
            for ((n, sh) in listOf("a", "b", "c", "d", "e").withIndex()) {
                val bm = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
                val cv = android.graphics.Canvas(bm); val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); pt.color = android.graphics.Color.WHITE
                if (n % 2 == 0) cv.drawCircle(24f, 24f, 20f, pt) else cv.drawRoundRect(6f, 6f, 42f, 42f, 10f, 10f, pt)
                NotifStore.file(ctx, "pv.$sh").outputStream().use { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
            NotifStore.setPkgs(ctx, listOf("pv.a", "pv.b", "pv.c", "pv.d", "pv.e"))
            NotifStore.testAllowed = true
            Store.setOvertimeDate(ctx, if (nm.endsWith("_ot")) java.time.LocalDate.now().toString() else "")
            Store.setWorkMode(ctx, nm != "widget_cover_work_after")
            Store.saveDdays(ctx, filterEvents(ctx, Store.loadCache(ctx, YearMonth.now()), "work", "").filter { !it.done && !it.startDay.isBefore(java.time.LocalDate.now()) }.take(3).map { it.copy(dday = true) })
            val rvK = CoverWorkWidget.build(ctx, java.time.LocalDate.now().atTime(hh, if (nm.endsWith("_soon")) 52 else 12), 85, false)
            val pK = FrameLayout(ctx)
            val vK = rvK.apply(ctx, pK)
            // 실시간 시계는 화면에 붙기 전엔 비어 있어서, 미리보기에서만 시각 글자를 직접 넣는다
            vK.findViewById<android.widget.TextView>(R.id.ck_clock).text = "%02d:%02d".format(hh, if (nm.endsWith("_soon")) 52 else 12)
            for ((lid, isDd) in listOf(R.id.ck_list to false, R.id.ck_dlist to true)) {
                val lstK = vK.findViewById<android.widget.ListView>(lid)
                val hK = lstK.parent as android.view.ViewGroup
                val iK = hK.indexOfChild(lstK); hK.removeView(lstK)
                val llK = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
                val kItems = if (isDd) CoverWorkWidget.ddItems(ctx) else CoverWorkWidget.workItems(ctx).second
                for (k in kItems.indices) llK.addView(CoverWorkWidget.halfRow(ctx, kItems, k, isDd).apply(ctx, llK))
                hK.addView(llK, iK, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            }
            pK.addView(vK, FrameLayout.LayoutParams(-1, -1))
            save(pK, 339, 352, nm)
        }
        run {
            // 커버 전체화면 (야근 저녁)
            Store.setOvertimeDate(ctx, java.time.LocalDate.now().toString()); Store.setWorkMode(ctx, true)
            val pF = FrameLayout(ctx)
            val vF = CoverFull.view(ctx, pF, 340f / 374f, now = java.time.LocalDate.now().atTime(19, 12))
            vF.findViewById<android.widget.TextView>(R.id.ck_clock).text = "19:12"
            pF.addView(vF, FrameLayout.LayoutParams(-1, -1))
            save(pF, 340, 374, "cover_full")
            Store.setOvertimeDate(ctx, "")
        }
        run {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF1B1E22.toInt()); setPadding(10, 10, 10, 10) }
            fun line(bms: List<android.graphics.Bitmap>) {
                val l = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for (b in bms) l.addView(android.widget.ImageView(ctx).apply { setImageBitmap(b) }, LinearLayout.LayoutParams(40, 40).apply { setMargins(4, 4, 4, 4) })
                row.addView(l)
            }
            line(listOf(0f, 0.15f, 0.4f, 0.7f, 1f).map { Sky.sunIcon(it) })
            line(listOf(0.01, 0.12, 0.25, 0.4, 0.5).map { Sky.moonIcon(it) })
            line(listOf(0.6, 0.75, 0.88, 0.97).map { Sky.moonIcon(it) })
            save(row, 240, 150, "sky_icons")
        }
        for ((nm, hh, mm, w, h) in listOf(listOf("widget_leave", 14, 12, 220, 150), listOf("widget_leave_small", 14, 12, 180, 110), listOf("widget_leave_after", 17, 30, 220, 150))) {
            val rvL = LeaveWidget.build(ctx, java.time.LocalDate.now().atTime(hh as Int, mm as Int), 85, false, h as Int)
            val pL = FrameLayout(ctx)
            pL.addView(rvL.apply(ctx, pL), FrameLayout.LayoutParams(-1, -1))
            save(pL, w as Int, h, nm as String)
        }
        widget(340, 480, "widget_op40_bright", 40, true)
        widget(340, 480, "widget_op0_bright", 0, true)

        val ym = YearMonth.now()
        val mv = MonthView(ctx)
        mv.set(ym, ym.atDay(11), sample(ym))
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
        }
        root.addView(mv, LinearLayout.LayoutParams(-1, 0, 1f))
        save(root, 390, 520, "month")
    }

    private fun shot(name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        Thread.sleep(1200)
        val bmp = inst.uiAutomation.takeScreenshot()
        File(ctx.filesDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** 실제 화면(편집 창 · 설정 창 · 메인)을 에뮬레이터 스크린샷으로 저장 */
    @Test
    fun makeScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ym = YearMonth.now()
        val act = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as android.app.Activity
        inst.runOnMainSync { (act as MainActivity).showUpdateBanner("새 버전이 있어요 · 눌러서 업데이트") }
        shot("screen_main")
        val ev = sample(ym)[10]
        inst.runOnMainSync { showEditor(act, ev, ev.startDay) {} }
        shot("screen_edit")
        inst.runOnMainSync { act.finish() }
        val act2 = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as android.app.Activity
        inst.runOnMainSync { showSettings(act2) {} }
        shot("screen_settings")
    }

    /** 백그라운드 스레드(불러오기·갱신 작업)에서 위젯 화면을 만들어도 죽지 않아야 한다 */
    @Test
    fun buildFromBackgroundThread() {
        val ym = YearMonth.now()
        var err: Throwable? = null
        val t = Thread {
            try {
                WidgetUpdater.buildViews(ctx, ym, sample(ym), false, 340, 480, 1, 85)
            } catch (e: Throwable) {
                err = e
            }
        }
        t.start()
        t.join(15000)
        val e = err
        if (e != null) throw e
    }

    /** 테마 시안: 앱 화면(달력 + 선택한 날 목록)과 위젯을 테마별로 저장 */
    @Test
    fun makeThemes() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val act = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as android.app.Activity
        var err: Throwable? = null
        for (t in Themes.ALL) {
            inst.runOnMainSync {
                try {
                    Themes.apply(t)
                    val ym = YearMonth.now()
                    val evs = sample(ym)
                    val root = LinearLayout(act).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundColor(C.BG)
                        setPadding(act.dp(10), act.dp(20), act.dp(10), 0)
                    }
                    root.addView(android.widget.TextView(act).apply { text = "${ym.year}"; textSize = 13f; setTextColor(C.SUB); setPadding(act.dp(8), 0, 0, 0) })
                    root.addView(android.widget.TextView(act).apply { text = "${ym.monthValue}월"; textSize = 30f; setTextColor(C.TEXT); paint.isFakeBoldText = true; setPadding(act.dp(8), 0, 0, act.dp(6)) })
                    val mv = MonthView(act)
                    mv.set(ym, ym.atDay(11), evs)
                    root.addView(mv, LinearLayout.LayoutParams(-1, 0, 3f))
                    root.addView(android.widget.TextView(act).apply { text = "${ym.monthValue}월 11일 목요일"; textSize = 15f; setTextColor(C.TEXT); paint.isFakeBoldText = true; setPadding(act.dp(8), act.dp(12), 0, act.dp(6)) })
                    val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
                    buildDayRows(act, box, ym.atDay(11), evs, {})
                    root.addView(box, LinearLayout.LayoutParams(-1, 0, 2f))
                    save(root, 390, 780, "theme_${t.key}_app")
                    widget(340, 480, "theme_${t.key}_widget")
                } catch (e: Throwable) {
                    err = e
                }
            }
        }
        val e = err
        if (e != null) throw e
    }

    /** 테마를 실제로 고른 상태의 실제 화면(메뉴, 수정 창, 설정 창)을 스크린샷으로 저장 */
    @Test
    fun makeThemeScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ym = YearMonth.now()
        for (key in listOf("google", "ios", "notion")) {
            Store.setTheme(ctx, key)
            val act = inst.startActivitySync(
                android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ) as MainActivity
            inst.runOnMainSync { act.openMenu() }
            shot("scr_${key}_menu")
            inst.runOnMainSync { act.recreate() }
            Thread.sleep(800)
            val ev = sample(ym)[10]
            inst.runOnMainSync { showEditor(act, ev, ev.startDay) {} }
            shot("scr_${key}_edit")
            inst.runOnMainSync { act.finish() }
        }
        Store.setTheme(ctx, "notion")
    }

    private fun d(y: Int, m: Int, day: Int) = java.time.LocalDate.of(y, m, day)

    /** 공휴일 계산이 공식 달력과 맞는지 확인 (틀리면 이 테스트가 실패한다) */
    @Test
    fun holidayDates() {
        val expect = listOf(
            d(2022, 2, 1) to "설날", d(2022, 9, 10) to "추석", d(2022, 5, 8) to "석가탄신일",
            d(2023, 1, 22) to "설날", d(2023, 9, 29) to "추석", d(2023, 5, 27) to "석가탄신일",
            d(2024, 2, 10) to "설날", d(2024, 9, 17) to "추석", d(2024, 5, 15) to "석가탄신일",
            d(2025, 1, 29) to "설날", d(2025, 10, 6) to "추석", d(2025, 5, 5) to "어린이날",
            d(2026, 2, 17) to "설날", d(2026, 9, 25) to "추석", d(2026, 5, 24) to "석가탄신일",
            d(2025, 3, 3) to "대체휴일", d(2025, 5, 6) to "대체휴일", d(2025, 10, 8) to "대체휴일",
            d(2026, 3, 2) to "대체휴일", d(2026, 5, 25) to "대체휴일", d(2026, 8, 17) to "대체휴일", d(2026, 10, 5) to "대체휴일",
            d(2026, 5, 1) to "노동절", d(2026, 7, 17) to "제헌절", d(2026, 6, 3) to "지방선거"
        )
        val bad = ArrayList<String>()
        for ((day, name) in expect) {
            val got = Holidays.name(day)
            if (got == null || !got.contains(name)) bad.add("$day 기대=$name 실제=$got")
        }
        // 있으면 안 되는 날
        for (day in listOf(d(2026, 6, 8), d(2025, 5, 7), d(2026, 10, 6), d(2025, 10, 9).plusDays(1))) {
            if (Holidays.name(day) != null) bad.add("$day 는 공휴일이 아니어야 함: ${Holidays.name(day)}")
        }
        // 음력 변환: 양력 → 음력, 음력 → 양력(매년 음력 반복에 쓴다)
        if (Holidays.lunarOf(d(2026, 2, 17)) != Triple(2026, 1, 1)) bad.add("음력 2026-02-17 실제=" + Holidays.lunarOf(d(2026, 2, 17)))
        if (Holidays.lunarOf(d(2026, 9, 25)) != Triple(2026, 8, 15)) bad.add("음력 2026-09-25 실제=" + Holidays.lunarOf(d(2026, 9, 25)))
        if (Holidays.lunarOf(d(2026, 2, 16)).first != 2025) bad.add("음력 2026-02-16 연도 실제=" + Holidays.lunarOf(d(2026, 2, 16)))
        if (Holidays.solarOfLunar(2027, 1, 1) != d(2027, 2, 7)) bad.add("2027 설날 실제=" + Holidays.solarOfLunar(2027, 1, 1))
        if (Holidays.solarOfLunar(2024, 8, 15) != d(2024, 9, 17)) bad.add("2024 추석 실제=" + Holidays.solarOfLunar(2024, 8, 15))
        // 2026 현충일(토)은 대체공휴일이 없다: 6/8 은 평일
        // 연간 개수(일요일 제외): 2025 = 15 + 설·추석 연휴 등 확인용으로 파일에 기록
        val cnt = (2024..2027).joinToString(" ") { y -> "$y=${Holidays.year(y).size}" }
        File(ctx.filesDir, "holiday_counts.txt").writeText(cnt + "\n" + bad.joinToString("\n"))
        org.junit.Assert.assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    /** 공휴일 표시 · 그룹 필터 · 드래그 손잡이 화면 */
    @Test
    fun makeHolidayScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ym = YearMonth.of(2026, 10)
        Store.setTheme(ctx, "notion")
        Store.setAppFilter(ctx, "")
        val act = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        val evs = sample(ym) + listOf(
            Ev("20", "(B) 회의", d(2026, 10, 5).toString(), "", false, "프로젝트 B"),
            Ev("21", "(C) 자료 정리", d(2026, 10, 5).toString(), "", false, "프로젝트 C"),
            Ev("22", "결재 올리기", d(2026, 10, 5).toString(), "", false, "업무")
        )
        inst.runOnMainSync { act.previewSet(ym, d(2026, 10, 5), evs) }
        shot("scr_holiday_all")
        Store.setAppFilter(ctx, "프로젝트 B")
        inst.runOnMainSync { act.previewSet(ym, d(2026, 10, 5), evs) }
        shot("scr_holiday_filter")
        Store.setAppFilter(ctx, "")
        // 위젯 (공휴일 표시)
        Store.setTheme(ctx, "notion")
        Themes.apply(ctx)
        val rv = WidgetUpdater.buildViews(ctx, ym, evs, false, 340, 480, 0, 85)
        val parent = FrameLayout(ctx)
        val v = rv.apply(ctx, parent)
        parent.addView(v, FrameLayout.LayoutParams(-1, -1))
        save(parent, 340, 480, "widget_holiday", true)
    }

    /** 업무/개인 분류 + 새 일정 창 */
    @Test
    fun makeTypeScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ym = YearMonth.of(2026, 10)
        Store.setTheme(ctx, "notion")
        Store.saveKinds(ctx, listOf("프로젝트 A", "프로젝트 B", "프로젝트 C", "업무", "운동", "독서", "가족"))
        for (k in listOf("운동", "독서", "가족")) Store.setGroupType(ctx, k, "personal")
        val evs = sample(ym) + listOf(
            Ev("30", "러닝 5km", d(2026, 10, 6).toString(), "", false, "운동"),
            Ev("31", "책 반납", d(2026, 10, 8).toString(), "", false, "독서"),
            Ev("32", "부모님 댁", d(2026, 10, 10).toString(), "", false, "가족"),
            Ev("33", "헬스", d(2026, 10, 13).toString(), "", false, "운동")
        )
        Store.setAppType(ctx, "personal"); Store.setAppFilter(ctx, "")
        val act = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { act.previewSet(ym, d(2026, 10, 6), evs) }
        shot("scr_type_personal")
        Store.setAppType(ctx, "work")
        inst.runOnMainSync { act.previewSet(ym, d(2026, 10, 6), evs) }
        shot("scr_type_work")
        Store.setAppType(ctx, "")
        inst.runOnMainSync { showEditor(act, null, d(2026, 10, 6)) {} }
        shot("scr_editor_new")
        inst.runOnMainSync { act.finish() }
        val act2 = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        val ev = evs.first { it.id == "30" }
        inst.runOnMainSync { showEditor(act2, ev, ev.startDay) {} }
        shot("scr_editor_personal")
        Store.setAppType(ctx, "")
    }

    /** 위젯 설정(표시 필터) · 그룹 색 선택 */
    @Test
    fun makeConfigScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        Store.setTheme(ctx, "notion")
        Store.saveKinds(ctx, listOf("프로젝트 A", "프로젝트 B", "업무", "운동", "독서", "가족"))
        for (k in listOf("운동", "독서", "가족")) Store.setGroupType(ctx, k, "personal")
        Store.setWidgetFilter(ctx, 1, "personal", "")
        val a = inst.startActivitySync(
            android.content.Intent(ctx, WidgetConfigActivity::class.java)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 1)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as android.app.Activity
        shot("scr_widget_config")
        inst.runOnMainSync { a.finish() }
        val act = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { showGroupTypeDialog(act, "운동") {} }
        shot("scr_group_menu")
        inst.runOnMainSync { showColorPicker(act, "운동") {} }
        shot("scr_color_picker")
        Store.setWidgetFilter(ctx, 1, "", "")
    }

    /** 검색 · D-day 띠 · 아젠다/D-day 위젯 · 반복 설정이 있는 새 일정 창 */
    @Test
    fun makeNewFeatureScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        Store.setTheme(ctx, "notion")
        Store.saveKinds(ctx, listOf("프로젝트 A", "프로젝트 B", "업무", "운동", "가족"))
        for (k in listOf("운동", "가족")) Store.setGroupType(ctx, k, "personal")
        Store.setWidgetFilter(ctx, 1, "", "")
        val t = java.time.LocalDate.now()
        fun e(id: String, title: String, plus: Long, k: String, time: String = "", dd: Boolean = false) =
            Ev(id, title, if (time.isEmpty()) t.plusDays(plus).toString() else "${t.plusDays(plus)}T$time:00+09:00", "", false, k, "", dd)
        val evs = listOf(
            e("a1", "(A) 도면 수정", 0, "프로젝트 A", "10:00").copy(items = listOf("지적재조사(난점, 매화정) > 난점은 검수 완료", "웃말어랫말(중로3-144) 우리 계획대로 진행", "", "", "")),
            e("a2", "결재 요청", 0, "업무"),
            e("a3", "(B) 참여기관 협의", 1, "프로젝트 B", "14:00"),
            e("a4", "러닝 5km", 2, "운동", "07:00"),
            e("a5", "(A) 중간보고", 3, "프로젝트 A", "", true),
            e("a6", "부모님 댁", 5, "가족"),
            e("a7", "(B) 제안서 제출", 9, "프로젝트 B", "", true),
            e("a8", "(A) 준공 협의", 24, "프로젝트 A", "", true)
        )
        val dd = evs.filter { it.dday }
        for (ym in listOf(YearMonth.from(t), YearMonth.from(t.plusMonths(1)))) Store.saveCache(ctx, ym, evs)
        Store.saveDdays(ctx, dd)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(ctx)
            val vA = buildAgenda(ctx, 1, "", "", 85, false).apply(ctx, parent)
            val lstA = vA.findViewById<android.widget.ListView>(R.id.ag_list)
            val hA = lstA.parent as android.view.ViewGroup
            val iA = hA.indexOfChild(lstA); hA.removeView(lstA)
            val llA = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
            val aItems = agendaEvents(ctx, "", "", 30)
            val aWeek = agendaWeekRows(aItems)
            for (k in aWeek.indices) llA.addView(agendaRow(ctx, aWeek, k).apply(ctx, llA))
            hA.addView(llA, iA, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            parent.addView(vA, FrameLayout.LayoutParams(-1, -1))
            save(parent, 300, 300, "widget_agenda")
            val p2 = FrameLayout(ctx)
            val rvD = buildDday(ctx, 1, "", "", 85, false)
            val vD = rvD.apply(ctx, p2)
            val lst = vD.findViewById<android.widget.ListView>(R.id.dd_list)
            val holder = lst.parent as android.view.ViewGroup
            val idx = holder.indexOfChild(lst); holder.removeView(lst)
            val ll = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
            ddayItems(ctx, 1).forEach { ev -> ll.addView(ddayRow(ctx, ev, t).apply(ctx, ll)) }
            holder.addView(ll, idx, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            p2.addView(vD, FrameLayout.LayoutParams(-1, -1))
            save(p2, 250, 190, "widget_dday")
        }
        val act = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { act.previewSet(YearMonth.from(t), t, evs); act.previewDdays(dd) }
        shot("scr_dday_main")
        inst.runOnMainSync { act.previewSet(YearMonth.from(t), t, evs, false); act.previewDdays(dd) }
        shot("scr_calendar_big")
        inst.runOnMainSync { act.previewSet(YearMonth.from(t), t, evs, true) }
        inst.runOnMainSync { act.previewFilter(true) }
        shot("scr_filter_open")
        inst.runOnMainSync { act.previewFilter(false) }
        inst.runOnMainSync { showUndo(act, "‘중간보고’ 삭제했어요") {} }
        shot("scr_undo")
        inst.runOnMainSync { showEditor(act, null, t) {} }
        shot("scr_editor_repeat")
        inst.runOnMainSync { showEditor(act, evs[4], t) {} }
        shot("scr_editor_edit")
        inst.runOnMainSync { act.previewSet(YearMonth.from(t), t, evs, true) }
        inst.runOnMainSync {
            val bmpI = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
            val cI = Canvas(bmpI)
            cI.drawColor(Color.parseColor("#0f172a"))
            val fg = ctx.getDrawable(R.drawable.ic_fg)!!
            fg.setBounds(0, 0, 432, 432); fg.draw(cI)
            java.io.FileOutputStream(java.io.File(ctx.filesDir, "icon_preview.png")).use { bmpI.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        inst.runOnMainSync { act.finish() }
        val sa = inst.startActivitySync(
            android.content.Intent(ctx, SearchActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as SearchActivity
        inst.runOnMainSync { sa.show(evs.filter { it.kind == "프로젝트 A" }.reversed()) }
        shot("scr_search")
        inst.runOnMainSync { sa.finish() }
        Store.setTheme(ctx, "vivid")
        val actV = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { actV.previewSet(YearMonth.from(t), t, evs, false); actV.previewDdays(dd) }
        shot("scr_vivid")
        Store.setTheme(ctx, "notion")
    }

    /** 디자인 2차 확인: 새 테마(밝은/어두운), 시트 메뉴, 빈 날, 위젯 카드 */
    @Test
    fun makeDesignScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val t = java.time.LocalDate.now()
        fun e(id: String, title: String, plus: Long, k: String, time: String = "", dd: Boolean = false) =
            Ev(id, title, if (time.isEmpty()) t.plusDays(plus).toString() else "${t.plusDays(plus)}T$time:00+09:00", "", false, k, "", dd)
        Store.saveKinds(ctx, listOf("프로젝트 A", "프로젝트 B", "업무", "운동", "가족"))
        val evs = listOf(
            e("a1", "(A) 도면 수정", 0, "프로젝트 A", "10:00").copy(items = listOf("지적재조사(난점, 매화정) > 난점은 검수 완료", "웃말어랫말(중로3-144) 우리 계획대로 진행", "", "", "")),
            e("a2", "결재 요청 및 최종 검토 회의 준비", 0, "업무"),
            e("a3", "(B) 참여기관 협의", 1, "프로젝트 B", "14:00"),
            e("a4", "러닝 5km", 2, "운동", "07:00"),
            e("a5", "(A) 중간보고", 3, "프로젝트 A", "", true),
            e("a6", "부모님 댁", 5, "가족"),
            e("a7", "(B) 제안서 제출", 9, "프로젝트 B", "", true),
            e("a8", "(A) 준공 협의", 24, "프로젝트 A", "", true)
        )
        val dd = evs.filter { it.dday }
        for (ym in listOf(YearMonth.from(t), YearMonth.from(t.plusMonths(1)))) Store.saveCache(ctx, ym, evs)
        Store.saveDdays(ctx, dd)
        for (key in listOf("paper", "forest", "midnight", "sakura", "ocean")) {
            Store.setTheme(ctx, key)
            Themes.apply(ctx)
            val a = inst.startActivitySync(
                android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ) as MainActivity
            inst.runOnMainSync { a.previewSet(YearMonth.from(t), t, evs, true); a.previewDdays(dd) }
            shot("d_${key}_main")
            if (key == "paper") {
                inst.runOnMainSync { showEditor(a, null, t) {} }
                shot("d_paper_editor")
            } else {
                inst.runOnMainSync { a.previewSet(YearMonth.from(t), t.plusDays(12), evs, true) }
                shot("d_forest_empty")
                inst.runOnMainSync { a.openMenu() }
                shot("d_menu")
                inst.runOnMainSync { showThemePicker(a) }
                shot("d_themes")
            }
            inst.runOnMainSync { a.finish() }
            inst.runOnMainSync {
                val parent = FrameLayout(ctx)
                val rvD = buildDday(ctx, 1, "", "", 85, false)
                val vD = rvD.apply(ctx, parent)
                val lst = vD.findViewById<android.widget.ListView>(R.id.dd_list)
                val holder = lst.parent as android.view.ViewGroup
                val idx = holder.indexOfChild(lst); holder.removeView(lst)
                val ll = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
                ddayItems(ctx, 1).forEach { ev -> ll.addView(ddayRow(ctx, ev, t).apply(ctx, ll)) }
                holder.addView(ll, idx, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
                parent.addView(vD, FrameLayout.LayoutParams(-1, -1))
                save(parent, 250, 190, "d_${key}_widget_dday")
            }
        }
        Store.setTheme(ctx, "notion")
        Themes.apply(ctx)
        val wk = inst.startActivitySync(
            android.content.Intent(ctx, WeekActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as WeekActivity
        inst.runOnMainSync { wk.previewLoad(t, evs) }
        shot("scr_week")
        inst.runOnMainSync { wk.finish() }
        // 다가오는 일정 위젯: 개인/업무 라벨 스타일 (개인=은은한 배경, 업무=꽉 찬 색)
        Store.setTypeStyle(ctx, "personal", "soft"); Store.setTypeStyle(ctx, "work", "solid")
        inst.runOnMainSync {
            val parent = FrameLayout(ctx)
            val vA = buildAgenda(ctx, 1, "", "", 85, false).apply(ctx, parent)
            val lstA = vA.findViewById<android.widget.ListView>(R.id.ag_list)
            val hA = lstA.parent as android.view.ViewGroup
            val iA = hA.indexOfChild(lstA); hA.removeView(lstA)
            val llA = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
            val aItems = agendaEvents(ctx, "", "", 30)
            val aWeek = agendaWeekRows(aItems)
            for (k in aWeek.indices) llA.addView(agendaRow(ctx, aWeek, k).apply(ctx, llA))
            hA.addView(llA, iA, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            parent.addView(vA, FrameLayout.LayoutParams(-1, -1))
            save(parent, 300, 300, "widget_agenda_styled")
        }
        Store.setTypeStyle(ctx, "personal", "theme"); Store.setTypeStyle(ctx, "work", "theme")
    }

    /** 라벨 스타일/색/포인트 색 + 밝은 테마 투명 위젯 가독성 */
    @Test
    fun makeStyleScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val t = java.time.LocalDate.now()
        fun e(id: String, title: String, plus: Long, k: String, time: String = "") =
            Ev(id, title, if (time.isEmpty()) t.plusDays(plus).toString() else "${t.plusDays(plus)}T$time:00+09:00", "", false, k, "", false)
        Store.saveKinds(ctx, listOf("프로젝트 A", "프로젝트 B", "업무", "운동", "가족"))
        val evs = listOf(e("a1", "(A) 도면 수정", 0, "프로젝트 A", "10:00").copy(items = listOf("지적재조사(난점, 매화정) > 난점은 검수 완료", "웃말어랫말(중로3-144) 우리 계획대로 진행", "", "", "")), e("a2", "결재 요청 및 검토", 0, "업무"),
            e("a3", "(B) 참여기관 협의", 1, "프로젝트 B", "14:00"), e("a4", "러닝 5km", 2, "운동"), e("a6", "부모님 댁", 5, "가족"),
            e("a7", "(B) 제안서 제출", 9, "프로젝트 B"), e("a8", "(A) 준공 협의", 11, "프로젝트 A"))
        for (ym in listOf(YearMonth.from(t), YearMonth.from(t.plusMonths(1)))) Store.saveCache(ctx, ym, evs)
        Store.setTheme(ctx, "google")
        Store.setChipStyle(ctx, "minimal"); Store.setLabelPalette(ctx, "pastel"); Store.setAccentPick(ctx, "#ec5a8c")
        Themes.apply(ctx)
        val a = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { a.previewSet(YearMonth.from(t), t, evs, false) }
        shot("s_minimal_pastel_pink")
        inst.runOnMainSync { a.openMenu() }
        shot("s_menu")
        inst.runOnMainSync { a.finish() }
        Store.setTypeStyle(ctx, "personal", "soft"); Store.setTypeStyle(ctx, "work", "solid")
        val st = inst.startActivitySync(
            android.content.Intent(ctx, StyleActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as StyleActivity
        shot("s_style_screen")
        inst.runOnMainSync { st.finish() }
        Store.setTypeStyle(ctx, "personal", "theme"); Store.setTypeStyle(ctx, "work", "theme")
        Store.setChipStyle(ctx, "solid"); Store.setLabelPalette(ctx, "theme"); Store.setAccentPick(ctx, "theme")
        Themes.apply(ctx)
        val b = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { b.previewSet(YearMonth.from(t), t, evs, false) }
        shot("s_solid_google")
        inst.runOnMainSync { b.finish() }
        // 밝은 테마 + 투명(10%) 위젯: 자동 글자색(밝은 글자) 확인
        Store.setChipStyle(ctx, "theme")
        Store.setWidgetOpacity(ctx, 1, 10); Store.setWidgetText(ctx, 1, "auto")
        inst.runOnMainSync {
            applyWidgetColors(ctx, 1)
            val ym = YearMonth.now()
            val rv = WidgetUpdater.buildViews(ctx, ym, evs, false, 340, 420, 1, 10)
            val parent = FrameLayout(ctx)
            parent.addView(rv.apply(ctx, parent), FrameLayout.LayoutParams(-1, -1))
            save(parent, 340, 420, "s_widget_light_clear", true)
            Themes.apply(ctx)
        }
        Store.setTheme(ctx, "notion"); Store.setWidgetOpacity(ctx, 1, 85)
        Themes.apply(ctx)
    }

    /** 메모/장소 · 안내 카드 · 가로 화면 */
    @Test
    fun makeBatchScreens() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val t = java.time.LocalDate.now()
        fun e(id: String, title: String, plus: Long, k: String, time: String = "") =
            Ev(id, title, if (time.isEmpty()) t.plusDays(plus).toString() else "${t.plusDays(plus)}T$time:00+09:00", "", false, k, "", false)
        Store.saveKinds(ctx, listOf("프로젝트 A", "프로젝트 B", "업무", "운동", "가족"))
        Store.setTheme(ctx, "notion"); Themes.apply(ctx)
        val evs = listOf(
            e("a1", "(A) 도면 수정", 0, "프로젝트 A", "10:00").copy(items = listOf("지적재조사(난점, 매화정) > 난점은 검수 완료", "웃말어랫말(중로3-144) 우리 계획대로 진행", "", "", "")),
            e("a2", "결재 요청 및 최종 검토 회의 준비", 0, "업무"),
            e("a3", "(B) 참여기관 협의", 1, "프로젝트 B", "14:00"),
            e("a4", "러닝 5km", 2, "운동", "07:00"), e("a6", "부모님 댁", 5, "가족"),
            Ev("a7", "태국 출장 (방콕 현장 답사)", t.plusDays(2).toString(), t.plusDays(8).toString(), false, "프로젝트 B", "", false),
            Ev("a8", "교통성 외주 결재", t.plusDays(4).toString(), t.plusDays(5).toString(), false, "업무", "", false),
            e("a9", "기전 19:30", 4, "가족"),
            Ev("a10", "속초&고성", "2026-12-24", "2026-12-29", false, "가족", "", false))
        for (ym in listOf(YearMonth.from(t), YearMonth.from(t.plusMonths(1)))) Store.saveCache(ctx, ym, evs)
        Store.saveDdays(ctx, emptyList())
        val a = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { a.previewSet(YearMonth.from(t), t, evs, true); a.previewError("동기화에 실패했어요 · 인터넷 연결을 확인하세요\n눌러서 다시 시도 (저장된 일정을 대신 보여드려요)") }
        shot("n_main_memo_error")
        inst.runOnMainSync { showEditor(a, evs[0].copy(items = listOf("지적재조사(난점, 매화정) > 난점은 검수 완료", "웃말어랫말(중로3-144) 우리 계획대로 진행", "", "", "")), t) {} }
        shot("n_editor_memo")
        inst.uiAutomation.executeShellCommand("input swipe 540 2000 540 500 300").close()
        Thread.sleep(700)
        shot("n_editor_body")
        inst.runOnMainSync { a.finish() }
        val a2 = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { a2.previewSet(YearMonth.from(t), t, evs, true) }
        inst.runOnMainSync { showEditor(a2, null, t) {} }
        shot("n_editor_new")
        inst.runOnMainSync { a2.finish() }
        // 가로 화면
        inst.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90)
        Thread.sleep(800)
        val b = inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).putExtra("preview", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        inst.runOnMainSync { b.previewSet(YearMonth.from(t), t, evs, true) }
        shot("n_landscape")
        inst.runOnMainSync { b.finish() }
        inst.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0)
        Thread.sleep(500)
    }

    /** PC 딸깍용 음력 표: 한국식 음력(단기력)의 달 시작일을 2019-12 ~ 2061-01 범위로 내보낸다 */
    @Test
    fun dumpLunarTable() {
        val zone = java.time.ZoneId.of("Asia/Seoul")
        val cal = android.icu.util.Calendar.getInstance(android.icu.util.TimeZone.getTimeZone("Asia/Seoul"), android.icu.util.ULocale("ko_KR@calendar=dangi"))
        var d = java.time.LocalDate.of(2019, 12, 1)
        val end = java.time.LocalDate.of(2061, 1, 1)
        val sb = StringBuilder()
        while (d.isBefore(end)) {
            cal.timeInMillis = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            if (cal.get(android.icu.util.Calendar.DAY_OF_MONTH) == 1) {
                sb.append(d).append(' ').append(cal.get(android.icu.util.Calendar.MONTH) + 1).append(' ')
                    .append(if (cal.get(android.icu.util.Calendar.IS_LEAP_MONTH) == 1) 1 else 0).append('\n')
            }
            d = d.plusDays(1)
        }
        File(ctx.filesDir, "lunar_table.txt").writeText(sb.toString())
    }
}
